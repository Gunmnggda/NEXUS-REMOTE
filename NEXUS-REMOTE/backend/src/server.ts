import 'dotenv/config';
import express, { type NextFunction, type Request, type Response } from 'express';
import http from 'http';
import crypto from 'crypto';
import { Pool } from 'pg';
import { WebSocketServer, WebSocket } from 'ws';
import QRCode from 'qrcode';

const PORT = Number(process.env.PORT || process.env.SERVER_PORT || 3000);
const pool = new Pool({ connectionString: process.env.DATABASE_URL });
const DEFAULT_GITHUB_REPO = 'Gunmnggda/NEXUS-REMOTE';
const DEFAULT_REMOTE_MANIFEST_URL = `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/latest/version.json`;

interface PgAppReleaseManifest {
  versionCode: number;
  versionName: string;
  controllerUrl: string;
  agentUrl: string;
  changelog: string[];
  releaseNotes: string;
  checkedAt: string;
}

let pgAppManifestCache: { fetchedAt: number; data: PgAppReleaseManifest | null } | null = null;

function isAllowedGithubManifestUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'https:') return false;
    const host = parsed.hostname.toLowerCase();
    return (
      host === 'github.com' ||
      host === 'api.github.com' ||
      host === 'raw.githubusercontent.com' ||
      host === 'objects.githubusercontent.com' ||
      host === 'release-assets.githubusercontent.com' ||
      host.endsWith('.githubusercontent.com')
    );
  } catch {
    return false;
  }
}

function extractGithubRepoFromManifestUrl(rawUrl: string): string {
  const m = /github\.com\/([^/]+\/[^/]+)\//i.exec(rawUrl);
  const found = m?.[1]?.trim();
  if (!found || found.toLowerCase() === 'gunxofficial/nexus-remote') {
    return DEFAULT_GITHUB_REPO;
  }
  return found;
}

async function fetchLatestAppReleaseManifest(forceRefresh = false): Promise<PgAppReleaseManifest | null> {
  const now = Date.now();
  const minInterval = forceRefresh ? 15_000 : 120_000;
  if (pgAppManifestCache && now - pgAppManifestCache.fetchedAt < minInterval) {
    return pgAppManifestCache.data;
  }
  const configuredUrl = process.env.NEXUS_UPDATE_MANIFEST_URL?.trim() || DEFAULT_REMOTE_MANIFEST_URL;
  const repo = extractGithubRepoFromManifestUrl(configuredUrl);
  const urls = Array.from(
    new Set([
      ...(isAllowedGithubManifestUrl(configuredUrl) ? [configuredUrl] : []),
      `https://github.com/${repo}/releases/download/latest/version.json`,
      `https://github.com/${repo}/releases/latest/download/version.json`,
    ])
  );

  for (const baseUrl of urls) {
    if (!isAllowedGithubManifestUrl(baseUrl)) continue;
    try {
      const res = await fetch(`${baseUrl}?t=${now}`, {
        headers: { Accept: 'application/json', 'Cache-Control': 'no-cache' },
        signal: AbortSignal.timeout(4000),
      });
      if (!res.ok) continue;
      const json = (await res.json()) as Record<string, unknown>;
      const code = typeof json.versionCode === 'number' && Number.isFinite(json.versionCode) ? Math.trunc(json.versionCode) : 0;
      const name = typeof json.versionName === 'string' && json.versionName.trim() ? json.versionName.trim() : '';
      const controllerUrl = typeof json.controllerUrl === 'string' ? json.controllerUrl.trim() : '';
      const agentUrl = typeof json.agentUrl === 'string' ? json.agentUrl.trim() : '';
      if ((code > 0 || name) && isAllowedGithubManifestUrl(controllerUrl) && isAllowedGithubManifestUrl(agentUrl)) {
        const changelog = Array.isArray(json.changelog)
          ? json.changelog.filter((c): c is string => typeof c === 'string' && c.trim().length > 0).slice(0, 6)
          : [];
        const notes = typeof json.releaseNotes === 'string' ? json.releaseNotes.trim() : '';
        const payload: PgAppReleaseManifest = {
          versionCode: code > 0 ? code : 101,
          versionName: name || `1.1.${code}`,
          controllerUrl,
          agentUrl,
          changelog,
          releaseNotes: notes || changelog.map((c) => `- ${c}`).join('\n'),
          checkedAt: new Date(now).toISOString(),
        };
        pgAppManifestCache = { fetchedAt: now, data: payload };
        return payload;
      }
    } catch {
      // fall through
    }
  }

  try {
    const apiRes = await fetch(`https://api.github.com/repos/${repo}/releases/latest`, {
      headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'NEXUS-REMOTE-Backend/2.0' },
      signal: AbortSignal.timeout(4500),
    });
    if (apiRes.ok) {
      const release = (await apiRes.json()) as Record<string, unknown>;
      const assets = Array.isArray(release.assets) ? (release.assets as Array<Record<string, unknown>>) : [];
      const controllerAsset = assets.find((a) => {
        const n = String(a?.name || '').toLowerCase();
        return n.includes('controller') && n.endsWith('.apk');
      });
      const agentAsset = assets.find((a) => {
        const n = String(a?.name || '').toLowerCase();
        return n.includes('agent') && n.endsWith('.apk');
      });
      const controllerUrl = String(controllerAsset?.browser_download_url || '').trim();
      const agentUrl = String(agentAsset?.browser_download_url || '').trim();
      const relName = String(release.name || '');
      const relBody = String(release.body || '');
      const relTag = String(release.tag_name || '');
      const buildMatch = /(?:Build|build)\s*[:#]?\s*(\d{2,6})/.exec(relName) || /(?:Build|build)\s*[:#]?\s*(\d{2,6})/.exec(relBody);
      const verMatch = /\bv?(\d+\.\d+\.\d+(?:\.\d+)?)\b/i.exec(relName) || /\bv?(\d+\.\d+\.\d+(?:\.\d+)?)\b/i.exec(relTag) || /\bv?(\d+\.\d+\.\d+(?:\.\d+)?)\b/i.exec(relBody);
      const parsedCode = buildMatch ? Number(buildMatch[1]) : 0;
      const parsedName = verMatch ? verMatch[1] : '';
      if ((parsedCode > 0 || parsedName) && isAllowedGithubManifestUrl(controllerUrl) && isAllowedGithubManifestUrl(agentUrl)) {
        const lines = relBody
          .split(/\r?\n/)
          .map((l) => l.trim().replace(/^[-*•]\s*/, ''))
          .filter((l) => l && !l.startsWith('#') && !l.startsWith('**'))
          .slice(0, 5);
        const payload: PgAppReleaseManifest = {
          versionCode: parsedCode > 0 ? parsedCode : 101,
          versionName: parsedName || `1.1.${parsedCode}`,
          controllerUrl,
          agentUrl,
          changelog: lines,
          releaseNotes: relBody || lines.map((c) => `- ${c}`).join('\n'),
          checkedAt: new Date(now).toISOString(),
        };
        pgAppManifestCache = { fetchedAt: now, data: payload };
        return payload;
      }
    }
  } catch {
    // ignore
  }

  pgAppManifestCache = { fetchedAt: now, data: null };
  return null;
}

const SYSTEM_CRITICAL_PACKAGES = new Set([
  'android',
  'com.android.systemui',
  'com.android.settings',
  'com.android.phone',
  'com.android.providers.settings',
  'com.android.launcher3',
  'com.nexusremote.agent',
]);

const app = express();
app.set('trust proxy', 1);
app.use(express.json({ limit: '1mb' }));

const server = http.createServer(app);
const wss = new WebSocketServer({ noServer: true });

const agentSockets = new Map<string, WebSocket>();
const controllerSockets = new Map<string, Set<WebSocket>>();
const pairingWaitSockets = new Map<string, WebSocket>();

interface PgLiveSession {
  sessionId: string;
  deviceId: string;
  controllerSessionId: string;
  actorLabel: string;
  requestedRemoteControl: boolean;
  screenApproved: boolean;
  controlApproved: boolean;
  controlTokenHash: string | null;
  status: string;
  expiresAt: number;
  lastControllerSeq: number;
  seenNonces: Map<string, number>;
  controlTimestamps: number[];
  startedAudited: boolean;
}

const pgLiveSessions = new Map<string, PgLiveSession>();
const pgLiveDisconnectTimers = new Map<string, NodeJS.Timeout>();
const pgReconnectRequestedAt = new Map<string, string | null>();
const LIVE_RECONNECT_GRACE_MS = 10 * 60_000;
const ALLOWED_PG_CONTROL = new Set([
  'TAP', 'DOUBLE_TAP', 'LONG_PRESS', 'SWIPE', 'SCROLL', 'BACK', 'HOME', 'RECENTS', 'TEXT_INPUT',
]);

function sha256(value: string): string {
  return crypto.createHash('sha256').update(value).digest('hex');
}

function hashScrypt(secret: string, salt = crypto.randomBytes(16).toString('hex')) {
  return {
    salt,
    hash: crypto.scryptSync(secret, salt, 64).toString('hex'),
  };
}

function verifyScrypt(secret: string, salt: string, expectedHex: string): boolean {
  const derived = crypto.scryptSync(secret, salt, 64);
  const expected = Buffer.from(expectedHex, 'hex');
  return derived.length === expected.length && crypto.timingSafeEqual(derived, expected);
}

function hashPinPbkdf2(pin: string): { pbkdf2Salt: string; pbkdf2Hash: string } {
  const saltBytes = crypto.randomBytes(16);
  const derived = crypto.pbkdf2Sync(pin, saltBytes, 120_000, 32, 'sha256');
  return {
    pbkdf2Salt: saltBytes.toString('base64'),
    pbkdf2Hash: derived.toString('base64'),
  };
}

function isEnvPasscodeConfigured(): boolean {
  return Boolean(process.env.NEXUS_ADMIN_PASSCODE && process.env.NEXUS_ADMIN_PASSCODE.trim().length > 0);
}

function broadcastToControllers(payload: unknown): void {
  const raw = JSON.stringify(payload);
  for (const [, set] of controllerSockets.entries()) {
    for (const ws of set) {
      if (ws.readyState === WebSocket.OPEN) ws.send(raw);
    }
  }
}

function sendToPgController(controllerSessionId: string, payload: unknown): boolean {
  const set = controllerSockets.get(controllerSessionId);
  if (!set) return false;
  const raw = JSON.stringify(payload);
  let sent = false;
  for (const ws of set) {
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(raw);
      sent = true;
    }
  }
  return sent;
}

function sendToPgAgent(deviceId: string, payload: unknown): boolean {
  const ws = agentSockets.get(deviceId);
  if (ws && ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify(payload));
    return true;
  }
  return false;
}

function buildPgIceConfig(tag: string) {
  const stunUrls = (process.env.NEXUS_STUN_URLS?.trim() || 'stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302,stun:stun.cloudflare.com:3478')
    .split(',').map((s) => s.trim()).filter(Boolean);
  const iceServers: Array<Record<string, unknown>> = stunUrls.length > 0 ? [{ urls: stunUrls }] : [];
  const turnUrls = (process.env.NEXUS_TURN_URLS || process.env.NEXUS_TURN_URL || '')
    .split(',').map((s) => s.trim()).filter((u) => /^turns?:/i.test(u));
  let hasTurn = false;
  if (turnUrls.length > 0) {
    const secret = process.env.NEXUS_TURN_SHARED_SECRET?.trim();
    if (secret) {
      const exp = Math.floor(Date.now() / 1000) + 3600;
      const username = `${exp}:${tag.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 20) || 'nexus'}`;
      const credential = crypto.createHmac('sha1', secret).update(username).digest('base64');
      iceServers.push({ urls: turnUrls, username, credential });
    } else if (process.env.NEXUS_TURN_USERNAME && process.env.NEXUS_TURN_CREDENTIAL) {
      iceServers.push({ urls: turnUrls, username: process.env.NEXUS_TURN_USERNAME, credential: process.env.NEXUS_TURN_CREDENTIAL });
    } else {
      iceServers.push({ urls: turnUrls });
    }
    hasTurn = true;
  }
  return { iceServers, hasTurn, ttlSeconds: 3600, generatedAt: new Date().toISOString() };
}

interface PgLocationInfo {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  altitude: number | null;
  speedMps: number | null;
  bearing: number | null;
  provider: string | null;
  updatedAt: string;
}

