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
let d1SchemaReady = false;
const linkInitRateMap = new Map();

async function ensureD1Schema(db) {
  if (d1SchemaReady || !db) return;
  await db.batch([
    db.prepare(`CREATE TABLE IF NOT EXISTS devices (
      uid TEXT NOT NULL,
      device_id TEXT NOT NULL,
      platform TEXT NOT NULL,
      pub_key TEXT NOT NULL,
      updated_at INTEGER NOT NULL,
      PRIMARY KEY (uid, device_id)
    )`),
    db.prepare(`CREATE TABLE IF NOT EXISTS relay (
      id TEXT PRIMARY KEY,
      logical_id TEXT NOT NULL,
      sender_uid TEXT NOT NULL,
      recipient_uid TEXT NOT NULL,
      target_device_id TEXT NOT NULL,
      is_self_sync INTEGER NOT NULL DEFAULT 0,
      type TEXT NOT NULL DEFAULT 'TEXT',
      sender_pub_key TEXT NOT NULL,
      ciphertext TEXT NOT NULL,
      media_object_path TEXT NOT NULL DEFAULT '',
      created_at INTEGER NOT NULL,
      expires_at INTEGER NOT NULL
    )`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_relay_target ON relay(recipient_uid, target_device_id, created_at)`),
    db.prepare(`CREATE TABLE IF NOT EXISTS events (
      id TEXT PRIMARY KEY,
      sender_uid TEXT NOT NULL,
      recipient_uid TEXT NOT NULL,
      target_device_id TEXT NOT NULL,
      event_type TEXT NOT NULL,
      message_ids TEXT NOT NULL,
      is_self_sync INTEGER NOT NULL DEFAULT 0,
      created_at INTEGER NOT NULL,
      expires_at INTEGER NOT NULL
    )`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_events_target ON events(recipient_uid, target_device_id, created_at)`),
    db.prepare(`CREATE TABLE IF NOT EXISTS messages (
      id TEXT PRIMARY KEY,
      sender_uid TEXT NOT NULL,
      type TEXT NOT NULL DEFAULT 'TEXT',
      created_at INTEGER NOT NULL,
      updated_at INTEGER NOT NULL,
      is_deleted INTEGER NOT NULL DEFAULT 0,
      status TEXT NOT NULL DEFAULT 'SENT',
      ciphertext TEXT NOT NULL
    )`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_messages_updated ON messages(updated_at)`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_messages_created ON messages(created_at)`),
    db.prepare(`CREATE TABLE IF NOT EXISTS meta (
      key TEXT PRIMARY KEY,
      value TEXT NOT NULL,
      updated_at INTEGER NOT NULL
    )`),
    db.prepare(`CREATE TABLE IF NOT EXISTS presence (
      uid TEXT PRIMARY KEY,
      online INTEGER NOT NULL DEFAULT 0,
      last_seen INTEGER NOT NULL DEFAULT 0,
      typing INTEGER NOT NULL DEFAULT 0,
      typing_at INTEGER NOT NULL DEFAULT 0,
      display_name TEXT,
      photo_base64 TEXT,
      updated_at INTEGER NOT NULL
    )`),
    db.prepare(`CREATE TABLE IF NOT EXISTS push_tokens (
      uid TEXT PRIMARY KEY,
      fcm_token TEXT NOT NULL,
      updated_at INTEGER NOT NULL
    )`),
  ]);
  d1SchemaReady = true;
}

let fcmAccessCache = { token: null, expiresAt: 0 };

async function getFcmAccessToken(env) {
  const now = Date.now();
  if (fcmAccessCache.token && now < fcmAccessCache.expiresAt) {
    return fcmAccessCache.token;
  }
  const raw = env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!raw) return null;
  const sa = JSON.parse(raw);
  if (!sa.client_email || !sa.private_key) return null;
  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToPkcs8Bytes(sa.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const nowSec = Math.floor(now / 1000);
  const headerB64 = bytesToBase64Url(new TextEncoder().encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const payloadB64 = bytesToBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        iss: sa.client_email,
        sub: sa.client_email,
        scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token',
        iat: nowSec,
        exp: nowSec + 3600,
      })
    )
  );
  const signingInput = `${headerB64}.${payloadB64}`;
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(signingInput));
  const assertion = `${signingInput}.${bytesToBase64Url(new Uint8Array(sig))}`;
  const tokenResp = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion,
    }),
  });
  if (!tokenResp.ok) return null;
  const tokenJson = await tokenResp.json();
  if (!tokenJson.access_token) return null;
  fcmAccessCache = {
    token: tokenJson.access_token,
    expiresAt: now + (Math.max(Number(tokenJson.expires_in || 3600) - 120, 60)) * 1000,
  };
  return fcmAccessCache.token;
}

