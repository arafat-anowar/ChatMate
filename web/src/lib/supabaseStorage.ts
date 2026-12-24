import { appConfig } from '../config';

export function isSupabaseConfigured(): boolean {
  return Boolean(
    appConfig.supabaseUrl.startsWith('https://') && appConfig.supabaseAnonKey
  );
}

/** Uploads encrypted binary bytes to Supabase Storage private bucket with progress updates (0..1). */
export function uploadEncryptedMedia(
  objectPath: string,
  encryptedBytes: Uint8Array,
  firebaseIdToken: string,
  onProgress?: (fraction: number) => void
): Promise<void> {
  return new Promise((resolve, reject) => {
    if (!isSupabaseConfigured()) {
      reject(new Error('Supabase Storage is not configured in web/.env.local.'));
      return;
    }
    const url = `${appConfig.supabaseUrl}/storage/v1/object/${appConfig.supabaseMediaBucket}/${objectPath}`;
    const xhr = new XMLHttpRequest();
    xhr.open('POST', url, true);
    xhr.setRequestHeader('Authorization', `Bearer ${firebaseIdToken}`);
    xhr.setRequestHeader('apikey', appConfig.supabaseAnonKey);
    xhr.setRequestHeader('Content-Type', 'application/octet-stream');
    xhr.setRequestHeader('x-upsert', 'true');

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

/** Downloads an encrypted object via a short-lived signed URL (120s). */
export async function downloadEncryptedMedia(
  objectPath: string,
  firebaseIdToken: string
): Promise<Uint8Array> {
  if (!isSupabaseConfigured()) {
    throw new Error('Supabase Storage is not configured.');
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

/** Deletes temporary encrypted object after receiver saves it locally. */
export async function deleteEncryptedMedia(
  objectPath: string,
  firebaseIdToken: string
): Promise<void> {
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
