/**
 * ChatMate Cloudflare R2 E2EE Media Proxy Worker (zero dependencies).
 *
 * Security:
 * - Zero R2 secrets ever leave Cloudflare (uses native R2 bucket binding `MEDIA_BUCKET`).
 * - Verifies caller's Firebase ID Token (RS256) against Google's public JWKS.
 * - Restricts access strictly to ALLOWED_UID_A and ALLOWED_UID_B.
 * - Only accepts encrypted opaque binary blobs (max 25 MB).
 *
 * Required Worker environment variables / secrets:
 *   FIREBASE_PROJECT_ID  (e.g. "your-project-id")
 *   ALLOWED_UID_A        (Firebase UID of partner A)
 *   ALLOWED_UID_B        (Firebase UID of partner B)
 *   ALLOWED_ORIGIN       (optional, default "https://arafat-anowar.github.io")
 *
 * Optional Worker secret (for WhatsApp-style QR linked-device login):
 *   FIREBASE_SERVICE_ACCOUNT_JSON  (paste contents of your Firebase Admin service account JSON)
 *
 * Required R2 bucket binding:
 *   MEDIA_BUCKET -> R2 bucket "chatmate-media"
 */

const JWKS_URL =
  'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const MAX_OBJECT_BYTES = 25 * 1024 * 1024; // 25 MB
const LINK_TTL_MS = 120_000; // 2 minutes
const LINK_INIT_WINDOW_MS = 60_000;
const LINK_INIT_MAX_PER_IP = 15;

let jwksCache = { keys: null, expiresAt: 0 };
const linkInitRateMap = new Map();

function checkLinkInitRateLimit(ip) {
  const now = Date.now();
  const entry = linkInitRateMap.get(ip);
  if (!entry || now >= entry.resetAt) {
    // Periodic pruning so memory stays bounded
    if (linkInitRateMap.size > 500) {
      for (const [k, v] of linkInitRateMap.entries()) {
        if (now >= v.resetAt) linkInitRateMap.delete(k);
      }
    }
    linkInitRateMap.set(ip, { count: 1, resetAt: now + LINK_INIT_WINDOW_MS });
    return true;
  }
  if (entry.count >= LINK_INIT_MAX_PER_IP) return false;
  entry.count += 1;
  return true;
}

function bytesToBase64Url(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

function randomHex(byteLen = 16) {
  const arr = new Uint8Array(byteLen);
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => b.toString(16).padStart(2, '0')).join('');
}

async function sha256Hex(text) {
  const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return Array.from(new Uint8Array(buf), (b) => b.toString(16).padStart(2, '0')).join('');
}

function pemToPkcs8Bytes(pem) {
  const clean = String(pem || '')
    .replace(/-----BEGIN PRIVATE KEY-----/g, '')
    .replace(/-----END PRIVATE KEY-----/g, '')
    .replace(/\s+/g, '');
  const bin = atob(clean);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

async function mintFirebaseCustomToken(uid, env) {
  const raw = env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!raw) {
    throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON secret not configured on Worker.');
  }
  const sa = JSON.parse(raw);
  if (!sa.client_email || !sa.private_key) {
    throw new Error('Invalid FIREBASE_SERVICE_ACCOUNT_JSON.');
  }
  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToPkcs8Bytes(sa.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const nowSec = Math.floor(Date.now() / 1000);
  const headerB64 = bytesToBase64Url(new TextEncoder().encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const payloadB64 = bytesToBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        iss: sa.client_email,
        sub: sa.client_email,
        aud: 'https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit',
        iat: nowSec,
        exp: nowSec + 3600,
        uid,
      })
    )
  );
  const signingInput = `${headerB64}.${payloadB64}`;
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(signingInput));
  return `${signingInput}.${bytesToBase64Url(new Uint8Array(sig))}`;
}