async function sendFcmWakePush(db, recipientUid, env, extraData = null) {
  try {
    if (!env.FIREBASE_SERVICE_ACCOUNT_JSON || !env.FIREBASE_PROJECT_ID || !recipientUid) return false;
    const row = await db.prepare('SELECT fcm_token FROM push_tokens WHERE uid = ?').bind(recipientUid).first();
    const fcmToken = row?.fcm_token || '';
    if (!fcmToken) return false;
    const accessToken = await getFcmAccessToken(env);
    if (!accessToken) return false;
    const dataPayload = extraData && typeof extraData === 'object'
      ? Object.fromEntries(Object.entries(extraData).map(([k, v]) => [String(k), String(v)]))
      : { event: 'new_message' };
    const fcmResp = await fetch(
      `https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`,
      {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${accessToken}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          message: {
            token: fcmToken,
            data: dataPayload,
            android: { priority: 'HIGH' },
          },
        }),
      }
    );
    return fcmResp.ok;
  } catch {
    return false;
  }
}

function getPartnerUid(callerUid, env) {
  if (callerUid === env.ALLOWED_UID_A) return env.ALLOWED_UID_B || '';
  if (callerUid === env.ALLOWED_UID_B) return env.ALLOWED_UID_A || '';
  return '';
}

function isAllowedUidValue(uid, env) {
  return Boolean(uid && (uid === env.ALLOWED_UID_A || uid === env.ALLOWED_UID_B));
}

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
  async fetch(request, env, ctx) {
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
          d1Ready: Boolean(env.CHAT_DB),
          relayMode: Boolean(env.CHAT_DB),
          fcmPushReady: Boolean(env.FIREBASE_SERVICE_ACCOUNT_JSON && env.CHAT_DB),
        },
        200,
        cors
      );
    }

    // ---- Cloudflare D1 Chat Sync API (5M reads/day · 100K writes/day · 5 GB FREE) ----
    if (url.pathname.startsWith('/api/')) {
      if (!env.CHAT_DB) {
        return jsonResp({ error: 'D1 binding CHAT_DB is not configured on Worker' }, 503, cors);
      }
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
      await ensureD1Schema(env.CHAT_DB);
      const db = env.CHAT_DB;
      const now = Date.now();

      // ---- WhatsApp-style Ephemeral E2EE Relay (deleted immediately after ACK — zero cloud history!) ----

      // POST /api/devices/register
      if (url.pathname === '/api/devices/register' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const deviceId = String(body.deviceId || '').trim().slice(0, 48);
        const platform = body.platform === 'android' ? 'android' : body.platform === 'web' ? 'web' : '';
        const pubKey = String(body.pubKey || '').trim();
        if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId) || !platform || pubKey.length < 40 || pubKey.length > 512) {
          return jsonResp({ error: 'Invalid device payload' }, 400, cors);
        }
        const staleCutoff = now - 30 * 24 * 60 * 60 * 1000;
        await db.batch([
          db.prepare('DELETE FROM devices WHERE uid = ? AND platform = ? AND updated_at < ?').bind(callerUid, 'web', staleCutoff),
          db.prepare(
            `INSERT INTO devices (uid, device_id, platform, pub_key, updated_at)
             VALUES (?, ?, ?, ?, ?)
             ON CONFLICT(uid, device_id) DO UPDATE SET pub_key = excluded.pub_key, platform = excluded.platform, updated_at = excluded.updated_at`
          ).bind(callerUid, deviceId, platform, pubKey, now),
        ]);
        return jsonResp({ ok: true, updatedAt: now }, 200, cors);
      }

      // GET /api/devices (public keys only for self + partner)
      if (url.pathname === '/api/devices' && request.method === 'GET') {
        const pUid = getPartnerUid(callerUid, env);
        const cutoff = now - 30 * 24 * 60 * 60 * 1000;
        const [selfRes, partnerRes] = await Promise.all([
          db.prepare('SELECT device_id, platform, pub_key, updated_at FROM devices WHERE uid = ? AND updated_at >= ?').bind(callerUid, cutoff).all(),
          pUid ? db.prepare('SELECT device_id, platform, pub_key, updated_at FROM devices WHERE uid = ? AND updated_at >= ?').bind(pUid, cutoff).all() : Promise.resolve({ results: [] }),
        ]);
        const mapRows = (rows) => (rows || []).map((r) => ({
          deviceId: r.device_id,
          platform: r.platform,
          pubKey: r.pub_key,
          updatedAt: Number(r.updated_at || 0),
        }));
        return jsonResp({ ok: true, self: mapRows(selfRes.results), partner: mapRows(partnerRes.results) }, 200, cors);
      }

      // DELETE /api/devices/<deviceId> (unlink own web device)
      if (url.pathname.startsWith('/api/devices/') && request.method === 'DELETE') {
        const deviceId = decodeURIComponent(url.pathname.slice('/api/devices/'.length)).trim();
        if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId)) {
          return jsonResp({ error: 'Invalid deviceId' }, 400, cors);
        }
        await db.batch([
          db.prepare('DELETE FROM devices WHERE uid = ? AND device_id = ?').bind(callerUid, deviceId),
          db.prepare('DELETE FROM relay WHERE recipient_uid = ? AND target_device_id = ?').bind(callerUid, deviceId),
          db.prepare('DELETE FROM events WHERE recipient_uid = ? AND target_device_id = ?').bind(callerUid, deviceId),
        ]);
        return jsonResp({ ok: true }, 200, cors);
      }