function haversineMeters(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const R = 6371000;
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function parsePgLocation(raw: unknown, fallbackIso: string): PgLocationInfo | null {
  if (!raw || typeof raw !== 'object') return null;
  const loc = raw as Record<string, unknown>;
  const lat = Number(loc.latitude);
  const lng = Number(loc.longitude);
  if (!Number.isFinite(lat) || lat < -90 || lat > 90 || !Number.isFinite(lng) || lng < -180 || lng > 180) {
    return null;
  }
  return {
    latitude: lat,
    longitude: lng,
    accuracyMeters: typeof loc.accuracyMeters === 'number' && Number.isFinite(loc.accuracyMeters) ? loc.accuracyMeters : null,
    altitude: typeof loc.altitude === 'number' && Number.isFinite(loc.altitude) ? loc.altitude : null,
    speedMps: typeof loc.speedMps === 'number' && Number.isFinite(loc.speedMps) ? loc.speedMps : null,
    bearing: typeof loc.bearing === 'number' && Number.isFinite(loc.bearing) ? loc.bearing : null,
    provider: typeof loc.provider === 'string' && loc.provider.trim() ? loc.provider.trim().slice(0, 32) : 'gps',
    updatedAt: typeof loc.updatedAt === 'string' && loc.updatedAt.trim() ? loc.updatedAt.trim() : fallbackIso,
  };
}

function mapGeofenceRow(r: Record<string, unknown>) {
  return {
    id: String(r.id),
    deviceId: String(r.device_id),
    name: String(r.name),
    latitude: Number(r.latitude),
    longitude: Number(r.longitude),
    radiusMeters: Number(r.radius_meters),
    enabled: Boolean(r.enabled),
    alertOnEnter: Boolean(r.alert_on_enter),
    alertOnExit: Boolean(r.alert_on_exit),
    lastStatus: String(r.last_status || 'UNKNOWN'),
    lastTriggeredAt: r.last_triggered_at ? new Date(String(r.last_triggered_at)).toISOString() : null,
    createdAt: r.created_at ? new Date(String(r.created_at)).toISOString() : new Date().toISOString(),
  };
}

async function ensurePgLocationSchema(): Promise<void> {
  try {
    await pool.query(`
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS has_location_permission BOOLEAN NOT NULL DEFAULT FALSE;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS has_background_location_permission BOOLEAN NOT NULL DEFAULT FALSE;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS gps_enabled BOOLEAN NOT NULL DEFAULT FALSE;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_accuracy_m REAL;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_altitude_m DOUBLE PRECISION;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_speed_mps REAL;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_bearing REAL;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_provider VARCHAR(32);
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_updated_at TIMESTAMPTZ;
      ALTER TABLE devices ADD COLUMN IF NOT EXISTS location_history_json JSONB NOT NULL DEFAULT '[]'::jsonb;
      ALTER TABLE pairing_requests ADD COLUMN IF NOT EXISTS has_location_permission BOOLEAN DEFAULT FALSE;
      ALTER TABLE pairing_requests ADD COLUMN IF NOT EXISTS has_background_location_permission BOOLEAN DEFAULT FALSE;
      ALTER TABLE pairing_requests ADD COLUMN IF NOT EXISTS gps_enabled BOOLEAN DEFAULT FALSE;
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
      CREATE INDEX IF NOT EXISTS idx_device_geofences_device ON device_geofences (device_id, created_at DESC);
    `);
  } catch (err) {
    console.warn('Warning ensuring location/geofence schema:', err);
  }
}

async function getPgDeviceGeofences(deviceId: string) {
  const res = await pool.query(`SELECT * FROM device_geofences WHERE device_id = $1 ORDER BY created_at DESC`, [deviceId]);
  return res.rows.map(mapGeofenceRow);
}

async function applyPgLocationAndGeofences(deviceId: string, deviceName: string, loc: PgLocationInfo) {
  const devRes = await pool.query(`SELECT location_history_json FROM devices WHERE id = $1`, [deviceId]);
  const prevHistory: Array<Record<string, unknown>> = Array.isArray(devRes.rows[0]?.location_history_json)
    ? [...devRes.rows[0].location_history_json]
    : [];
  const lastHist = prevHistory[prevHistory.length - 1];
  const distFromLast = lastHist
    ? haversineMeters(Number(lastHist.latitude), Number(lastHist.longitude), loc.latitude, loc.longitude)
    : Infinity;
  const elapsedMs = lastHist ? Math.abs(Date.parse(loc.updatedAt) - Date.parse(String(lastHist.timestamp || 0))) : Infinity;
  if (!lastHist || distFromLast >= 12 || elapsedMs >= 30_000) {
    prevHistory.push({
      latitude: loc.latitude,
      longitude: loc.longitude,
      accuracyMeters: loc.accuracyMeters,
      timestamp: loc.updatedAt,
    });
  }
  const trimmedHistory = prevHistory.slice(-30);

  await pool.query(
    `UPDATE devices SET
      latitude = $1,
      longitude = $2,
      location_accuracy_m = $3,
      location_altitude_m = $4,
      location_speed_mps = $5,
      location_bearing = $6,
      location_provider = $7,
      location_updated_at = $8,
      location_history_json = $9::jsonb
     WHERE id = $10`,
    [
      loc.latitude,
      loc.longitude,
      loc.accuracyMeters,
      loc.altitude,
      loc.speedMps,
      loc.bearing,
      loc.provider,
      loc.updatedAt,
      JSON.stringify(trimmedHistory),
      deviceId,
    ]
  );

  const fenceRes = await pool.query(`SELECT * FROM device_geofences WHERE device_id = $1`, [deviceId]);
  for (const row of fenceRes.rows) {
    if (!row.enabled) continue;
    const dist = haversineMeters(loc.latitude, loc.longitude, Number(row.latitude), Number(row.longitude));
    const nextStatus = dist <= Number(row.radius_meters) ? 'INSIDE' : 'OUTSIDE';
    const prevStatus = String(row.last_status || 'UNKNOWN');
    if (prevStatus !== nextStatus) {
      const eventType = nextStatus === 'INSIDE' ? 'ENTER' : 'EXIT';
      const shouldAlert =
        prevStatus !== 'UNKNOWN' &&
        ((eventType === 'ENTER' && Boolean(row.alert_on_enter)) || (eventType === 'EXIT' && Boolean(row.alert_on_exit)));
      await pool.query(
        `UPDATE device_geofences SET last_status = $1, last_triggered_at = CASE WHEN $2 THEN NOW() ELSE last_triggered_at END WHERE id = $3`,
        [nextStatus, shouldAlert, row.id]
      );
      if (shouldAlert) {
        broadcastToControllers({
          type: 'geofence:alert',
          deviceId,
          deviceName,
          fenceId: row.id,
          fenceName: row.name,
          eventType,
          distanceMeters: Math.round(dist),
          latitude: loc.latitude,
          longitude: loc.longitude,
          timestamp: loc.updatedAt,
        });
        await appendAuditLog({
          actorType: 'agent',
          actorLabel: deviceName,
          deviceId,
          action: eventType === 'ENTER' ? 'GEOFENCE_ENTER' : 'GEOFENCE_EXIT',
          target: String(row.name),
          status: 'success',
          details: `${deviceName} ${eventType === 'ENTER' ? 'memasuki' : 'keluar dari'} zona "${row.name}" (jarak ${Math.round(dist)} m)`,
        });
      }
    }
  }
}

async function getSanitizedDevice(deviceId: string) {
  const devRes = await pool.query(`SELECT * FROM devices WHERE id = $1 AND revoked = FALSE`, [deviceId]);
  if (devRes.rowCount === 0) return null;
  const d = devRes.rows[0];
  const appsRes = await pool.query(`SELECT * FROM device_apps WHERE device_id = $1 ORDER BY app_name ASC`, [deviceId]);
  const geofences = await getPgDeviceGeofences(deviceId);
  const storageUsedGb = Number(d.storage_used_gb || 0);
  const storageTotalGb = Number(d.storage_total_gb || 0);
  const storageAvailableGb =
    d.storage_available_gb !== null && d.storage_available_gb !== undefined
      ? Number(d.storage_available_gb)
      : Number(Math.max(0, storageTotalGb - storageUsedGb).toFixed(1));
  const isOnline = agentSockets.has(d.id);
  return {
    id: d.id,
    name: d.name,
    model: d.model,
    manufacturer: d.manufacturer || '',
    androidVersion: d.android_version,
    sdkVersion: Number(d.sdk_version || 35),
    uptimeMs: Number(d.uptime_ms || 0),
    agentVersion: d.agent_version || '1.0.0',
    online: isOnline,
    connectionType: d.connection_type,
    batteryLevel: Number(d.battery_level || 0),
    isCharging: Boolean(d.is_charging),
    batteryHealth: d.battery_health || 'Baik',
    batteryTempC: Number(d.battery_temp_c ?? 30.0),
    chargingSource: d.charging_source || (d.is_charging ? 'AC / USB' : 'Tidak Mengisi'),
    networkType: d.network_type,
    networkName: d.network_name,
    wifiConnected: Boolean(d.wifi_connected ?? d.network_type === 'Wi-Fi'),
    mobileDataActive: Boolean(d.mobile_data_active),
    signalStrengthLevel: d.signal_strength_level !== null && d.signal_strength_level !== undefined ? Number(d.signal_strength_level) : null,
    networkAvailable: Boolean(d.network_available ?? isOnline),
    storageUsedGb,
    storageTotalGb,
    storageAvailableGb,
    ramTotalMb: Number(d.ram_total_mb || 0),
    ramAvailableMb: Number(d.ram_available_mb || 0),
    ramUsedMb: Number(d.ram_used_mb || 0),
    flashlightOn: Boolean(d.flashlight_on),
    volumeLevel: Number(d.volume_level || 0),
    isMuted: Boolean(d.is_muted),
    screenLocked: Boolean(d.screen_locked),
    isDeviceOwner: Boolean(d.is_device_owner),
    hasAccessibilityPermission: Boolean(d.has_accessibility_permission),
    hasOverlayPermission: Boolean(d.has_overlay_permission),
    hasAdminPermission: Boolean(d.has_admin_permission),
    hasLocationPermission: Boolean(d.has_location_permission),
    hasBackgroundLocationPermission: Boolean(d.has_background_location_permission),
    gpsEnabled: Boolean(d.gps_enabled),
    location:
      d.latitude !== null && d.latitude !== undefined && d.longitude !== null && d.longitude !== undefined
        ? {
            latitude: Number(d.latitude),
            longitude: Number(d.longitude),
            accuracyMeters: d.location_accuracy_m !== null && d.location_accuracy_m !== undefined ? Number(d.location_accuracy_m) : null,
            altitude: d.location_altitude_m !== null && d.location_altitude_m !== undefined ? Number(d.location_altitude_m) : null,
            speedMps: d.location_speed_mps !== null && d.location_speed_mps !== undefined ? Number(d.location_speed_mps) : null,
            bearing: d.location_bearing !== null && d.location_bearing !== undefined ? Number(d.location_bearing) : null,
            provider: d.location_provider ? String(d.location_provider) : 'gps',
            updatedAt: d.location_updated_at ? new Date(String(d.location_updated_at)).toISOString() : new Date().toISOString(),
          }
        : null,
    locationHistory: Array.isArray(d.location_history_json) ? d.location_history_json : [],
    geofences,
    appLockerActive: Boolean(d.app_locker_active ?? (d.is_device_owner || d.has_accessibility_permission)),
    enforcementMode:
      d.enforcement_mode ||
      (d.is_device_owner
        ? 'DEVICE_OWNER_SUSPEND'
        : d.has_accessibility_permission
        ? 'ACCESSIBILITY_OVERLAY'
        : 'NONE'),
    accessibilityStatusReason: d.accessibility_status_reason || null,
    activeForegroundApp: d.active_foreground_app || null,
    lastConnectedAt: d.last_connected_at || d.last_seen_at,
    lastSyncAt: d.last_sync_at || d.last_seen_at,
    lastHeartbeatAt: d.last_heartbeat_at || d.last_seen_at,
    monitoringHistory: Array.isArray(d.monitoring_history_json) ? d.monitoring_history_json : [],
    emergencyPinConfigured: Boolean(d.emergency_pin_hash && d.emergency_pin_salt),
    pinFailedAttempts: Number(d.pin_failed_attempts || 0),
    pinLockoutUntil: d.pin_lockout_until ? new Date(d.pin_lockout_until).getTime() : null,
    pairedAt: d.paired_at,
    lastSeenAt: d.last_seen_at,
    reconnectRequestedAt: pgReconnectRequestedAt.get(String(d.id)) ?? null,
    apps: appsRes.rows.map((a: Record<string, unknown>) => {
      const critical = Boolean(a.is_system_critical);
      const statusRaw = String(a.lock_status || (a.locked ? 'LOCKED_CONFIRMED' : 'UNLOCKED'));
      const lockStatus = critical ? 'UNLOCKED' : statusRaw;
      return {
        packageName: a.package_name,
        name: a.app_name,
        category: a.category,
        version: a.version,
        isSystemCritical: critical,
        locked: !critical && lockStatus === 'LOCKED_CONFIRMED',
        lockStatus,
        lockMode: critical ? 'NONE' : String(a.lock_mode || 'NONE'),
        lockError: critical ? null : (a.lock_error ? String(a.lock_error) : null),
        lockedAt: a.locked_at,
        lockedBy: a.locked_by,
      };
    }),
  };
}

async function getAllSanitizedDevices() {
  const devRows = await pool.query(`SELECT id FROM devices WHERE revoked = FALSE ORDER BY paired_at DESC`);
  const devices = [];
  for (const row of devRows.rows) {
    const item = await getSanitizedDevice(row.id);
    if (item) devices.push(item);
  }
  return devices;
}

async function appendAuditLog(entry: {
  actorType: 'controller' | 'agent' | 'owner_pin' | 'system';
  actorLabel: string;
  deviceId: string | null;
  action: string;
  target: string;
  status: 'success' | 'blocked' | 'denied';
  details: string;
}) {
  const id = crypto.randomUUID();
  const res = await pool.query(
    `INSERT INTO audit_logs (id, actor_type, actor_label, device_id, action, target, status, details)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
     RETURNING *`,
    [id, entry.actorType, entry.actorLabel, entry.deviceId, entry.action, entry.target, entry.status, entry.details]
  );
  const row = res.rows[0];
  broadcastToControllers({
    type: 'audit:new',
    entry: {
      id: row.id,
      timestamp: row.timestamp,
      actorType: row.actor_type,
      actorLabel: row.actor_label,
      deviceId: row.device_id,
      action: row.action,
      target: row.target,
      status: row.status,
      details: row.details,
    },
  });
}

async function requireControllerAuth(req: Request, res: Response, next: NextFunction) {
  const token = req.headers.authorization?.replace('Bearer ', '').trim() || '';
  if (!token) {
    res.status(401).json({ error: 'Authentication required' });
    return;
  }
  const sess = await pool.query(
    `UPDATE sessions SET last_seen_at = NOW()
     WHERE token_hash = $1 AND role = 'controller' AND revoked = FALSE AND expires_at > NOW()
     RETURNING id, label`,
    [sha256(token)]
  );
  if (sess.rowCount === 0) {
    res.status(401).json({ error: 'Invalid or expired session' });
    return;
  }
  (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession = sess.rows[0];
  next();
}

app.get('/api/health', async (_req, res) => {
  await pool.query('SELECT 1');
  res.json({ status: 'ok', service: 'nexus-remote-backend' });
});

app.get('/api/app/latest-manifest', async (req, res) => {
  const refresh = req.query.refresh === '1' || req.query.refresh === 'true';
  const manifest = await fetchLatestAppReleaseManifest(refresh);
  if (!manifest) {
    res.status(503).json({ error: 'Manifest pembaruan GitHub belum tersedia' });
    return;
  }
  res.setHeader('Cache-Control', 'no-store');
  res.json(manifest);
});

app.get('/api/auth/status', async (req, res) => {
  const envConfigured = isEnvPasscodeConfigured();
  const cfg = await pool.query(`SELECT id FROM controller_config WHERE id = 1`);
  const token = req.headers.authorization?.replace('Bearer ', '').trim() || '';
  let sessionId: string | null = null;
  if (token) {
    const sess = await pool.query(
      `SELECT id FROM sessions WHERE token_hash = $1 AND role = 'controller' AND revoked = FALSE AND expires_at > NOW()`,
      [sha256(token)]
    );
    if ((sess.rowCount ?? 0) > 0) sessionId = sess.rows[0].id;
  }
  res.json({
    needsSetup: !envConfigured && cfg.rowCount === 0,
    envConfigured,
    authenticated: Boolean(sessionId),
    sessionId,
  });
});

app.post('/api/auth/setup', async (req, res) => {
  const cfg = await pool.query(`SELECT id FROM controller_config WHERE id = 1`);
  if (isEnvPasscodeConfigured() || (cfg.rowCount ?? 0) > 0) {
    res.status(409).json({ error: 'Controller passcode already configured' });
    return;
  }
  const passcode = String(req.body?.passcode || '').trim();
  const label = String(req.body?.label || 'Controller Utama').trim().slice(0, 80);
  if (passcode.length < 6) {
    res.status(400).json({ error: 'Passcode minimum 6 characters' });
    return;
  }
  const { salt, hash } = hashScrypt(passcode);
  await pool.query(
    `INSERT INTO controller_config (id, passcode_salt, passcode_hash) VALUES (1, $1, $2)`,
    [salt, hash]
  );
  const token = crypto.randomBytes(32).toString('hex');
  const sessionId = crypto.randomUUID();
  await pool.query(
    `INSERT INTO sessions (id, token_hash, role, label, ip, expires_at)
     VALUES ($1, $2, 'controller', $3, $4, NOW() + INTERVAL '12 hours')`,
    [sessionId, sha256(token), label, req.ip || 'unknown']
  );
  res.json({ token, sessionId });
});

app.post('/api/auth/login', async (req, res) => {
  const passcode = String(req.body?.passcode || '').trim();
  const label = String(req.body?.label || 'Controller').trim().slice(0, 80);
  let valid = false;

  if (isEnvPasscodeConfigured()) {
    const expected = process.env.NEXUS_ADMIN_PASSCODE!.trim();
    valid = crypto.timingSafeEqual(
      crypto.createHash('sha256').update(passcode).digest(),
      crypto.createHash('sha256').update(expected).digest()
    );
  } else {
    const cfg = await pool.query(`SELECT passcode_salt, passcode_hash FROM controller_config WHERE id = 1`);
    if (cfg.rowCount === 0) {
      res.status(409).json({ error: 'Initial setup required' });
      return;
    }
    valid = verifyScrypt(passcode, cfg.rows[0].passcode_salt, cfg.rows[0].passcode_hash);
  }

  if (!valid) {
    res.status(401).json({ error: 'Invalid passcode' });
    return;
  }

  const token = crypto.randomBytes(32).toString('hex');
  const sessionId = crypto.randomUUID();
  await pool.query(
    `INSERT INTO sessions (id, token_hash, role, label, ip, expires_at)
     VALUES ($1, $2, 'controller', $3, $4, NOW() + INTERVAL '12 hours')`,
    [sessionId, sha256(token), label, req.ip || 'unknown']
  );
  res.json({ token, sessionId });
});

app.post('/api/auth/logout', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string } }).controllerSession!;
  await pool.query(`UPDATE sessions SET revoked = TRUE WHERE id = $1`, [sess.id]);
  res.json({ ok: true });
});

