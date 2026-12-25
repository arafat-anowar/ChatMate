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
 * Required R2 bucket binding:
 *   MEDIA_BUCKET -> R2 bucket "chatmate-media"
 */

const JWKS_URL =
  'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const MAX_OBJECT_BYTES = 25 * 1024 * 1024; // 25 MB

let jwksCache = { keys: null, expiresAt: 0 };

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
    reqOrigin === allowedOrigin || reqOrigin.startsWith('http://localhost:')
      ? reqOrigin
      : allowedOrigin;
  return {
    'Access-Control-Allow-Origin': allow,
    'Access-Control-Allow-Methods': 'GET, PUT, POST, DELETE, OPTIONS',
    'Access-Control-Allow-Headers': 'Authorization, Content-Type',
    'Access-Control-Max-Age': '86400',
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
      return jsonResp({ ok: true, service: 'chatmate-r2' }, 200, cors);
    }

    if (!url.pathname.startsWith('/object/')) {
      return jsonResp({ error: 'Not found' }, 404, cors);
    }

    const objectPath = decodeURIComponent(url.pathname.slice('/object/'.length)).replace(/^\/+/, '');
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
      await env.MEDIA_BUCKET.delete(objectPath);
      return jsonResp({ ok: true }, 200, cors);
    }

    return jsonResp({ error: 'Method not allowed' }, 405, cors);
  },
};
