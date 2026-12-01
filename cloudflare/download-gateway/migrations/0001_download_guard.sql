CREATE TABLE IF NOT EXISTS download_tickets (
  ticket_id TEXT PRIMARY KEY,
  platform TEXT NOT NULL,
  object_key TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL,
  consumed_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_download_tickets_expiry
  ON download_tickets (expires_at);

CREATE TABLE IF NOT EXISTS download_rate_limits (
  subject_hash TEXT NOT NULL,
  platform TEXT NOT NULL,
  window_started_at INTEGER NOT NULL,
  last_download_at INTEGER NOT NULL,
  download_count INTEGER NOT NULL,
  PRIMARY KEY (subject_hash, platform)
);