app.get('/api/devices', requireControllerAuth, async (_req, res) => {
  const devices = await getAllSanitizedDevices();
  res.json({ devices });
});

app.post('/api/pairing/create', requireControllerAuth, async (req, res) => {
  const id = crypto.randomUUID();
  const pin = String(crypto.randomInt(100000, 999999));
  const waitToken = crypto.randomBytes(24).toString('hex');
  const protocol = req.headers['x-forwarded-proto'] || req.protocol || 'https';
  const host = req.headers['x-forwarded-host'] || req.headers.host || `localhost:${PORT}`;
  const serverUrl = `${protocol}://${host}`;
  const expiresAt = new Date(Date.now() + 5 * 60 * 1000).toISOString();
  const payload = JSON.stringify({
    type: 'NEXUS_REMOTE_PAIR_V1',
    pairingId: id,
    pin,
    serverUrl,
    expiresAt,
  });
  const qrDataUrl = await QRCode.toDataURL(payload);
  await pool.query(
    `INSERT INTO pairing_requests (id, pin, qr_payload, status, wait_token, expires_at)
     VALUES ($1, $2, $3, 'waiting_agent', $4, $5)`,
    [id, pin, payload, waitToken, expiresAt]
  );
  res.json({
    pairing: {
      id,
      pin,
      qrPayload: payload,
      qrDataUrl,
      status: 'waiting_agent',
      expiresAt,
    },
  });
});

app.get('/api/pairing/pending', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(
    `SELECT id, pin, qr_payload, status, device_name, model, android_version, connection_type, created_at, expires_at
     FROM pairing_requests WHERE expires_at > NOW() AND status IN ('waiting_agent', 'pending_approval')`
  );
  res.json({
    pairings: rows.rows.map((r: Record<string, unknown>) => ({
      id: r.id,
      pin: r.pin,
      qrPayload: r.qr_payload,
      status: r.status,
      deviceName: r.device_name,
      model: r.model,
      androidVersion: r.android_version,
      connectionType: r.connection_type,
      createdAt: r.created_at,
      expiresAt: r.expires_at,
    })),
  });
});

app.post('/api/pairing/agent-request', async (req, res) => {
  const pin = String(req.body?.pin || '').trim();
  const pairingId = String(req.body?.pairingId || '').trim();
  const recRes = pairingId
    ? await pool.query(
        `SELECT * FROM pairing_requests WHERE id = $1 AND status = 'waiting_agent' AND expires_at > NOW() LIMIT 1`,
        [pairingId]
      )
    : await pool.query(
        `SELECT * FROM pairing_requests WHERE pin = $1 AND status = 'waiting_agent' AND expires_at > NOW() LIMIT 1`,
        [pin]
      );
  if (recRes.rowCount === 0) {
    res.status(404).json({ error: 'Invalid or expired pairing PIN' });
    return;
  }
  const rec = recRes.rows[0];
  if (pin && rec.pin !== pin) {
    res.status(404).json({ error: 'Invalid or expired pairing PIN' });
    return;
  }

  const deviceName = String(req.body?.deviceName || 'Android Target').slice(0, 80);
  const model = String(req.body?.model || 'Android').slice(0, 80);
  const androidVersion = String(req.body?.androidVersion || '15').slice(0, 20);
  const connectionType = req.body?.connectionType === 'wifi-local' ? 'wifi-local' : 'internet';
  const apps = Array.isArray(req.body?.apps) ? req.body.apps.slice(0, 120) : [];
  const emergencyPin = typeof req.body?.emergencyPin === 'string' ? req.body.emergencyPin.trim() : null;

  if (emergencyPin && !/^\d{6,8}$/.test(emergencyPin)) {
    res.status(400).json({ error: 'Owner Emergency PIN must be 6 to 8 digits' });
    return;
  }

  await pool.query(
    `UPDATE pairing_requests
     SET status = 'pending_approval', device_name = $1, model = $2, manufacturer = $3, android_version = $4,
         sdk_version = $5, agent_version = $6, connection_type = $7, is_device_owner = $8,
         has_accessibility_permission = $9, has_overlay_permission = $10,
         has_location_permission = $11, has_background_location_permission = $12, gps_enabled = $13,
         apps_json = $14, emergency_pin_temp = $15
     WHERE id = $16`,
    [
      deviceName,
      model,
      String(req.body?.manufacturer || '').slice(0, 80),
      androidVersion,
      typeof req.body?.sdkVersion === 'number' ? req.body.sdkVersion : 35,
      String(req.body?.agentVersion || '1.0.0').slice(0, 32),
      connectionType,
      Boolean(req.body?.isDeviceOwner),
      req.body?.hasAccessibilityPermission === true,
      req.body?.hasOverlayPermission === true,
      req.body?.hasLocationPermission === true,
      req.body?.hasBackgroundLocationPermission === true,
      req.body?.gpsEnabled === true,
      JSON.stringify(apps),
      emergencyPin,
      rec.id,
    ]
  );

  broadcastToControllers({
    type: 'pairing:pending_approval',
    pairing: {
      id: rec.id,
      pin: rec.pin,
      status: 'pending_approval',
      deviceName,
      model,
      androidVersion,
      connectionType,
    },
  });

  await appendAuditLog({
    actorType: 'agent',
    actorLabel: deviceName,
    deviceId: null,
    action: 'PAIRING_REQUESTED',
    target: `PIN ${rec.pin}`,
    status: 'success',
    details: `${model} (Android ${androidVersion}) requested pairing approval`,
  });

  res.json({ pairingId: rec.id, waitToken: rec.wait_token, status: 'pending_approval' });
});

app.get('/api/pairing/status/:id', async (req, res) => {
  const waitToken = String(req.headers['x-wait-token'] || '');
  const recRes = await pool.query(`SELECT * FROM pairing_requests WHERE id = $1 AND wait_token = $2`, [req.params.id, waitToken]);
  if (recRes.rowCount === 0) {
    res.status(404).json({ error: 'Not found' });
    return;
  }
  const rec = recRes.rows[0];
  if (rec.status === 'approved') {
    res.json({ status: 'approved', deviceId: rec.issued_device_id, agentToken: rec.issued_agent_token });
    return;
  }
  res.json({ status: rec.status });
});

