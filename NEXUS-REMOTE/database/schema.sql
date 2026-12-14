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
  manufacturer VARCHAR(80) NOT NULL DEFAULT '',
  android_version VARCHAR(20) NOT NULL,
  sdk_version INTEGER NOT NULL DEFAULT 35,
  uptime_ms BIGINT NOT NULL DEFAULT 0,
  agent_version VARCHAR(32) NOT NULL DEFAULT '1.0.0',
  connection_type VARCHAR(20) NOT NULL DEFAULT 'internet',
  battery_level INTEGER NOT NULL DEFAULT 100,
  is_charging BOOLEAN NOT NULL DEFAULT FALSE,
  battery_health VARCHAR(32) NOT NULL DEFAULT 'Baik',
  battery_temp_c NUMERIC(5,1) NOT NULL DEFAULT 30.0,
  charging_source VARCHAR(24) NOT NULL DEFAULT 'Tidak Mengisi',
  network_type VARCHAR(20) NOT NULL DEFAULT 'Wi-Fi',
  network_name VARCHAR(80) NOT NULL DEFAULT '',
  wifi_connected BOOLEAN NOT NULL DEFAULT FALSE,
  mobile_data_active BOOLEAN NOT NULL DEFAULT FALSE,
  signal_strength_level INTEGER,
  network_available BOOLEAN NOT NULL DEFAULT FALSE,
  storage_used_gb NUMERIC(8,2) NOT NULL DEFAULT 0,
  storage_total_gb NUMERIC(8,2) NOT NULL DEFAULT 0,
  storage_available_gb NUMERIC(8,2) NOT NULL DEFAULT 0,
  ram_total_mb INTEGER NOT NULL DEFAULT 0,
  ram_available_mb INTEGER NOT NULL DEFAULT 0,
  ram_used_mb INTEGER NOT NULL DEFAULT 0,
  flashlight_on BOOLEAN NOT NULL DEFAULT FALSE,
  volume_level INTEGER NOT NULL DEFAULT 50,
  is_muted BOOLEAN NOT NULL DEFAULT FALSE,
  screen_locked BOOLEAN NOT NULL DEFAULT FALSE,
  is_device_owner BOOLEAN NOT NULL DEFAULT FALSE,
  has_accessibility_permission BOOLEAN NOT NULL DEFAULT FALSE,
  has_overlay_permission BOOLEAN NOT NULL DEFAULT FALSE,
  has_admin_permission BOOLEAN NOT NULL DEFAULT FALSE,
  has_location_permission BOOLEAN NOT NULL DEFAULT FALSE,
  has_background_location_permission BOOLEAN NOT NULL DEFAULT FALSE,
  gps_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  latitude DOUBLE PRECISION,
  longitude DOUBLE PRECISION,
  location_accuracy_m REAL,
  location_altitude_m DOUBLE PRECISION,
  location_speed_mps REAL,
  location_bearing REAL,
  location_provider VARCHAR(32),
  location_updated_at TIMESTAMPTZ,
  location_history_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  app_locker_active BOOLEAN NOT NULL DEFAULT FALSE,
  enforcement_mode VARCHAR(32) NOT NULL DEFAULT 'NONE',
  accessibility_status_reason TEXT,
  active_foreground_app VARCHAR(160),
  monitoring_history_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  last_connected_at TIMESTAMPTZ,
  last_sync_at TIMESTAMPTZ,
  last_heartbeat_at TIMESTAMPTZ,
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
  lock_status VARCHAR(24) NOT NULL DEFAULT 'UNLOCKED',
  lock_mode VARCHAR(32) NOT NULL DEFAULT 'NONE',
  lock_error TEXT,
  locked_at TIMESTAMPTZ,
  locked_by VARCHAR(80),
  PRIMARY KEY (device_id, package_name)
);

CREATE TABLE IF NOT EXISTS device_geofences (
  id UUID PRIMARY KEY,
  device_id UUID NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
  name VARCHAR(80) NOT NULL,
  latitude DOUBLE PRECISION NOT NULL,
  longitude DOUBLE PRECISION NOT NULL,
  radius_meters INTEGER NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  alert_on_enter BOOLEAN NOT NULL DEFAULT TRUE,
  alert_on_exit BOOLEAN NOT NULL DEFAULT TRUE,
  last_status VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
  last_triggered_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS pairing_requests (
  id UUID PRIMARY KEY,
  pin VARCHAR(8) NOT NULL,
  qr_payload TEXT NOT NULL,
  status VARCHAR(32) NOT NULL,
  wait_token VARCHAR(128) NOT NULL,
  device_name VARCHAR(80),
  model VARCHAR(80),
  manufacturer VARCHAR(80),
  android_version VARCHAR(20),
  sdk_version INTEGER,
  agent_version VARCHAR(32),
  connection_type VARCHAR(20) DEFAULT 'internet',
  is_device_owner BOOLEAN DEFAULT FALSE,
  has_accessibility_permission BOOLEAN DEFAULT FALSE,
  has_overlay_permission BOOLEAN DEFAULT FALSE,
  has_location_permission BOOLEAN DEFAULT FALSE,
  has_background_location_permission BOOLEAN DEFAULT FALSE,
  gps_enabled BOOLEAN DEFAULT FALSE,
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
CREATE INDEX IF NOT EXISTS idx_device_geofences_device ON device_geofences (device_id, created_at DESC);
