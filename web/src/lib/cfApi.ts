import { appConfig } from '../config';

export interface CfMessageRow {
  id: string;
  senderUid: string;
  type: string;
  createdAt: number;
  updatedAt: number;
  isDeleted: boolean;
  status: string;
  ciphertext: string;
}

export interface CfPartnerPresence {
  online: boolean;
  lastSeen: number;
  typing: boolean;
  typingAt: number;
  displayName?: string;
  photoBase64?: string;
}

let cachedD1Ready: { value: boolean; checkedAt: number } | null = null;

/** Checks Worker `/health` to auto-switch to Cloudflare D1 once CHAT_DB is bound. */
export async function checkCloudflareD1Ready(force = false): Promise<boolean> {
  if (!appConfig.r2WorkerUrl.startsWith('https://')) return false;
  const now = Date.now();
  if (!force && cachedD1Ready && now - cachedD1Ready.checkedAt < 60_000) {
    return cachedD1Ready.value;
  }
  try {
    const resp = await fetch(`${appConfig.r2WorkerUrl}/health`, { method: 'GET' });
    if (!resp.ok) return false;
    const data = (await resp.json()) as { d1Ready?: boolean };
    const ready = Boolean(data.d1Ready);
    cachedD1Ready = { value: ready, checkedAt: now };
    return ready;
  } catch {
    return false;
  }
}

export function getCfLastSyncMs(): number {
  const n = Number(localStorage.getItem('chatmate_cf_last_sync_ms') || 0);
  return Number.isFinite(n) && n > 0 ? n : 0;
}

export function setCfLastSyncMs(ts: number): void {
  if (ts > getCfLastSyncMs()) {
    localStorage.setItem('chatmate_cf_last_sync_ms', String(ts));
  }
}

async function cfFetch<T>(
  path: string,
  idToken: string,
  options: RequestInit = {}
): Promise<T> {
  const resp = await fetch(`${appConfig.r2WorkerUrl}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${idToken}`,
      ...(options.headers || {}),
    },
  });
  if (!resp.ok) {
    const txt = await resp.text().catch(() => '');
    throw new Error(`Cloudflare API HTTP ${resp.status}${txt ? `: ${txt.slice(0, 120)}` : ''}`);
  }
  return (await resp.json()) as T;
}

export async function cfGetMeta(
  key: string,
  idToken: string
): Promise<{ exists: boolean; value?: string; updatedAt?: number }> {
  return cfFetch(`/api/messages/meta?key=${encodeURIComponent(key)}`, idToken, { method: 'GET' });
}

export async function cfPutMeta(key: string, value: string, idToken: string): Promise<void> {
  await cfFetch('/api/messages/meta', idToken, {
    method: 'PUT',
    body: JSON.stringify({ key, value }),
  });
}

export async function cfSendMessage(
  msg: { id: string; senderUid: string; type: string; createdAt: number; ciphertext: string },
  idToken: string
): Promise<{ updatedAt: number }> {
  return cfFetch('/api/messages/send', idToken, {
    method: 'POST',
    body: JSON.stringify(msg),
  });
}

export async function cfSendBatch(
  messages: Array<{ id: string; senderUid: string; type: string; createdAt: number; ciphertext: string }>,
  idToken: string
): Promise<{ inserted: number; updatedAt: number }> {
  return cfFetch('/api/messages/batch', idToken, {
    method: 'POST',
    body: JSON.stringify({ messages }),
  });
}

export async function cfSyncMessages(
  since: number,
  idToken: string,
  limit = 500
): Promise<{ messages: CfMessageRow[]; serverTime: number }> {
  return cfFetch(`/api/messages/sync?since=${since}&limit=${limit}`, idToken, { method: 'GET' });
}

export async function cfUpdateStatus(
  ids: string[],
  status: 'DELIVERED' | 'SEEN',
  idToken: string
): Promise<void> {
  if (ids.length === 0) return;
  await cfFetch('/api/messages/status', idToken, {
    method: 'POST',
    body: JSON.stringify({ ids, status }),
  });
}

export async function cfDeleteMessage(id: string, idToken: string): Promise<void> {
  await cfFetch('/api/messages/delete', idToken, {
    method: 'POST',
    body: JSON.stringify({ id }),
  });
}

export async function cfPostPresence(
  payload: {
    online?: boolean;
    typing?: boolean;
    displayName?: string;
    photoBase64?: string;
  },
  idToken: string
): Promise<{ partner: CfPartnerPresence | null; serverTime: number }> {
  return cfFetch('/api/presence', idToken, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function cfGetPresence(
  idToken: string
): Promise<{ partner: CfPartnerPresence | null; serverTime: number }> {
  return cfFetch('/api/presence', idToken, { method: 'GET' });
}