app.post('/api/pairing/approve', requireControllerAuth, async (req, res) => {
  const pairingId = String(req.body?.pairingId || '');
  const recRes = await pool.query(`SELECT * FROM pairing_requests WHERE id = $1 AND status = 'pending_approval'`, [pairingId]);
  if (recRes.rowCount === 0) {
    res.status(404).json({ error: 'Pending pairing request not found' });
    return;
  }
  const rec = recRes.rows[0];
  const deviceId = crypto.randomUUID();
  const agentToken = crypto.randomBytes(32).toString('hex');
  const pinPair = rec.emergency_pin_temp ? hashScrypt(rec.emergency_pin_temp) : null;
  const pbkdf2Pair = rec.emergency_pin_temp ? hashPinPbkdf2(rec.emergency_pin_temp) : null;

  await pool.query(
    `INSERT INTO devices (
       id, name, model, manufacturer, android_version, sdk_version, agent_version, connection_type,
       is_device_owner, has_accessibility_permission, has_overlay_permission,
       has_location_permission, has_background_location_permission, gps_enabled,
       emergency_pin_salt, emergency_pin_hash, emergency_pin_pbkdf2_salt, emergency_pin_pbkdf2_hash, agent_token_hash,
       last_connected_at, last_sync_at, last_heartbeat_at
     ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, $18, $19, NOW(), NOW(), NOW())`,
    [
      deviceId,
      rec.device_name,
      rec.model,
      rec.manufacturer || '',
      rec.android_version,
      rec.sdk_version || 35,
      rec.agent_version || '1.0.0',
      rec.connection_type || 'internet',
      Boolean(rec.is_device_owner),
      Boolean(rec.has_accessibility_permission),
      Boolean(rec.has_overlay_permission),
      Boolean(rec.has_location_permission),
      Boolean(rec.has_background_location_permission),
      Boolean(rec.gps_enabled),
      pinPair?.salt ?? null,
      pinPair?.hash ?? null,
      pbkdf2Pair?.pbkdf2Salt ?? null,
      pbkdf2Pair?.pbkdf2Hash ?? null,
      sha256(agentToken),
    ]
  );

  const apps = Array.isArray(rec.apps_json) ? rec.apps_json : [];
  for (const a of apps) {
    const pkg = String(a?.packageName || '').trim();
    if (!pkg) continue;
    await pool.query(
      `INSERT INTO device_apps (device_id, package_name, app_name, category, version, is_system_critical)
       VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT DO NOTHING`,
      [deviceId, pkg, String(a?.name || pkg), String(a?.category || 'Aplikasi'), String(a?.version || '1.0'), SYSTEM_CRITICAL_PACKAGES.has(pkg)]
    );
  }

  await pool.query(
    `UPDATE pairing_requests SET status = 'approved', issued_device_id = $1, issued_agent_token = $2, emergency_pin_temp = NULL WHERE id = $3`,
    [deviceId, agentToken, pairingId]
  );

  await pool.query(
    `INSERT INTO sessions (id, token_hash, role, label, device_id, ip, expires_at)
     VALUES ($1, $2, 'agent', $3, $4, $5, NOW() + INTERVAL '365 days')`,
    [crypto.randomUUID(), sha256(agentToken), `${rec.device_name} (${rec.model})`, deviceId, req.ip || 'agent']
  );

  const waitWs = pairingWaitSockets.get(pairingId);
  if (waitWs && waitWs.readyState === WebSocket.OPEN) {
    waitWs.send(JSON.stringify({ type: 'pairing:approved', deviceId, agentToken }));
  }

  const device = await getSanitizedDevice(deviceId);
  broadcastToControllers({ type: 'device:paired', device });

  await appendAuditLog({
    actorType: 'controller',
    actorLabel: 'Controller',
    deviceId,
    action: 'PAIRING_APPROVED',
    target: rec.device_name || deviceId,
    status: 'success',
    details: `Approved pairing for ${rec.model}`,
  });

  res.json({ device });
});

app.post('/api/pairing/reject', requireControllerAuth, async (req, res) => {
  const pairingId = String(req.body?.pairingId || '');
  await pool.query(`UPDATE pairing_requests SET status = 'rejected' WHERE id = $1`, [pairingId]);
  const waitWs = pairingWaitSockets.get(pairingId);
  if (waitWs && waitWs.readyState === WebSocket.OPEN) {
    waitWs.send(JSON.stringify({ type: 'pairing:rejected' }));
  }
  res.json({ ok: true });
});

app.post('/api/devices/:id/command', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const action = String(req.body?.action || '');
  const packages: string[] = Array.isArray(req.body?.packages)
    ? req.body.packages.filter((p: unknown): p is string => typeof p === 'string')
    : [];
  const targetPackage = typeof req.body?.packageName === 'string' ? req.body.packageName : '';

  const devCheck = await pool.query(
    `SELECT id, name, volume_level, is_muted, is_device_owner, has_accessibility_permission FROM devices WHERE id = $1 AND revoked = FALSE`,
    [req.params.id]
  );
  if (devCheck.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }
  const devInfo = devCheck.rows[0];
  const ws = agentSockets.get(req.params.id);
  const delivered = Boolean(ws && ws.readyState === WebSocket.OPEN);

  if (action === 'LOCK_APPS') {
    const blocked = packages.filter((p) => SYSTEM_CRITICAL_PACKAGES.has(p));
    if (blocked.length > 0) {
      await appendAuditLog({
        actorType: 'controller',
        actorLabel: sess.label,
        deviceId: req.params.id,
        action: 'LOCK_APPS_BLOCKED',
        target: blocked.join(', '),
        status: 'blocked',
        details: 'Blocked attempt to lock system-critical packages',
      });
      res.status(400).json({ error: `Cannot lock system-critical packages: ${blocked.join(', ')}` });
      return;
    }
    const canEnforce = Boolean(devInfo.is_device_owner || devInfo.has_accessibility_permission);
    const nextStatus = !delivered && !canEnforce ? 'LOCK_FAILED' : 'LOCK_PENDING';
    const nextErr = !delivered && !canEnforce
      ? 'Izin Aksesibilitas belum aktif di HP target. Aktifkan layanan agar penguncian dapat dikonfirmasi.'
      : delivered
      ? 'Menunggu konfirmasi penghalang aktif dari Agen...'
      : 'Perangkat terputus. Akan dikonfirmasi saat Agen terhubung kembali.';
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, lock_status = $1, lock_mode = 'NONE', lock_error = $2, locked_at = NOW(), locked_by = $3
       WHERE device_id = $4 AND package_name = ANY($5::text[]) AND is_system_critical = FALSE`,
      [nextStatus, nextErr, sess.label, req.params.id, packages]
    );
  } else if (action === 'UNLOCK_APPS') {
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, lock_status = 'UNLOCKED', lock_mode = 'NONE', lock_error = NULL, locked_at = NULL, locked_by = NULL
       WHERE device_id = $1 AND package_name = ANY($2::text[])`,
      [req.params.id, packages]
    );
  } else {
    if (action === 'SHUTDOWN_DEVICE') {
      res.status(400).json({ error: 'Matikan perangkat tidak tersedia pada Android non-sistem.' });
      return;
    }
    if (action === 'RESTART_DEVICE' && !devInfo.is_device_owner) {
      res.status(403).json({ error: 'Mulai ulang jarak jauh memerlukan mode Pemilik Perangkat (Device Owner).' });
      return;
    }
    if (!delivered) {
      res.status(409).json({
        error: 'Target device is offline. Connect the Agent before sending live hardware commands.',
      });
      return;
    }
  }

  if (delivered && ws) {
    ws.send(
      JSON.stringify({
        type: 'command:dispatch',
        commandId: crypto.randomUUID(),
        action,
        packages,
        packageName: targetPackage,
        issuedBy: sess.label,
        timestamp: new Date().toISOString(),
      })
    );
  }

  if (action !== 'REQUEST_TELEMETRY') {
    await appendAuditLog({
      actorType: 'controller',
      actorLabel: sess.label,
      deviceId: req.params.id,
      action: action === 'LOCK_APPS' ? 'APPS_LOCK_REQUESTED' : action === 'UNLOCK_APPS' ? 'REMOTE_UNLOCK_APPS' : action,
      target: packages.join(',') || targetPackage || req.params.id,
      status: 'success',
      details: `Delivered=${delivered}`,
    });
  }

  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.json({ device, delivered });
});

app.post('/api/devices/:id/emergency-pin', requireControllerAuth, async (req, res) => {
  const pin = String(req.body?.pin || '').trim();
  if (!/^\d{6,8}$/.test(pin)) {
    res.status(400).json({ error: 'Emergency PIN must be 6-8 numeric digits' });
    return;
  }
  const { salt, hash } = hashScrypt(pin);
  const { pbkdf2Salt, pbkdf2Hash } = hashPinPbkdf2(pin);
  await pool.query(
    `UPDATE devices
     SET emergency_pin_salt = $1, emergency_pin_hash = $2,
         emergency_pin_pbkdf2_salt = $3, emergency_pin_pbkdf2_hash = $4,
         pin_failed_attempts = 0, pin_lockout_until = NULL
     WHERE id = $5`,
    [salt, hash, pbkdf2Salt, pbkdf2Hash, req.params.id]
  );

  const ws = agentSockets.get(req.params.id);
  if (ws && ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify({ type: 'emergency_pin:sync', salt, hash, pbkdf2Salt, pbkdf2Hash }));
  }

  await appendAuditLog({
    actorType: 'controller',
    actorLabel: 'Controller',
    deviceId: req.params.id,
    action: 'EMERGENCY_PIN_UPDATED',
    target: req.params.id,
    status: 'success',
    details: 'Updated Emergency PIN hashes and synced to Agent',
  });

  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.json({ device });
});

app.post('/api/devices/:id/revoke', requireControllerAuth, async (req, res) => {
  await pool.query(`UPDATE devices SET revoked = TRUE WHERE id = $1`, [req.params.id]);
  await pool.query(`UPDATE sessions SET revoked = TRUE WHERE device_id = $1`, [req.params.id]);
  const ws = agentSockets.get(req.params.id);
  if (ws) {
    ws.send(JSON.stringify({ type: 'session:revoked', reason: 'Device revoked by Controller' }));
    ws.close(4003, 'Revoked');
    agentSockets.delete(req.params.id);
  }
  broadcastToControllers({ type: 'device:revoked', deviceId: req.params.id });
  res.json({ ok: true });
});

app.get('/api/sessions', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(`SELECT id, role, label, device_id, ip, last_seen_at, revoked FROM sessions ORDER BY created_at DESC LIMIT 50`);
  res.json({
    sessions: rows.rows.map((s: Record<string, unknown>) => ({
      id: s.id,
      role: s.role,
      label: s.label,
      deviceId: s.device_id,
      ip: s.ip,
      lastSeenAt: s.last_seen_at,
      activeWs: s.role === 'controller'
        ? (controllerSockets.get(String(s.id))?.size ?? 0) > 0
        : Boolean(s.device_id && agentSockets.has(String(s.device_id))),
      revoked: s.revoked,
    })),
  });
});

app.post('/api/sessions/emergency-disconnect', requireControllerAuth, async (_req, res) => {
  for (const [id, ws] of agentSockets.entries()) {
    ws.send(JSON.stringify({ type: 'emergency:disconnect', reason: 'Emergency disconnect by Controller' }));
    ws.close(4009, 'Emergency disconnect');
    agentSockets.delete(id);
  }
  broadcastToControllers({ type: 'devices:all_offline' });
  res.json({ ok: true });
});

app.get('/api/audit-logs', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(`SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 100`);
  res.json({
    logs: rows.rows.map((l: Record<string, unknown>) => ({
      id: l.id,
      timestamp: l.timestamp,
      actorType: l.actor_type,
      actorLabel: l.actor_label,
      deviceId: l.device_id,
      action: l.action,
      target: l.target,
      status: l.status,
      details: l.details,
    })),
  });
});

app.post('/api/agent/verify-emergency-pin', async (req, res) => {
  const auth = req.headers.authorization?.replace('Bearer ', '').trim() || '';
  if (!auth) {
    res.status(401).json({ error: 'Agent bearer token required' });
    return;
  }
  const devRes = await pool.query(`SELECT * FROM devices WHERE agent_token_hash = $1 AND revoked = FALSE`, [sha256(auth)]);
  if (devRes.rowCount === 0) {
    res.status(401).json({ error: 'Unauthorized agent' });
    return;
  }
  const device = devRes.rows[0];
  const packageName = typeof req.body?.packageName === 'string' ? req.body.packageName.trim() : '';

  if (!device.emergency_pin_hash || !device.emergency_pin_salt) {
    res.status(400).json({ error: 'Emergency PIN has not been configured for this device' });
    return;
  }

  if (device.pin_lockout_until && new Date(device.pin_lockout_until).getTime() > Date.now()) {
    res.status(429).json({ error: 'Emergency PIN temporarily locked' });
    return;
  }

  const valid = verifyScrypt(String(req.body?.pin || ''), device.emergency_pin_salt, device.emergency_pin_hash);
  if (!valid) {
    const nextFails = Number(device.pin_failed_attempts || 0) + 1;
    await pool.query(
      `UPDATE devices SET pin_failed_attempts = $1,
       pin_lockout_until = CASE WHEN $1 >= 5 THEN NOW() + INTERVAL '5 minutes' ELSE NULL END
       WHERE id = $2`,
      [nextFails, device.id]
    );
    await appendAuditLog({
      actorType: 'owner_pin',
      actorLabel: `Device Owner (${device.name})`,
      deviceId: device.id,
      action: 'EMERGENCY_PIN_FAILED',
      target: packageName || 'App Locker',
      status: 'denied',
      details: `Failed Owner Emergency PIN attempt (${nextFails}/5)`,
    });
    const updatedDev = await getSanitizedDevice(device.id);
    broadcastToControllers({ type: 'device:updated', device: updatedDev });
    res.status(401).json({ error: 'Incorrect Emergency PIN', remainingAttempts: Math.max(0, 5 - nextFails) });
    return;
  }

  await pool.query(`UPDATE devices SET pin_failed_attempts = 0, pin_lockout_until = NULL WHERE id = $1`, [device.id]);
  if (packageName) {
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, lock_status = 'UNLOCKED', lock_mode = 'NONE', lock_error = NULL, locked_at = NULL, locked_by = NULL WHERE device_id = $1 AND package_name = $2`,
      [device.id, packageName]
    );
  } else {
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, lock_status = 'UNLOCKED', lock_mode = 'NONE', lock_error = NULL, locked_at = NULL, locked_by = NULL WHERE device_id = $1`,
      [device.id]
    );
  }

  await appendAuditLog({
    actorType: 'owner_pin',
    actorLabel: `Device Owner (${device.name})`,
    deviceId: device.id,
    action: 'EMERGENCY_PIN_UNLOCK',
    target: packageName || 'All locked apps',
    status: 'success',
    details: 'Owner Emergency PIN verified; unlocked app access only',
  });

  const updatedDevice = await getSanitizedDevice(device.id);
  broadcastToControllers({ type: 'device:updated', device: updatedDevice });
  res.json({ ok: true, device: updatedDevice });
});

