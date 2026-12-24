import { StoredMessage } from '../types';

const CMBAK_MAGIC = 'CMBAK1';
const BACKUP_ITERATIONS = 120_000;
const PIN_ITERATIONS = 100_000;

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

async function deriveAesKey(passphrase: string, salt: Uint8Array, iterations: number): Promise<CryptoKey> {
  const enc = new TextEncoder();
  const baseKey = await crypto.subtle.importKey(
    'raw',
    enc.encode(passphrase),
    'PBKDF2',
    false,
    ['deriveKey']
  );
  return crypto.subtle.deriveKey(
    {
      name: 'PBKDF2',
      salt: toArrayBuffer(salt),
      iterations,
      hash: 'SHA-256',
    },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

export async function hashPin(pin: string, saltBase64?: string): Promise<{ saltB64: string; hashB64: string }> {
  const salt = saltBase64 ? base64ToBytes(saltBase64) : crypto.getRandomValues(new Uint8Array(16));
  const enc = new TextEncoder();
  const baseKey = await crypto.subtle.importKey('raw', enc.encode(pin), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt: toArrayBuffer(salt), iterations: PIN_ITERATIONS, hash: 'SHA-256' },
    baseKey,
    256
  );
  return {
    saltB64: bytesToBase64(salt),
    hashB64: bytesToBase64(new Uint8Array(bits)),
  };
}

export function constantTimeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function gzipCompress(data: Uint8Array): Promise<Uint8Array> {
  const cs = new CompressionStream('gzip');
  const writer = cs.writable.getWriter();
  await writer.write(toArrayBuffer(data));
  await writer.close();
  const buf = await new Response(cs.readable).arrayBuffer();
  return new Uint8Array(buf);
}

async function gzipDecompress(data: Uint8Array): Promise<Uint8Array> {
  const ds = new DecompressionStream('gzip');
  const writer = ds.writable.getWriter();
  await writer.write(toArrayBuffer(data));
  await writer.close();
  const buf = await new Response(ds.readable).arrayBuffer();
  return new Uint8Array(buf);
}

/**
 * Exports a .cmbak file 100% compatible with ChatMate Android (CMBAK1 + PBKDF2-SHA256 + AES-256-GCM + GZIP).
 */
export async function exportEncryptedBackupBlob(
  messages: StoredMessage[],
  passphrase: string
): Promise<{ blob: Blob; sizeBytes: number; messageCount: number }> {
  if (passphrase.length < 6) {
    throw new Error('Backup password must be at least 6 characters.');
  }
  const enc = new TextEncoder();

  const exportedItems = messages.map((m) => {
    const payloadObj: Record<string, unknown> = { t: m.type };
    if (m.text) payloadObj.body = m.text;
    if (m.fileName) payloadObj.fn = m.fileName;
    if (m.mimeType) payloadObj.mt = m.mimeType;
    if (m.sizeBytes) payloadObj.sz = m.sizeBytes;
    if (m.durationMs) payloadObj.dur = m.durationMs;
    if (m.thumbnailBase64) payloadObj.th = m.thumbnailBase64;

    return {
      id: m.id,
      senderUid: m.senderUid,
      type: m.type,
      timestamp: m.timestamp,
      status: m.status,
      isDeleted: m.isDeleted,
      expiresAt: m.expiresAt,
      payload: JSON.stringify(payloadObj),
    };
  });

  const root = JSON.stringify({
    version: 1,
    createdAt: Date.now(),
    messages: exportedItems,
  });

  const compressed = await gzipCompress(enc.encode(root));
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await deriveAesKey(passphrase, salt, BACKUP_ITERATIONS);

  const headerBytes = enc.encode(
    JSON.stringify({
      v: 1,
      alg: 'AES-256-GCM',
      iter: BACKUP_ITERATIONS,
      saltB64: bytesToBase64(salt),
      ivB64: bytesToBase64(iv),
      msgCount: messages.length,
      createdAt: Date.now(),
    })
  );

  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(headerBytes) },
      key,
      toArrayBuffer(compressed)
    )
  );

  const magicBytes = enc.encode(`${CMBAK_MAGIC}\n`);
  const sep = enc.encode('\n');
  const blob = new Blob([toArrayBuffer(magicBytes), toArrayBuffer(headerBytes), toArrayBuffer(sep), toArrayBuffer(ciphertext)], {
    type: 'application/octet-stream',
  });
  return { blob, sizeBytes: blob.size, messageCount: messages.length };
}

/**
 * Restores a .cmbak encrypted backup created on either ChatMate Android OR ChatMate Web.
 */
export async function decryptBackupFile(
  file: File,
  passphrase: string
): Promise<StoredMessage[]> {
  if (!passphrase) throw new Error('Enter your backup password.');
  const raw = new Uint8Array(await file.arrayBuffer());
  const nl = 10; // '\n'
  const firstNl = raw.indexOf(nl);
  if (firstNl <= 0) throw new Error('Invalid backup file format.');

  const dec = new TextDecoder();
  const magic = dec.decode(raw.subarray(0, firstNl)).trim();
  if (magic !== CMBAK_MAGIC) throw new Error('Not a valid ChatMate encrypted backup (.cmbak).');

  const secondNl = raw.indexOf(nl, firstNl + 1);
  if (secondNl <= firstNl) throw new Error('Corrupted backup header.');

  const headerBytes = raw.subarray(firstNl + 1, secondNl);
  const header = JSON.parse(dec.decode(headerBytes)) as {
    iter: number;
    saltB64: string;
    ivB64: string;
  };
  const ciphertext = raw.subarray(secondNl + 1);
  const salt = base64ToBytes(header.saltB64);
  const iv = base64ToBytes(header.ivB64);

  const key = await deriveAesKey(passphrase, salt, header.iter);
  let compressed: Uint8Array;
  try {
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(headerBytes) },
      key,
      toArrayBuffer(ciphertext)
    );
    compressed = new Uint8Array(plain);
  } catch {
    throw new Error('Wrong backup password or corrupted backup file.');
  }

  const jsonBytes = await gzipDecompress(compressed);
  const root = JSON.parse(dec.decode(jsonBytes)) as {
    messages: Array<{
      id: string;
      senderUid: string;
      type: StoredMessage['type'];
      timestamp: number;
      status: StoredMessage['status'];
      isDeleted?: boolean;
      expiresAt?: number;
      payload: string;
      mediaB64?: string;
    }>;
  };

  return root.messages.map((item) => {
    let parsed: Record<string, unknown> = {};
    try {
      parsed = JSON.parse(item.payload);
    } catch {
      parsed = {};
    }
    const mimeType = typeof parsed.mt === 'string' ? parsed.mt : undefined;
    const mediaDataUrl =
      item.mediaB64 && mimeType ? `data:${mimeType};base64,${item.mediaB64}` : undefined;

    return {
      id: item.id,
      senderUid: item.senderUid,
      type: item.type || 'TEXT',
      timestamp: item.timestamp,
      status: item.status || 'DELIVERED',
      isDeleted: Boolean(item.isDeleted),
      expiresAt: item.expiresAt ?? item.timestamp,
      text: typeof parsed.body === 'string' ? parsed.body : '',
      fileName: typeof parsed.fn === 'string' ? parsed.fn : undefined,
      mimeType,
      sizeBytes: typeof parsed.sz === 'number' ? parsed.sz : undefined,
      durationMs: typeof parsed.dur === 'number' ? parsed.dur : undefined,
      thumbnailBase64: typeof parsed.th === 'string' ? parsed.th : undefined,
      mediaDataUrl,
    };
  });
}
