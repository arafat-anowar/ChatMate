-- ChatMate Cloudflare D1 Schema (WhatsApp-style ephemeral relay — ZERO permanent cloud history!)
-- Note: worker.js also auto-creates these tables on first request, so running this manually is optional.

CREATE TABLE IF NOT EXISTS devices (
  uid TEXT NOT NULL,
  device_id TEXT NOT NULL,
  platform TEXT NOT NULL,
  pub_key TEXT NOT NULL,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (uid, device_id)
);

CREATE TABLE IF NOT EXISTS relay (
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
);

CREATE INDEX IF NOT EXISTS idx_relay_target ON relay(recipient_uid, target_device_id, created_at);

CREATE TABLE IF NOT EXISTS events (
  id TEXT PRIMARY KEY,
  sender_uid TEXT NOT NULL,
  recipient_uid TEXT NOT NULL,
  target_device_id TEXT NOT NULL,
  event_type TEXT NOT NULL,
  message_ids TEXT NOT NULL,
  is_self_sync INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_events_target ON events(recipient_uid, target_device_id, created_at);

CREATE TABLE IF NOT EXISTS messages (
  id TEXT PRIMARY KEY,
  sender_uid TEXT NOT NULL,
  type TEXT NOT NULL DEFAULT 'TEXT',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  is_deleted INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'SENT',
  ciphertext TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_messages_updated ON messages(updated_at);
CREATE INDEX IF NOT EXISTS idx_messages_created ON messages(created_at);

CREATE TABLE IF NOT EXISTS meta (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS presence (
  uid TEXT PRIMARY KEY,
  online INTEGER NOT NULL DEFAULT 0,
  last_seen INTEGER NOT NULL DEFAULT 0,
  typing INTEGER NOT NULL DEFAULT 0,
  typing_at INTEGER NOT NULL DEFAULT 0,
  display_name TEXT,
  photo_base64 TEXT,
  updated_at INTEGER NOT NULL
);