function canReclaimPgLiveSession(existing: PgLiveSession, controllerSessionId: string): boolean {
  if (existing.controllerSessionId === controllerSessionId) return true;
  return (controllerSockets.get(existing.controllerSessionId)?.size ?? 0) === 0;
}

function resumePgLiveSessionForController(
  live: PgLiveSession,
  controllerSessionId: string,
  actorLabel: string
) {
  const prevTimer = pgLiveDisconnectTimers.get(`controller:${live.controllerSessionId}`);
  if (prevTimer) {
    clearTimeout(prevTimer);
    pgLiveDisconnectTimers.delete(`controller:${live.controllerSessionId}`);
  }
  const nextTimer = pgLiveDisconnectTimers.get(`controller:${controllerSessionId}`);
  if (nextTimer) {
    clearTimeout(nextTimer);
    pgLiveDisconnectTimers.delete(`controller:${controllerSessionId}`);
  }

  live.controllerSessionId = controllerSessionId;
  live.actorLabel = actorLabel;
  live.lastControllerSeq = 0;
  live.seenNonces.clear();
  live.controlTimestamps = [];

  const rawControlToken = live.controlApproved ? crypto.randomBytes(24).toString('hex') : null;
  live.controlTokenHash = rawControlToken ? sha256(rawControlToken) : null;

  const ice = buildPgIceConfig(controllerSessionId);
  sendToPgAgent(live.deviceId, {
    type: 'live:approved',
    sessionId: live.sessionId,
    deviceId: live.deviceId,
    screenApproved: true,
    controlApproved: live.controlApproved,
    controlToken: rawControlToken,
    expiresAt: live.expiresAt,
    serverTimeMs: Date.now(),
    resumed: true,
  });
  sendToPgAgent(live.deviceId, {
    type: 'live:renegotiate',
    sessionId: live.sessionId,
    deviceId: live.deviceId,
    controllerSessionId,
    iceServers: ice.iceServers,
    serverTimeMs: Date.now(),
  });
  return { rawControlToken, ice };
}

app.post('/api/devices/:id/reconnect', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const devRes = await pool.query(`SELECT id, name FROM devices WHERE id = $1 AND revoked = FALSE`, [req.params.id]);
  if (devRes.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }
  const devName = String(devRes.rows[0].name || req.params.id);
  const ws = agentSockets.get(req.params.id);
  const isOnline = Boolean(ws && ws.readyState === WebSocket.OPEN);
  const nowIso = new Date().toISOString();

  if (isOnline && ws) {
    pgReconnectRequestedAt.delete(req.params.id);
    ws.send(JSON.stringify({ type: 'agent:reconnect_sync', requestedBy: sess.label, timestamp: nowIso }));
    ws.send(
      JSON.stringify({
        type: 'command:dispatch',
        commandId: crypto.randomUUID(),
        action: 'REQUEST_TELEMETRY',
        packageName: '',
        issuedBy: sess.label,
        timestamp: nowIso,
      })
    );
    const device = await getSanitizedDevice(req.params.id);
    broadcastToControllers({ type: 'device:updated', device });
    res.json({
      ok: true,
      status: 'connected',
      online: true,
      delivered: true,
      device,
      message: `Perangkat ${devName} berhasil dihubungkan kembali.`,
    });
    return;
  }

  pgReconnectRequestedAt.set(req.params.id, nowIso);
  await appendAuditLog({
    actorType: 'controller',
    actorLabel: sess.label,
    deviceId: req.params.id,
    action: 'DEVICE_RECONNECT_REQUESTED',
    target: devName,
    status: 'success',
    details: 'Permintaan hubungkan kembali dicatat; agen akan tersambung otomatis saat sinyal kembali aktif',
  });
  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.json({
    ok: true,
    status: 'awaiting_agent',
    online: false,
    delivered: false,
    device,
    message: `Sinyal ${devName} belum terdeteksi. Agen akan tersambung otomatis begitu perangkat target kembali online tanpa perlu kode pairing.`,
  });
});

app.get('/api/devices/:id/geofences', requireControllerAuth, async (req, res) => {
  const devRes = await pool.query(`SELECT id FROM devices WHERE id = $1 AND revoked = FALSE`, [req.params.id]);
  if (devRes.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }
  const geofences = await getPgDeviceGeofences(req.params.id);
  res.json({ geofences });
});

app.post('/api/devices/:id/geofences', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const devRes = await pool.query(`SELECT id, name, latitude, longitude FROM devices WHERE id = $1 AND revoked = FALSE`, [req.params.id]);
  if (devRes.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }
  const devRow = devRes.rows[0];
  const name = String(req.body?.name || '').trim().slice(0, 80);
  const latitude = Number(req.body?.latitude);
  const longitude = Number(req.body?.longitude);
  const radiusRaw = Number(req.body?.radiusMeters ?? 200);
  if (!name) {
    res.status(400).json({ error: 'Nama zona geofence wajib diisi' });
    return;
  }
  if (!Number.isFinite(latitude) || latitude < -90 || latitude > 90 || !Number.isFinite(longitude) || longitude < -180 || longitude > 180) {
    res.status(400).json({ error: 'Koordinat lintang/bujur tidak valid' });
    return;
  }
  if (!Number.isFinite(radiusRaw) || radiusRaw < 25 || radiusRaw > 100000) {
    res.status(400).json({ error: 'Radius geofence harus antara 25 hingga 100.000 meter' });
    return;
  }

  const radiusMeters = Math.round(radiusRaw);
  const enabled = req.body?.enabled !== false;
  const alertOnEnter = req.body?.alertOnEnter !== false;
  const alertOnExit = req.body?.alertOnExit !== false;
  let initialStatus = 'UNKNOWN';
  if (devRow.latitude !== null && devRow.longitude !== null) {
    const dist = haversineMeters(Number(devRow.latitude), Number(devRow.longitude), latitude, longitude);
    initialStatus = dist <= radiusMeters ? 'INSIDE' : 'OUTSIDE';
  }
  const fenceId = crypto.randomUUID();
  const inserted = await pool.query(
    `INSERT INTO device_geofences (id, device_id, name, latitude, longitude, radius_meters, enabled, alert_on_enter, alert_on_exit, last_status)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10) RETURNING *`,
    [fenceId, req.params.id, name, latitude, longitude, radiusMeters, enabled, alertOnEnter, alertOnExit, initialStatus]
  );
  const fence = mapGeofenceRow(inserted.rows[0]);
  const geofences = await getPgDeviceGeofences(req.params.id);
  sendToPgAgent(req.params.id, { type: 'geofence:sync', geofences });
  await appendAuditLog({
    actorType: 'controller',
    actorLabel: sess.label,
    deviceId: req.params.id,
    action: 'GEOFENCE_CREATED',
    target: `${name} (${radiusMeters}m)`,
    status: 'success',
    details: `Zona Geofence "${name}" ditambahkan di ${latitude.toFixed(5)}, ${longitude.toFixed(5)} radius ${radiusMeters}m`,
  });
  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.status(201).json({ geofence: fence, geofences, device });
});

app.put('/api/devices/:id/geofences/:fenceId', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const existingRes = await pool.query(`SELECT * FROM device_geofences WHERE id = $1 AND device_id = $2`, [req.params.fenceId, req.params.id]);
  if (existingRes.rowCount === 0) {
    res.status(404).json({ error: 'Zona geofence tidak ditemukan' });
    return;
  }
  const cur = existingRes.rows[0];
  const nextName = typeof req.body?.name === 'string' && req.body.name.trim() ? req.body.name.trim().slice(0, 80) : String(cur.name);
  const nextLat = req.body?.latitude !== undefined ? Number(req.body.latitude) : Number(cur.latitude);
  const nextLng = req.body?.longitude !== undefined ? Number(req.body.longitude) : Number(cur.longitude);
  const nextRadius = req.body?.radiusMeters !== undefined ? Number(req.body.radiusMeters) : Number(cur.radius_meters);
  if (!Number.isFinite(nextLat) || nextLat < -90 || nextLat > 90 || !Number.isFinite(nextLng) || nextLng < -180 || nextLng > 180) {
    res.status(400).json({ error: 'Koordinat tidak valid' });
    return;
  }
  if (!Number.isFinite(nextRadius) || nextRadius < 25 || nextRadius > 100000) {
    res.status(400).json({ error: 'Radius geofence harus antara 25 hingga 100.000 meter' });
    return;
  }
  const nextEnabled = typeof req.body?.enabled === 'boolean' ? req.body.enabled : Boolean(cur.enabled);
  const nextEnter = typeof req.body?.alertOnEnter === 'boolean' ? req.body.alertOnEnter : Boolean(cur.alert_on_enter);
  const nextExit = typeof req.body?.alertOnExit === 'boolean' ? req.body.alertOnExit : Boolean(cur.alert_on_exit);
  const devRes = await pool.query(`SELECT latitude, longitude FROM devices WHERE id = $1`, [req.params.id]);
  let nextStatus = String(cur.last_status || 'UNKNOWN');
  if (devRes.rows[0]?.latitude !== null && devRes.rows[0]?.latitude !== undefined) {
    const dist = haversineMeters(Number(devRes.rows[0].latitude), Number(devRes.rows[0].longitude), nextLat, nextLng);
    nextStatus = dist <= Math.round(nextRadius) ? 'INSIDE' : 'OUTSIDE';
  }
  const updatedRowRes = await pool.query(
    `UPDATE device_geofences SET name = $1, latitude = $2, longitude = $3, radius_meters = $4, enabled = $5, alert_on_enter = $6, alert_on_exit = $7, last_status = $8 WHERE id = $9 AND device_id = $10 RETURNING *`,
    [nextName, nextLat, nextLng, Math.round(nextRadius), nextEnabled, nextEnter, nextExit, nextStatus, req.params.fenceId, req.params.id]
  );
  const geofences = await getPgDeviceGeofences(req.params.id);
  sendToPgAgent(req.params.id, { type: 'geofence:sync', geofences });
  await appendAuditLog({
    actorType: 'controller',
    actorLabel: sess.label,
    deviceId: req.params.id,
    action: 'GEOFENCE_UPDATED',
    target: nextName,
    status: 'success',
    details: `Zona "${nextName}" diperbarui (${nextEnabled ? 'Aktif' : 'Nonaktif'}, ${Math.round(nextRadius)}m)`,
  });
  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.json({ geofence: mapGeofenceRow(updatedRowRes.rows[0]), geofences, device });
});

app.delete('/api/devices/:id/geofences/:fenceId', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const del = await pool.query(`DELETE FROM device_geofences WHERE id = $1 AND device_id = $2 RETURNING name`, [req.params.fenceId, req.params.id]);
  if (del.rowCount === 0) {
    res.status(404).json({ error: 'Zona geofence tidak ditemukan' });
    return;
  }
  const geofences = await getPgDeviceGeofences(req.params.id);
  sendToPgAgent(req.params.id, { type: 'geofence:sync', geofences });
  await appendAuditLog({
    actorType: 'controller',
    actorLabel: sess.label,
    deviceId: req.params.id,
    action: 'GEOFENCE_DELETED',
    target: String(del.rows[0].name),
    status: 'success',
    details: `Zona Geofence "${del.rows[0].name}" dihapus`,
  });
  const device = await getSanitizedDevice(req.params.id);
  broadcastToControllers({ type: 'device:updated', device });
  res.json({ ok: true, geofences, device });
});

app.post('/api/agent/heartbeat', async (req, res) => {
  const auth = req.headers.authorization?.replace('Bearer ', '').trim() || '';
  if (!auth) {
    res.status(401).json({ error: 'Agent bearer token required' });
    return;
  }
  const devRes = await pool.query(`SELECT id FROM devices WHERE agent_token_hash = $1 AND revoked = FALSE`, [sha256(auth)]);
  if (devRes.rowCount === 0) {
    res.status(401).json({ error: 'Unauthorized agent' });
    return;
  }
  const devId = String(devRes.rows[0].id);
  await pool.query(`UPDATE devices SET last_seen_at = NOW(), last_heartbeat_at = NOW(), network_available = TRUE WHERE id = $1`, [devId]);
  res.json({
    ok: true,
    reconnectRequested: Boolean(pgReconnectRequestedAt.get(devId)),
    serverSeesOnline: agentSockets.has(devId),
    serverTimeMs: Date.now(),
  });
});

app.get('/api/live/ice-config', requireControllerAuth, (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string } }).controllerSession!;
  res.json(buildPgIceConfig(sess.id));
});

