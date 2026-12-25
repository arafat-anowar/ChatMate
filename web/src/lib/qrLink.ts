import { appConfig } from '../config';

const HKDF_INFO = new TextEncoder().encode('chatmate-e2ee-v1');

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function base64ToBytes(b64: string): Uint8Array {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;
}

export interface QrLinkSession {
  sessionId: string;
  pollSecret: string;
  expiresAt: number;
  qrPayload: string;
  qrLinkReady: boolean;
  privateKey: CryptoKey;
}

export interface QrLinkApprovedResult {
  status: 'approved';
  uid: string;
  customToken: string;
  historyKeyBase64: string | null;
  sessionId: string;
  androidEcdhPubKey: string;
  privateKey: CryptoKey;
}

export type QrLinkPollResult =
  | { status: 'pending' }
  | { status: 'expired' }
  | QrLinkApprovedResult;

export function isQrLinkConfigured(): boolean {
  return appConfig.r2WorkerUrl.startsWith('https://');
}

export async function startQrLinkSession(): Promise<QrLinkSession> {
  if (!isQrLinkConfigured()) {
    throw new Error('VITE_R2_WORKER_URL is not configured yet.');
  }

  // Generate fresh ephemeral ECDH P-256 keypair (private key stays in memory only)
  const pair = await crypto.subtle.generateKey(
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    ['deriveBits']
  );
  const pubSpki = new Uint8Array(await crypto.subtle.exportKey('spki', pair.publicKey));
  const pcPubKey = bytesToBase64(pubSpki);

  const resp = await fetch(`${appConfig.r2WorkerUrl}/link/init`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ pcPubKey }),
  });
  if (!resp.ok) {
    const errText = await resp.text().catch(() => '');
    throw new Error(`QR link server returned HTTP ${resp.status}${errText ? `: ${errText}` : ''}`);
  }
  const data = (await resp.json()) as {
    sessionId: string;
    pollSecret: string;
    expiresAt: number;
    qrLinkReady?: boolean;
  };
  const qrPayload = `chatmate-link://${data.sessionId}|${encodeURIComponent(pcPubKey)}`;
  return {
    sessionId: data.sessionId,
    pollSecret: data.pollSecret,
    expiresAt: data.expiresAt,
    qrPayload,
    qrLinkReady: Boolean(data.qrLinkReady),
    privateKey: pair.privateKey,
  };
}

async function decryptHistoryKeyFromPhone(
  privateKey: CryptoKey,
  androidEcdhPubKeyB64: string,
  encryptedHistoryKeyB64: string,
  sessionId: string
): Promise<string | null> {
  if (!androidEcdhPubKeyB64 || !encryptedHistoryKeyB64) return null;
  const peerSpki = base64ToBytes(androidEcdhPubKeyB64);
  const peerPubKey = await crypto.subtle.importKey(
    'spki',
    toArrayBuffer(peerSpki),
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    []
  );
  const sharedBits = await crypto.subtle.deriveBits(
    { name: 'ECDH', public: peerPubKey },
    privateKey,
    256
  );
  const hkdfKey = await crypto.subtle.importKey('raw', sharedBits, 'HKDF', false, ['deriveKey']);
  const salt = new TextEncoder().encode(sessionId);
  const aesKey = await crypto.subtle.deriveKey(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: toArrayBuffer(salt),
      info: toArrayBuffer(HKDF_INFO),
    },
    hkdfKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['decrypt']
  );

  const combined = base64ToBytes(encryptedHistoryKeyB64);
  if (combined.length <= 12) return null;
  const iv = combined.subarray(0, 12);
  const ct = combined.subarray(12);
  const aad = new TextEncoder().encode(sessionId);
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
    aesKey,
    toArrayBuffer(ct)
  );
  const keyB64 = new TextDecoder().decode(plain).trim();
  return keyB64.length > 20 ? keyB64 : null;
}

export async function fetchAndDecryptQrHistorySnapshot(
  sessionId: string,
  privateKey: CryptoKey,
  androidEcdhPubKeyB64: string,
  idToken: string
): Promise<Array<Record<string, unknown>>> {
  if (!androidEcdhPubKeyB64 || !isQrLinkConfigured()) return [];
  for (let attempt = 0; attempt < 4; attempt++) {
    try {
      const resp = await fetch(`${appConfig.r2WorkerUrl}/link/sync/${encodeURIComponent(sessionId)}`, {
        method: 'GET',
        headers: { Authorization: `Bearer ${idToken}` },
      });
      if (resp.status === 404) {
        await new Promise((r) => setTimeout(r, 1500));
        continue;
      }
      if (!resp.ok) return [];
      const encCt = (await resp.text()).trim();
      const plain = await decryptHistoryKeyFromPhone(privateKey, androidEcdhPubKeyB64, encCt, sessionId);
      if (!plain) return [];
      const parsed = JSON.parse(plain);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      await new Promise((r) => setTimeout(r, 1200));
    }
  }
  return [];
}

export async function pollQrLinkSession(session: QrLinkSession): Promise<QrLinkPollResult> {
  if (Date.now() > session.expiresAt) return { status: 'expired' };
  const resp = await fetch(`${appConfig.r2WorkerUrl}/link/poll`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      sessionId: session.sessionId,
      pollSecret: session.pollSecret,
    }),
  });
  if (!resp.ok) {
    if (resp.status === 404 || resp.status === 410) return { status: 'expired' };
    return { status: 'pending' };
  }
  const data = (await resp.json()) as {
    status: 'pending' | 'expired' | 'approved';
    uid?: string;
    customToken?: string;
    androidEcdhPubKey?: string;
    encryptedHistoryKey?: string;
  };
  if (data.status !== 'approved' || !data.customToken || !data.uid) {
    return { status: data.status === 'expired' ? 'expired' : 'pending' };
  }
  const historyKeyBase64 = await decryptHistoryKeyFromPhone(
    session.privateKey,
    data.androidEcdhPubKey || '',
    data.encryptedHistoryKey || '',
    session.sessionId
  ).catch(() => null);

  return {
    status: 'approved',
    uid: data.uid,
    customToken: data.customToken,
    historyKeyBase64,
    sessionId: session.sessionId,
    androidEcdhPubKey: data.androidEcdhPubKey || '',
    privateKey: session.privateKey,
  };
}
