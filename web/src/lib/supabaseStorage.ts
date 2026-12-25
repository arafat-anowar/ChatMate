import { appConfig } from '../config';

export function isR2Configured(): boolean {
  return appConfig.r2WorkerUrl.startsWith('https://');
}

export function isSupabaseConfigured(): boolean {
  return Boolean(
    isR2Configured() ||
      (appConfig.supabaseUrl.startsWith('https://') && appConfig.supabaseAnonKey)
  );
}

export function getActiveStorageLabel(): string {
  if (isR2Configured()) return 'Cloudflare R2 (10 GB Free · E2EE)';
  if (appConfig.supabaseUrl.startsWith('https://') && appConfig.supabaseAnonKey) {
    return 'Supabase Storage (1 GB Free · E2EE)';
  }
  return 'Not configured';
}

/** Uploads encrypted binary bytes to Cloudflare R2 Worker (preferred) or Supabase Storage fallback. */
export function uploadEncryptedMedia(
  objectPath: string,
  encryptedBytes: Uint8Array,
  firebaseIdToken: string,
  onProgress?: (fraction: number) => void
): Promise<void> {
  return new Promise((resolve, reject) => {
    const useR2 = isR2Configured();
    if (!useR2 && !isSupabaseConfigured()) {
      reject(new Error('Configure VITE_R2_WORKER_URL or Supabase Storage first.'));
      return;
    }
    const url = useR2
      ? `${appConfig.r2WorkerUrl}/object/${objectPath}`
      : `${appConfig.supabaseUrl}/storage/v1/object/${appConfig.supabaseMediaBucket}/${objectPath}`;
    const xhr = new XMLHttpRequest();
    xhr.open(useR2 ? 'PUT' : 'POST', url, true);
    xhr.setRequestHeader('Authorization', `Bearer ${firebaseIdToken}`);
    if (!useR2) {
      xhr.setRequestHeader('apikey', appConfig.supabaseAnonKey);
    }
    xhr.setRequestHeader('Content-Type', 'application/octet-stream');

    xhr.upload.onprogress = (ev) => {
      if (ev.lengthComputable && onProgress) {
        onProgress(Math.min(0.99, ev.loaded / ev.total));
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        onProgress?.(1);
        resolve();
      } else {
        reject(new Error(`Media upload failed (HTTP ${xhr.status}).`));
      }
    };
    xhr.onerror = () => reject(new Error('Network error during media upload.'));
    const ab = encryptedBytes.buffer.slice(
      encryptedBytes.byteOffset,
      encryptedBytes.byteOffset + encryptedBytes.byteLength
    ) as ArrayBuffer;
    xhr.send(new Blob([ab], { type: 'application/octet-stream' }));
  });
}

/** Downloads encrypted binary bytes from Cloudflare R2 Worker (preferred) or Supabase signed URL. */
export async function downloadEncryptedMedia(
  objectPath: string,
  firebaseIdToken: string
): Promise<Uint8Array> {
  if (isR2Configured()) {
    const dlResp = await fetch(`${appConfig.r2WorkerUrl}/object/${objectPath}`, {
      method: 'GET',
      headers: { Authorization: `Bearer ${firebaseIdToken}` },
    });
    if (!dlResp.ok) throw new Error(`R2 media download failed (HTTP ${dlResp.status}).`);
    return new Uint8Array(await dlResp.arrayBuffer());
  }

  if (!isSupabaseConfigured()) {
    throw new Error('Media storage is not configured.');
  }
  const signUrl = `${appConfig.supabaseUrl}/storage/v1/object/sign/${appConfig.supabaseMediaBucket}/${objectPath}`;
  const signResp = await fetch(signUrl, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${firebaseIdToken}`,
      apikey: appConfig.supabaseAnonKey,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ expiresIn: 120 }),
  });
  if (!signResp.ok) {
    throw new Error(`Could not sign media URL (HTTP ${signResp.status}).`);
  }
  const { signedURL } = (await signResp.json()) as { signedURL?: string };
  if (!signedURL) throw new Error('Missing signedURL in Supabase response.');

  const fullUrl = signedURL.startsWith('http')
    ? signedURL
    : `${appConfig.supabaseUrl}/storage/v1${signedURL}`;
  const dlResp = await fetch(fullUrl);
  if (!dlResp.ok) throw new Error(`Media download failed (HTTP ${dlResp.status}).`);
  return new Uint8Array(await dlResp.arrayBuffer());
}

/** Deletes an encrypted object from Cloudflare R2 Worker (preferred) or Supabase Storage. */
export async function deleteEncryptedMedia(
  objectPath: string,
  firebaseIdToken: string
): Promise<void> {
  if (isR2Configured()) {
    await fetch(`${appConfig.r2WorkerUrl}/object/${objectPath}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${firebaseIdToken}` },
    }).catch(() => undefined);
    return;
  }
  if (!isSupabaseConfigured()) return;
  const url = `${appConfig.supabaseUrl}/storage/v1/object/${appConfig.supabaseMediaBucket}/${objectPath}`;
  await fetch(url, {
    method: 'DELETE',
    headers: {
      Authorization: `Bearer ${firebaseIdToken}`,
      apikey: appConfig.supabaseAnonKey,
    },
  }).catch(() => undefined);
}