app.post('/api/devices/:id/live/request', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const devRes = await pool.query(`SELECT id, name FROM devices WHERE id = $1 AND revoked = FALSE`, [req.params.id]);
  if (devRes.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }
  const devName = String(devRes.rows[0].name || req.params.id);
  if (!agentSockets.has(req.params.id)) {
    res.status(409).json({ error: 'Target device is offline' });
    return;
  }
  const requestedRemoteControl = Boolean(req.body?.requestRemoteControl || req.body?.requestedRemoteControl);

  for (const existing of pgLiveSessions.values()) {
    if (existing.deviceId === req.params.id && existing.status !== 'STOPPED' && existing.status !== 'REJECTED') {
      if (!canReclaimPgLiveSession(existing, sess.id)) {
        res.status(409).json({ error: 'Perangkat target sedang menjalankan sesi Live Screen dengan pengendali lain.' });
        return;
      }
      if (existing.screenApproved && (!requestedRemoteControl || existing.controlApproved)) {
        const { rawControlToken, ice } = resumePgLiveSessionForController(existing, sess.id, sess.label);
        res.json({
          sessionId: existing.sessionId,
          deviceId: req.params.id,
          deviceName: devName,
          status: existing.status,
          requestedRemoteControl: existing.requestedRemoteControl,
          screenApproved: existing.screenApproved,
          controlApproved: existing.controlApproved,
          ...(rawControlToken ? { controlToken: rawControlToken } : {}),
          resumed: true,
          expiresAt: existing.expiresAt,
          serverTimeMs: Date.now(),
          session: {
            id: existing.sessionId,
            deviceId: req.params.id,
            status: existing.status,
            requestedRemoteControl: existing.requestedRemoteControl,
            screenApproved: existing.screenApproved,
            controlApproved: existing.controlApproved,
            expiresAt: existing.expiresAt,
          },
          iceServers: ice.iceServers,
          hasTurn: ice.hasTurn,
        });
        return;
      }
      pgLiveSessions.delete(existing.sessionId);
      sendToPgAgent(existing.deviceId, { type: 'live:stopped', sessionId: existing.sessionId, deviceId: existing.deviceId, reason: 'Replaced by new Live Screen session' });
    }
  }

  const sessionId = `live_${crypto.randomUUID()}`;
  const expiresAt = 0;
  const ice = buildPgIceConfig(sess.id);
  pgLiveSessions.set(sessionId, {
    sessionId,
    deviceId: req.params.id,
    controllerSessionId: sess.id,
    actorLabel: sess.label,
    requestedRemoteControl,
    screenApproved: false,
    controlApproved: false,
    controlTokenHash: null,
    status: 'WAITING_APPROVAL',
    expiresAt,
    lastControllerSeq: 0,
    seenNonces: new Map(),
    controlTimestamps: [],
    startedAudited: false,
  });
  sendToPgAgent(req.params.id, {
    type: 'live:approval_prompt',
    sessionId,
    deviceId: req.params.id,
    requesterName: sess.label,
    requestedLiveScreen: true,
    requestedRemoteControl,
    expiresAt,
    serverTimeMs: Date.now(),
    iceServers: ice.iceServers,
  });
  res.json({
    sessionId,
    deviceId: req.params.id,
    deviceName: devName,
    status: 'WAITING_APPROVAL',
    requestedRemoteControl,
    screenApproved: false,
    controlApproved: false,
    resumed: false,
    expiresAt,
    serverTimeMs: Date.now(),
    session: {
      id: sessionId,
      deviceId: req.params.id,
      status: 'WAITING_APPROVAL',
      requestedRemoteControl,
      screenApproved: false,
      controlApproved: false,
      expiresAt,
    },
    iceServers: ice.iceServers,
    hasTurn: ice.hasTurn,
  });
});

app.post('/api/live/:sessionId/stop', requireControllerAuth, (req, res) => {
  const live = pgLiveSessions.get(req.params.sessionId);
  if (live) {
    pgLiveSessions.delete(live.sessionId);
    const payload = { type: 'live:stopped', sessionId: live.sessionId, deviceId: live.deviceId, reason: 'Stopped by Controller' };
    sendToPgController(live.controllerSessionId, payload);
    sendToPgAgent(live.deviceId, payload);
  }
  res.json({ ok: true });
});

