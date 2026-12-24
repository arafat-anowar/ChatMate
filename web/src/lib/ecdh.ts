// Cross-platform End-to-End Encryption (Web Crypto API <-> Android JCA)
// Scheme: ECDH P-256 + HKDF-SHA256 (salt = messageId, info = "chatmate-e2ee-v1") + AES-256-GCM (AAD = messageId)

const STORAGE_PRIV_JWK = 'chatmate_web_ecdh_priv_jwk';
const STORAGE_PUB_SPKI = 'chatmate_web_ecdh_pub_spki';
const STORAGE_DEVICE_ID = 'chatmate_web_device_id';
const HKDF_INFO = new TextEncoder().encode('chatmate-e2ee-v1');

export function getWebDeviceId(): string {
  const existing = localStorage.getItem(STORAGE_DEVICE_ID);
  if (existing && /^[a-z0-9]{6,16}$/i.test(existing)) return existing;
  const fresh = crypto.randomUUID().replace(/-/g, '').slice(0, 10);
  localStorage.setItem(STORAGE_DEVICE_ID, fresh);
  return fresh;
}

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

export interface WebEcdhIdentity {
  privateKey: CryptoKey;
  publicKeySpkiBase64: string;
}

let cachedIdentity: WebEcdhIdentity | null = null;

export async function getOrCreateWebEcdhIdentity(): Promise<WebEcdhIdentity> {
  if (cachedIdentity) return cachedIdentity;

  const savedPriv = localStorage.getItem(STORAGE_PRIV_JWK);
  const savedPub = localStorage.getItem(STORAGE_PUB_SPKI);
  if (savedPriv && savedPub) {
    try {
      const privateKey = await crypto.subtle.importKey(
        'jwk',
        JSON.parse(savedPriv) as JsonWebKey,
        { name: 'ECDH', namedCurve: 'P-256' },
        false,
        ['deriveBits']
      );
      cachedIdentity = { privateKey, publicKeySpkiBase64: savedPub };
      return cachedIdentity;
    } catch {
      // Regenerate below if corrupted
    }
  }

  const pair = await crypto.subtle.generateKey(
    { name: 'ECDH', namedCurve: 'P-256' },
    true,
    ['deriveBits']
  );
  const privJwk = await crypto.subtle.exportKey('jwk', pair.privateKey);
  const pubSpki = new Uint8Array(await crypto.subtle.exportKey('spki', pair.publicKey));
  const pubSpkiB64 = bytesToBase64(pubSpki);

  localStorage.setItem(STORAGE_PRIV_JWK, JSON.stringify(privJwk));
  localStorage.setItem(STORAGE_PUB_SPKI, pubSpkiB64);

  const nonExtractablePriv = await crypto.subtle.importKey(
    'jwk',
    privJwk,
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    ['deriveBits']
  );
  cachedIdentity = { privateKey: nonExtractablePriv, publicKeySpkiBase64: pubSpkiB64 };
  return cachedIdentity;
}

async function deriveSharedAesKey(
  myPrivateKey: CryptoKey,
  peerPublicKeySpkiBase64: string,
  messageId: string
): Promise<CryptoKey> {
  const peerSpki = base64ToBytes(peerPublicKeySpkiBase64);
  const peerPublicKey = await crypto.subtle.importKey(
    'spki',
    toArrayBuffer(peerSpki),
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    []
  );
  const sharedBits = await crypto.subtle.deriveBits(
    { name: 'ECDH', public: peerPublicKey },
    myPrivateKey,
    256
  );
  const hkdfKey = await crypto.subtle.importKey('raw', sharedBits, 'HKDF', false, ['deriveKey']);
  const salt = new TextEncoder().encode(messageId);
  return crypto.subtle.deriveKey(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: toArrayBuffer(salt),
      info: toArrayBuffer(HKDF_INFO),
    },
    hkdfKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

/** Encrypts plaintext JSON into base64(iv[12] || aes-gcm-ciphertext+tag). */
export async function encryptEcdhMessage(
  plaintextJson: string,
  peerPublicKeySpkiBase64: string,
  messageId: string
): Promise<{ ciphertextBase64: string; senderPublicKeySpkiBase64: string }> {
  const identity = await getOrCreateWebEcdhIdentity();
  const aesKey = await deriveSharedAesKey(identity.privateKey, peerPublicKeySpkiBase64, messageId);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = new TextEncoder().encode(messageId);
  const plainBytes = new TextEncoder().encode(plaintextJson);

  const encrypted = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
      aesKey,
      toArrayBuffer(plainBytes)
    )
  );

  const combined = new Uint8Array(iv.length + encrypted.length);
  combined.set(iv, 0);
  combined.set(encrypted, iv.length);

  return {
    ciphertextBase64: bytesToBase64(combined),
    senderPublicKeySpkiBase64: identity.publicKeySpkiBase64,
  };
}

/** Decrypts base64(iv[12] || aes-gcm-ciphertext+tag) back into plaintext JSON. */
export async function decryptEcdhMessage(
  ciphertextBase64: string,
  senderPublicKeySpkiBase64: string,
  messageId: string
): Promise<string> {
  const identity = await getOrCreateWebEcdhIdentity();
  const aesKey = await deriveSharedAesKey(identity.privateKey, senderPublicKeySpkiBase64, messageId);
  const combined = base64ToBytes(ciphertextBase64);
  if (combined.length <= 12) {
    throw new Error('Invalid ciphertext length.');
  }
  const iv = combined.subarray(0, 12);
  const ciphertext = combined.subarray(12);
  const aad = new TextEncoder().encode(messageId);

  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: toArrayBuffer(iv), additionalData: toArrayBuffer(aad) },
    aesKey,
    toArrayBuffer(ciphertext)
  );
  return new TextDecoder().decode(plain);
}