function base64UrlToBytes(input) {
  const padded = input.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((input.length + 3) % 4);
  const bin = atob(padded);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

function decodeJwtPart(part) {
  return JSON.parse(new TextDecoder().decode(base64UrlToBytes(part)));
}

async function getFirebaseJwks() {
  const now = Date.now();
  if (jwksCache.keys && now < jwksCache.expiresAt) {
    return jwksCache.keys;
  }
  const resp = await fetch(JWKS_URL);
  if (!resp.ok) throw new Error('Failed to fetch Firebase JWKS');
  const cacheControl = resp.headers.get('cache-control') || '';
  const match = cacheControl.match(/max-age=(\d+)/);
  const maxAgeMs = match ? Number(match[1]) * 1000 : 3600_000;
  const data = await resp.json();
  jwksCache = { keys: data.keys || [], expiresAt: now + maxAgeMs };
  return jwksCache.keys;
}

async function verifyFirebaseToken(token, env) {
  const parts = String(token || '').split('.');
  if (parts.length !== 3) throw new Error('Malformed JWT');
  const [headerB64, payloadB64, sigB64] = parts;
  const header = decodeJwtPart(headerB64);
  const payload = decodeJwtPart(payloadB64);

  if (header.alg !== 'RS256' || !header.kid) throw new Error('Unsupported JWT alg');

  const keys = await getFirebaseJwks();
  const jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) throw new Error('Unknown signing key');

  const cryptoKey = await crypto.subtle.importKey(
    'jwk',
    jwk,
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['verify']
  );

  const signedBytes = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const sigBytes = base64UrlToBytes(sigB64);
  const valid = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', cryptoKey, sigBytes, signedBytes);
  if (!valid) throw new Error('Invalid JWT signature');

  const nowSec = Math.floor(Date.now() / 1000);
  const projectId = env.FIREBASE_PROJECT_ID;
  if (!projectId) throw new Error('Worker FIREBASE_PROJECT_ID not configured');
  if (payload.aud !== projectId) throw new Error('Invalid JWT audience');
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) throw new Error('Invalid JWT issuer');
  if (!payload.exp || payload.exp <= nowSec) throw new Error('Token expired');
  if (!payload.sub || typeof payload.sub !== 'string') throw new Error('Missing sub');

  const allowed = new Set([env.ALLOWED_UID_A, env.ALLOWED_UID_B].filter(Boolean));
  if (allowed.size < 2 || !allowed.has(payload.sub)) {
    throw new Error('Unauthorized user');
  }
  return payload.sub;
}

function corsHeaders(request, env) {
  const reqOrigin = request.headers.get('Origin') || '';
  const allowedOrigin = (env.ALLOWED_ORIGIN || 'https://arafat-anowar.github.io').replace(/\/$/, '');
  const allow =
    reqOrigin === allowedOrigin || reqOrigin === 'http://localhost:5173'
      ? reqOrigin
      : allowedOrigin;
  return {
    'Access-Control-Allow-Origin': allow,
    'Access-Control-Allow-Methods': 'GET, PUT, POST, DELETE, OPTIONS',
    'Access-Control-Allow-Headers': 'Authorization, Content-Type',
    'Access-Control-Max-Age': '86400',
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
    Vary: 'Origin',
  };
}

function jsonResp(body, status, headers) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  });
}