server.on('upgrade', async (req, socket, head) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  if (url.pathname !== '/ws') {
    socket.destroy();
    return;
  }
  const role = url.searchParams.get('role');
  const token = url.searchParams.get('token') || '';

  if (role === 'controller') {
    const sessRes = await pool.query(
      `SELECT id, label FROM sessions WHERE token_hash = $1 AND role = 'controller' AND revoked = FALSE AND expires_at > NOW()`,
      [sha256(token)]
    );
    if (sessRes.rowCount === 0) {
      socket.destroy();
      return;
    }
    const sessId = String(sessRes.rows[0].id);
    const sessLabel = String(sessRes.rows[0].label || 'Controller');
    wss.handleUpgrade(req, socket, head, async (ws) => {
      const pendingCtrlTimer = pgLiveDisconnectTimers.get(`controller:${sessId}`);
      if (pendingCtrlTimer) {
        clearTimeout(pendingCtrlTimer);
        pgLiveDisconnectTimers.delete(`controller:${sessId}`);
      }
      if (!controllerSockets.has(sessId)) controllerSockets.set(sessId, new Set());
      controllerSockets.get(sessId)!.add(ws);

      const devices = await getAllSanitizedDevices();
      ws.send(JSON.stringify({ type: 'init', devices }));

      for (const live of pgLiveSessions.values()) {
        if (live.screenApproved && agentSockets.has(live.deviceId) && canReclaimPgLiveSession(live, sessId)) {
          const matchedDev = devices.find((d) => d.id === live.deviceId);
          const { rawControlToken, ice } = resumePgLiveSessionForController(live, sessId, sessLabel);
          ws.send(JSON.stringify({
            type: 'live:approved',
            sessionId: live.sessionId,
            deviceId: live.deviceId,
            deviceName: matchedDev?.name ?? live.deviceId,
            screenApproved: true,
            controlApproved: live.controlApproved,
            ...(rawControlToken ? { controlToken: rawControlToken } : {}),
            expiresAt: live.expiresAt,
            serverTimeMs: Date.now(),
            iceServers: ice.iceServers,
            resumed: true,
          }));
        }
      }

      ws.on('message', (raw) => {
        try {
          const msg = JSON.parse(raw.toString()) as Record<string, unknown>;
          const msgType = typeof msg?.type === 'string' ? msg.type : '';
          if (msgType === 'ping') {
            ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
            return;
          }
          if (msgType === 'live:request') {
            const devId = typeof msg.deviceId === 'string' ? msg.deviceId.trim() : '';
            if (!devId || !agentSockets.has(devId)) {
              ws.send(JSON.stringify({ type: 'live:error', deviceId: devId, error: 'Target device is offline' }));
              return;
            }
            const wantControl = Boolean(msg.requestedRemoteControl || msg.requestRemoteControl);
            for (const existing of pgLiveSessions.values()) {
              if (existing.deviceId === devId && existing.status !== 'STOPPED' && existing.status !== 'REJECTED') {
                if (!canReclaimPgLiveSession(existing, sessId)) {
                  ws.send(JSON.stringify({
                    type: 'live:error',
                    deviceId: devId,
                    error: 'Perangkat target sedang menjalankan sesi Live Screen dengan pengendali lain.',
                  }));
                  return;
                }
                if (existing.screenApproved && (!wantControl || existing.controlApproved)) {
                  const { rawControlToken, ice } = resumePgLiveSessionForController(existing, sessId, sessLabel);
                  ws.send(JSON.stringify({
                    type: 'live:requested',
                    sessionId: existing.sessionId,
                    deviceId: devId,
                    status: existing.status,
                    requestedRemoteControl: existing.requestedRemoteControl,
                    screenApproved: existing.screenApproved,
                    controlApproved: existing.controlApproved,
                    ...(rawControlToken ? { controlToken: rawControlToken } : {}),
                    resumed: true,
                    expiresAt: existing.expiresAt,
                    serverTimeMs: Date.now(),
                    iceServers: ice.iceServers,
                    hasTurn: ice.hasTurn,
                  }));
                  return;
                }
                pgLiveSessions.delete(existing.sessionId);
                sendToPgAgent(existing.deviceId, { type: 'live:stopped', sessionId: existing.sessionId, deviceId: existing.deviceId, reason: 'Replaced by new Live Screen session' });
              }
            }
            const sessionId = `live_${crypto.randomUUID()}`;
            const expiresAt = 0;
            const ice = buildPgIceConfig(sessId);
            pgLiveSessions.set(sessionId, {
              sessionId,
              deviceId: devId,
              controllerSessionId: sessId,
              actorLabel: sessLabel,
              requestedRemoteControl: wantControl,
              screenApproved: false,
              controlApproved: false,
              controlTokenHash: null,
              status: 'WAITING_APPROVAL',
              expiresAt,
              lastControllerSeq: 0,
              seenNonces: new Map(),
              controlTimestamps: [],
              startedAudited: false,
            });
            sendToPgAgent(devId, {
              type: 'live:approval_prompt',
              sessionId,
              deviceId: devId,
              requesterName: sessLabel,
              requestedLiveScreen: true,
              requestedRemoteControl: wantControl,
              expiresAt,
              serverTimeMs: Date.now(),
              iceServers: ice.iceServers,
            });
            ws.send(JSON.stringify({
              type: 'live:requested',
              sessionId,
              deviceId: devId,
              status: 'WAITING_APPROVAL',
              requestedRemoteControl: wantControl,
              screenApproved: false,
              controlApproved: false,
              resumed: false,
              expiresAt,
              serverTimeMs: Date.now(),
              iceServers: ice.iceServers,
              hasTurn: ice.hasTurn,
            }));
            return;
          }
          const sid = typeof msg.sessionId === 'string' ? msg.sessionId : '';
          const live = sid ? pgLiveSessions.get(sid) : undefined;
          if (!live || live.controllerSessionId !== sessId) return;
          if (msgType === 'live:stop') {
            pgLiveSessions.delete(sid);
            const payload = { type: 'live:stopped', sessionId: sid, deviceId: live.deviceId, reason: 'Stopped by Controller' };
            sendToPgController(sessId, payload);
            sendToPgAgent(live.deviceId, payload);
          } else if (msgType === 'live:answer' || msgType === 'live:ice' || msgType === 'live:lan_candidates' || msgType === 'live:quality_hint' || msgType === 'live:relay_mode') {
            if (live.screenApproved) sendToPgAgent(live.deviceId, msg);
          } else if (msgType === 'live:control') {
            const cmd = typeof msg.command === 'string' ? msg.command.toUpperCase() : '';
            const tok = typeof msg.controlToken === 'string' ? msg.controlToken : '';
            const seq = typeof msg.seq === 'number' ? msg.seq : -1;
            const nonce = typeof msg.nonce === 'string' ? msg.nonce : '';
            const hashMatches = Boolean(
              live.controlTokenHash &&
              tok &&
              sha256(tok).length === live.controlTokenHash.length &&
              crypto.timingSafeEqual(Buffer.from(sha256(tok)), Buffer.from(live.controlTokenHash))
            );
            if (
              live.controlApproved &&
              hashMatches &&
              (live.expiresAt <= 0 || Date.now() < live.expiresAt) &&
              ALLOWED_PG_CONTROL.has(cmd) &&
              seq > live.lastControllerSeq &&
              nonce &&
              !live.seenNonces.has(nonce)
            ) {
              live.lastControllerSeq = seq;
              live.seenNonces.set(nonce, Date.now());
              sendToPgAgent(live.deviceId, { ...msg, timestamp: Date.now() });
            }
          }
        } catch {
          // ignore invalid JSON
        }
      });

      ws.on('close', () => {
        controllerSockets.get(sessId)?.delete(ws);
        if ((controllerSockets.get(sessId)?.size ?? 0) === 0) {
          const hasLive = Array.from(pgLiveSessions.values()).some((l) => l.controllerSessionId === sessId);
          if (hasLive) {
            const key = `controller:${sessId}`;
            const prev = pgLiveDisconnectTimers.get(key);
            if (prev) clearTimeout(prev);
            const timer = setTimeout(() => {
              pgLiveDisconnectTimers.delete(key);
              if ((controllerSockets.get(sessId)?.size ?? 0) > 0) return;
              for (const [sid, live] of Array.from(pgLiveSessions.entries())) {
                if (live.controllerSessionId === sessId) {
                  pgLiveSessions.delete(sid);
                  sendToPgAgent(live.deviceId, { type: 'live:stopped', sessionId: sid, deviceId: live.deviceId, reason: 'Controller disconnected' });
                }
              }
            }, LIVE_RECONNECT_GRACE_MS);
            timer.unref();
            pgLiveDisconnectTimers.set(key, timer);
          }
        }
      });
    });
    return;
  }

  if (role === 'pairing-wait') {
    const pairingId = url.searchParams.get('pairingId') || '';
    const waitToken = url.searchParams.get('waitToken') || '';
    const recRes = await pool.query(`SELECT * FROM pairing_requests WHERE id = $1 AND wait_token = $2`, [pairingId, waitToken]);
    if (recRes.rowCount === 0) {
      socket.destroy();
      return;
    }
    const rec = recRes.rows[0];
    wss.handleUpgrade(req, socket, head, (ws) => {
      pairingWaitSockets.set(pairingId, ws);
      if (rec.status === 'approved') {
        ws.send(JSON.stringify({ type: 'pairing:approved', deviceId: rec.issued_device_id, agentToken: rec.issued_agent_token }));
      }
      ws.on('close', () => pairingWaitSockets.delete(pairingId));
    });
    return;
  }

  if (role === 'agent') {
    const deviceId = url.searchParams.get('deviceId') || '';
    const devRes = await pool.query(
      `SELECT id, name, emergency_pin_salt, emergency_pin_hash, emergency_pin_pbkdf2_salt, emergency_pin_pbkdf2_hash
       FROM devices WHERE id = $1 AND agent_token_hash = $2 AND revoked = FALSE`,
      [deviceId, sha256(token)]
    );
    if (devRes.rowCount === 0) {
      socket.destroy();
      return;
    }
    const devRow = devRes.rows[0];

    wss.handleUpgrade(req, socket, head, async (ws) => {
      const pendingAgentTimer = pgLiveDisconnectTimers.get(`agent:${deviceId}`);
      if (pendingAgentTimer) {
        clearTimeout(pendingAgentTimer);
        pgLiveDisconnectTimers.delete(`agent:${deviceId}`);
      }
      const existing = agentSockets.get(deviceId);
      agentSockets.set(deviceId, ws);
      if (existing && existing.readyState === WebSocket.OPEN) {
        existing.close(4000, 'Replaced by new connection');
      }
      pgReconnectRequestedAt.delete(deviceId);
      await pool.query(
        `UPDATE devices SET last_seen_at = NOW(), last_connected_at = NOW(), last_heartbeat_at = NOW(), network_available = TRUE WHERE id = $1`,
        [deviceId]
      );

      const lockedRes = await pool.query(
        `SELECT package_name FROM device_apps WHERE device_id = $1 AND is_system_critical = FALSE AND (locked = TRUE OR lock_status IN ('LOCKED_CONFIRMED', 'LOCK_PENDING'))`,
        [deviceId]
      );
      const initialDevice = await getSanitizedDevice(deviceId);

      ws.send(
        JSON.stringify({
          type: 'agent:sync',
          device: initialDevice,
          lockedPackages: lockedRes.rows.map((r: { package_name: string }) => r.package_name),
          geofences: initialDevice?.geofences ?? [],
          emergencyPinSalt: devRow.emergency_pin_salt,
          emergencyPinHash: devRow.emergency_pin_hash,
          emergencyPinPbkdf2Salt: devRow.emergency_pin_pbkdf2_salt ?? null,
          emergencyPinPbkdf2Hash: devRow.emergency_pin_pbkdf2_hash ?? null,
        })
      );

      broadcastToControllers({ type: 'device:updated', device: initialDevice });

      ws.on('message', async (raw) => {
        try {
          const msg = JSON.parse(raw.toString());
          await pool.query(`UPDATE devices SET last_seen_at = NOW(), last_heartbeat_at = NOW() WHERE id = $1`, [deviceId]);

          if (msg?.type === 'ping') {
            ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
            return;
          }

          if (msg?.type === 'device:telemetry') {
            const prevRes = await pool.query(
              `SELECT has_accessibility_permission, is_device_owner, monitoring_history_json, battery_level, storage_used_gb, storage_total_gb, ram_used_mb, ram_total_mb, network_type FROM devices WHERE id = $1`,
              [deviceId]
            );
            const prevRow = prevRes.rows[0] || {};
            const nextHasAccess = typeof msg.hasAccessibilityPermission === 'boolean' ? msg.hasAccessibilityPermission : Boolean(prevRow.has_accessibility_permission);
            const nextIsOwner = typeof msg.isDeviceOwner === 'boolean' ? msg.isDeviceOwner : Boolean(prevRow.is_device_owner);

            const history: Array<Record<string, unknown>> = Array.isArray(prevRow.monitoring_history_json)
              ? [...prevRow.monitoring_history_json]
              : [];
            const bat = typeof msg.batteryLevel === 'number' ? msg.batteryLevel : Number(prevRow.battery_level || 0);
            const sUsed = typeof msg.storageUsedGb === 'number' ? msg.storageUsedGb : Number(prevRow.storage_used_gb || 0);
            const sTotal = typeof msg.storageTotalGb === 'number' ? msg.storageTotalGb : Number(prevRow.storage_total_gb || 1);
            const rUsed = typeof msg.ramUsedMb === 'number' ? msg.ramUsedMb : Number(prevRow.ram_used_mb || 0);
            const rTotal = typeof msg.ramTotalMb === 'number' ? msg.ramTotalMb : Number(prevRow.ram_total_mb || 1);
            const netType = typeof msg.networkType === 'string' ? msg.networkType : String(prevRow.network_type || 'Terhubung');
            const lastPt = history[history.length - 1];
            const lastMs = lastPt
              ? (typeof lastPt.timestamp === 'number' ? lastPt.timestamp : Date.parse(String(lastPt.timestamp || 0)))
              : 0;
            if (!lastPt || Date.now() - lastMs >= 4000 || lastPt.batteryLevel !== bat || lastPt.networkType !== netType) {
              history.push({
                timestamp: Date.now(),
                batteryLevel: bat,
                isCharging: Boolean(msg.isCharging),
                storageUsedGb: sUsed,
                storageTotalGb: sTotal,
                storagePercent: sTotal > 0 ? Math.min(100, Math.round((sUsed / sTotal) * 100)) : 0,
                ramUsedMb: rUsed,
                ramTotalMb: rTotal,
                ramPercent: rTotal > 0 ? Math.min(100, Math.round((rUsed / rTotal) * 100)) : 0,
                online: true,
                networkType: netType,
              });
            }
            const trimmedHistory = history.slice(-60);

            await pool.query(
              `UPDATE devices SET
                manufacturer = COALESCE($1, manufacturer),
                sdk_version = COALESCE($2, sdk_version),
                uptime_ms = COALESCE($3, uptime_ms),
                agent_version = COALESCE($4, agent_version),
                battery_level = COALESCE($5, battery_level),
                is_charging = COALESCE($6, is_charging),
                battery_health = COALESCE($7, battery_health),
                battery_temp_c = COALESCE($8, battery_temp_c),
                charging_source = COALESCE($9, charging_source),
                network_type = COALESCE($10, network_type),
                network_name = COALESCE($11, network_name),
                wifi_connected = COALESCE($12, wifi_connected),
                mobile_data_active = COALESCE($13, mobile_data_active),
                signal_strength_level = COALESCE($14, signal_strength_level),
                network_available = COALESCE($15, network_available),
                storage_used_gb = COALESCE($16, storage_used_gb),
                storage_total_gb = COALESCE($17, storage_total_gb),
                storage_available_gb = COALESCE($18, storage_available_gb),
                ram_total_mb = COALESCE($19, ram_total_mb),
                ram_available_mb = COALESCE($20, ram_available_mb),
                ram_used_mb = COALESCE($21, ram_used_mb),
                flashlight_on = COALESCE($22, flashlight_on),
                volume_level = COALESCE($23, volume_level),
                is_muted = COALESCE($24, is_muted),
                screen_locked = COALESCE($25, screen_locked),
                is_device_owner = COALESCE($26, is_device_owner),
                has_accessibility_permission = COALESCE($27, has_accessibility_permission),
                has_overlay_permission = COALESCE($28, has_overlay_permission),
                has_admin_permission = COALESCE($29, has_admin_permission),
                has_location_permission = COALESCE($30, has_location_permission),
                has_background_location_permission = COALESCE($31, has_background_location_permission),
                gps_enabled = COALESCE($32, gps_enabled),
                app_locker_active = COALESCE($33, app_locker_active),
                enforcement_mode = COALESCE($34, enforcement_mode),
                accessibility_status_reason = COALESCE($35, accessibility_status_reason),
                active_foreground_app = COALESCE($36, active_foreground_app),
                monitoring_history_json = $37::jsonb,
                last_sync_at = NOW()
               WHERE id = $38`,
              [
                typeof msg.manufacturer === 'string' ? msg.manufacturer.slice(0, 80) : null,
                typeof msg.sdkVersion === 'number' ? msg.sdkVersion : null,
                typeof msg.uptimeMs === 'number' ? msg.uptimeMs : null,
                typeof msg.agentVersion === 'string' ? msg.agentVersion.slice(0, 32) : null,
                typeof msg.batteryLevel === 'number' ? msg.batteryLevel : null,
                typeof msg.isCharging === 'boolean' ? msg.isCharging : null,
                typeof msg.batteryHealth === 'string' ? msg.batteryHealth.slice(0, 32) : null,
                typeof msg.batteryTempC === 'number' ? Number(msg.batteryTempC.toFixed(1)) : null,
                typeof msg.chargingSource === 'string' ? msg.chargingSource.slice(0, 24) : null,
                typeof msg.networkType === 'string' ? msg.networkType : null,
                typeof msg.networkName === 'string' ? msg.networkName.slice(0, 80) : null,
                typeof msg.wifiConnected === 'boolean' ? msg.wifiConnected : null,
                typeof msg.mobileDataActive === 'boolean' ? msg.mobileDataActive : null,
                typeof msg.signalStrengthLevel === 'number' ? msg.signalStrengthLevel : null,
                typeof msg.networkAvailable === 'boolean' ? msg.networkAvailable : null,
                typeof msg.storageUsedGb === 'number' ? msg.storageUsedGb : null,
                typeof msg.storageTotalGb === 'number' ? msg.storageTotalGb : null,
                typeof msg.storageAvailableGb === 'number' ? msg.storageAvailableGb : null,
                typeof msg.ramTotalMb === 'number' ? Math.round(msg.ramTotalMb) : null,
                typeof msg.ramAvailableMb === 'number' ? Math.round(msg.ramAvailableMb) : null,
                typeof msg.ramUsedMb === 'number' ? Math.round(msg.ramUsedMb) : null,
                typeof msg.flashlightOn === 'boolean' ? msg.flashlightOn : null,
                typeof msg.volumeLevel === 'number' ? msg.volumeLevel : null,
                typeof msg.isMuted === 'boolean' ? msg.isMuted : null,
                typeof msg.screenLocked === 'boolean' ? msg.screenLocked : null,
                typeof msg.isDeviceOwner === 'boolean' ? msg.isDeviceOwner : null,
                typeof msg.hasAccessibilityPermission === 'boolean' ? msg.hasAccessibilityPermission : null,
                typeof msg.hasOverlayPermission === 'boolean' ? msg.hasOverlayPermission : null,
                typeof msg.hasAdminPermission === 'boolean' ? msg.hasAdminPermission : null,
                typeof msg.hasLocationPermission === 'boolean' ? msg.hasLocationPermission : null,
                typeof msg.hasBackgroundLocationPermission === 'boolean' ? msg.hasBackgroundLocationPermission : null,
                typeof msg.gpsEnabled === 'boolean' ? msg.gpsEnabled : null,
                typeof msg.appLockerActive === 'boolean' ? msg.appLockerActive : null,
                typeof msg.enforcementMode === 'string' ? msg.enforcementMode.slice(0, 32) : null,
                typeof msg.accessibilityStatusReason === 'string' ? msg.accessibilityStatusReason : null,
                typeof msg.activeForegroundApp === 'string' ? msg.activeForegroundApp : null,
                JSON.stringify(trimmedHistory),
                deviceId,
              ]
            );

            const locInfo = parsePgLocation(msg.location, new Date().toISOString());
            if (locInfo) {
              await applyPgLocationAndGeofences(deviceId, String(devRow.name), locInfo);
            }

            if (prevRow.has_accessibility_permission && !nextHasAccess && !nextIsOwner) {
              const revUpd = await pool.query(
                `UPDATE device_apps SET locked = FALSE, lock_status = 'LOCK_FAILED', lock_mode = 'NONE',
                  lock_error = 'Izin Aksesibilitas dicabut di perangkat target'
                 WHERE device_id = $1 AND (locked = TRUE OR lock_status = 'LOCKED_CONFIRMED')
                 RETURNING package_name`,
                [deviceId]
              );
              if ((revUpd.rowCount ?? 0) > 0) {
                await appendAuditLog({
                  actorType: 'agent',
                  actorLabel: devRow.name,
                  deviceId,
                  action: 'ACCESSIBILITY_REVOKED',
                  target: `${revUpd.rowCount} app(s)`,
                  status: 'denied',
                  details: `Izin Aksesibilitas dicabut di ${devRow.name}`,
                });
              }
            }

            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            return;
          }

          if (msg?.type === 'location:update') {
            await pool.query(
              `UPDATE devices SET
                has_location_permission = COALESCE($1, has_location_permission),
                has_background_location_permission = COALESCE($2, has_background_location_permission),
                gps_enabled = COALESCE($3, gps_enabled),
                last_sync_at = NOW()
               WHERE id = $4`,
              [
                typeof msg.hasLocationPermission === 'boolean' ? msg.hasLocationPermission : null,
                typeof msg.hasBackgroundLocationPermission === 'boolean' ? msg.hasBackgroundLocationPermission : null,
                typeof msg.gpsEnabled === 'boolean' ? msg.gpsEnabled : null,
                deviceId,
              ]
            );
            const locInfo = parsePgLocation(msg.location, new Date().toISOString());
            if (locInfo) {
              await applyPgLocationAndGeofences(deviceId, String(devRow.name), locInfo);
            }
            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            return;
          }

          if (msg?.type === 'geofence:event') {
            const fenceId = typeof msg.fenceId === 'string' ? msg.fenceId : '';
            const eventType = msg.eventType === 'ENTER' || msg.eventType === 'EXIT' ? msg.eventType : '';
            if (fenceId && eventType) {
              const fRes = await pool.query(`SELECT * FROM device_geofences WHERE id = $1 AND device_id = $2`, [fenceId, deviceId]);
              if ((fRes.rowCount ?? 0) > 0) {
                const row = fRes.rows[0];
                const targetStatus = eventType === 'ENTER' ? 'INSIDE' : 'OUTSIDE';
                if (row.last_status !== targetStatus) {
                  await pool.query(`UPDATE device_geofences SET last_status = $1, last_triggered_at = NOW() WHERE id = $2`, [targetStatus, row.id]);
                  const lat = Number(msg.latitude ?? row.latitude);
                  const lng = Number(msg.longitude ?? row.longitude);
                  const dist = Number.isFinite(Number(msg.distanceMeters))
                    ? Math.round(Number(msg.distanceMeters))
                    : Math.round(haversineMeters(lat, lng, Number(row.latitude), Number(row.longitude)));
                  const ts = typeof msg.timestamp === 'string' && msg.timestamp ? msg.timestamp : new Date().toISOString();
                  broadcastToControllers({
                    type: 'geofence:alert',
                    deviceId,
                    deviceName: devRow.name,
                    fenceId: row.id,
                    fenceName: row.name,
                    eventType,
                    distanceMeters: dist,
                    latitude: lat,
                    longitude: lng,
                    timestamp: ts,
                  });
                  await appendAuditLog({
                    actorType: 'agent',
                    actorLabel: devRow.name,
                    deviceId,
                    action: eventType === 'ENTER' ? 'GEOFENCE_ENTER' : 'GEOFENCE_EXIT',
                    target: String(row.name),
                    status: 'success',
                    details: `${devRow.name} ${eventType === 'ENTER' ? 'memasuki' : 'keluar dari'} zona "${row.name}" (jarak ${dist} m)`,
                  });
                  const updated = await getSanitizedDevice(deviceId);
                  broadcastToControllers({ type: 'device:updated', device: updated });
                }
              }
            }
            return;
          }

          if (msg?.type === 'app_lock:confirm') {
            const confirmed = Array.isArray(msg.confirmedPackages) ? msg.confirmedPackages.map(String) : [];
            const failed = Array.isArray(msg.failedPackages) ? msg.failedPackages.map(String) : [];
            const lockMode = msg.mode === 'DEVICE_OWNER_SUSPEND'
              ? 'DEVICE_OWNER_SUSPEND'
              : msg.mode === 'ACCESSIBILITY_OVERLAY'
              ? 'ACCESSIBILITY_OVERLAY'
              : 'NONE';
            const errReason = typeof msg.errorReason === 'string' && msg.errorReason.trim()
              ? msg.errorReason.trim()
              : 'Penghalang penguncian gagal diaktifkan di perangkat target';

            if (confirmed.length > 0) {
              await pool.query(
                `UPDATE device_apps SET locked = TRUE, lock_status = 'LOCKED_CONFIRMED', lock_mode = $1, lock_error = NULL
                 WHERE device_id = $2 AND package_name = ANY($3::text[]) AND is_system_critical = FALSE`,
                [lockMode, deviceId, confirmed]
              );
              await appendAuditLog({
                actorType: 'agent',
                actorLabel: devRow.name,
                deviceId,
                action: 'APPS_LOCKED_CONFIRMED',
                target: `${confirmed.length} app(s)`,
                status: 'success',
                details: `Agen mengonfirmasi penghalang aktif (${lockMode}): ${confirmed.join(', ')}`,
              });
            }
            if (failed.length > 0) {
              await pool.query(
                `UPDATE device_apps SET locked = FALSE, lock_status = 'LOCK_FAILED', lock_mode = 'NONE', lock_error = $1
                 WHERE device_id = $2 AND package_name = ANY($3::text[]) AND is_system_critical = FALSE`,
                [errReason, deviceId, failed]
              );
              await appendAuditLog({
                actorType: 'agent',
                actorLabel: devRow.name,
                deviceId,
                action: 'APPS_LOCK_FAILED',
                target: `${failed.length} app(s)`,
                status: 'denied',
                details: `${errReason} (${failed.join(', ')})`,
              });
            }
            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            return;
          }

          if (msg?.type === 'apps:sync' && Array.isArray(msg.apps)) {
            for (const a of msg.apps.slice(0, 120)) {
              const pkg = String(a?.packageName || '').trim();
              if (!pkg) continue;
              const critical = SYSTEM_CRITICAL_PACKAGES.has(pkg);
              await pool.query(
                `INSERT INTO device_apps (device_id, package_name, app_name, category, version, is_system_critical)
                 VALUES ($1, $2, $3, $4, $5, $6)
                 ON CONFLICT (device_id, package_name) DO UPDATE SET
                   app_name = EXCLUDED.app_name,
                   category = EXCLUDED.category,
                   version = EXCLUDED.version,
                   is_system_critical = EXCLUDED.is_system_critical,
                   locked = CASE WHEN EXCLUDED.is_system_critical THEN FALSE ELSE device_apps.locked END,
                   lock_status = CASE WHEN EXCLUDED.is_system_critical THEN 'UNLOCKED' ELSE device_apps.lock_status END`,
                [deviceId, pkg, String(a?.name || pkg).slice(0, 80), String(a?.category || 'Aplikasi').slice(0, 40), String(a?.version || '1.0').slice(0, 24), critical]
              );
            }
            await pool.query(`UPDATE devices SET last_sync_at = NOW() WHERE id = $1`, [deviceId]);
            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            return;
          }

          if (msg?.type === 'agent:offline_unlock_sync') {
            const unlocks = Array.isArray(msg.unlocks) ? msg.unlocks : [];
            const unlockedPkgs: string[] = [];
            for (const item of unlocks) {
              const pkg = typeof item?.packageName === 'string' ? item.packageName.trim() : '';
              if (!pkg || SYSTEM_CRITICAL_PACKAGES.has(pkg)) continue;
              const upd = await pool.query(
                `UPDATE device_apps SET locked = FALSE, lock_status = 'UNLOCKED', lock_mode = 'NONE', lock_error = NULL, locked_at = NULL, locked_by = NULL
                 WHERE device_id = $1 AND package_name = $2 AND (locked = TRUE OR lock_status IN ('LOCKED_CONFIRMED', 'LOCK_PENDING'))
                 RETURNING package_name`,
                [deviceId, pkg]
              );
              if ((upd.rowCount ?? 0) > 0) unlockedPkgs.push(pkg);
            }
            if (unlockedPkgs.length > 0) {
              await appendAuditLog({
                actorType: 'owner_pin',
                actorLabel: `Device Owner (${devRow.name})`,
                deviceId,
                action: 'EMERGENCY_PIN_OFFLINE_UNLOCK',
                target: unlockedPkgs.join(', '),
                status: 'success',
                details: `Synced ${unlockedPkgs.length} offline Emergency PIN unlock(s)`,
              });
            }
            const lockedNowRes = await pool.query(
              `SELECT package_name FROM device_apps WHERE device_id = $1 AND is_system_critical = FALSE AND (locked = TRUE OR lock_status IN ('LOCKED_CONFIRMED', 'LOCK_PENDING'))`,
              [deviceId]
            );
            ws.send(
              JSON.stringify({
                type: 'agent:offline_unlock_ack',
                unlockedPackages: unlockedPkgs,
                lockedPackages: lockedNowRes.rows.map((r: { package_name: string }) => r.package_name),
              })
            );
            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            return;
          }

          if (msg?.type === 'command:result') {
            if (typeof msg.flashlightOn === 'boolean') {
              await pool.query(`UPDATE devices SET flashlight_on = $1 WHERE id = $2`, [msg.flashlightOn, deviceId]);
            }
            if (typeof msg.volumeLevel === 'number') {
              await pool.query(`UPDATE devices SET volume_level = $1 WHERE id = $2`, [msg.volumeLevel, deviceId]);
            }
            if (typeof msg.isMuted === 'boolean') {
              await pool.query(`UPDATE devices SET is_muted = $1 WHERE id = $2`, [msg.isMuted, deviceId]);
            }
            if (typeof msg.screenLocked === 'boolean') {
              await pool.query(`UPDATE devices SET screen_locked = $1 WHERE id = $2`, [msg.screenLocked, deviceId]);
            }
            const updated = await getSanitizedDevice(deviceId);
            broadcastToControllers({ type: 'device:updated', device: updated });
            broadcastToControllers({
              type: 'command:result',
              deviceId,
              action: msg.action,
              success: Boolean(msg.success),
              message: String(msg.message || ''),
            });
            return;
          }

          if (typeof msg?.type === 'string' && msg.type.startsWith('live:')) {
            const sid = typeof msg.sessionId === 'string' ? msg.sessionId : '';
            const live = sid ? pgLiveSessions.get(sid) : undefined;
            if (!live || live.deviceId !== deviceId) return;
            if (msg.type === 'live:approve') {
              const screenApproved = msg.screenApproved === true;
              const controlApproved = screenApproved && live.requestedRemoteControl && msg.controlApproved === true;
              if (!screenApproved) {
                pgLiveSessions.delete(sid);
                sendToPgController(live.controllerSessionId, { type: 'live:rejected', sessionId: sid, deviceId, reason: 'Rejected by device owner' });
                return;
              }
              const tok = controlApproved ? crypto.randomBytes(24).toString('hex') : null;
              live.screenApproved = true;
              live.controlApproved = controlApproved;
              live.controlTokenHash = tok ? sha256(tok) : null;
              live.status = 'APPROVED';
              const payload = { type: 'live:approved', sessionId: sid, deviceId, screenApproved: true, controlApproved, controlToken: tok, expiresAt: live.expiresAt, serverTimeMs: Date.now() };
              sendToPgController(live.controllerSessionId, payload);
              ws.send(JSON.stringify(payload));
            } else if (msg.type === 'live:reject') {
              pgLiveSessions.delete(sid);
              sendToPgController(live.controllerSessionId, { type: 'live:rejected', sessionId: sid, deviceId, reason: String(msg.reason || 'Rejected') });
            } else if (msg.type === 'live:revoke_control') {
              live.controlApproved = false;
              live.controlTokenHash = null;
              sendToPgController(live.controllerSessionId, { type: 'live:control_revoked', sessionId: sid, deviceId, reason: String(msg.reason || 'Revoked') });
            } else if (msg.type === 'live:stop') {
              pgLiveSessions.delete(sid);
              sendToPgController(live.controllerSessionId, { type: 'live:stopped', sessionId: sid, deviceId, reason: String(msg.reason || 'Stopped by Agent') });
            } else if (msg.type === 'live:frame') {
              if (live.screenApproved && typeof msg.data === 'string' && msg.data.length > 0 && msg.data.length <= 500_000) {
                sendToPgController(live.controllerSessionId, { ...msg, deviceId });
              }
            } else if (live.screenApproved) {
              sendToPgController(live.controllerSessionId, { ...msg, deviceId });
            }
          }
        } catch {
          // ignore malformed WS frames
        }
      });

      ws.on('close', async () => {
        if (agentSockets.get(deviceId) === ws) {
          agentSockets.delete(deviceId);
        }
        if (!agentSockets.has(deviceId)) {
          const hasLive = Array.from(pgLiveSessions.values()).some((l) => l.deviceId === deviceId);
          if (hasLive) {
            const key = `agent:${deviceId}`;
            const prev = pgLiveDisconnectTimers.get(key);
            if (prev) clearTimeout(prev);
            const timer = setTimeout(() => {
              pgLiveDisconnectTimers.delete(key);
              if (agentSockets.has(deviceId)) return;
              for (const [sid, live] of Array.from(pgLiveSessions.entries())) {
                if (live.deviceId === deviceId) {
                  pgLiveSessions.delete(sid);
                  sendToPgController(live.controllerSessionId, { type: 'live:stopped', sessionId: sid, deviceId, reason: 'Agent disconnected' });
                }
              }
            }, LIVE_RECONNECT_GRACE_MS);
            timer.unref();
            pgLiveDisconnectTimers.set(key, timer);
          }
          await pool.query(`UPDATE devices SET last_seen_at = NOW(), network_available = FALSE WHERE id = $1`, [deviceId]);
          const updated = await getSanitizedDevice(deviceId);
          broadcastToControllers({ type: 'device:updated', device: updated });
        }
      });
    });
    return;
  }

  socket.destroy();
});

ensurePgLocationSchema().then(() => {
  server.listen(PORT, '0.0.0.0', () => {
    console.log(`NEXUS REMOTE backend running on http://0.0.0.0:${PORT}`);
  });
});
