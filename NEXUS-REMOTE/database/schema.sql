-- NEXUS REMOTE PostgreSQL Schema

CREATE TABLE IF NOT EXISTS controller_config (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  passcode_salt VARCHAR(64) NOT NULL,
  passcode_hash VARCHAR(256) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS devices (
  id UUID PRIMARY KEY,
  name VARCHAR(80) NOT NULL,
  model VARCHAR(80) NOT NULL,
  android_version VARCHAR(20) NOT NULL,
  connection_type VARCHAR(20) NOT NULL DEFAULT 'internet',
  battery_level INTEGER NOT NULL DEFAULT 100,
  is_charging BOOLEAN NOT NULL DEFAULT FALSE,
  network_type VARCHAR(20) NOT NULL DEFAULT 'Wi-Fi',
  network_name VARCHAR(80) NOT NULL DEFAULT '',
  storage_used_gb NUMERIC(8,2) NOT NULL DEFAULT 0,
  storage_total_gb NUMERIC(8,2) NOT NULL DEFAULT 0,
  flashlight_on BOOLEAN NOT NULL DEFAULT FALSE,
  volume_level INTEGER NOT NULL DEFAULT 50,
  is_muted BOOLEAN NOT NULL DEFAULT FALSE,
  screen_locked BOOLEAN NOT NULL DEFAULT FALSE,
  is_device_owner BOOLEAN NOT NULL DEFAULT FALSE,
  has_accessibility_permission BOOLEAN NOT NULL DEFAULT FALSE,
  has_overlay_permission BOOLEAN NOT NULL DEFAULT FALSE,
  emergency_pin_salt VARCHAR(64),
  emergency_pin_hash VARCHAR(256),
  emergency_pin_pbkdf2_salt VARCHAR(64),
  emergency_pin_pbkdf2_hash VARCHAR(256),
  pin_failed_attempts INTEGER NOT NULL DEFAULT 0,
  pin_lockout_until TIMESTAMPTZ,
  agent_token_hash VARCHAR(128) NOT NULL UNIQUE,
  revoked BOOLEAN NOT NULL DEFAULT FALSE,
  paired_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS device_apps (
  device_id UUID NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
  package_name VARCHAR(160) NOT NULL,
  app_name VARCHAR(120) NOT NULL,
  category VARCHAR(40) NOT NULL DEFAULT 'Aplikasi',
  version VARCHAR(32) NOT NULL DEFAULT '1.0',
  is_system_critical BOOLEAN NOT NULL DEFAULT FALSE,
  locked BOOLEAN NOT NULL DEFAULT FALSE,
  locked_at TIMESTAMPTZ,
  locked_by VARCHAR(80),
  PRIMARY KEY (device_id, package_name)
);

CREATE TABLE IF NOT EXISTS pairing_requests (
  id UUID PRIMARY KEY,
  pin VARCHAR(8) NOT NULL,
  qr_payload TEXT NOT NULL,
  status VARCHAR(32) NOT NULL,
  wait_token VARCHAR(128) NOT NULL,
  device_name VARCHAR(80),
  model VARCHAR(80),
  android_version VARCHAR(20),
  connection_type VARCHAR(20) DEFAULT 'internet',
  is_device_owner BOOLEAN DEFAULT FALSE,
  apps_json JSONB DEFAULT '[]'::jsonb,
  emergency_pin_temp TEXT,
  issued_device_id UUID,
  issued_agent_token TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS sessions (
  id UUID PRIMARY KEY,
  token_hash VARCHAR(128) NOT NULL UNIQUE,
  role VARCHAR(20) NOT NULL,
  label VARCHAR(80) NOT NULL,
  device_id UUID REFERENCES devices(id) ON DELETE CASCADE,
  ip VARCHAR(64) NOT NULL,
  revoked BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS audit_logs (
  id UUID PRIMARY KEY,
  timestamp TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  actor_type VARCHAR(24) NOT NULL,
  actor_label VARCHAR(80) NOT NULL,
  device_id UUID REFERENCES devices(id) ON DELETE SET NULL,
  action VARCHAR(64) NOT NULL,
  target VARCHAR(160) NOT NULL,
  status VARCHAR(20) NOT NULL,
  details TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_device_ts ON audit_logs (device_id, timestamp DESC);
CREATE INDEX IF NOT EXISTS idx_sessions_token_hash ON sessions (token_hash);
CREATE INDEX IF NOT EXISTS idx_device_apps_locked ON device_apps (device_id, locked);