export default {
  async fetch(request, env) {
    const cors = corsHeaders(request, env);

    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers: cors });
    }

    const url = new URL(request.url);
    if (url.pathname === '/' || url.pathname === '/health') {
      return jsonResp(
        {
          ok: true,
          service: 'chatmate-r2',
          qrLinkReady: Boolean(env.FIREBASE_SERVICE_ACCOUNT_JSON),
        },
        200,
        cors
      );
    }

    // ---- WhatsApp-style QR Linked-Device endpoints ----
    if (url.pathname === '/link/init' && request.method === 'POST') {
      const allowedOrigin = (env.ALLOWED_ORIGIN || 'https://arafat-anowar.github.io').replace(/\/$/, '');
      const reqOrigin = request.headers.get('Origin') || '';
      if (reqOrigin && reqOrigin !== allowedOrigin && reqOrigin !== 'http://localhost:5173') {
        return jsonResp({ error: 'Origin not allowed' }, 403, cors);
      }
      const clientIp = request.headers.get('CF-Connecting-IP') || 'unknown';
      if (!checkLinkInitRateLimit(clientIp)) {
        return jsonResp({ error: 'Too many QR requests — try again shortly' }, 429, cors);
      }
      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResp({ error: 'Invalid JSON' }, 400, cors);
      }
      const pcPubKey = String(body.pcPubKey || '').trim();
      if (pcPubKey.length < 40 || pcPubKey.length > 512) {
        return jsonResp({ error: 'Invalid pcPubKey' }, 400, cors);
      }
      const sessionId = randomHex(16);
      const pollSecret = randomHex(16);
      const pollSecretHash = await sha256Hex(pollSecret);
      const expiresAt = Date.now() + LINK_TTL_MS;
      await env.MEDIA_BUCKET.put(
        `_link/${sessionId}.json`,
        JSON.stringify({ status: 'pending', pcPubKey, pollSecretHash, expiresAt }),
        { httpMetadata: { contentType: 'application/json' } }
      );
      return jsonResp(
        {
          sessionId,
          pollSecret,
          expiresAt,
          qrLinkReady: Boolean(env.FIREBASE_SERVICE_ACCOUNT_JSON),
        },
        200,
        cors
      );
    }

    if (url.pathname === '/link/approve' && request.method === 'POST') {
      const authHeader = request.headers.get('Authorization') || '';
      if (!authHeader.startsWith('Bearer ')) {
        return jsonResp({ error: 'Missing Authorization Bearer token' }, 401, cors);
      }
      let callerUid;
      try {
        callerUid = await verifyFirebaseToken(authHeader.slice('Bearer '.length).trim(), env);
      } catch (err) {
        return jsonResp({ error: err instanceof Error ? err.message : 'Unauthorized' }, 403, cors);
      }
      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResp({ error: 'Invalid JSON' }, 400, cors);
      }
      const sessionId = String(body.sessionId || '').trim();
      if (!/^[0-9a-f]{32}$/.test(sessionId)) {
        return jsonResp({ error: 'Invalid sessionId' }, 400, cors);
      }
      const key = `_link/${sessionId}.json`;
      const obj = await env.MEDIA_BUCKET.get(key);
      if (!obj) {
        return jsonResp({ error: 'QR session expired or not found' }, 404, cors);
      }
      const session = await obj.json();
      if (!session || session.status !== 'pending' || Date.now() > Number(session.expiresAt || 0)) {
        await env.MEDIA_BUCKET.delete(key);
        return jsonResp({ error: 'QR session expired' }, 410, cors);
      }
      let customToken;
      try {
        customToken = await mintFirebaseCustomToken(callerUid, env);
      } catch (err) {
        return jsonResp({ error: err instanceof Error ? err.message : 'Token mint failed' }, 500, cors);
      }
      const androidEcdhPubKey = String(body.androidEcdhPubKey || '');
      const encryptedHistoryKey = String(body.encryptedHistoryKey || '');
      if (androidEcdhPubKey.length > 512 || encryptedHistoryKey.length > 2048) {
        return jsonResp({ error: 'Oversized QR approval payload' }, 400, cors);
      }
      await env.MEDIA_BUCKET.put(
        key,
        JSON.stringify({
          status: 'approved',
          pollSecretHash: session.pollSecretHash,
          expiresAt: session.expiresAt,
          uid: callerUid,
          customToken,
          androidEcdhPubKey,
          encryptedHistoryKey,
        }),
        { httpMetadata: { contentType: 'application/json' } }
      );
      return jsonResp({ ok: true }, 200, cors);
    }

    if (url.pathname === '/link/poll' && request.method === 'POST') {
      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResp({ error: 'Invalid JSON' }, 400, cors);
      }
      const sessionId = String(body.sessionId || '').trim();
      const pollSecret = String(body.pollSecret || '').trim();
      if (!/^[0-9a-f]{32}$/.test(sessionId) || !/^[0-9a-f]{32}$/.test(pollSecret)) {
        return jsonResp({ error: 'Invalid poll credentials' }, 400, cors);
      }
      const key = `_link/${sessionId}.json`;
      const obj = await env.MEDIA_BUCKET.get(key);
      if (!obj) {
        return jsonResp({ status: 'expired' }, 200, cors);
      }
      const session = await obj.json();
      if (Date.now() > Number(session.expiresAt || 0)) {
        await env.MEDIA_BUCKET.delete(key);
        return jsonResp({ status: 'expired' }, 200, cors);
      }
      const hash = await sha256Hex(pollSecret);
      if (hash !== session.pollSecretHash) {
        return jsonResp({ error: 'Forbidden' }, 403, cors);
      }
      if (session.status !== 'approved') {
        return jsonResp({ status: 'pending' }, 200, cors);
      }
      // One-time consumption: delete immediately so the token can never be replayed
      await env.MEDIA_BUCKET.delete(key);
      return jsonResp(
        {
          status: 'approved',
          uid: session.uid,
          customToken: session.customToken,
          androidEcdhPubKey: session.androidEcdhPubKey,
          encryptedHistoryKey: session.encryptedHistoryKey,
        },
        200,
        cors
      );
    }

    if (!url.pathname.startsWith('/object/')) {
      return jsonResp({ error: 'Not found' }, 404, cors);
    }

    let objectPath;
    try {
      objectPath = decodeURIComponent(url.pathname.slice('/object/'.length)).replace(/^\/+/, '');
    } catch {
      return jsonResp({ error: 'Malformed object path' }, 400, cors);
    }
    // Strictly allow only "{uid}/{filename}.enc" with no path traversal
    if (!/^[A-Za-z0-9_-]{10,64}\/[A-Za-z0-9._-]{1,128}$/.test(objectPath) || objectPath.includes('..')) {
      return jsonResp({ error: 'Invalid object path' }, 400, cors);
    }

    const authHeader = request.headers.get('Authorization') || '';
    if (!authHeader.startsWith('Bearer ')) {
      return jsonResp({ error: 'Missing Authorization Bearer token' }, 401, cors);
    }
    const idToken = authHeader.slice('Bearer '.length).trim();

    let callerUid;
    try {
      callerUid = await verifyFirebaseToken(idToken, env);
    } catch (err) {
      return jsonResp({ error: err instanceof Error ? err.message : 'Unauthorized' }, 403, cors);
    }

    const ownerUid = objectPath.split('/')[0];

    if (request.method === 'PUT' || request.method === 'POST') {
      if (ownerUid !== callerUid) {
        return jsonResp({ error: 'Can only upload into your own prefix' }, 403, cors);
      }
      const declaredLen = Number(request.headers.get('Content-Length') || 0);
      if (declaredLen > MAX_OBJECT_BYTES) {
        return jsonResp({ error: 'Object exceeds 25 MB limit' }, 413, cors);
      }
      const bytes = await request.arrayBuffer();
      if (bytes.byteLength === 0) {
        return jsonResp({ error: 'Empty payload' }, 400, cors);
      }
      if (bytes.byteLength > MAX_OBJECT_BYTES) {
        return jsonResp({ error: 'Object exceeds 25 MB limit' }, 413, cors);
      }
      await env.MEDIA_BUCKET.put(objectPath, bytes, {
        httpMetadata: { contentType: 'application/octet-stream' },
      });
      return jsonResp({ ok: true, path: objectPath, size: bytes.byteLength }, 200, cors);
    }

    if (request.method === 'GET') {
      const obj = await env.MEDIA_BUCKET.get(objectPath);
      if (!obj) {
        return jsonResp({ error: 'Object not found' }, 404, cors);
      }
      return new Response(obj.body, {
        status: 200,
        headers: {
          ...cors,
          'Content-Type': 'application/octet-stream',
          'Cache-Control': 'private, max-age=31536000, immutable',
        },
      });
    }

    if (request.method === 'DELETE') {
      if (ownerUid !== callerUid) {
        return jsonResp({ error: 'Can only delete objects in your own prefix' }, 403, cors);
      }
      await env.MEDIA_BUCKET.delete(objectPath);
      return jsonResp({ ok: true }, 200, cors);
    }

    return jsonResp({ error: 'Method not allowed' }, 405, cors);
  },
};
