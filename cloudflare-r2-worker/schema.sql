-- ChatMate Cloudflare D1 Schema (Free Tier: 5M reads/day, 100K writes/day, 5 GB storage)
-- Note: worker.js also auto-creates these tables on first request, so running this manually is optional.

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
