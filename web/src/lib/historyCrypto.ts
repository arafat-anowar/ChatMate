// Cross-platform Option B E2EE Cloud History encryption (Web Crypto API <-> Android JCA)
// Scheme: PBKDF2-HMAC-SHA256 (100,000 iter, pair-sorted salt) -> AES-256-GCM (12B IV, AAD = docId)

const STORAGE_KEY_B64 = 'chatmate_history_key_b64';
const STORAGE_LAST_SYNC = 'chatmate_history_last_sync_ms';
const PBKDF2_ITERATIONS = 100_000;
export const HISTORY_CANARY_ID = '_meta';
export const HISTORY_CANARY_TEXT = 'CHATMATE_HISTORY_OK_V1';
export const HISTORY_ARCHIVE_ID = '_archive';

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

function pairSalt(uidA: string, uidB: string): Uint8Array {
  const sorted = [uidA.trim(), uidB.trim()].sort().join(':');
  return new TextEncoder().encode(`chatmate-history-v1:${sorted}`);
}

export async function deriveHistoryKeyBase64(
  passphrase: string,
  uidA: string,
  uidB: string
): Promise<string> {
  if (passphrase.length < 6) {
    throw new Error('Sync passphrase must be at least 6 characters.');
  }
  const baseKey = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(passphrase),
    'PBKDF2',
    false,
    ['deriveBits']
  );
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'PBKDF2',
      salt: toArrayBuffer(pairSalt(uidA, uidB)),
      iterations: PBKDF2_ITERATIONS,
      hash: 'SHA-256',
    },
    baseKey,
    256
  );
  return bytesToBase64(new Uint8Array(bits));
}

let cachedCryptoKey: { b64: string; key: CryptoKey } | null = null;

async function importAesKey(keyBase64: string): Promise<CryptoKey> {
  if (cachedCryptoKey && cachedCryptoKey.b64 === keyBase64) return cachedCryptoKey.key;
  const raw = base64ToBytes(keyBase64);
  const key = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(raw),
    { name: 'AES-GCM' },
    false,
    ['encrypt', 'decrypt']
  );
  cachedCryptoKey = { b64: keyBase64, key };
  return key;
}

export function getSavedHistoryKeyBase64(): string | null {
  const k = localStorage.getItem(STORAGE_KEY_B64);
  return k && k.length > 20 ? k : null;
}

export function saveHistoryKeyBase64(keyBase64: string): void {
  localStorage.setItem(STORAGE_KEY_B64, keyBase64);
}

export function clearHistoryKey(): void {
  localStorage.removeItem(STORAGE_KEY_B64);
  localStorage.removeItem(STORAGE_LAST_SYNC);
  cachedCryptoKey = null;
}

export function getLastHistorySyncMs(): number {
  const n = Number(localStorage.getItem(STORAGE_LAST_SYNC) || 0);
  return Number.isFinite(n) && n > 0 ? n : 0;
}

export function setLastHistorySyncMs(ts: number): void {
  if (ts > getLastHistorySyncMs()) {
    localStorage.setItem(STORAGE_LAST_SYNC, String(ts));
  }
}

export function resetLastHistorySyncMs(): void {
  localStorage.removeItem(STORAGE_LAST_SYNC);
}

export async function encryptHistoryPayload(
  plaintext: string,
  docId: string,
  keyBase64: string
): Promise<string> {
  const key = await importAesKey(keyBase64);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = new TextEncoder().encode(docId);
  const plainBytes = new TextEncoder().encode(plaintext);
  const ct = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
      key,
      toArrayBuffer(plainBytes)
    )
  );
  const combined = new Uint8Array(iv.length + ct.length);
  combined.set(iv, 0);
  combined.set(ct, iv.length);
  return bytesToBase64(combined);
}

export async function decryptHistoryPayload(
  ciphertextBase64: string,
  docId: string,
  keyBase64: string
): Promise<string> {
  const key = await importAesKey(keyBase64);
  const combined = base64ToBytes(ciphertextBase64);
  if (combined.length <= 12) throw new Error('Invalid history ciphertext.');
  const iv = combined.subarray(0, 12);
  const ct = combined.subarray(12);
  const aad = new TextEncoder().encode(docId);
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
    key,
    toArrayBuffer(ct)
  );
  return new TextDecoder().decode(plain);
}

/** GZIP-compresses a UTF-8 JSON string and encrypts it to raw binary [12B IV][AES-256-GCM CT] (AAD = archiveId). */
export async function encryptArchiveBytes(
  jsonText: string,
  archiveId: string,
  keyBase64: string
): Promise<Uint8Array> {
  const key = await importAesKey(keyBase64);
  const rawBytes = new TextEncoder().encode(jsonText);
  const cs = new CompressionStream('gzip');
  const outPromise = new Response(cs.readable).arrayBuffer();
  const writer = cs.writable.getWriter();
  await writer.write(toArrayBuffer(rawBytes));
  await writer.close();
  const gzBuf = await outPromise;

  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = new TextEncoder().encode(archiveId);
  const ct = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
      key,
      gzBuf
    )
  );
  const combined = new Uint8Array(iv.length + ct.length);
  combined.set(iv, 0);
  combined.set(ct, iv.length);
  return combined;
}

/** Decrypts raw binary [12B IV][AES-256-GCM CT] (AAD = archiveId) and GZIP-decompresses to UTF-8 JSON string. */
export async function decryptArchiveBytes(
  encryptedBytes: Uint8Array,
  archiveId: string,
  keyBase64: string
): Promise<string> {
  if (encryptedBytes.length <= 12) throw new Error('Invalid archive blob.');
  const key = await importAesKey(keyBase64);
  const iv = encryptedBytes.subarray(0, 12);
  const ct = encryptedBytes.subarray(12);
  const aad = new TextEncoder().encode(archiveId);
  const gzBuf = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
    key,
    toArrayBuffer(ct)
  );
  const ds = new DecompressionStream('gzip');
  const plainPromise = new Response(ds.readable).arrayBuffer();
  const writer = ds.writable.getWriter();
  await writer.write(gzBuf);
  await writer.close();
  const plainBuf = await plainPromise;
  return new TextDecoder().decode(plainBuf);
}