async function purgeUnreferencedMedia(db, env, paths) {
  if (!env.MEDIA_BUCKET || !paths || paths.length === 0) return;
  const unique = Array.from(new Set(paths.map((p) => String(p || '').trim()).filter((p) => p && /^[A-Za-z0-9_-]{10,64}\/[A-Za-z0-9._-]{1,128}$/.test(p) && !p.includes('..'))));
  for (const mediaPath of unique) {
    try {
      const row = await db.prepare('SELECT COUNT(*) AS cnt FROM relay WHERE media_object_path = ?').bind(mediaPath).first();
      if (Number(row?.cnt || 0) === 0) {
        await env.MEDIA_BUCKET.delete(mediaPath);
      }
    } catch {
      // Best effort cleanup; never break message ACK
    }
  }
}

      // POST /api/relay/send (fan-out E2EE envelopes to partner + own linked devices)
      if (url.pathname === '/api/relay/send' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const items = Array.isArray(body.envelopes) ? body.envelopes : [];
        if (items.length === 0 || items.length > 16) {
          return jsonResp({ error: 'envelopes must contain 1..16 items' }, 400, cors);
        }
        const expiredMediaRes = await db.prepare("SELECT DISTINCT media_object_path FROM relay WHERE expires_at < ? AND media_object_path != ''").bind(now).all();
        const expiredMediaPaths = (expiredMediaRes.results || []).map((r) => r.media_object_path);
        const stmts = [db.prepare('DELETE FROM relay WHERE expires_at < ?').bind(now)];
        const pushRecipients = new Set();
        for (const e of items) {
          const id = String(e.id || '').trim();
          const logicalId = String(e.logicalId || '').trim();
          const recipientUid = String(e.recipientUid || '').trim();
          const targetDeviceId = String(e.targetDeviceId || '').trim();
          const type = String(e.type || 'TEXT').trim().slice(0, 16);
          const senderPubKey = String(e.senderPubKey || '').trim();
          const ciphertext = String(e.ciphertext || '');
          const mediaObjectPath = String(e.mediaObjectPath || '').slice(0, 256);
          const isSelfSync = recipientUid === callerUid || Boolean(e.isSelfSync) ? 1 : 0;
          const createdAt = Number(e.createdAt || now);
          const expiresAt = Math.min(Number(e.expiresAt || (now + 7 * 86400_000)), now + 14 * 86400_000);
          if (
            !id || id.length > 160 ||
            !logicalId || logicalId.length > 128 ||
            !isAllowedUidValue(recipientUid, env) ||
            !/^[A-Za-z0-9:_-]{3,48}$/.test(targetDeviceId) ||
            senderPubKey.length < 40 || senderPubKey.length > 512 ||
            !ciphertext || ciphertext.length > 900000
          ) {
            continue;
          }
          stmts.push(
            db.prepare(
              `INSERT INTO relay (id, logical_id, sender_uid, recipient_uid, target_device_id, is_self_sync, type, sender_pub_key, ciphertext, media_object_path, created_at, expires_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
               ON CONFLICT(id) DO NOTHING`
            ).bind(id, logicalId, callerUid, recipientUid, targetDeviceId, isSelfSync, type, senderPubKey, ciphertext, mediaObjectPath, createdAt, expiresAt)
          );
          if (!isSelfSync && recipientUid !== callerUid) {
            pushRecipients.add(recipientUid);
          }
        }
        if (stmts.length === 1) {
          return jsonResp({ error: 'No valid relay envelopes' }, 400, cors);
        }
        await db.batch(stmts);
        if (expiredMediaPaths.length > 0) await purgeUnreferencedMedia(db, env, expiredMediaPaths);
        if (pushRecipients.size > 0 && ctx && typeof ctx.waitUntil === 'function') {
          for (const rUid of pushRecipients) {
            ctx.waitUntil(sendFcmWakePush(db, rUid, env));
          }
        }
        return jsonResp({ ok: true, queued: stmts.length - 1, pushQueued: pushRecipients.size }, 200, cors);
      }

      // GET /api/relay/pull?deviceId=<id>
      if (url.pathname === '/api/relay/pull' && request.method === 'GET') {
        const deviceId = String(url.searchParams.get('deviceId') || '').trim();
        if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId)) {
          return jsonResp({ error: 'Invalid deviceId' }, 400, cors);
        }
        const res = await db.prepare(
          `SELECT id, logical_id, sender_uid, recipient_uid, target_device_id, is_self_sync, type, sender_pub_key, ciphertext, media_object_path, created_at, expires_at
           FROM relay
           WHERE recipient_uid = ? AND target_device_id = ? AND expires_at >= ?
           ORDER BY created_at ASC
           LIMIT 200`
        ).bind(callerUid, deviceId, now).all();
        const rows = (res.results || []).map((r) => ({
          id: r.id,
          logicalId: r.logical_id,
          senderUid: r.sender_uid,
          recipientUid: r.recipient_uid,
          targetDeviceId: r.target_device_id,
          isSelfSync: Boolean(r.is_self_sync),
          type: r.type,
          senderPubKey: r.sender_pub_key,
          ciphertext: r.ciphertext,
          mediaObjectPath: r.media_object_path || '',
          createdAt: Number(r.created_at || 0),
          expiresAt: Number(r.expires_at || 0),
        }));
        return jsonResp({ ok: true, envelopes: rows, serverTime: now }, 200, cors);
      }

      // POST /api/relay/ack (DELETE delivered envelopes AND unreferenced R2 media immediately — ZERO cloud storage!)
      if (url.pathname === '/api/relay/ack' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const ids = Array.isArray(body.ids) ? body.ids.map((x) => String(x || '').trim()).filter((x) => x && x.length <= 160).slice(0, 200) : [];
        let mediaPaths = [];
        if (ids.length > 0) {
          const mediaRows = await Promise.all(
            ids.map((id) =>
              db.prepare("SELECT media_object_path FROM relay WHERE id = ? AND recipient_uid = ? AND media_object_path != ''")
                .bind(id, callerUid)
                .first()
            )
          );
          mediaPaths = mediaRows.map((r) => r?.media_object_path).filter(Boolean);
          const stmts = ids.map((id) =>
            db.prepare('DELETE FROM relay WHERE id = ? AND recipient_uid = ?').bind(id, callerUid)
          );
          await db.batch(stmts);
          if (mediaPaths.length > 0) {
            await purgeUnreferencedMedia(db, env, mediaPaths);
          }
        }
        return jsonResp({ ok: true, deleted: ids.length, deletedMedia: mediaPaths.length }, 200, cors);
      }

      // POST /api/events/send (ephemeral DELIVERED / SEEN / DELETE receipts)
      if (url.pathname === '/api/events/send' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const items = Array.isArray(body.events) ? body.events : [];
        if (items.length === 0 || items.length > 16) {
          return jsonResp({ error: 'events must contain 1..16 items' }, 400, cors);
        }
        const stmts = [db.prepare('DELETE FROM events WHERE expires_at < ?').bind(now)];
        for (const ev of items) {
          const id = String(ev.id || '').trim();
          const recipientUid = String(ev.recipientUid || '').trim();
          const targetDeviceId = String(ev.targetDeviceId || '').trim();
          const eventType = ['DELIVERED', 'SEEN', 'DELETE'].includes(ev.eventType) ? ev.eventType : '';
          const msgIds = Array.isArray(ev.messageIds)
            ? ev.messageIds.map((x) => String(x || '').trim()).filter((x) => x && x.length <= 128).slice(0, 200)
            : [];
          const isSelfSync = recipientUid === callerUid || Boolean(ev.isSelfSync) ? 1 : 0;
          if (!id || id.length > 160 || !isAllowedUidValue(recipientUid, env) || !/^[A-Za-z0-9:_-]{3,48}$/.test(targetDeviceId) || !eventType || msgIds.length === 0) {
            continue;
          }
          stmts.push(
            db.prepare(
              `INSERT INTO events (id, sender_uid, recipient_uid, target_device_id, event_type, message_ids, is_self_sync, created_at, expires_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
               ON CONFLICT(id) DO NOTHING`
            ).bind(id, callerUid, recipientUid, targetDeviceId, eventType, JSON.stringify(msgIds), isSelfSync, now, now + 7 * 86400_000)
          );
        }
        if (stmts.length > 1) await db.batch(stmts);
        return jsonResp({ ok: true, queued: stmts.length - 1 }, 200, cors);
      }

      // GET /api/events/pull?deviceId=<id>
      if (url.pathname === '/api/events/pull' && request.method === 'GET') {
        const deviceId = String(url.searchParams.get('deviceId') || '').trim();
        if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId)) {
          return jsonResp({ error: 'Invalid deviceId' }, 400, cors);
        }
        const res = await db.prepare(
          `SELECT id, sender_uid, recipient_uid, target_device_id, event_type, message_ids, is_self_sync, created_at
           FROM events
           WHERE recipient_uid = ? AND target_device_id = ? AND expires_at >= ?
           ORDER BY created_at ASC
           LIMIT 200`
        ).bind(callerUid, deviceId, now).all();
        const rows = (res.results || []).map((r) => {
          let messageIds = [];
          try { messageIds = JSON.parse(r.message_ids || '[]'); } catch { messageIds = []; }
          return {
            id: r.id,
            senderUid: r.sender_uid,
            recipientUid: r.recipient_uid,
            targetDeviceId: r.target_device_id,
            eventType: r.event_type,
            messageIds,
            isSelfSync: Boolean(r.is_self_sync),
            createdAt: Number(r.created_at || 0),
          };
        });
        return jsonResp({ ok: true, events: rows, serverTime: now }, 200, cors);
      }

      // GET /api/poll?deviceId=<id> (3-in-1 combined endpoint: relay + events + partner presence in 1 Worker request!)
      if (url.pathname === '/api/poll' && request.method === 'GET') {
        const deviceId = String(url.searchParams.get('deviceId') || '').trim();
        if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId)) {
          return jsonResp({ error: 'Invalid deviceId' }, 400, cors);
        }
        const pUid = getPartnerUid(callerUid, env);
        const [relayRes, eventsRes, pRow, sRow] = await Promise.all([
          db.prepare(
            `SELECT id, logical_id, sender_uid, recipient_uid, target_device_id, is_self_sync, type, sender_pub_key, ciphertext, media_object_path, created_at, expires_at
             FROM relay
             WHERE recipient_uid = ? AND target_device_id = ? AND expires_at >= ?
             ORDER BY created_at ASC
             LIMIT 200`
          ).bind(callerUid, deviceId, now).all(),
          db.prepare(
            `SELECT id, sender_uid, recipient_uid, target_device_id, event_type, message_ids, is_self_sync, created_at
             FROM events
             WHERE recipient_uid = ? AND target_device_id = ? AND expires_at >= ?
             ORDER BY created_at ASC
             LIMIT 200`
          ).bind(callerUid, deviceId, now).all(),
          pUid ? db.prepare('SELECT online, last_seen, typing, typing_at, display_name, photo_base64 FROM presence WHERE uid = ?').bind(pUid).first() : Promise.resolve(null),
          db.prepare('SELECT display_name, photo_base64 FROM presence WHERE uid = ?').bind(callerUid).first(),
        ]);
        const envelopes = (relayRes.results || []).map((r) => ({
          id: r.id,
          logicalId: r.logical_id,
          senderUid: r.sender_uid,
          recipientUid: r.recipient_uid,
          targetDeviceId: r.target_device_id,
          isSelfSync: Boolean(r.is_self_sync),
          type: r.type,
          senderPubKey: r.sender_pub_key,
          ciphertext: r.ciphertext,
          mediaObjectPath: r.media_object_path || '',
          createdAt: Number(r.created_at || 0),
          expiresAt: Number(r.expires_at || 0),
        }));
        const events = (eventsRes.results || []).map((r) => {
          let messageIds = [];
          try { messageIds = JSON.parse(r.message_ids || '[]'); } catch { messageIds = []; }
          return {
            id: r.id,
            senderUid: r.sender_uid,
            recipientUid: r.recipient_uid,
            targetDeviceId: r.target_device_id,
            eventType: r.event_type,
            messageIds,
            isSelfSync: Boolean(r.is_self_sync),
            createdAt: Number(r.created_at || 0),
          };
        });
        const partner = pRow ? {
          online: Boolean(pRow.online) && (now - Number(pRow.last_seen || 0)) < 180_000,
          lastSeen: Number(pRow.last_seen || 0),
          typing: Boolean(pRow.typing) && (now - Number(pRow.typing_at || 0)) < 10_000,
          typingAt: Number(pRow.typing_at || 0),
          displayName: pRow.display_name || undefined,
          photoBase64: pRow.photo_base64 || undefined,
        } : null;
        const self = sRow ? {
          displayName: sRow.display_name || undefined,
          photoBase64: sRow.photo_base64 || undefined,
        } : null;
        return jsonResp({ ok: true, envelopes, events, partner, self, serverTime: now }, 200, cors);
      }

      // POST /api/events/ack (DELETE processed events immediately)
      if (url.pathname === '/api/events/ack' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const ids = Array.isArray(body.ids) ? body.ids.map((x) => String(x || '').trim()).filter((x) => x && x.length <= 160).slice(0, 200) : [];
        if (ids.length > 0) {
          const stmts = ids.map((id) =>
            db.prepare('DELETE FROM events WHERE id = ? AND recipient_uid = ?').bind(id, callerUid)
          );
          await db.batch(stmts);
        }
        return jsonResp({ ok: true, deleted: ids.length }, 200, cors);
      }

      // GET /api/messages/meta?key=_meta|_archive
      if (url.pathname === '/api/messages/meta' && request.method === 'GET') {
        const key = String(url.searchParams.get('key') || '').trim();
        if (!/^[A-Za-z0-9_-]{1,32}$/.test(key)) {
          return jsonResp({ error: 'Invalid meta key' }, 400, cors);
        }
        const row = await db.prepare('SELECT key, value, updated_at FROM meta WHERE key = ?').bind(key).first();
        if (!row) return jsonResp({ exists: false }, 200, cors);
        return jsonResp({ exists: true, key: row.key, value: row.value, updatedAt: row.updated_at }, 200, cors);
      }

      // PUT /api/messages/meta
      if (url.pathname === '/api/messages/meta' && (request.method === 'PUT' || request.method === 'POST')) {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const key = String(body.key || '').trim();
        const value = String(body.value || '');
        if (!/^[A-Za-z0-9_-]{1,32}$/.test(key) || !value || value.length > 900000) {
          return jsonResp({ error: 'Invalid meta payload' }, 400, cors);
        }
        await db.prepare(
          'INSERT INTO meta (key, value, updated_at) VALUES (?, ?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at'
        ).bind(key, value, now).run();
        return jsonResp({ ok: true, updatedAt: now }, 200, cors);
      }

      // POST /api/messages/send
      if (url.pathname === '/api/messages/send' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const id = String(body.id || '').trim();
        const senderUid = String(body.senderUid || callerUid).trim();
        const type = String(body.type || 'TEXT').trim().slice(0, 16);
        const createdAt = Number(body.createdAt || now);
        const ciphertext = String(body.ciphertext || '');
        if (!id || id.length > 128 || id.includes('/') || !isAllowedUidValue(senderUid, env) || !ciphertext || ciphertext.length > 900000) {
          return jsonResp({ error: 'Invalid message payload' }, 400, cors);
        }
        await db.prepare(
          `INSERT INTO messages (id, sender_uid, type, created_at, updated_at, is_deleted, status, ciphertext)
           VALUES (?, ?, ?, ?, ?, 0, 'SENT', ?)
           ON CONFLICT(id) DO UPDATE SET ciphertext = excluded.ciphertext, updated_at = excluded.updated_at, type = excluded.type
           WHERE messages.is_deleted = 0`
        ).bind(id, senderUid, type, createdAt, now, ciphertext).run();
        return jsonResp({ ok: true, id, updatedAt: now }, 200, cors);
      }

      // POST /api/messages/batch (up to 500 E2EE messages in 1 fast SQLite transaction!)
      if (url.pathname === '/api/messages/batch' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const items = Array.isArray(body.messages) ? body.messages : [];
        if (items.length === 0 || items.length > 500) {
          return jsonResp({ error: 'messages must be an array of 1..500 items' }, 400, cors);
        }
        const stmts = [];
        for (const m of items) {
          const id = String(m.id || '').trim();
          const senderUid = String(m.senderUid || callerUid).trim();
          const type = String(m.type || 'TEXT').trim().slice(0, 16);
          const createdAt = Number(m.createdAt || now);
          const ciphertext = String(m.ciphertext || '');
          if (!id || id.length > 128 || id.includes('/') || !isAllowedUidValue(senderUid, env) || !ciphertext || ciphertext.length > 900000) {
            continue;
          }
          stmts.push(
            db.prepare(
              `INSERT INTO messages (id, sender_uid, type, created_at, updated_at, is_deleted, status, ciphertext)
               VALUES (?, ?, ?, ?, ?, 0, 'SENT', ?)
               ON CONFLICT(id) DO NOTHING`
            ).bind(id, senderUid, type, createdAt, now, ciphertext)
          );
        }
        if (stmts.length > 0) await db.batch(stmts);
        return jsonResp({ ok: true, inserted: stmts.length, updatedAt: now }, 200, cors);
      }

      // GET /api/messages/sync?since=<ms>&limit=<n>
      if (url.pathname === '/api/messages/sync' && request.method === 'GET') {
        const since = Math.max(0, Number(url.searchParams.get('since') || 0));
        const lim = Math.min(1000, Math.max(1, Number(url.searchParams.get('limit') || 500)));
        const res = since > 0
          ? await db.prepare(
              'SELECT id, sender_uid, type, created_at, updated_at, is_deleted, status, ciphertext FROM messages WHERE updated_at > ? ORDER BY updated_at ASC LIMIT ?'
            ).bind(since, lim).all()
          : await db.prepare(
              'SELECT id, sender_uid, type, created_at, updated_at, is_deleted, status, ciphertext FROM messages ORDER BY updated_at DESC LIMIT ?'
            ).bind(lim).all();
        const rows = (res.results || []).map((r) => ({
          id: r.id,
          senderUid: r.sender_uid,
          type: r.type,
          createdAt: r.created_at,
          updatedAt: r.updated_at,
          isDeleted: Boolean(r.is_deleted),
          status: r.status,
          ciphertext: r.ciphertext,
        }));
        return jsonResp({ ok: true, messages: rows, serverTime: now }, 200, cors);
      }

      // POST /api/messages/status (batch mark DELIVERED or SEEN)
      if (url.pathname === '/api/messages/status' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const status = body.status === 'SEEN' ? 'SEEN' : body.status === 'DELIVERED' ? 'DELIVERED' : '';
        const ids = Array.isArray(body.ids) ? body.ids.map((x) => String(x || '').trim()).filter((x) => x && x.length <= 128).slice(0, 200) : [];
        if (!status || ids.length === 0) {
          return jsonResp({ error: 'Invalid status payload' }, 400, cors);
        }
        const stmts = ids.map((id) =>
          status === 'SEEN'
            ? db.prepare("UPDATE messages SET status = 'SEEN', updated_at = ? WHERE id = ? AND status != 'DELETED' AND status != 'SEEN'").bind(now, id)
            : db.prepare("UPDATE messages SET status = 'DELIVERED', updated_at = ? WHERE id = ? AND status = 'SENT'").bind(now, id)
        );
        await db.batch(stmts);
        return jsonResp({ ok: true, updatedAt: now }, 200, cors);
      }

      // POST /api/messages/delete (owner-only soft-delete so all devices remove it!)
      if (url.pathname === '/api/messages/delete' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const id = String(body.id || '').trim();
        if (!id || id.length > 128) {
          return jsonResp({ error: 'Invalid message id' }, 400, cors);
        }
        const existing = await db.prepare('SELECT sender_uid FROM messages WHERE id = ?').bind(id).first();
        if (existing && existing.sender_uid !== callerUid) {
          return jsonResp({ error: 'Only sender can unsend this message' }, 403, cors);
        }
        if (existing) {
          await db.prepare("UPDATE messages SET is_deleted = 1, status = 'DELETED', ciphertext = '{}', updated_at = ? WHERE id = ?").bind(now, id).run();
        }
        return jsonResp({ ok: true, updatedAt: now }, 200, cors);
      }

      // POST /api/presence (update own online/typing + return partner presence in 1 round trip!)
      if (url.pathname === '/api/presence' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { body = {}; }
        const online = body.online === true ? 1 : body.online === false ? 0 : null;
        const typing = body.typing === true ? 1 : body.typing === false ? 0 : null;
        const existing = await db.prepare('SELECT * FROM presence WHERE uid = ?').bind(callerUid).first();
        const nextOnline = online !== null ? online : (existing?.online ?? 1);
        const nextLastSeen = now;
        const nextTyping = typing !== null ? typing : (existing?.typing ?? 0);
        const nextTypingAt = typing === 1 ? now : (typing === 0 ? 0 : (existing?.typing_at ?? 0));
        const nextName = typeof body.displayName === 'string' && body.displayName.trim() ? body.displayName.trim().slice(0, 48) : (existing?.display_name ?? null);
        const nextPhoto = typeof body.photoBase64 === 'string' && body.photoBase64.length < 250000 ? body.photoBase64 : (existing?.photo_base64 ?? null);

        await db.prepare(
          `INSERT INTO presence (uid, online, last_seen, typing, typing_at, display_name, photo_base64, updated_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)
           ON CONFLICT(uid) DO UPDATE SET
             online = excluded.online,
             last_seen = excluded.last_seen,
             typing = excluded.typing,
             typing_at = excluded.typing_at,
             display_name = excluded.display_name,
             photo_base64 = excluded.photo_base64,
             updated_at = excluded.updated_at`
        ).bind(callerUid, nextOnline, nextLastSeen, nextTyping, nextTypingAt, nextName, nextPhoto, now).run();

        const pUid = getPartnerUid(callerUid, env);
        const pRow = pUid ? await db.prepare('SELECT * FROM presence WHERE uid = ?').bind(pUid).first() : null;
        return jsonResp(
          {
            ok: true,
            serverTime: now,
            partner: pRow ? {
              online: Boolean(pRow.online) && (now - Number(pRow.last_seen || 0)) < 120_000,
              lastSeen: Number(pRow.last_seen || 0),
              typing: Boolean(pRow.typing) && (now - Number(pRow.typing_at || 0)) < 9_000,
              typingAt: Number(pRow.typing_at || 0),
              displayName: pRow.display_name || undefined,
              photoBase64: pRow.photo_base64 || undefined,
            } : null,
          },
          200,
          cors
        );
      }

      // GET /api/presence
      if (url.pathname === '/api/presence' && request.method === 'GET') {
        const pUid = getPartnerUid(callerUid, env);
        const pRow = pUid ? await db.prepare('SELECT * FROM presence WHERE uid = ?').bind(pUid).first() : null;
        return jsonResp(
          {
            ok: true,
            serverTime: now,
            partner: pRow ? {
              online: Boolean(pRow.online) && (now - Number(pRow.last_seen || 0)) < 120_000,
              lastSeen: Number(pRow.last_seen || 0),
              typing: Boolean(pRow.typing) && (now - Number(pRow.typing_at || 0)) < 9_000,
              typingAt: Number(pRow.typing_at || 0),
              displayName: pRow.display_name || undefined,
              photoBase64: pRow.photo_base64 || undefined,
            } : null,
          },
          200,
          cors
        );
      }

      // GET /api/app-update (zero-Firestore remote release metadata)
      if (url.pathname === '/api/app-update' && request.method === 'GET') {
        const metaRow = await db.prepare("SELECT value FROM meta WHERE key = 'app_update'").first();
        if (metaRow?.value) {
          try {
            const parsed = JSON.parse(metaRow.value);
            return jsonResp({ ok: true, update: parsed }, 200, cors);
          } catch {
            // fall through to env vars
          }
        }
        const envCode = Number(env.LATEST_VERSION_CODE || 0);
        const envUrl = String(env.LATEST_APK_URL || '').trim();
        if (envCode > 0 && envUrl.startsWith('https://')) {
          return jsonResp(
            {
              ok: true,
              update: {
                latestVersionCode: envCode,
                latestVersionName: String(env.LATEST_VERSION_NAME || `v${envCode}`),
                apkUrl: envUrl,
                releaseNotes: String(env.LATEST_RELEASE_NOTES || 'A new version of the app is available.'),
                forceUpdate: String(env.FORCE_UPDATE || 'false') === 'true',
              },
            },
            200,
            cors
          );
        }
        return jsonResp({ ok: true, update: null }, 200, cors);
      }

      // POST /api/push/register (store device FCM token in D1 — zero Firestore dependency!)
      if (url.pathname === '/api/push/register' && request.method === 'POST') {
        let body;
        try { body = await request.json(); } catch { return jsonResp({ error: 'Invalid JSON' }, 400, cors); }
        const fcmToken = String(body.fcmToken || '').trim();
        if (fcmToken.length < 20 || fcmToken.length > 4096) {
          return jsonResp({ error: 'Invalid fcmToken' }, 400, cors);
        }
        await db.prepare(
          `INSERT INTO push_tokens (uid, fcm_token, updated_at)
           VALUES (?, ?, ?)
           ON CONFLICT(uid) DO UPDATE SET fcm_token = excluded.fcm_token, updated_at = excluded.updated_at`
        ).bind(callerUid, fcmToken, now).run();
        return jsonResp({ ok: true, fcmPushReady: Boolean(env.FIREBASE_SERVICE_ACCOUNT_JSON) }, 200, cors);
      }

      return jsonResp({ error: 'Unknown API route' }, 404, cors);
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

    // One-time WhatsApp-style initial chat push from Phone -> newly QR-linked PC (auto-deleted after GET!)
    if (url.pathname.startsWith('/link/sync/')) {
      const authHeader = request.headers.get('Authorization') || '';
      if (!authHeader.startsWith('Bearer ')) {
        return jsonResp({ error: 'Missing Authorization Bearer token' }, 401, cors);
      }
      try {
        await verifyFirebaseToken(authHeader.slice('Bearer '.length).trim(), env);
      } catch (err) {
        return jsonResp({ error: err instanceof Error ? err.message : 'Unauthorized' }, 403, cors);
      }
      const deviceId = url.pathname.slice('/link/sync/'.length).trim();
      if (!/^[A-Za-z0-9:_-]{3,48}$/.test(deviceId)) {
        return jsonResp({ error: 'Invalid deviceId' }, 400, cors);
      }
      const syncKey = `_sync/${deviceId}.enc`;
      if (request.method === 'PUT' || request.method === 'POST') {
        const bytes = await request.arrayBuffer();
        if (bytes.byteLength === 0 || bytes.byteLength > MAX_OBJECT_BYTES) {
          return jsonResp({ error: 'Invalid sync blob size' }, 400, cors);
        }
        await env.MEDIA_BUCKET.put(syncKey, bytes, { httpMetadata: { contentType: 'application/octet-stream' } });
        return jsonResp({ ok: true, size: bytes.byteLength }, 200, cors);
      }
      if (request.method === 'GET') {
        const obj = await env.MEDIA_BUCKET.get(syncKey);
        if (!obj) {
          return jsonResp({ error: 'No pending sync snapshot' }, 404, cors);
        }
        const data = await obj.arrayBuffer();
        // Immediately delete temporary handoff blob so zero chat history stays in the cloud!
        await env.MEDIA_BUCKET.delete(syncKey);
        return new Response(data, {
          status: 200,
          headers: { ...cors, 'Content-Type': 'application/octet-stream', 'Cache-Control': 'no-store' },
        });
      }
      return jsonResp({ error: 'Method not allowed' }, 405, cors);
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
