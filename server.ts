import 'dotenv/config';
import express, { type NextFunction, type Request, type Response } from 'express';
import http from 'http';
import fs from 'fs';
import path from 'path';
import crypto from 'crypto';
import { WebSocketServer, WebSocket } from 'ws';
import QRCode from 'qrcode';
import JSZip from 'jszip';

const PORT = Number(process.env.PORT || process.env.SERVER_PORT || 3000);
const ROOT_DIR = process.cwd();
const STORE_PATH = process.env.NEXUS_STORE_PATH
  ? path.resolve(process.env.NEXUS_STORE_PATH)
  : path.resolve(ROOT_DIR, 'data', 'nexus-store.json');
const DATA_DIR = path.dirname(STORE_PATH);
const NEXUS_PROJECT_DIR = path.resolve(ROOT_DIR, 'NEXUS-REMOTE');

const SYSTEM_CRITICAL_PACKAGES = new Set([
  'android',
  'com.android.systemui',
  'com.android.settings',
  'com.android.phone',
  'com.android.providers.settings',
  'com.android.launcher3',
  'com.nexusremote.agent',
]);

type ConnectionType = 'internet' | 'wifi-local';
type AppLockStatus = 'UNLOCKED' | 'LOCK_PENDING' | 'LOCKED_CONFIRMED' | 'LOCK_FAILED';
type AppLockMode = 'NONE' | 'ACCESSIBILITY_OVERLAY' | 'DEVICE_OWNER_SUSPEND';

interface TargetAppInfo {
  packageName: string;
  name: string;
  category: string;
  version: string;
  isSystemCritical: boolean;
  locked: boolean;
  lockStatus: AppLockStatus;
  lockMode: AppLockMode;
  lockError: string | null;
  desiredLocked?: boolean;
  lockedAt: string | null;
  lockedBy: string | null;
  iconKey: string;
}

interface TelemetryHistoryPoint {
  timestamp: number;
  batteryLevel: number;
  isCharging: boolean;
  storageUsedGb: number;
  storageTotalGb: number;
  storagePercent: number;
  ramUsedMb: number;
  ramTotalMb: number;
  ramPercent: number;
  online: boolean;
  networkType: string;
}

interface DeviceLocationInfo {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  altitude: number | null;
  speedMps: number | null;
  bearing: number | null;
  provider: string | null;
  updatedAt: string;
}

interface LocationHistoryPoint {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  timestamp: string;
}

interface GeofenceZone {
  id: string;
  deviceId: string;
  name: string;
  latitude: number;
  longitude: number;
  radiusMeters: number;
  enabled: boolean;
  alertOnEnter: boolean;
  alertOnExit: boolean;
  lastStatus: 'INSIDE' | 'OUTSIDE' | 'UNKNOWN';
  lastTriggeredAt: string | null;
  createdAt: string;
}

interface StoredDevice {
  id: string;
  name: string;
  model: string;
  manufacturer: string;
  androidVersion: string;
  sdkVersion: number;
  uptimeMs: number;
  agentVersion: string;
  connectionType: ConnectionType;
  batteryLevel: number;
  isCharging: boolean;
  batteryHealth: string;
  batteryTempC: number;
  chargingSource: string;
  networkType: 'Wi-Fi' | '5G' | 'LTE' | 'Seluler' | 'Terhubung' | 'Offline' | 'Terputus';
  networkName: string;
  wifiConnected: boolean;
  mobileDataActive: boolean;
  signalStrengthLevel: number | null;
  networkAvailable: boolean;
  storageUsedGb: number;
  storageTotalGb: number;
  storageAvailableGb: number;
  ramTotalMb: number;
  ramAvailableMb: number;
  ramUsedMb: number;
  flashlightOn: boolean;
  volumeLevel: number;
  isMuted: boolean;
  screenLocked: boolean;
  isDeviceOwner: boolean;
  hasAccessibilityPermission: boolean;
  hasOverlayPermission: boolean;
  hasAdminPermission: boolean;
  hasLocationPermission?: boolean;
  hasBackgroundLocationPermission?: boolean;
  gpsEnabled?: boolean;
  location?: DeviceLocationInfo | null;
  locationHistory?: LocationHistoryPoint[];
  geofences?: GeofenceZone[];
  appLockerActive: boolean;
  enforcementMode: string;
  accessibilityStatusReason: string | null;
  emergencyPinSalt: string | null;
  emergencyPinHash: string | null;
  emergencyPinPbkdf2Salt?: string | null;
  emergencyPinPbkdf2Hash?: string | null;
  pinFailedAttempts: number;
  pinLockoutUntil: number | null;
  activeForegroundApp: string | null;
  lastConnectedAt: string | null;
  lastSyncAt: string | null;
  lastHeartbeatAt: string | null;
  monitoringHistory: TelemetryHistoryPoint[];
  agentTokenHash: string;
  pairedAt: string;
  lastSeenAt: string;
  reconnectRequestedAt?: string | null;
  revoked: boolean;
  ownerUserId?: string | null;
  apps: TargetAppInfo[];
}

interface UserAccount {
  id: string;
  name: string;
  role: 'admin' | 'operator' | 'member';
  salt: string;
  hash: string;
  createdAt: string;
  lastLoginAt: string | null;
  registeredVia?: 'admin' | 'apk';
}

interface StoredSession {
  id: string;
  tokenHash: string;
  role: 'controller' | 'agent';
  label: string;
  userId?: string | null;
  userRole?: 'admin' | 'operator' | 'member' | null;
  deviceId: string | null;
  ip: string;
  createdAt: string;
  lastSeenAt: string;
  expiresAt: string;
  revoked: boolean;
}

interface AuditLogEntry {
  id: string;
  timestamp: string;
  actorType: 'controller' | 'agent' | 'owner_pin' | 'system';
  actorLabel: string;
  deviceId: string | null;
  deviceName: string | null;
  action: string;
  target: string;
  status: 'success' | 'blocked' | 'denied';
  details: string;
}

interface WispbyteExportSnapshot {
  filesHash: string;
  exportedAt: string;
  backendVersion: string;
  fileHashes: Record<string, string>;
  distAssetHashes?: Record<string, string>;
  acknowledgedRemoteHash?: string | null;
  acknowledgedRemoteVersion?: string | null;
}

interface StoreSchema {
  adminAuth: {
    salt: string;
    hash: string;
    createdAt: string;
  } | null;
  users?: UserAccount[];
  devices: StoredDevice[];
  sessions: StoredSession[];
  auditLogs: AuditLogEntry[];
  lastWispbyteExport?: WispbyteExportSnapshot | null;
}

interface PairingRecord {
  id: string;
  pin: string;
  qrPayload: string;
  qrDataUrl: string;
  status: 'waiting_agent' | 'pending_approval' | 'approved' | 'rejected' | 'expired';
  deviceName?: string;
  model?: string;
  manufacturer?: string;
  androidVersion?: string;
  sdkVersion?: number;
  agentVersion?: string;
  connectionType?: ConnectionType;
  isDeviceOwner?: boolean;
  hasAccessibilityPermission?: boolean;
  hasOverlayPermission?: boolean;
  hasAdminPermission?: boolean;
  hasLocationPermission?: boolean;
  hasBackgroundLocationPermission?: boolean;
  gpsEnabled?: boolean;
  apps?: TargetAppInfo[];
  emergencyPin?: string;
  agentWaitToken: string;
  creatorUserId?: string | null;
  issuedDeviceId?: string;
  issuedAgentToken?: string;
  createdAt: string;
  expiresAt: string;
}

function ensureDataDir(): void {
  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true });
  }
}

function loadStore(): StoreSchema {
  ensureDataDir();
  if (!fs.existsSync(STORE_PATH)) {
    const initial: StoreSchema = {
      adminAuth: null,
      users: [],
      devices: [],
      sessions: [],
      auditLogs: [],
    };
    saveStore(initial);
    return initial;
  }
  try {
    const raw = fs.readFileSync(STORE_PATH, 'utf-8');
    const parsed = JSON.parse(raw) as StoreSchema;
    const users: UserAccount[] = Array.isArray(parsed.users) ? parsed.users : [];
    if (users.length === 0 && parsed.adminAuth) {
      users.push({
        id: 'usr_admin_default',
        name: 'Pengendali Utama',
        role: 'admin',
        salt: parsed.adminAuth.salt,
        hash: parsed.adminAuth.hash,
        createdAt: parsed.adminAuth.createdAt,
        lastLoginAt: null,
      });
    }
    return {
      adminAuth: parsed.adminAuth ?? null,
      users,
      devices: Array.isArray(parsed.devices) ? parsed.devices : [],
      sessions: Array.isArray(parsed.sessions) ? parsed.sessions : [],
      auditLogs: Array.isArray(parsed.auditLogs) ? parsed.auditLogs : [],
      lastWispbyteExport: parsed.lastWispbyteExport ?? null,
    };
  } catch {
    return { adminAuth: null, users: [], devices: [], sessions: [], auditLogs: [], lastWispbyteExport: null };
  }
}

function saveStore(data: StoreSchema): void {
  ensureDataDir();
  const tmpPath = `${STORE_PATH}.tmp`;
  fs.writeFileSync(tmpPath, JSON.stringify(data, null, 2), 'utf-8');
  fs.renameSync(tmpPath, STORE_PATH);
}

const store: StoreSchema = loadStore();
const pairingMap = new Map<string, PairingRecord>();
const pairingByPin = new Map<string, string>();
const loginAttempts = new Map<string, { count: number; resetAt: number }>();
const registerAttempts = new Map<string, { count: number; resetAt: number }>();

type LiveScreenStatus =
  | 'WAITING_APPROVAL'
  | 'APPROVED'
  | 'STREAMING'
  | 'RECONNECTING'
  | 'STOPPED'
  | 'REJECTED'
  | 'EXPIRED';

interface LiveScreenSession {
  sessionId: string;
  deviceId: string;
  controllerSessionId: string;
  userId: string | null;
  actorLabel: string;
  requestedLiveScreen: boolean;
  requestedRemoteControl: boolean;
  screenApproved: boolean;
  controlApproved: boolean;
  controlTokenHash: string | null;
  status: LiveScreenStatus;
  connectionMode: 'direct-lan' | 'direct-p2p' | 'turn-relay' | 'ws-relay' | 'unknown';
  qualityTier: 'HIGH' | 'BALANCED' | 'LOW';
  createdAt: number;
  expiresAt: number;
  lastHeartbeatAt: number;
  lastControllerSeq: number;
  seenNonces: Map<string, number>;
  controlTimestamps: number[];
  startedAudited: boolean;
  lastStats: Record<string, unknown> | null;
}

const liveSessions = new Map<string, LiveScreenSession>();
const liveDisconnectTimers = new Map<string, NodeJS.Timeout>();
const LIVE_RECONNECT_GRACE_MS = 10 * 60_000;
const liveRequestAttempts = new Map<string, { count: number; resetAt: number }>();

const ALLOWED_LIVE_CONTROL_COMMANDS = new Set([
  'TAP',
  'DOUBLE_TAP',
  'LONG_PRESS',
  'SWIPE',
  'SCROLL',
  'BACK',
  'HOME',
  'RECENTS',
  'TEXT_INPUT',
]);

const controllerSockets = new Map<string, Set<WebSocket>>();
const agentSockets = new Map<string, WebSocket>();
const pairingWaitSockets = new Map<string, WebSocket>();

function sha256(value: string): string {
  return crypto.createHash('sha256').update(value).digest('hex');
}

function hashSecretScrypt(secret: string, salt?: string): { salt: string; hash: string } {
  const usedSalt = salt ?? crypto.randomBytes(16).toString('hex');
  const derived = crypto.scryptSync(secret, usedSalt, 64).toString('hex');
  return { salt: usedSalt, hash: derived };
}

function verifySecretScrypt(secret: string, salt: string, expectedHash: string): boolean {
  const derived = crypto.scryptSync(secret, salt, 64);
  const expectedBuf = Buffer.from(expectedHash, 'hex');
  if (derived.length !== expectedBuf.length) return false;
  return crypto.timingSafeEqual(derived, expectedBuf);
}

function hashPinForAgentPbkdf2(pin: string): { pbkdf2Salt: string; pbkdf2Hash: string } {
  const saltBytes = crypto.randomBytes(16);
  const derived = crypto.pbkdf2Sync(pin, saltBytes, 120_000, 32, 'sha256');
  return {
    pbkdf2Salt: saltBytes.toString('base64'),
    pbkdf2Hash: derived.toString('base64'),
  };
}

function safeCompareStrings(a: string, b: string): boolean {
  const bufA = crypto.createHash('sha256').update(a).digest();
  const bufB = crypto.createHash('sha256').update(b).digest();
  return crypto.timingSafeEqual(bufA, bufB);
}

const DEFAULT_WEB_ADMIN_PIN = '130708';

function getAdminPasscode(): string {
  return process.env.NEXUS_ADMIN_PASSCODE?.trim() || DEFAULT_WEB_ADMIN_PIN;
}

function isEnvPasscodeConfigured(): boolean {
  return Boolean(getAdminPasscode());
}

const BACKEND_RELEASE_VERSION = '1.2.1';
const DEFAULT_GITHUB_REPO = 'Gunmnggda/NEXUS-REMOTE';
const DEFAULT_REMOTE_MANIFEST_URL =
  `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/latest/version.json`;

interface RemoteBackendManifest {
  versionName: string | null;
  backendVersion: string | null;
  backendBuildHash: string | null;
  backendUpdatedAt: string | null;
  backendChangedFiles: string[];
  backendReleaseNotes: string | null;
}

interface AppReleaseManifestPayload {
  versionCode: number;
  versionName: string;
  controllerUrl: string;
  agentUrl: string;
  changelog: string[];
  releaseNotes: string;
  checkedAt: string;
}

let remoteManifestCache: { fetchedAt: number; data: RemoteBackendManifest | null } | null = null;
let appReleaseManifestCache: { fetchedAt: number; data: AppReleaseManifestPayload | null } | null = null;

function isAllowedRemoteManifestUrl(rawUrl: string): boolean {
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

function extractGithubRepoFromUrl(rawUrl: string): string {
  const m = /github\.com\/([^/]+\/[^/]+)\//i.exec(rawUrl);
  const found = m?.[1]?.trim();
  if (!found || found.toLowerCase() === 'gunxofficial/nexus-remote') {
    return DEFAULT_GITHUB_REPO;
  }
  return found;
}

async function fetchLatestAppReleaseManifest(forceRefresh = false): Promise<AppReleaseManifestPayload | null> {
  const now = Date.now();
  const minInterval = forceRefresh ? 15_000 : 120_000;
  if (appReleaseManifestCache && now - appReleaseManifestCache.fetchedAt < minInterval) {
    return appReleaseManifestCache.data;
  }
  const configuredUrl = process.env.NEXUS_UPDATE_MANIFEST_URL?.trim() || DEFAULT_REMOTE_MANIFEST_URL;
  const repo = extractGithubRepoFromUrl(configuredUrl);
  const manifestUrls = Array.from(
    new Set([
      ...(isAllowedRemoteManifestUrl(configuredUrl) ? [configuredUrl] : []),
      `https://github.com/${repo}/releases/download/latest/version.json`,
      `https://github.com/${repo}/releases/latest/download/version.json`,
    ])
  );

  for (const baseUrl of manifestUrls) {
    if (!isAllowedRemoteManifestUrl(baseUrl)) continue;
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
      if (
        (code > 0 || name) &&
        isAllowedRemoteManifestUrl(controllerUrl) &&
        isAllowedRemoteManifestUrl(agentUrl)
      ) {
        const changelog = Array.isArray(json.changelog)
          ? json.changelog.filter((c): c is string => typeof c === 'string' && c.trim().length > 0).slice(0, 6)
          : [];
        const notes = typeof json.releaseNotes === 'string' ? json.releaseNotes.trim() : '';
        const payload: AppReleaseManifestPayload = {
          versionCode: code > 0 ? code : 101,
          versionName: name || `1.1.${code}`,
          controllerUrl,
          agentUrl,
          changelog,
          releaseNotes: notes || changelog.map((c) => `- ${c}`).join('\n'),
          checkedAt: new Date(now).toISOString(),
        };
        appReleaseManifestCache = { fetchedAt: now, data: payload };
        return payload;
      }
    } catch {
      // fall through to next URL / Releases API
    }
  }

  // Fallback ke GitHub Releases REST API bila version.json belum sinkron / versionCode null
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
      if ((parsedCode > 0 || parsedName) && isAllowedRemoteManifestUrl(controllerUrl) && isAllowedRemoteManifestUrl(agentUrl)) {
        const lines = relBody
          .split(/\r?\n/)
          .map((l) => l.trim().replace(/^[-*•]\s*/, ''))
          .filter((l) => l && !l.startsWith('#') && !l.startsWith('**'))
          .slice(0, 5);
        const payload: AppReleaseManifestPayload = {
          versionCode: parsedCode > 0 ? parsedCode : 101,
          versionName: parsedName || `1.1.${parsedCode}`,
          controllerUrl,
          agentUrl,
          changelog: lines,
          releaseNotes: relBody || lines.map((c) => `- ${c}`).join('\n'),
          checkedAt: new Date(now).toISOString(),
        };
        appReleaseManifestCache = { fetchedAt: now, data: payload };
        return payload;
      }
    }
  } catch {
    // ignore network error
  }

  appReleaseManifestCache = { fetchedAt: now, data: null };
  return null;
}

function collectFilesRecursively(dirPath: string, rootBase: string, out: string[]): void {
  if (!fs.existsSync(dirPath)) return;
  const entries = fs.readdirSync(dirPath, { withFileTypes: true });
  for (const entry of entries) {
    if (
      entry.name === 'node_modules' ||
      entry.name === 'dist' ||
      entry.name === '.wispbyte-dist' ||
      entry.name === '.git'
    ) {
      continue;
    }
    const full = path.join(dirPath, entry.name);
    const rel = path.relative(rootBase, full).replace(/\\/g, '/');
    if (rel === 'assets/aistudio' || rel.startsWith('assets/aistudio/')) continue;
    if (entry.isDirectory()) {
      collectFilesRecursively(full, rootBase, out);
    } else if (entry.isFile()) {
      out.push(rel);
    }
  }
}

function hasNonAistudioPublicAssets(): boolean {
  const pubDir = path.resolve(ROOT_DIR, 'public');
  if (!fs.existsSync(pubDir)) return false;
  const out: string[] = [];
  collectFilesRecursively(pubDir, pubDir, out);
  return out.length > 0;
}

interface DownloadTicketRecord {
  userId: string | null;
  label: string;
  expiresAt: number;
}
const adminDownloadTickets = new Map<string, DownloadTicketRecord>();

function issueAdminDownloadTicket(session: StoredSession): string {
  const now = Date.now();
  for (const [k, v] of adminDownloadTickets.entries()) {
    if (v.expiresAt <= now) adminDownloadTickets.delete(k);
  }
  const ticket = crypto.randomBytes(24).toString('hex');
  adminDownloadTickets.set(ticket, {
    userId: session.userId ?? null,
    label: session.label,
    expiresAt: now + 30 * 60 * 1000,
  });
  return ticket;
}

function resolveAdminDownloadAuth(req: Request): { ok: true; label: string } | { ok: false; status: number; error: string } {
  const bearer = extractBearerToken(req);
  if (bearer) {
    const session = findValidControllerSession(bearer);
    if (!session) return { ok: false, status: 401, error: 'Authentication required' };
    if (session.userRole && session.userRole !== 'admin') {
      return { ok: false, status: 403, error: 'Hanya Admin yang dapat mengunduh arsip atau paket Wispbyte' };
    }
    return { ok: true, label: session.label };
  }
  const dlToken = typeof req.query.dlToken === 'string' ? req.query.dlToken.trim() : '';
  if (dlToken) {
    const rec = adminDownloadTickets.get(dlToken);
    if (!rec || rec.expiresAt <= Date.now()) {
      if (rec) adminDownloadTickets.delete(dlToken);
      return { ok: false, status: 401, error: 'Tiket unduhan kedaluwarsa, silakan segarkan halaman' };
    }
    return { ok: true, label: rec.label };
  }
  return { ok: false, status: 401, error: 'Authentication required' };
}

function sendDownloadError(req: Request, res: Response, status: number, message: string): void {
  const accept = String(req.headers.accept || '');
  if (typeof req.query.dlToken === 'string' && accept.includes('text/html')) {
    const safeMsg = message
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
    res
      .status(status)
      .setHeader('Content-Type', 'text/html; charset=utf-8')
      .send(
        `<!doctype html><html lang="id"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Unduhan NEXUS</title></head><body style="margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0a0a0f;color:#f4f4f5;font-family:system-ui,sans-serif;padding:24px"><div style="max-width:420px;padding:24px;border-radius:20px;background:rgba(255,255,255,0.08);border:1px solid rgba(255,255,255,0.22);text-align:center"><h2 style="margin:0 0 8px;font-size:16px">Tidak Dapat Mengunduh</h2><p style="margin:0 0 18px;font-size:13px;color:#d4d4d8;line-height:1.5">${safeMsg}</p><button onclick="history.back()" style="padding:10px 18px;border-radius:999px;border:1px solid rgba(255,255,255,0.35);background:rgba(255,255,255,0.16);color:#fff;font-size:13px;cursor:pointer">Kembali ke Konsol Admin</button></div></body></html>`
      );
    return;
  }
  res.status(status).json({ error: message });
}

function computeWorkspaceBackendSnapshot(): {
  mode: 'workspace' | 'wispbyte-runtime';
  backendVersion: string;
  filesHash: string;
  fileHashes: Record<string, string>;
  deployedAt: string | null;
} {
  const serverTs = path.resolve(ROOT_DIR, 'server.ts');
  const srcDir = path.resolve(ROOT_DIR, 'src');

  if (fs.existsSync(serverTs) && fs.existsSync(srcDir)) {
    const candidateFiles: string[] = [];
    for (const topFile of ['server.ts', 'package.json', '.env.example', 'index.html', 'vite.config.ts']) {
      if (fs.existsSync(path.resolve(ROOT_DIR, topFile))) {
        candidateFiles.push(topFile);
      }
    }
    collectFilesRecursively(srcDir, ROOT_DIR, candidateFiles);
    candidateFiles.sort();

    const fileHashes: Record<string, string> = {};
    const digest = crypto.createHash('sha256');
    for (const rel of candidateFiles) {
      const abs = path.resolve(ROOT_DIR, rel);
      if (!abs.startsWith(ROOT_DIR + path.sep)) continue;
      const content = fs.readFileSync(abs);
      const h = crypto.createHash('sha256').update(content).digest('hex');
      fileHashes[rel] = h;
      digest.update(`${rel}:${h}\n`);
    }

    return {
      mode: 'workspace',
      backendVersion: BACKEND_RELEASE_VERSION,
      filesHash: digest.digest('hex'),
      fileHashes,
      deployedAt: null,
    };
  }

  // Runtime Wispbyte (index.js + dist/ + wispbyte-build.json)
  const buildMetaPath = path.resolve(ROOT_DIR, 'wispbyte-build.json');
  let deployedHash = '';
  let deployedVersion = BACKEND_RELEASE_VERSION;
  let deployedAt: string | null = null;
  if (fs.existsSync(buildMetaPath)) {
    try {
      const parsed = JSON.parse(fs.readFileSync(buildMetaPath, 'utf-8')) as {
        buildHash?: string;
        backendVersion?: string;
        exportedAt?: string;
      };
      if (typeof parsed.buildHash === 'string') deployedHash = parsed.buildHash;
      if (typeof parsed.backendVersion === 'string') deployedVersion = parsed.backendVersion;
      if (typeof parsed.exportedAt === 'string') deployedAt = parsed.exportedAt;
    } catch {
      // ignore malformed wispbyte-build.json
    }
  }
  if (!deployedHash && fs.existsSync(path.resolve(ROOT_DIR, 'index.js'))) {
    deployedHash = crypto
      .createHash('sha256')
      .update(fs.readFileSync(path.resolve(ROOT_DIR, 'index.js')))
      .digest('hex');
  }
  return {
    mode: 'wispbyte-runtime',
    backendVersion: deployedVersion,
    filesHash: deployedHash || 'unknown',
    fileHashes: {},
    deployedAt,
  };
}

async function fetchRemoteBackendManifest(forceRefresh = false): Promise<RemoteBackendManifest | null> {
  if (process.env.NEXUS_SKIP_VITE === 'true' && !forceRefresh) {
    return null;
  }
  const now = Date.now();
  if (!forceRefresh && remoteManifestCache && now - remoteManifestCache.fetchedAt < 5 * 60 * 1000) {
    return remoteManifestCache.data;
  }
  const manifestUrl = process.env.NEXUS_UPDATE_MANIFEST_URL?.trim() || DEFAULT_REMOTE_MANIFEST_URL;
  if (!isAllowedRemoteManifestUrl(manifestUrl)) {
    return null;
  }
  try {
    const res = await fetch(`${manifestUrl}?t=${now}`, {
      headers: { Accept: 'application/json' },
      signal: AbortSignal.timeout(3500),
    });
    if (!res.ok) {
      remoteManifestCache = { fetchedAt: now, data: null };
      return null;
    }
    const json = (await res.json()) as Record<string, unknown>;
    const parsed: RemoteBackendManifest = {
      versionName: typeof json.versionName === 'string' ? json.versionName : null,
      backendVersion: typeof json.backendVersion === 'string' ? json.backendVersion : null,
      backendBuildHash: typeof json.backendBuildHash === 'string' ? json.backendBuildHash : null,
      backendUpdatedAt: typeof json.backendUpdatedAt === 'string' ? json.backendUpdatedAt : null,
      backendChangedFiles: Array.isArray(json.backendChangedFiles)
        ? json.backendChangedFiles.filter((f): f is string => typeof f === 'string').slice(0, 25)
        : [],
      backendReleaseNotes: typeof json.backendReleaseNotes === 'string' ? json.backendReleaseNotes : null,
    };
    remoteManifestCache = { fetchedAt: now, data: parsed };
    return parsed;
  } catch {
    remoteManifestCache = { fetchedAt: now, data: null };
    return null;
  }
}

async function buildBackendUpdateStatus(forceRefresh = false) {
  const snapshot = computeWorkspaceBackendSnapshot();
  const remote = await fetchRemoteBackendManifest(forceRefresh);
  const lastExport = store.lastWispbyteExport ?? null;

  let needsUpdate = false;
  let reason: 'local_changes' | 'never_exported' | 'remote_release' | 'up_to_date' = 'up_to_date';
  let changedFiles: string[] = [];
  let message = 'Semua file backend & website sudah sinkron dengan paket deploy Wispbyte terbaru.';

  if (snapshot.mode === 'workspace') {
    if (!lastExport) {
      needsUpdate = true;
      reason = 'never_exported';
      changedFiles = Object.keys(snapshot.fileHashes);
      message =
        `Paket Wispbyte v${snapshot.backendVersion} siap diunduh lengkap (index.js, dist/, package.json). Setelah selesai, pembaruan berikutnya otomatis hanya mengunduh file yang berubah saja.`;
    } else if (lastExport.filesHash !== snapshot.filesHash) {
      needsUpdate = true;
      reason = 'local_changes';
      const prevHashes = lastExport.fileHashes || {};
      const allKeys = new Set([...Object.keys(snapshot.fileHashes), ...Object.keys(prevHashes)]);
      changedFiles = Array.from(allKeys)
        .filter((k) => snapshot.fileHashes[k] !== prevHashes[k])
        .sort();
      message = `Ada ${changedFiles.length} file backend/website yang diperbarui sejak unduhan ZIP Wispbyte terakhir.`;
    }
  } else if (remote?.backendBuildHash && snapshot.filesHash !== 'unknown') {
    const deployedMs = snapshot.deployedAt ? Date.parse(snapshot.deployedAt) : 0;
    const remoteUpdatedMs = remote.backendUpdatedAt ? Date.parse(remote.backendUpdatedAt) : 0;
    const ackedByHash =
      Boolean(lastExport?.acknowledgedRemoteHash && lastExport.acknowledgedRemoteHash === remote.backendBuildHash);
    const ackedByCurrentSnapshot =
      Boolean(
        lastExport &&
          lastExport.filesHash === snapshot.filesHash &&
          (!remoteUpdatedMs || Date.parse(lastExport.exportedAt) >= remoteUpdatedMs)
      );
    const builtAfterRemoteRelease =
      Boolean(deployedMs && remoteUpdatedMs && deployedMs >= remoteUpdatedMs);

    if (
      remote.backendBuildHash !== snapshot.filesHash &&
      !ackedByHash &&
      !ackedByCurrentSnapshot &&
      !builtAfterRemoteRelease
    ) {
      needsUpdate = true;
      reason = 'remote_release';
      changedFiles =
        remote.backendChangedFiles.length > 0
          ? remote.backendChangedFiles
          : ['server.ts', 'src/'];
      message =
        remote.backendReleaseNotes ||
        `Versi backend baru (${remote.backendVersion || remote.versionName || 'terbaru'}) tersedia di repositori. Unggah ulang ZIP Wispbyte terbaru.`;
    }
  }

  const wispbyteArtifactsToReplace = needsUpdate
    ? [
        ...(changedFiles.some((f) => f === 'server.ts') ? ['index.js'] : []),
        ...(changedFiles.some((f) => f.startsWith('src/') || f === 'index.html' || f === 'vite.config.ts') ? ['dist/'] : []),
        ...(changedFiles.some((f) => f === 'package.json') ? ['package.json'] : []),
        ...(changedFiles.some((f) => f === '.env.example') ? ['.env.example'] : []),
      ]
    : [];

  return {
    mode: snapshot.mode,
    needsUpdate,
    reason,
    message,
    currentVersion: snapshot.backendVersion,
    currentHash: snapshot.filesHash.slice(0, 12),
    lastExportedAt: lastExport?.exportedAt ?? snapshot.deployedAt ?? null,
    changedFiles,
    wispbyteArtifactsToReplace:
      wispbyteArtifactsToReplace.length > 0
        ? wispbyteArtifactsToReplace
        : needsUpdate
          ? ['index.js']
          : [],
    remoteVersion: remote?.backendVersion ?? remote?.versionName ?? null,
    remoteUpdatedAt: remote?.backendUpdatedAt ?? null,
    remoteNotes: remote?.backendReleaseNotes ?? null,
    checkedAt: new Date().toISOString(),
  };
}

function appendAudit(entry: Omit<AuditLogEntry, 'id' | 'timestamp'>, ownerUserIdOverride?: string | null): AuditLogEntry {
  const full: AuditLogEntry = {
    id: crypto.randomUUID(),
    timestamp: new Date().toISOString(),
    ...entry,
  };
  store.auditLogs.unshift(full);
  if (store.auditLogs.length > 300) {
    store.auditLogs = store.auditLogs.slice(0, 300);
  }
  saveStore(store);
  let ownerFilter: string | null | undefined = ownerUserIdOverride;
  if (ownerFilter === undefined && entry.deviceId) {
    const dev = store.devices.find((d) => d.id === entry.deviceId);
    ownerFilter = dev?.ownerUserId ?? null;
  } else if (ownerFilter === undefined && !entry.deviceId) {
    ownerFilter = '__ADMIN_OR_OPERATOR__';
  }
  broadcastToControllers({ type: 'audit:new', entry: full }, ownerFilter);
  return full;
}

function normalizeAppItem(appItem: TargetAppInfo): TargetAppInfo {
  const status: AppLockStatus = appItem.isSystemCritical
    ? 'UNLOCKED'
    : appItem.lockStatus || (appItem.locked ? 'LOCKED_CONFIRMED' : 'UNLOCKED');
  return {
    ...appItem,
    locked: !appItem.isSystemCritical && status === 'LOCKED_CONFIRMED',
    lockStatus: status,
    lockMode: appItem.lockMode || 'NONE',
    lockError: appItem.lockError ?? null,
    desiredLocked: appItem.isSystemCritical
      ? false
      : appItem.desiredLocked ?? (status === 'LOCK_PENDING' || status === 'LOCKED_CONFIRMED' || appItem.locked),
  };
}

function sanitizeDeviceForClient(device: StoredDevice) {
  const normalizedApps = (device.apps || []).map(normalizeAppItem);
  const ownerUser = device.ownerUserId
    ? store.users?.find((u) => u.id === device.ownerUserId)
    : null;
  return {
    id: device.id,
    name: device.name,
    model: device.model,
    manufacturer: device.manufacturer || '',
    ownerUserId: device.ownerUserId ?? null,
    ownerName: ownerUser?.name ?? (device.ownerUserId ? 'Pengguna' : 'Admin Utama'),
    androidVersion: device.androidVersion,
    sdkVersion: Number(device.sdkVersion || 35),
    uptimeMs: Number(device.uptimeMs || 0),
    agentVersion: device.agentVersion || '1.0.0',
    online: agentSockets.has(device.id) && !device.revoked,
    connectionType: device.connectionType,
    batteryLevel: device.batteryLevel,
    isCharging: device.isCharging,
    batteryHealth: device.batteryHealth || 'Baik',
    batteryTempC: Number(device.batteryTempC ?? 30.0),
    chargingSource: device.chargingSource || (device.isCharging ? 'AC / USB' : 'Tidak Mengisi'),
    networkType: device.networkType,
    networkName: device.networkName,
    wifiConnected: Boolean(device.wifiConnected ?? device.networkType === 'Wi-Fi'),
    mobileDataActive: Boolean(device.mobileDataActive),
    signalStrengthLevel: typeof device.signalStrengthLevel === 'number' ? device.signalStrengthLevel : null,
    networkAvailable: Boolean(device.networkAvailable ?? (agentSockets.has(device.id) && !device.revoked)),
    storageUsedGb: device.storageUsedGb,
    storageTotalGb: device.storageTotalGb,
    storageAvailableGb:
      typeof device.storageAvailableGb === 'number'
        ? device.storageAvailableGb
        : Number(Math.max(0, (device.storageTotalGb || 0) - (device.storageUsedGb || 0)).toFixed(1)),
    ramTotalMb: Number(device.ramTotalMb || 0),
    ramAvailableMb: Number(device.ramAvailableMb || 0),
    ramUsedMb: Number(device.ramUsedMb || 0),
    flashlightOn: device.flashlightOn,
    volumeLevel: device.volumeLevel,
    isMuted: device.isMuted,
    screenLocked: device.screenLocked,
    isDeviceOwner: device.isDeviceOwner,
    hasAccessibilityPermission: device.hasAccessibilityPermission,
    hasOverlayPermission: device.hasOverlayPermission,
    hasAdminPermission: Boolean(device.hasAdminPermission),
    hasLocationPermission: Boolean(device.hasLocationPermission),
    hasBackgroundLocationPermission: Boolean(device.hasBackgroundLocationPermission),
    gpsEnabled: Boolean(device.gpsEnabled),
    location: device.location ?? null,
    locationHistory: Array.isArray(device.locationHistory) ? device.locationHistory : [],
    geofences: Array.isArray(device.geofences) ? device.geofences : [],
    appLockerActive: Boolean(
      device.appLockerActive ?? (device.isDeviceOwner || device.hasAccessibilityPermission)
    ),
    enforcementMode:
      device.enforcementMode ||
      (device.isDeviceOwner
        ? 'DEVICE_OWNER_SUSPEND'
        : device.hasAccessibilityPermission
        ? 'ACCESSIBILITY_OVERLAY'
        : 'NONE'),
    accessibilityStatusReason: device.accessibilityStatusReason ?? null,
    emergencyPinConfigured: Boolean(device.emergencyPinHash && device.emergencyPinSalt),
    pinFailedAttempts: device.pinFailedAttempts,
    pinLockoutUntil: device.pinLockoutUntil,
    activeForegroundApp: device.activeForegroundApp,
    lastConnectedAt: device.lastConnectedAt ?? device.lastSeenAt,
    lastSyncAt: device.lastSyncAt ?? device.lastSeenAt,
    lastHeartbeatAt: device.lastHeartbeatAt ?? device.lastSeenAt,
    monitoringHistory: Array.isArray(device.monitoringHistory) ? device.monitoringHistory : [],
    pairedAt: device.pairedAt,
    lastSeenAt: device.lastSeenAt,
    reconnectRequestedAt: device.reconnectRequestedAt ?? null,
    apps: normalizedApps,
  };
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

function parseValidLocationPayload(raw: unknown, fallbackIso: string): DeviceLocationInfo | null {
  if (!raw || typeof raw !== 'object') return null;
  const loc = raw as Record<string, unknown>;
  const lat = Number(loc.latitude);
  const lng = Number(loc.longitude);
  if (!Number.isFinite(lat) || lat < -90 || lat > 90 || !Number.isFinite(lng) || lng < -180 || lng > 180) {
    return null;
  }
  const accuracy = typeof loc.accuracyMeters === 'number' && Number.isFinite(loc.accuracyMeters) ? loc.accuracyMeters : null;
  const altitude = typeof loc.altitude === 'number' && Number.isFinite(loc.altitude) ? loc.altitude : null;
  const speed = typeof loc.speedMps === 'number' && Number.isFinite(loc.speedMps) ? loc.speedMps : null;
  const bearing = typeof loc.bearing === 'number' && Number.isFinite(loc.bearing) ? loc.bearing : null;
  const provider = typeof loc.provider === 'string' && loc.provider.trim() ? loc.provider.trim().slice(0, 32) : 'gps';
  const updatedAt = typeof loc.updatedAt === 'string' && loc.updatedAt.trim() ? loc.updatedAt.trim() : fallbackIso;
  return { latitude: lat, longitude: lng, accuracyMeters: accuracy, altitude, speedMps: speed, bearing, provider, updatedAt };
}

function applyLocationAndEvaluateGeofences(
  device: StoredDevice,
  loc: DeviceLocationInfo,
  emitAlerts = true
): void {
  device.location = loc;
  if (!Array.isArray(device.locationHistory)) device.locationHistory = [];
  const lastHist = device.locationHistory[device.locationHistory.length - 1];
  const distFromLast = lastHist
    ? haversineMeters(lastHist.latitude, lastHist.longitude, loc.latitude, loc.longitude)
    : Infinity;
  const elapsedMs = lastHist ? Math.abs(Date.parse(loc.updatedAt) - Date.parse(lastHist.timestamp)) : Infinity;
  if (!lastHist || distFromLast >= 12 || elapsedMs >= 30_000) {
    device.locationHistory.push({
      latitude: loc.latitude,
      longitude: loc.longitude,
      accuracyMeters: loc.accuracyMeters,
      timestamp: loc.updatedAt,
    });
    if (device.locationHistory.length > 30) {
      device.locationHistory = device.locationHistory.slice(-30);
    }
  }

  if (!Array.isArray(device.geofences) || device.geofences.length === 0) return;
  for (const fence of device.geofences) {
    if (!fence.enabled) continue;
    const dist = haversineMeters(loc.latitude, loc.longitude, fence.latitude, fence.longitude);
    const nextStatus: 'INSIDE' | 'OUTSIDE' = dist <= fence.radiusMeters ? 'INSIDE' : 'OUTSIDE';
    const prevStatus = fence.lastStatus;
    fence.lastStatus = nextStatus;

    if (emitAlerts && prevStatus !== 'UNKNOWN' && prevStatus !== nextStatus) {
      const eventType = nextStatus === 'INSIDE' ? 'ENTER' : 'EXIT';
      const shouldAlert = (eventType === 'ENTER' && fence.alertOnEnter) || (eventType === 'EXIT' && fence.alertOnExit);
      if (shouldAlert) {
        fence.lastTriggeredAt = loc.updatedAt;
        const alertPayload = {
          type: 'geofence:alert',
          deviceId: device.id,
          deviceName: device.name,
          fenceId: fence.id,
          fenceName: fence.name,
          eventType,
          distanceMeters: Math.round(dist),
          latitude: loc.latitude,
          longitude: loc.longitude,
          timestamp: loc.updatedAt,
        };
        broadcastToControllers(alertPayload, device.ownerUserId);
        appendAudit({
          actorType: 'agent',
          actorLabel: device.name,
          deviceId: device.id,
          deviceName: device.name,
          action: eventType === 'ENTER' ? 'GEOFENCE_ENTER' : 'GEOFENCE_EXIT',
          target: fence.name,
          status: 'success',
          details: `${device.name} ${eventType === 'ENTER' ? 'memasuki' : 'keluar dari'} zona "${fence.name}" (jarak ${Math.round(dist)} m)`,
        });
      }
    }
  }
}

function canUserAccessDevice(
  session: { userId?: string | null; userRole?: string | null } | null | undefined,
  device: { ownerUserId?: string | null }
): boolean {
  if (!session) return true;
  if (!session.userRole || session.userRole === 'admin' || session.userRole === 'operator') return true;
  if (session.userRole === 'member') {
    return Boolean(session.userId && device.ownerUserId === session.userId);
  }
  return true;
}

function broadcastToControllers(payload: unknown, ownerUserIdFilter?: string | null): void {
  const msg = JSON.stringify(payload);
  for (const [sessionId, sockets] of controllerSockets.entries()) {
    if (ownerUserIdFilter !== undefined) {
      const sess = store.sessions.find((s) => s.id === sessionId);
      if (sess?.userRole === 'member' && sess.userId !== ownerUserIdFilter) {
        continue;
      }
    }
    for (const ws of sockets) {
      if (ws.readyState === WebSocket.OPEN) {
        ws.send(msg);
      }
    }
  }
}

function sendToAgent(deviceId: string, payload: unknown): boolean {
  const ws = agentSockets.get(deviceId);
  if (ws && ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify(payload));
    return true;
  }
  return false;
}

function sendToControllerSession(controllerSessionId: string, payload: unknown): boolean {
  const sockets = controllerSockets.get(controllerSessionId);
  if (!sockets || sockets.size === 0) return false;
  const raw = JSON.stringify(payload);
  let sent = false;
  for (const ws of sockets) {
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(raw);
      sent = true;
    }
  }
  return sent;
}

function buildIceServerConfig(subjectTag: string): {
  iceServers: Array<Record<string, unknown>>;
  hasTurn: boolean;
  ttlSeconds: number;
  generatedAt: string;
} {
  const rawJson = process.env.NEXUS_ICE_SERVERS_JSON?.trim();
  if (rawJson) {
    try {
      const parsed = JSON.parse(rawJson);
      if (Array.isArray(parsed) && parsed.length > 0) {
        const hasTurn = parsed.some((entry) => {
          const urls = Array.isArray(entry?.urls) ? entry.urls : [entry?.urls];
          return urls.some((u: unknown) => typeof u === 'string' && /^turns?:/i.test(u));
        });
        return {
          iceServers: parsed,
          hasTurn,
          ttlSeconds: 3600,
          generatedAt: new Date().toISOString(),
        };
      }
    } catch {
      // Fallback to STUN/TURN URL variables if JSON override is invalid
    }
  }

  const stunEnv = process.env.NEXUS_STUN_URLS?.trim();
  const stunUrls = (stunEnv || 'stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302,stun:stun.cloudflare.com:3478')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);

  const iceServers: Array<Record<string, unknown>> = [];
  if (stunUrls.length > 0) {
    iceServers.push({ urls: stunUrls });
  }

  const turnUrlsRaw = (process.env.NEXUS_TURN_URLS || process.env.NEXUS_TURN_URL || '').trim();
  const turnUrls = turnUrlsRaw
    .split(',')
    .map((s) => s.trim())
    .filter((u) => /^turns?:/i.test(u));

  const ttlSeconds = 3600;
  let hasTurn = false;
  if (turnUrls.length > 0) {
    const sharedSecret = process.env.NEXUS_TURN_SHARED_SECRET?.trim();
    const staticUser = process.env.NEXUS_TURN_USERNAME?.trim();
    const staticCred = process.env.NEXUS_TURN_CREDENTIAL?.trim();

    if (sharedSecret) {
      const expiryEpoch = Math.floor(Date.now() / 1000) + ttlSeconds;
      const cleanTag = subjectTag.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 20) || 'nexus';
      const username = `${expiryEpoch}:${cleanTag}`;
      const credential = crypto.createHmac('sha1', sharedSecret).update(username).digest('base64');
      iceServers.push({ urls: turnUrls, username, credential });
      hasTurn = true;
    } else if (staticUser && staticCred) {
      iceServers.push({ urls: turnUrls, username: staticUser, credential: staticCred });
      hasTurn = true;
    } else {
      iceServers.push({ urls: turnUrls });
      hasTurn = true;
    }
  }

  return {
    iceServers,
    hasTurn,
    ttlSeconds,
    generatedAt: new Date().toISOString(),
  };
}

function stopLiveSession(
  sessionId: string,
  reason: string,
  actorType: 'controller' | 'agent' | 'system',
  actorLabel: string
): LiveScreenSession | null {
  const live = liveSessions.get(sessionId);
  if (!live) return null;
  live.status = 'STOPPED';
  live.controlApproved = false;
  live.controlTokenHash = null;
  liveSessions.delete(sessionId);

  const dev = store.devices.find((d) => d.id === live.deviceId);
  const payload = {
    type: 'live:stopped',
    sessionId: live.sessionId,
    deviceId: live.deviceId,
    reason,
    stoppedBy: actorLabel,
  };
  sendToControllerSession(live.controllerSessionId, payload);
  sendToAgent(live.deviceId, payload);

  appendAudit({
    actorType,
    actorLabel,
    deviceId: live.deviceId,
    deviceName: dev?.name ?? live.deviceId,
    action: 'LIVE_SCREEN_STOPPED',
    target: dev?.name ?? live.deviceId,
    status: 'success',
    details: reason,
  });

  return live;
}

function canReclaimLiveSession(
  existing: LiveScreenSession,
  controllerSession: StoredSession,
  device: StoredDevice
): boolean {
  if (existing.controllerSessionId === controllerSession.id) return true;
  if (controllerSession.userId && existing.userId === controllerSession.userId) return true;
  if (!controllerSession.userId && !existing.userId && (!controllerSession.userRole || controllerSession.userRole === 'admin')) {
    return true;
  }
  const prevOnlineSockets = controllerSockets.get(existing.controllerSessionId)?.size ?? 0;
  if (prevOnlineSockets === 0 && canUserAccessDevice(controllerSession, device)) {
    return true;
  }
  return false;
}

function resumeApprovedLiveSessionForController(
  live: LiveScreenSession,
  controllerSession: StoredSession,
  device: StoredDevice
): {
  rawControlToken: string | null;
  iceConfig: ReturnType<typeof buildIceServerConfig>;
} {
  const prevTimerKey = `controller:${live.controllerSessionId}`;
  const prevTimer = liveDisconnectTimers.get(prevTimerKey);
  if (prevTimer) {
    clearTimeout(prevTimer);
    liveDisconnectTimers.delete(prevTimerKey);
  }
  const newTimerKey = `controller:${controllerSession.id}`;
  const newTimer = liveDisconnectTimers.get(newTimerKey);
  if (newTimer) {
    clearTimeout(newTimer);
    liveDisconnectTimers.delete(newTimerKey);
  }

  live.controllerSessionId = controllerSession.id;
  live.actorLabel = controllerSession.label;
  if (controllerSession.userId) {
    live.userId = controllerSession.userId;
  }
  live.lastHeartbeatAt = Date.now();
  live.lastControllerSeq = 0;
  live.seenNonces.clear();
  live.controlTimestamps = [];

  const rawControlToken = live.controlApproved ? crypto.randomBytes(24).toString('hex') : null;
  live.controlTokenHash = rawControlToken ? sha256(rawControlToken) : null;

  const iceConfig = buildIceServerConfig(controllerSession.id);
  sendToAgent(device.id, {
    type: 'live:approved',
    sessionId: live.sessionId,
    deviceId: device.id,
    screenApproved: true,
    controlApproved: live.controlApproved,
    controlToken: rawControlToken,
    expiresAt: live.expiresAt,
    serverTimeMs: Date.now(),
    resumed: true,
  });
  sendToAgent(device.id, {
    type: 'live:renegotiate',
    sessionId: live.sessionId,
    deviceId: device.id,
    controllerSessionId: controllerSession.id,
    iceServers: iceConfig.iceServers,
    serverTimeMs: Date.now(),
  });

  return { rawControlToken, iceConfig };
}

function createOrInitiateLiveSession(
  controllerSession: StoredSession,
  device: StoredDevice,
  requestedRemoteControl: boolean
): {
  ok: true;
  live: LiveScreenSession;
  iceConfig: ReturnType<typeof buildIceServerConfig>;
  resumed?: boolean;
  controlToken?: string | null;
} | { ok: false; status: number; error: string } {
  const rateKey = `${controllerSession.id}:${device.id}`;
  const now = Date.now();
  const rate = liveRequestAttempts.get(rateKey);
  if (rate && rate.resetAt > now && rate.count >= 12) {
    return {
      ok: false,
      status: 429,
      error: 'Terlalu banyak permintaan Live Screen dalam 1 menit. Tunggu sebentar sebelum mencoba lagi.',
    };
  }
  liveRequestAttempts.set(rateKey, {
    count: rate && rate.resetAt > now ? rate.count + 1 : 1,
    resetAt: rate && rate.resetAt > now ? rate.resetAt : now + 60_000,
  });

  if (!agentSockets.has(device.id)) {
    return {
      ok: false,
      status: 409,
      error: 'Perangkat target sedang terputus. Pastikan NEXUS Agen aktif sebelum memulai Live Screen.',
    };
  }

  for (const existing of liveSessions.values()) {
    if (existing.deviceId === device.id && existing.status !== 'STOPPED' && existing.status !== 'REJECTED') {
      if (!canReclaimLiveSession(existing, controllerSession, device)) {
        return {
          ok: false,
          status: 409,
          error: 'Perangkat target sedang menjalankan sesi Live Screen dengan pengendali lain.',
        };
      }
      if (existing.screenApproved && (!requestedRemoteControl || existing.controlApproved)) {
        const { rawControlToken, iceConfig } = resumeApprovedLiveSessionForController(
          existing,
          controllerSession,
          device
        );
        return {
          ok: true,
          live: existing,
          iceConfig,
          resumed: true,
          controlToken: rawControlToken,
        };
      }
      stopLiveSession(existing.sessionId, 'Digantikan oleh sesi Live Screen baru', 'controller', controllerSession.label);
    }
  }

  const sessionId = `live_${crypto.randomUUID()}`;
  const expiresAt = 0;
  const live: LiveScreenSession = {
    sessionId,
    deviceId: device.id,
    controllerSessionId: controllerSession.id,
    userId: controllerSession.userId ?? null,
    actorLabel: controllerSession.label,
    requestedLiveScreen: true,
    requestedRemoteControl: Boolean(requestedRemoteControl),
    screenApproved: false,
    controlApproved: false,
    controlTokenHash: null,
    status: 'WAITING_APPROVAL',
    connectionMode: 'unknown',
    qualityTier: 'BALANCED',
    createdAt: now,
    expiresAt,
    lastHeartbeatAt: now,
    lastControllerSeq: 0,
    seenNonces: new Map(),
    controlTimestamps: [],
    startedAudited: false,
    lastStats: null,
  };
  liveSessions.set(sessionId, live);

  const iceConfig = buildIceServerConfig(controllerSession.id);
  const sent = sendToAgent(device.id, {
    type: 'live:approval_prompt',
    sessionId,
    deviceId: device.id,
    requesterName: controllerSession.label,
    requestedLiveScreen: true,
    requestedRemoteControl: live.requestedRemoteControl,
    expiresAt,
    serverTimeMs: Date.now(),
    iceServers: iceConfig.iceServers,
  });

  if (!sent) {
    liveSessions.delete(sessionId);
    return {
      ok: false,
      status: 409,
      error: 'Gagal mengirim permintaan persetujuan ke perangkat target.',
    };
  }

  appendAudit({
    actorType: 'controller',
    actorLabel: controllerSession.label,
    deviceId: device.id,
    deviceName: device.name,
    action: 'LIVE_SCREEN_REQUESTED',
    target: device.name,
    status: 'success',
    details: live.requestedRemoteControl
      ? 'Meminta Live Screen + izin Remote Control (menunggu persetujuan pemilik target)'
      : 'Meminta Live Screen mode lihat saja (menunggu persetujuan pemilik target)',
  });

  return { ok: true, live, iceConfig, resumed: false, controlToken: null };
}

function validateLiveControlFrame(
  live: LiveScreenSession,
  msg: Record<string, unknown>
): { ok: true; sanitized: Record<string, unknown> } | { ok: false; auditAction: string; reason: string } {
  const now = Date.now();
  if (live.expiresAt > 0 && now >= live.expiresAt) {
    return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Sesi kontrol Live Screen telah kedaluwarsa' };
  }
  if (!live.screenApproved || !live.controlApproved || !live.controlTokenHash) {
    return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Izin kendali jarak jauh tidak diaktifkan oleh pemilik perangkat target' };
  }

  const controlToken = typeof msg.controlToken === 'string' ? msg.controlToken : '';
  if (!controlToken || !safeCompareStrings(sha256(controlToken), live.controlTokenHash)) {
    return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Token kontrol sesi tidak valid' };
  }

  const recentCut = now - 1000;
  live.controlTimestamps = live.controlTimestamps.filter((ts) => ts > recentCut);
  if (live.controlTimestamps.length >= 35) {
    return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Terlalu banyak perintah kontrol per detik (rate limited)' };
  }
  live.controlTimestamps.push(now);

  const seq = typeof msg.seq === 'number' && Number.isInteger(msg.seq) ? msg.seq : -1;
  if (seq <= live.lastControllerSeq) {
    return { ok: false, auditAction: 'LIVE_REPLAY_BLOCKED', reason: `Nomor urut perintah tidak valid/replay (seq=${seq})` };
  }

  const nonce = typeof msg.nonce === 'string' ? msg.nonce.trim() : '';
  if (!nonce || nonce.length > 64 || live.seenNonces.has(nonce)) {
    return { ok: false, auditAction: 'LIVE_REPLAY_BLOCKED', reason: 'Nonce perintah hilang atau terdeteksi replay' };
  }

  const timestamp = typeof msg.timestamp === 'number' ? msg.timestamp : now;
  if (Math.abs(now - timestamp) > 120_000) {
    return { ok: false, auditAction: 'LIVE_REPLAY_BLOCKED', reason: 'Timestamp perintah kontrol berada di luar jendela waktu aman' };
  }

  const command = typeof msg.command === 'string' ? msg.command.trim().toUpperCase() : '';
  if (!ALLOWED_LIVE_CONTROL_COMMANDS.has(command)) {
    return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: `Perintah kontrol '${command}' tidak dikenali` };
  }

  const checkNorm = (v: unknown, fallback = 0.5): number | null => {
    if (v === undefined || v === null) return fallback;
    if (typeof v !== 'number' || !Number.isFinite(v) || v < 0 || v > 1) return null;
    return v;
  };

  const sanitized: Record<string, unknown> = {
    type: 'live:control',
    sessionId: live.sessionId,
    controlToken,
    seq,
    nonce,
    timestamp: now,
    command,
  };

  if (command === 'TAP' || command === 'DOUBLE_TAP' || command === 'LONG_PRESS') {
    const x = checkNorm(msg.x, -1);
    const y = checkNorm(msg.y, -1);
    if (x === null || y === null || x < 0 || y < 0) {
      return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Koordinat sentuhan tidak valid' };
    }
    sanitized.x = x;
    sanitized.y = y;
  } else if (command === 'SWIPE' || command === 'SCROLL') {
    const x = checkNorm(msg.x, -1);
    const y = checkNorm(msg.y, -1);
    const x2 = checkNorm(msg.x2, x ?? -1);
    const y2 = checkNorm(msg.y2, -1);
    if (x === null || y === null || x2 === null || y2 === null || x < 0 || y < 0 || y2 < 0) {
      return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Koordinat geser/scroll tidak valid' };
    }
    const durationMs = typeof msg.durationMs === 'number'
      ? Math.max(80, Math.min(1200, Math.round(msg.durationMs)))
      : 280;
    sanitized.x = x;
    sanitized.y = y;
    sanitized.x2 = x2;
    sanitized.y2 = y2;
    sanitized.durationMs = durationMs;
  } else if (command === 'TEXT_INPUT') {
    const rawText = typeof msg.text === 'string' ? msg.text : '';
    const cleaned = rawText.replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g, '').slice(0, 300);
    if (!cleaned) {
      return { ok: false, auditAction: 'LIVE_CONTROL_DENIED', reason: 'Teks input kosong atau tidak valid' };
    }
    sanitized.text = cleaned;
  }

  live.lastControllerSeq = seq;
  live.seenNonces.set(nonce, now);
  if (live.seenNonces.size > 400) {
    for (const [k, ts] of live.seenNonces.entries()) {
      if (now - ts > 120_000) live.seenNonces.delete(k);
    }
  }
  return { ok: true, sanitized };
}

function extractBearerToken(req: Request): string | null {
  const auth = req.headers.authorization;
  if (!auth || !auth.startsWith('Bearer ')) return null;
  return auth.slice(7).trim();
}

function findValidControllerSession(token: string | null): StoredSession | null {
  if (!token) return null;
  const hash = sha256(token);
  const now = Date.now();
  const session = store.sessions.find(
    (s) => s.tokenHash === hash && s.role === 'controller' && !s.revoked && Date.parse(s.expiresAt) > now
  );
  if (session) {
    session.lastSeenAt = new Date().toISOString();
  }
  return session ?? null;
}

function requireControllerAuth(req: Request, res: Response, next: NextFunction): void {
  const token = extractBearerToken(req);
  const session = findValidControllerSession(token);
  if (!session) {
    res.status(401).json({ error: 'Authentication required' });
    return;
  }
  (req as Request & { controllerSession?: StoredSession }).controllerSession = session;
  next();
}

function requireAgentAuth(req: Request, res: Response, next: NextFunction): void {
  const token = extractBearerToken(req);
  if (!token) {
    res.status(401).json({ error: 'Agent bearer token required' });
    return;
  }
  const hash = sha256(token);
  const device = store.devices.find((d) => d.agentTokenHash === hash && !d.revoked);
  if (!device) {
    res.status(401).json({ error: 'Invalid or revoked agent credentials' });
    return;
  }
  (req as Request & { agentDevice?: StoredDevice }).agentDevice = device;
  next();
}

function createControllerSession(
  ip: string,
  label: string,
  user?: { id: string; role: 'admin' | 'operator' | 'member' } | null
): { token: string; session: StoredSession } {
  const token = crypto.randomBytes(32).toString('hex');
  const now = new Date();
  const expires = new Date(now.getTime() + 12 * 60 * 60 * 1000);
  const session: StoredSession = {
    id: crypto.randomUUID(),
    tokenHash: sha256(token),
    role: 'controller',
    label,
    userId: user?.id ?? null,
    userRole: user?.role ?? 'admin',
    deviceId: null,
    ip,
    createdAt: now.toISOString(),
    lastSeenAt: now.toISOString(),
    expiresAt: expires.toISOString(),
    revoked: false,
  };
  store.sessions.unshift(session);
  if (store.sessions.length > 100) {
    store.sessions = store.sessions.slice(0, 100);
  }
  saveStore(store);
  return { token, session };
}

function generateSixDigitPin(): string {
  const num = crypto.randomInt(100000, 999999);
  return String(num);
}

function buildProjectTree(dirPath: string, baseDir: string): Array<Record<string, unknown>> {
  if (!fs.existsSync(dirPath)) return [];
  const entries = fs.readdirSync(dirPath, { withFileTypes: true }).sort((a, b) => {
    if (a.isDirectory() && !b.isDirectory()) return -1;
    if (!a.isDirectory() && b.isDirectory()) return 1;
    return a.name.localeCompare(b.name);
  });
  return entries.map((entry) => {
    const full = path.join(dirPath, entry.name);
    const rel = path.relative(baseDir, full).replace(/\\/g, '/');
    if (entry.isDirectory()) {
      return {
        name: entry.name,
        path: rel,
        type: 'dir',
        children: buildProjectTree(full, baseDir),
      };
    }
    const stat = fs.statSync(full);
    return {
      name: entry.name,
      path: rel,
      type: 'file',
      size: stat.size,
    };
  });
}

function addDirToZip(zipFolder: JSZip, dirPath: string): void {
  if (!fs.existsSync(dirPath)) return;
  const entries = fs.readdirSync(dirPath, { withFileTypes: true });
  for (const entry of entries) {
    if (
      entry.name === 'node_modules' ||
      entry.name === 'build' ||
      entry.name === '.gradle' ||
      entry.name === '.git'
    ) {
      continue;
    }
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      const sub = zipFolder.folder(entry.name);
      if (sub) addDirToZip(sub, full);
    } else {
      zipFolder.file(entry.name, fs.readFileSync(full));
    }
  }
}

async function startServer(): Promise<void> {
  const app = express();
  app.set('trust proxy', 1);
  app.use(express.json({ limit: '1mb' }));

  const server = http.createServer(app);
  const wss = new WebSocketServer({ noServer: true });

  app.get('/api/health', (_req, res) => {
    res.json({ status: 'ok', service: 'nexus-remote-server', timestamp: new Date().toISOString() });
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

  app.get('/api/auth/status', (req, res) => {
    const token = extractBearerToken(req);
    const session = findValidControllerSession(token);
    res.json({
      needsSetup: false,
      envConfigured: true,
      adminPinProtected: true,
      authenticated: Boolean(session),
      sessionId: session?.id ?? null,
      userCount: store.users ? store.users.length : (store.adminAuth ? 1 : 0),
    });
  });

  app.post('/api/auth/setup', (_req, res) => {
    res.status(409).json({ error: 'Admin passcode is already configured' });
  });
  // Open initial setup removed; system uses server-side Admin PIN verification.

  app.post('/api/auth/login', (req, res) => {
    const ip = req.ip || 'unknown';
    const now = Date.now();
    const rate = loginAttempts.get(ip);
    if (rate && rate.resetAt > now && rate.count >= 8) {
      const waitSec = Math.ceil((rate.resetAt - now) / 1000);
      res.status(429).json({ error: `Too many login attempts. Retry in ${waitSec}s.` });
      return;
    }

    const rawPasscode = typeof req.body?.passcode === 'string'
      ? req.body.passcode
      : (typeof req.body?.password === 'string' ? req.body.password : '');
    const passcode = rawPasscode.trim();
    const username = typeof req.body?.username === 'string' ? req.body.username.trim() : '';
    const clientType = typeof req.body?.clientType === 'string' ? req.body.clientType.trim().toLowerCase() : 'apk';
    let label = typeof req.body?.label === 'string' && req.body.label.trim() ? req.body.label.trim().slice(0, 60) : '';
    if (!passcode) {
      res.status(400).json({ error: 'Kata sandi atau PIN wajib diisi' });
      return;
    }
    if (clientType === 'apk' && !username) {
      res.status(400).json({ error: 'Nama pengguna dan kata sandi wajib diisi untuk masuk aplikasi.' });
      return;
    }

    let valid = false;
    let matchedUser: UserAccount | null = null;

    // 1. Jika nama pengguna diisi secara eksplisit, cocokan ke pengguna tersebut terlebih dahulu
    if (username && store.users && store.users.length > 0) {
      const candidate = store.users.find((u) => u.name.toLowerCase() === username.toLowerCase());
      if (candidate && verifySecretScrypt(passcode, candidate.salt, candidate.hash)) {
        valid = true;
        matchedUser = candidate;
      }
    }

    // 2. Cocokkan PIN ke semua pengguna terdaftar (hanya jika username tidak diisi)
    if (!valid && !username && store.users && store.users.length > 0) {
      for (const u of store.users) {
        if (verifySecretScrypt(passcode, u.salt, u.hash)) {
          valid = true;
          matchedUser = u;
          break;
        }
      }
    }

    // 3. Verifikasi PIN Admin server (env NEXUS_ADMIN_PASSCODE atau default 6-digit server-side)
    if (!valid && !username) {
      valid = safeCompareStrings(passcode, getAdminPasscode());
      if (valid) {
        matchedUser = {
          id: 'web_admin',
          name: label || 'Admin Utama',
          role: 'admin',
          salt: '',
          hash: '',
          createdAt: new Date().toISOString(),
          lastLoginAt: new Date().toISOString(),
        };
      }
    }

    // 4. Fallback ke legacy store.adminAuth
    if (!valid && store.adminAuth && verifySecretScrypt(passcode, store.adminAuth.salt, store.adminAuth.hash)) {
      valid = true;
      matchedUser = {
        id: 'legacy_admin',
        name: label || 'Pengendali Utama',
        role: 'admin',
        salt: store.adminAuth.salt,
        hash: store.adminAuth.hash,
        createdAt: store.adminAuth.createdAt,
        lastLoginAt: new Date().toISOString(),
      };
    }

    if (!valid || !matchedUser) {
      const nextCount = rate && rate.resetAt > now ? rate.count + 1 : 1;
      loginAttempts.set(ip, { count: nextCount, resetAt: rate && rate.resetAt > now ? rate.resetAt : now + 5 * 60 * 1000 });
      appendAudit({
        actorType: 'system',
        actorLabel: ip,
        deviceId: null,
        deviceName: null,
        action: 'CONTROLLER_LOGIN_FAILED',
        target: clientType === 'web' ? 'Web Admin Console' : 'Controller APK',
        status: 'denied',
        details: `Failed login attempt (${nextCount}/8)${username ? ` for user '${username}'` : ''}`,
      });
      res.status(401).json({ error: 'PIN verifikasi salah. Silakan periksa kembali.' });
      return;
    }

    // Konsol Web / Backend Wispbyte hanya dapat dibuka oleh Admin
    if (clientType === 'web' && matchedUser.role !== 'admin') {
      appendAudit({
        actorType: 'system',
        actorLabel: matchedUser.name,
        deviceId: null,
        deviceName: null,
        action: 'WEB_ADMIN_ACCESS_DENIED',
        target: 'Web Admin Console',
        status: 'denied',
        details: `Pengguna '${matchedUser.name}' (${matchedUser.role}) ditolak masuk ke panel admin web`,
      });
      res.status(403).json({
        error: 'Halaman web ini hanya untuk Admin pemilik. Gunakan aplikasi NEXUS REMOTE di Android untuk masuk dengan PIN Anda.',
      });
      return;
    }

    matchedUser.lastLoginAt = new Date().toISOString();
    label = matchedUser.name;
    loginAttempts.delete(ip);
    const { token, session } = createControllerSession(ip, label, matchedUser);
    saveStore(store);
    appendAudit({
      actorType: 'controller',
      actorLabel: label,
      deviceId: null,
      deviceName: null,
      action: 'CONTROLLER_LOGIN',
      target: 'Controller Console',
      status: 'success',
      details: `Operator '${label}' (${matchedUser.role}) berhasil login ke konsol`,
    });
    res.json({
      token,
      sessionId: session.id,
      user: {
        id: matchedUser.id,
        name: matchedUser.name,
        role: matchedUser.role,
      },
    });
  });

  app.post('/api/auth/register', (req, res) => {
    const ip = req.ip || 'unknown';
    const now = Date.now();
    const rate = registerAttempts.get(ip);
    if (rate && rate.resetAt > now && rate.count >= 6) {
      const waitSec = Math.ceil((rate.resetAt - now) / 1000);
      res.status(429).json({ error: `Terlalu banyak pendaftaran. Coba lagi dalam ${waitSec} detik.` });
      return;
    }

    const username = typeof req.body?.username === 'string'
      ? req.body.username.trim()
      : (typeof req.body?.name === 'string' ? req.body.name.trim() : '');
    const password = typeof req.body?.password === 'string'
      ? req.body.password.trim()
      : (typeof req.body?.passcode === 'string' ? req.body.passcode.trim() : '');

    if (!username || username.length < 3 || username.length > 40 || /[\x00-\x1f<>]/.test(username)) {
      res.status(400).json({ error: 'Nama pengguna harus antara 3 sampai 40 karakter.' });
      return;
    }
    if (!password || password.length < 6 || password.length > 64) {
      res.status(400).json({ error: 'Kata sandi minimal 6 karakter.' });
      return;
    }
    if (safeCompareStrings(password, getAdminPasscode())) {
      res.status(400).json({ error: 'Gunakan kata sandi pribadi Anda sendiri.' });
      return;
    }

    if (!store.users) store.users = [];
    if (store.users.some((u) => u.name.toLowerCase() === username.toLowerCase())) {
      res.status(409).json({ error: `Nama pengguna '${username}' sudah terdaftar. Silakan pilih nama lain atau masuk.` });
      return;
    }

    const nextCount = rate && rate.resetAt > now ? rate.count + 1 : 1;
    registerAttempts.set(ip, {
      count: nextCount,
      resetAt: rate && rate.resetAt > now ? rate.resetAt : now + 15 * 60 * 1000,
    });

    const { salt, hash } = hashSecretScrypt(password);
    const createdAt = new Date().toISOString();
    const newUser: UserAccount = {
      id: crypto.randomUUID(),
      name: username,
      role: 'member',
      salt,
      hash,
      createdAt,
      lastLoginAt: createdAt,
      registeredVia: 'apk',
    };
    store.users.push(newUser);
    const { token, session } = createControllerSession(ip, username, newUser);
    saveStore(store);

    appendAudit(
      {
        actorType: 'controller',
        actorLabel: username,
        deviceId: null,
        deviceName: null,
        action: 'USER_REGISTERED',
        target: username,
        status: 'success',
        details: `Pengguna '${username}' membuat akun baru dari aplikasi Android`,
      },
      '__ADMIN_OR_OPERATOR__'
    );
    broadcastToControllers({ type: 'users:updated' }, '__ADMIN_OR_OPERATOR__');

    res.status(201).json({
      token,
      sessionId: session.id,
      user: {
        id: newUser.id,
        name: newUser.name,
        role: newUser.role,
      },
    });
  });

  app.post('/api/auth/logout', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    session.revoked = true;
    saveStore(store);
    const sockets = controllerSockets.get(session.id);
    if (sockets) {
      for (const ws of sockets) {
        ws.close(4001, 'Logged out');
      }
      controllerSockets.delete(session.id);
    }
    res.json({ ok: true });
  });

  // API Pengelolaan Multi-Pengguna / Operator
  app.get('/api/users', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const isAdmin = !session?.userRole || session.userRole === 'admin';
    const allUsers = store.users || [];
    const now = Date.now();
    const list = (isAdmin
      ? allUsers
      : allUsers.filter((u) => u.id === session?.userId)
    ).map((u) => {
      const deviceCount = store.devices.filter((d) => !d.revoked && d.ownerUserId === u.id).length;
      const activityCount = store.auditLogs.filter(
        (l) => l.actorLabel.toLowerCase() === u.name.toLowerCase()
      ).length;
      const userSessions = store.sessions.filter(
        (s) => !s.revoked && s.userId === u.id && Date.parse(s.expiresAt) > now
      );
      const onlineNow = userSessions.some((s) => (controllerSockets.get(s.id)?.size ?? 0) > 0);
      return {
        id: u.id,
        name: u.name,
        role: u.role,
        createdAt: u.createdAt,
        lastLoginAt: u.lastLoginAt,
        registeredVia: u.registeredVia || 'admin',
        deviceCount,
        activityCount,
        activeSessions: userSessions.length,
        onlineNow,
      };
    });
    res.json({
      currentUser: {
        id: session?.userId || 'admin',
        name: session?.label || 'Pengendali Utama',
        role: session?.userRole || 'admin',
      },
      users: list,
    });
  });

  app.post('/api/users', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat menambahkan pengguna baru' });
      return;
    }

    const name = typeof req.body?.name === 'string' ? req.body.name.trim() : '';
    const pin = typeof req.body?.pin === 'string' ? req.body.pin.trim() : (typeof req.body?.passcode === 'string' ? req.body.passcode.trim() : '');
    const rawRole = typeof req.body?.role === 'string' ? req.body.role.trim().toLowerCase() : 'member';
    const role: 'admin' | 'operator' | 'member' =
      rawRole === 'admin' ? 'admin' : rawRole === 'operator' ? 'operator' : 'member';

    if (!name || name.length < 2 || name.length > 50) {
      res.status(400).json({ error: 'Nama pengguna harus antara 2 sampai 50 karakter' });
      return;
    }
    if (!pin || pin.length < 6 || pin.length > 64) {
      res.status(400).json({ error: 'PIN pengguna minimal 6 digit angka' });
      return;
    }
    if (!store.users) store.users = [];
    if (store.users.some((u) => u.name.toLowerCase() === name.toLowerCase())) {
      res.status(409).json({ error: `Pengguna dengan nama '${name}' sudah terdaftar` });
      return;
    }
    if (
      store.users.some((u) => verifySecretScrypt(pin, u.salt, u.hash)) ||
      safeCompareStrings(pin, getAdminPasscode())
    ) {
      res.status(409).json({ error: 'PIN ini sudah dipakai oleh pengguna lain. Gunakan PIN angka yang berbeda.' });
      return;
    }

    const { salt, hash } = hashSecretScrypt(pin);
    const newUser: UserAccount = {
      id: crypto.randomUUID(),
      name,
      role,
      salt,
      hash,
      createdAt: new Date().toISOString(),
      lastLoginAt: null,
    };
    store.users.push(newUser);
    saveStore(store);

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Admin',
      deviceId: null,
      deviceName: null,
      action: 'USER_CREATED',
      target: name,
      status: 'success',
      details: `Pengguna '${name}' (${role}) ditambahkan dengan PIN pribadi`,
    });

    res.status(201).json({
      user: {
        id: newUser.id,
        name: newUser.name,
        role: newUser.role,
        createdAt: newUser.createdAt,
        lastLoginAt: null,
      },
    });
  });

  app.put('/api/users/:id/pin', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const { id } = req.params;
    const targetId = id === 'me' && session?.userId ? session.userId : id;
    const isAdmin = !session?.userRole || session.userRole === 'admin';
    if (!isAdmin && session?.userId !== targetId) {
      res.status(403).json({ error: 'Anda hanya dapat mengubah PIN Anda sendiri' });
      return;
    }

    const pin = typeof req.body?.pin === 'string' ? req.body.pin.trim() : (typeof req.body?.passcode === 'string' ? req.body.passcode.trim() : '');
    if (!pin || pin.length < 6 || pin.length > 64) {
      res.status(400).json({ error: 'PIN baru minimal 6 digit angka' });
      return;
    }
    const user = store.users?.find((u) => u.id === targetId);
    if (!user) {
      res.status(404).json({ error: 'Pengguna tidak ditemukan' });
      return;
    }
    if (
      (store.users || []).some((u) => u.id !== targetId && verifySecretScrypt(pin, u.salt, u.hash)) ||
      safeCompareStrings(pin, getAdminPasscode())
    ) {
      res.status(409).json({ error: 'PIN ini sudah dipakai oleh pengguna lain. Gunakan PIN angka yang berbeda.' });
      return;
    }

    const { salt, hash } = hashSecretScrypt(pin);
    user.salt = salt;
    user.hash = hash;
    saveStore(store);

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Admin',
      deviceId: null,
      deviceName: null,
      action: 'USER_PIN_UPDATED',
      target: user.name,
      status: 'success',
      details: `PIN pribadi untuk '${user.name}' berhasil diperbarui`,
    });

    res.json({ ok: true, message: `Kata sandi/PIN untuk '${user.name}' berhasil diperbarui` });
  });

  app.put('/api/users/:id/role', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat mengubah peran pengguna' });
      return;
    }
    const { id } = req.params;
    const rawRole = typeof req.body?.role === 'string' ? req.body.role.trim().toLowerCase() : '';
    if (rawRole !== 'admin' && rawRole !== 'operator' && rawRole !== 'member') {
      res.status(400).json({ error: 'Peran pengguna tidak valid' });
      return;
    }
    const user = store.users?.find((u) => u.id === id);
    if (!user) {
      res.status(404).json({ error: 'Pengguna tidak ditemukan' });
      return;
    }
    user.role = rawRole;
    for (const s of store.sessions) {
      if (s.userId === id) s.userRole = rawRole;
    }
    saveStore(store);
    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Admin',
      deviceId: null,
      deviceName: null,
      action: 'USER_ROLE_UPDATED',
      target: user.name,
      status: 'success',
      details: `Peran '${user.name}' diubah menjadi ${rawRole}`,
    });
    res.json({ ok: true, role: rawRole });
  });

  app.delete('/api/users/:id', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat menghapus akun pengguna' });
      return;
    }

    const { id } = req.params;
    const user = store.users?.find((u) => u.id === id);
    if (!user) {
      res.status(404).json({ error: 'Pengguna tidak ditemukan' });
      return;
    }
    if (user.role === 'admin') {
      const adminCount = (store.users || []).filter((u) => u.role === 'admin').length;
      if (adminCount <= 1 && !isEnvPasscodeConfigured()) {
        res.status(400).json({ error: 'Tidak dapat menghapus satu-satunya Admin pengendali sistem' });
        return;
      }
    }
    store.users = (store.users || []).filter((u) => u.id !== id);
    for (const s of store.sessions) {
      if (s.userId === id) s.revoked = true;
    }
    saveStore(store);

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Admin',
      deviceId: null,
      deviceName: null,
      action: 'USER_DELETED',
      target: user.name,
      status: 'success',
      details: `Pengguna '${user.name}' telah dihapus dari sistem`,
    });

    res.json({ ok: true });
  });

  app.get('/api/devices', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const activeDevices = store.devices
      .filter((d) => !d.revoked && canUserAccessDevice(session, d))
      .map(sanitizeDeviceForClient);
    res.json({ devices: activeDevices });
  });

  app.post('/api/pairing/create', requireControllerAuth, async (req, res) => {
    const now = Date.now();
    for (const [id, rec] of pairingMap.entries()) {
      if (Date.parse(rec.expiresAt) < now && rec.status !== 'approved') {
        rec.status = 'expired';
        pairingByPin.delete(rec.pin);
        pairingMap.delete(id);
      }
    }

    const id = crypto.randomUUID();
    let pin = generateSixDigitPin();
    while (pairingByPin.has(pin)) {
      pin = generateSixDigitPin();
    }

    const protocol = req.headers['x-forwarded-proto'] || req.protocol || 'https';
    const host = req.headers['x-forwarded-host'] || req.headers.host || `localhost:${PORT}`;
    const serverUrl = `${protocol}://${host}`;
    const qrObj = {
      type: 'NEXUS_REMOTE_PAIR_V1',
      pairingId: id,
      pin,
      serverUrl,
      expiresAt: new Date(now + 5 * 60 * 1000).toISOString(),
    };
    const qrPayload = JSON.stringify(qrObj);
    const qrDataUrl = await QRCode.toDataURL(qrPayload, {
      margin: 2,
      width: 240,
      color: { dark: '#0F172A', light: '#F8FAFC' },
    });

    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const record: PairingRecord = {
      id,
      pin,
      qrPayload,
      qrDataUrl,
      status: 'waiting_agent',
      agentWaitToken: crypto.randomBytes(24).toString('hex'),
      creatorUserId: session?.userId ?? null,
      createdAt: new Date(now).toISOString(),
      expiresAt: qrObj.expiresAt,
    };

    pairingMap.set(id, record);
    pairingByPin.set(pin, id);

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Controller',
      deviceId: null,
      deviceName: null,
      action: 'PAIRING_CODE_GENERATED',
      target: `PIN ${pin}`,
      status: 'success',
      details: 'Generated 5-minute pairing PIN and QR payload',
    });

    res.json({
      pairing: {
        id: record.id,
        pin: record.pin,
        qrPayload: record.qrPayload,
        qrDataUrl: record.qrDataUrl,
        status: record.status,
        createdAt: record.createdAt,
        expiresAt: record.expiresAt,
      },
    });
  });

  app.get('/api/pairing/pending', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const now = Date.now();
    const list: Array<Record<string, unknown>> = [];
    for (const rec of pairingMap.values()) {
      if (Date.parse(rec.expiresAt) > now && (rec.status === 'waiting_agent' || rec.status === 'pending_approval')) {
        if (session?.userRole === 'member' && rec.creatorUserId !== session.userId) {
          continue;
        }
        list.push({
          id: rec.id,
          pin: rec.pin,
          qrPayload: rec.qrPayload,
          qrDataUrl: rec.qrDataUrl,
          status: rec.status,
          deviceName: rec.deviceName,
          model: rec.model,
          androidVersion: rec.androidVersion,
          connectionType: rec.connectionType,
          createdAt: rec.createdAt,
          expiresAt: rec.expiresAt,
        });
      }
    }
    res.json({ pairings: list });
  });

  // Public Agent endpoint: Agent enters Pairing PIN or QR pairingId + its metadata
  app.post('/api/pairing/agent-request', (req, res) => {
    const pin = typeof req.body?.pin === 'string' ? req.body.pin.trim() : '';
    const pairingIdFromBody = typeof req.body?.pairingId === 'string' ? req.body.pairingId.trim() : '';
    const pairingId = pairingIdFromBody || pairingByPin.get(pin) || '';
    const rec = pairingMap.get(pairingId);

    if (!rec || (pin && rec.pin !== pin)) {
      res.status(404).json({ error: 'Invalid or expired pairing PIN' });
      return;
    }
    if (Date.parse(rec.expiresAt) < Date.now()) {
      rec.status = 'expired';
      res.status(410).json({ error: 'Pairing code has expired' });
      return;
    }
    if (rec.status !== 'waiting_agent') {
      res.status(409).json({ error: 'Pairing request already claimed' });
      return;
    }

    const deviceName = typeof req.body?.deviceName === 'string' && req.body.deviceName.trim()
      ? req.body.deviceName.trim().slice(0, 64)
      : 'Android Target Device';
    const model = typeof req.body?.model === 'string' && req.body.model.trim()
      ? req.body.model.trim().slice(0, 64)
      : 'Pixel 8 Pro';
    const androidVersion = typeof req.body?.androidVersion === 'string' && req.body.androidVersion.trim()
      ? req.body.androidVersion.trim().slice(0, 20)
      : '15';
    const connectionType: ConnectionType = req.body?.connectionType === 'wifi-local' ? 'wifi-local' : 'internet';
    const emergencyPin = typeof req.body?.emergencyPin === 'string' ? req.body.emergencyPin.trim() : '';

    if (emergencyPin && !/^\d{6,8}$/.test(emergencyPin)) {
      res.status(400).json({ error: 'Owner Emergency PIN must be 6 to 8 digits' });
      return;
    }

    const incomingApps: TargetAppInfo[] = Array.isArray(req.body?.apps)
      ? req.body.apps.slice(0, 120).map((a: Record<string, unknown>) => {
          const pkg = String(a?.packageName || '').trim();
          const critical = SYSTEM_CRITICAL_PACKAGES.has(pkg);
          return {
            packageName: pkg,
            name: String(a?.name || pkg).slice(0, 80),
            category: String(a?.category || 'App').slice(0, 40),
            version: String(a?.version || '1.0').slice(0, 24),
            isSystemCritical: critical,
            locked: false,
            lockStatus: 'UNLOCKED' as AppLockStatus,
            lockMode: 'NONE' as AppLockMode,
            lockError: null,
            desiredLocked: false,
            lockedAt: null,
            lockedBy: null,
            iconKey: String(a?.iconKey || 'app').slice(0, 32),
          };
        }).filter((a: TargetAppInfo) => a.packageName.length > 0)
      : [];

    rec.status = 'pending_approval';
    rec.deviceName = deviceName;
    rec.model = model;
    rec.manufacturer = typeof req.body?.manufacturer === 'string' ? req.body.manufacturer.trim().slice(0, 64) : '';
    rec.androidVersion = androidVersion;
    rec.sdkVersion = typeof req.body?.sdkVersion === 'number' ? req.body.sdkVersion : 35;
    rec.agentVersion = typeof req.body?.agentVersion === 'string' ? req.body.agentVersion.trim().slice(0, 24) : '1.0.0';
    rec.connectionType = connectionType;
    rec.isDeviceOwner = Boolean(req.body?.isDeviceOwner);
    rec.hasAccessibilityPermission = req.body?.hasAccessibilityPermission === true;
    rec.hasOverlayPermission = req.body?.hasOverlayPermission === true;
    rec.hasAdminPermission = req.body?.hasAdminPermission === true;
    rec.hasLocationPermission = req.body?.hasLocationPermission === true;
    rec.hasBackgroundLocationPermission = req.body?.hasBackgroundLocationPermission === true;
    rec.gpsEnabled = req.body?.gpsEnabled === true;
    rec.apps = incomingApps;
    rec.emergencyPin = emergencyPin || undefined;

    broadcastToControllers(
      {
        type: 'pairing:pending_approval',
        pairing: {
          id: rec.id,
          pin: rec.pin,
          status: rec.status,
          deviceName: rec.deviceName,
          model: rec.model,
          androidVersion: rec.androidVersion,
          connectionType: rec.connectionType,
          createdAt: rec.createdAt,
          expiresAt: rec.expiresAt,
        },
      },
      rec.creatorUserId ?? null
    );

    appendAudit(
      {
        actorType: 'agent',
        actorLabel: deviceName,
        deviceId: null,
        deviceName,
        action: 'PAIRING_REQUESTED',
        target: `PIN ${rec.pin}`,
        status: 'success',
        details: `${model} (Android ${androidVersion}) requested pairing approval`,
      },
      rec.creatorUserId ?? null
    );

    res.json({
      pairingId: rec.id,
      waitToken: rec.agentWaitToken,
      status: rec.status,
    });
  });

  // Agent polls pairing status if WS is unavailable during pairing handoff
  app.get('/api/pairing/status/:id', (req, res) => {
    const rec = pairingMap.get(req.params.id);
    const waitToken = req.headers['x-wait-token'];
    if (!rec || waitToken !== rec.agentWaitToken) {
      res.status(404).json({ error: 'Pairing record not found' });
      return;
    }
    if (rec.status === 'approved') {
      res.json({
        status: 'approved',
        deviceId: rec.issuedDeviceId,
        agentToken: rec.issuedAgentToken,
      });
      return;
    }
    res.json({ status: rec.status });
  });

  app.post('/api/pairing/approve', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const pairingId = typeof req.body?.pairingId === 'string' ? req.body.pairingId : '';
    const rec = pairingMap.get(pairingId);
    if (!rec || rec.status !== 'pending_approval') {
      res.status(404).json({ error: 'Pending pairing request not found' });
      return;
    }
    if (session?.userRole === 'member' && rec.creatorUserId !== session.userId) {
      res.status(403).json({ error: 'Anda tidak memiliki akses ke permintaan pemasangan ini' });
      return;
    }

    const deviceId = crypto.randomUUID();
    const agentToken = crypto.randomBytes(32).toString('hex');
    const nowIso = new Date().toISOString();
    const pinPair = rec.emergencyPin ? hashSecretScrypt(rec.emergencyPin) : null;
    const pbkdf2Pair = rec.emergencyPin ? hashPinForAgentPbkdf2(rec.emergencyPin) : null;

    const device: StoredDevice = {
      id: deviceId,
      name: rec.deviceName || 'Android Target',
      model: rec.model || 'Android Device',
      manufacturer: rec.manufacturer || '',
      androidVersion: rec.androidVersion || '15',
      sdkVersion: rec.sdkVersion || 35,
      uptimeMs: 0,
      agentVersion: rec.agentVersion || '1.0.0',
      connectionType: rec.connectionType || 'internet',
      batteryLevel: 0,
      isCharging: false,
      batteryHealth: 'Menunggu Telemetri',
      batteryTempC: 0,
      chargingSource: 'Tidak Diketahui',
      networkType: rec.connectionType === 'wifi-local' ? 'Wi-Fi' : 'Terhubung',
      networkName: '',
      wifiConnected: rec.connectionType === 'wifi-local',
      mobileDataActive: rec.connectionType !== 'wifi-local',
      signalStrengthLevel: null,
      networkAvailable: true,
      storageUsedGb: 0,
      storageTotalGb: 0,
      storageAvailableGb: 0,
      ramTotalMb: 0,
      ramAvailableMb: 0,
      ramUsedMb: 0,
      flashlightOn: false,
      volumeLevel: 50,
      isMuted: false,
      screenLocked: false,
      isDeviceOwner: Boolean(rec.isDeviceOwner),
      hasAccessibilityPermission: Boolean(rec.hasAccessibilityPermission),
      hasOverlayPermission: Boolean(rec.hasOverlayPermission),
      hasAdminPermission: Boolean(rec.hasAdminPermission),
      hasLocationPermission: Boolean(rec.hasLocationPermission),
      hasBackgroundLocationPermission: Boolean(rec.hasBackgroundLocationPermission),
      gpsEnabled: Boolean(rec.gpsEnabled),
      location: null,
      locationHistory: [],
      geofences: [],
      appLockerActive: Boolean(rec.isDeviceOwner || rec.hasAccessibilityPermission),
      enforcementMode: rec.isDeviceOwner
        ? 'DEVICE_OWNER_SUSPEND'
        : rec.hasAccessibilityPermission
        ? 'ACCESSIBILITY_OVERLAY'
        : 'NONE',
      accessibilityStatusReason: rec.hasAccessibilityPermission ? null : 'Izin Aksesibilitas belum aktif',
      emergencyPinSalt: pinPair ? pinPair.salt : null,
      emergencyPinHash: pinPair ? pinPair.hash : null,
      emergencyPinPbkdf2Salt: pbkdf2Pair ? pbkdf2Pair.pbkdf2Salt : null,
      emergencyPinPbkdf2Hash: pbkdf2Pair ? pbkdf2Pair.pbkdf2Hash : null,
      pinFailedAttempts: 0,
      pinLockoutUntil: null,
      activeForegroundApp: null,
      lastConnectedAt: nowIso,
      lastSyncAt: nowIso,
      lastHeartbeatAt: nowIso,
      monitoringHistory: [],
      agentTokenHash: sha256(agentToken),
      pairedAt: nowIso,
      lastSeenAt: nowIso,
      revoked: false,
      ownerUserId: rec.creatorUserId ?? null,
      apps: rec.apps && rec.apps.length > 0 ? rec.apps : [],
    };

    store.devices.unshift(device);
    store.sessions.unshift({
      id: crypto.randomUUID(),
      tokenHash: sha256(agentToken),
      role: 'agent',
      label: `${device.name} (${device.model})`,
      deviceId: device.id,
      ip: req.ip || 'agent',
      createdAt: nowIso,
      lastSeenAt: nowIso,
      expiresAt: new Date(Date.now() + 365 * 24 * 60 * 60 * 1000).toISOString(),
      revoked: false,
    });
    saveStore(store);

    rec.status = 'approved';
    rec.issuedDeviceId = deviceId;
    rec.issuedAgentToken = agentToken;
    pairingByPin.delete(rec.pin);

    const waitWs = pairingWaitSockets.get(rec.id);
    if (waitWs && waitWs.readyState === WebSocket.OPEN) {
      waitWs.send(JSON.stringify({ type: 'pairing:approved', deviceId, agentToken }));
    }

    const clientDevice = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:paired', device: clientDevice }, device.ownerUserId);

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Controller',
      deviceId: device.id,
      deviceName: device.name,
      action: 'PAIRING_APPROVED',
      target: device.name,
      status: 'success',
      details: `Approved pairing for ${device.model} via ${device.connectionType}`,
    });

    res.json({ device: clientDevice });
  });

  app.post('/api/pairing/reject', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const pairingId = typeof req.body?.pairingId === 'string' ? req.body.pairingId : '';
    const rec = pairingMap.get(pairingId);
    if (!rec) {
      res.status(404).json({ error: 'Pairing request not found' });
      return;
    }
    if (session?.userRole === 'member' && rec.creatorUserId !== session.userId) {
      res.status(403).json({ error: 'Anda tidak memiliki akses ke permintaan pemasangan ini' });
      return;
    }
    rec.status = 'rejected';
    pairingByPin.delete(rec.pin);

    const waitWs = pairingWaitSockets.get(rec.id);
    if (waitWs && waitWs.readyState === WebSocket.OPEN) {
      waitWs.send(JSON.stringify({ type: 'pairing:rejected' }));
    }

    appendAudit(
      {
        actorType: 'controller',
        actorLabel: session?.label || 'Controller',
        deviceId: null,
        deviceName: rec.deviceName || null,
        action: 'PAIRING_REJECTED',
        target: rec.deviceName || `PIN ${rec.pin}`,
        status: 'denied',
        details: 'Controller rejected incoming pairing request',
      },
      rec.creatorUserId ?? null
    );

    res.json({ ok: true });
  });

  app.post('/api/devices/:id/emergency-pin', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const pin = typeof req.body?.pin === 'string' ? req.body.pin.trim() : '';
    if (!/^\d{6,8}$/.test(pin)) {
      res.status(400).json({ error: 'Emergency PIN must be 6 to 8 numeric digits' });
      return;
    }
    const { salt, hash } = hashSecretScrypt(pin);
    const { pbkdf2Salt, pbkdf2Hash } = hashPinForAgentPbkdf2(pin);
    device.emergencyPinSalt = salt;
    device.emergencyPinHash = hash;
    device.emergencyPinPbkdf2Salt = pbkdf2Salt;
    device.emergencyPinPbkdf2Hash = pbkdf2Hash;
    device.pinFailedAttempts = 0;
    device.pinLockoutUntil = null;
    saveStore(store);

    // Sync PBKDF2-HMAC-SHA256 verifier to Agent for offline emergency PIN verification (never sending plaintext PIN over WS)
    sendToAgent(device.id, {
      type: 'emergency_pin:sync',
      salt,
      hash,
      pbkdf2Salt,
      pbkdf2Hash,
    });

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Controller',
      deviceId: device.id,
      deviceName: device.name,
      action: 'EMERGENCY_PIN_UPDATED',
      target: device.name,
      status: 'success',
      details: 'Updated salted scrypt Owner Emergency PIN hash and synced to Agent',
    });

    broadcastToControllers({ type: 'device:updated', device: sanitizeDeviceForClient(device) }, device.ownerUserId);
    res.json({ device: sanitizeDeviceForClient(device) });
  });

  app.post('/api/devices/:id/command', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const action = typeof req.body?.action === 'string' ? req.body.action : '';
    const packages: string[] = Array.isArray(req.body?.packages)
      ? req.body.packages.filter((p: unknown) => typeof p === 'string')
      : [];
    const targetPackage = typeof req.body?.packageName === 'string' ? req.body.packageName : '';
    const nowIso = new Date().toISOString();

    if (action === 'LOCK_APPS') {
      const blockedCritical = packages.filter((pkg) => SYSTEM_CRITICAL_PACKAGES.has(pkg));
      if (blockedCritical.length > 0) {
        appendAudit({
          actorType: 'controller',
          actorLabel: session.label,
          deviceId: device.id,
          deviceName: device.name,
          action: 'LOCK_APPS_BLOCKED',
          target: blockedCritical.join(', '),
          status: 'blocked',
          details: 'Prevented locking system-critical Android packages to preserve device usability',
        });
        res.status(400).json({
          error: `System-critical packages cannot be locked: ${blockedCritical.join(', ')}`,
        });
        return;
      }

      const delivered = sendToAgent(device.id, {
        type: 'command:dispatch',
        commandId: crypto.randomUUID(),
        action: 'LOCK_APPS',
        packages,
        issuedBy: session.label,
        timestamp: nowIso,
      });

      const canEnforceNow = device.isDeviceOwner || device.hasAccessibilityPermission;
      const lockSet = new Set(packages);
      let count = 0;
      for (const appItem of device.apps) {
        if (lockSet.has(appItem.packageName) && !appItem.isSystemCritical) {
          appItem.desiredLocked = true;
          appItem.locked = false;
          appItem.lockedAt = nowIso;
          appItem.lockedBy = session.label;
          if (!delivered && !canEnforceNow) {
            appItem.lockStatus = 'LOCK_FAILED';
            appItem.lockMode = 'NONE';
            appItem.lockError = 'Izin Aksesibilitas belum aktif di HP target. Aktifkan layanan agar penguncian dapat dikonfirmasi.';
          } else {
            appItem.lockStatus = 'LOCK_PENDING';
            appItem.lockMode = 'NONE';
            appItem.lockError = delivered
              ? 'Menunggu konfirmasi penghalang aktif dari Agen...'
              : 'Perangkat terputus. Akan dikonfirmasi saat Agen terhubung kembali.';
          }
          count++;
        }
      }
      saveStore(store);

      appendAudit({
        actorType: 'controller',
        actorLabel: session.label,
        deviceId: device.id,
        deviceName: device.name,
        action: 'APPS_LOCK_REQUESTED',
        target: `${count} app(s)`,
        status: !delivered && !canEnforceNow ? 'denied' : 'success',
        details: `${packages.join(', ')} (${delivered ? 'awaiting agent confirmation' : 'queued for reconnect'})`,
      });

      const clientDev = sanitizeDeviceForClient(device);
      broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
      res.json({ device: clientDev, delivered });
      return;
    }

    if (action === 'UNLOCK_APPS') {
      const unlockSet = new Set(packages);
      let count = 0;
      for (const appItem of device.apps) {
        if (unlockSet.has(appItem.packageName)) {
          appItem.desiredLocked = false;
          appItem.locked = false;
          appItem.lockStatus = 'UNLOCKED';
          appItem.lockMode = 'NONE';
          appItem.lockError = null;
          appItem.lockedAt = null;
          appItem.lockedBy = null;
          count++;
        }
      }
      saveStore(store);

      const delivered = sendToAgent(device.id, {
        type: 'command:dispatch',
        commandId: crypto.randomUUID(),
        action: 'UNLOCK_APPS',
        packages,
        issuedBy: session.label,
        timestamp: nowIso,
      });

      appendAudit({
        actorType: 'controller',
        actorLabel: session.label,
        deviceId: device.id,
        deviceName: device.name,
        action: 'REMOTE_UNLOCK_APPS',
        target: `${count} app(s)`,
        status: 'success',
        details: `Remote unlock by ${session.label}: ${packages.join(', ')} (${delivered ? 'synced live' : 'queued'})`,
      });

      const clientDev = sanitizeDeviceForClient(device);
      broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
      res.json({ device: clientDev, delivered });
      return;
    }

    if (action === 'SHUTDOWN_DEVICE') {
      res.status(400).json({
        error: 'Matikan perangkat tidak tersedia pada Android non-sistem (memerlukan sertifikat OEM/sistem).',
      });
      return;
    }

    if (action === 'RESTART_DEVICE' && !device.isDeviceOwner) {
      res.status(403).json({
        error: 'Mulai ulang jarak jauh memerlukan mode Pemilik Perangkat (Device Owner).',
      });
      return;
    }

    // Hardware & OS control commands require live WebSocket connection to Agent
    const delivered = sendToAgent(device.id, {
      type: 'command:dispatch',
      commandId: crypto.randomUUID(),
      action,
      packageName: targetPackage,
      issuedBy: session.label,
      timestamp: nowIso,
    });

    if (!delivered) {
      res.status(409).json({
        error: 'Target device is offline. Connect the Agent before sending live hardware commands.',
      });
      return;
    }

    if (action !== 'REQUEST_TELEMETRY') {
      appendAudit({
        actorType: 'controller',
        actorLabel: session.label,
        deviceId: device.id,
        deviceName: device.name,
        action,
        target: targetPackage || device.name,
        status: 'success',
        details: `Dispatched ${action} to ${device.name}`,
      });
    }

    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.json({ device: clientDev, delivered: true });
  });

  // One-tap reconnect for paired devices without re-entering PIN or QR
  app.post('/api/devices/:id/reconnect', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const nowIso = new Date().toISOString();
    const isOnline = agentSockets.has(device.id);
    if (isOnline) {
      device.reconnectRequestedAt = null;
      device.lastSeenAt = nowIso;
      device.networkAvailable = true;
      sendToAgent(device.id, {
        type: 'agent:reconnect_sync',
        requestedBy: session.label,
        timestamp: nowIso,
      });
      sendToAgent(device.id, {
        type: 'command:dispatch',
        commandId: crypto.randomUUID(),
        action: 'REQUEST_TELEMETRY',
        packageName: '',
        issuedBy: session.label,
        timestamp: nowIso,
      });
      saveStore(store);
      const clientDev = sanitizeDeviceForClient(device);
      broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
      res.json({
        ok: true,
        status: 'connected',
        online: true,
        delivered: true,
        device: clientDev,
        message: `Perangkat ${device.name} berhasil dihubungkan kembali.`,
      });
      return;
    }

    device.reconnectRequestedAt = nowIso;
    saveStore(store);
    appendAudit({
      actorType: 'controller',
      actorLabel: session.label,
      deviceId: device.id,
      deviceName: device.name,
      action: 'DEVICE_RECONNECT_REQUESTED',
      target: device.name,
      status: 'success',
      details: 'Permintaan hubungkan kembali dicatat; agen akan tersambung otomatis saat sinyal kembali aktif',
    });
    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.json({
      ok: true,
      status: 'awaiting_agent',
      online: false,
      delivered: false,
      device: clientDev,
      message: `Sinyal ${device.name} belum terdeteksi. Agen akan tersambung otomatis begitu perangkat target kembali online tanpa perlu kode pairing.`,
    });
  });

  app.get('/api/devices/:id/geofences', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    res.json({ geofences: Array.isArray(device.geofences) ? device.geofences : [] });
  });

  app.post('/api/devices/:id/geofences', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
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
    let initialStatus: 'INSIDE' | 'OUTSIDE' | 'UNKNOWN' = 'UNKNOWN';
    if (device.location) {
      const dist = haversineMeters(device.location.latitude, device.location.longitude, latitude, longitude);
      initialStatus = dist <= radiusMeters ? 'INSIDE' : 'OUTSIDE';
    }

    const fence: GeofenceZone = {
      id: `gf_${crypto.randomUUID()}`,
      deviceId: device.id,
      name,
      latitude,
      longitude,
      radiusMeters,
      enabled,
      alertOnEnter,
      alertOnExit,
      lastStatus: initialStatus,
      lastTriggeredAt: null,
      createdAt: new Date().toISOString(),
    };
    if (!Array.isArray(device.geofences)) device.geofences = [];
    device.geofences.unshift(fence);
    saveStore(store);

    sendToAgent(device.id, { type: 'geofence:sync', geofences: device.geofences });
    appendAudit({
      actorType: 'controller',
      actorLabel: session.label,
      deviceId: device.id,
      deviceName: device.name,
      action: 'GEOFENCE_CREATED',
      target: `${name} (${radiusMeters}m)`,
      status: 'success',
      details: `Zona Geofence "${name}" ditambahkan di ${latitude.toFixed(5)}, ${longitude.toFixed(5)} radius ${radiusMeters}m`,
    });
    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.status(201).json({ geofence: fence, geofences: device.geofences, device: clientDev });
  });

  app.put('/api/devices/:id/geofences/:fenceId', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const fence = (device.geofences || []).find((f) => f.id === req.params.fenceId);
    if (!fence) {
      res.status(404).json({ error: 'Zona geofence tidak ditemukan' });
      return;
    }
    if (typeof req.body?.name === 'string' && req.body.name.trim()) {
      fence.name = req.body.name.trim().slice(0, 80);
    }
    if (req.body?.latitude !== undefined) {
      const lat = Number(req.body.latitude);
      if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
        res.status(400).json({ error: 'Koordinat lintang tidak valid' });
        return;
      }
      fence.latitude = lat;
    }
    if (req.body?.longitude !== undefined) {
      const lng = Number(req.body.longitude);
      if (!Number.isFinite(lng) || lng < -180 || lng > 180) {
        res.status(400).json({ error: 'Koordinat bujur tidak valid' });
        return;
      }
      fence.longitude = lng;
    }
    if (req.body?.radiusMeters !== undefined) {
      const r = Number(req.body.radiusMeters);
      if (!Number.isFinite(r) || r < 25 || r > 100000) {
        res.status(400).json({ error: 'Radius geofence harus antara 25 hingga 100.000 meter' });
        return;
      }
      fence.radiusMeters = Math.round(r);
    }
    if (typeof req.body?.enabled === 'boolean') fence.enabled = req.body.enabled;
    if (typeof req.body?.alertOnEnter === 'boolean') fence.alertOnEnter = req.body.alertOnEnter;
    if (typeof req.body?.alertOnExit === 'boolean') fence.alertOnExit = req.body.alertOnExit;

    if (device.location) {
      const dist = haversineMeters(device.location.latitude, device.location.longitude, fence.latitude, fence.longitude);
      fence.lastStatus = dist <= fence.radiusMeters ? 'INSIDE' : 'OUTSIDE';
    }
    saveStore(store);

    sendToAgent(device.id, { type: 'geofence:sync', geofences: device.geofences || [] });
    appendAudit({
      actorType: 'controller',
      actorLabel: session.label,
      deviceId: device.id,
      deviceName: device.name,
      action: 'GEOFENCE_UPDATED',
      target: fence.name,
      status: 'success',
      details: `Zona "${fence.name}" diperbarui (${fence.enabled ? 'Aktif' : 'Nonaktif'}, ${fence.radiusMeters}m)`,
    });
    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.json({ geofence: fence, geofences: device.geofences || [], device: clientDev });
  });

  app.delete('/api/devices/:id/geofences/:fenceId', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const prevLen = (device.geofences || []).length;
    const removed = (device.geofences || []).find((f) => f.id === req.params.fenceId);
    device.geofences = (device.geofences || []).filter((f) => f.id !== req.params.fenceId);
    if (device.geofences.length === prevLen) {
      res.status(404).json({ error: 'Zona geofence tidak ditemukan' });
      return;
    }
    saveStore(store);
    sendToAgent(device.id, { type: 'geofence:sync', geofences: device.geofences });
    appendAudit({
      actorType: 'controller',
      actorLabel: session.label,
      deviceId: device.id,
      deviceName: device.name,
      action: 'GEOFENCE_DELETED',
      target: removed?.name || req.params.fenceId,
      status: 'success',
      details: `Zona Geofence "${removed?.name || req.params.fenceId}" dihapus`,
    });
    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.json({ ok: true, geofences: device.geofences, device: clientDev });
  });

  app.post('/api/agent/heartbeat', requireAgentAuth, (req, res) => {
    const device = (req as Request & { agentDevice?: StoredDevice }).agentDevice!;
    const nowIso = new Date().toISOString();
    device.lastSeenAt = nowIso;
    device.lastHeartbeatAt = nowIso;
    device.networkAvailable = true;
    const reconnectRequested = Boolean(device.reconnectRequestedAt);
    const serverSeesOnline = agentSockets.has(device.id);
    saveStore(store);
    res.json({
      ok: true,
      reconnectRequested,
      serverSeesOnline,
      serverTimeMs: Date.now(),
    });
  });

  // WebRTC ICE Configuration & Live Screen Session Control Endpoints
  app.get('/api/live/ice-config', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    res.json(buildIceServerConfig(session.id));
  });

  app.get('/api/agent/live/ice-config', requireAgentAuth, (req, res) => {
    const device = (req as Request & { agentDevice?: StoredDevice }).agentDevice!;
    res.json(buildIceServerConfig(device.id));
  });

  app.post('/api/devices/:id/live/request', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    const requestedRemoteControl = req.body?.requestRemoteControl === true || req.body?.requestedRemoteControl === true;
    const initiated = createOrInitiateLiveSession(session, device, requestedRemoteControl);
    if (!initiated.ok) {
      res.status(initiated.status).json({ error: initiated.error });
      return;
    }
    res.json({
      sessionId: initiated.live.sessionId,
      deviceId: device.id,
      deviceName: device.name,
      status: initiated.live.status,
      requestedRemoteControl: initiated.live.requestedRemoteControl,
      screenApproved: initiated.live.screenApproved,
      controlApproved: initiated.live.controlApproved,
      ...(initiated.controlToken ? { controlToken: initiated.controlToken } : {}),
      resumed: Boolean(initiated.resumed),
      expiresAt: initiated.live.expiresAt,
      serverTimeMs: Date.now(),
      session: {
        id: initiated.live.sessionId,
        deviceId: device.id,
        status: initiated.live.status,
        requestedRemoteControl: initiated.live.requestedRemoteControl,
        screenApproved: initiated.live.screenApproved,
        controlApproved: initiated.live.controlApproved,
        expiresAt: initiated.live.expiresAt,
      },
      iceServers: initiated.iceConfig.iceServers,
      hasTurn: initiated.iceConfig.hasTurn,
    });
  });

  app.post('/api/live/:sessionId/stop', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const live = liveSessions.get(req.params.sessionId);
    if (!live) {
      res.json({ ok: true, alreadyStopped: true });
      return;
    }
    const isAdmin = !session.userRole || session.userRole === 'admin';
    const sameUser = Boolean(session.userId && live.userId === session.userId);
    if (live.controllerSessionId !== session.id && !isAdmin && !sameUser) {
      res.status(403).json({ error: 'Anda tidak memiliki akses untuk menghentikan sesi Live Screen ini' });
      return;
    }
    stopLiveSession(
      live.sessionId,
      'Sesi Live Screen dihentikan oleh Pengendali',
      'controller',
      session.label
    );
    res.json({ ok: true });
  });

  // Owner Emergency PIN verification from Agent (supports offline fallback when Android verifies locally, or server verification)
  app.post('/api/agent/verify-emergency-pin', requireAgentAuth, (req, res) => {
    const device = (req as Request & { agentDevice?: StoredDevice }).agentDevice!;
    const pin = typeof req.body?.pin === 'string' ? req.body.pin.trim() : '';
    const packageName = typeof req.body?.packageName === 'string' ? req.body.packageName.trim() : '';
    const now = Date.now();

    if (!device.emergencyPinHash || !device.emergencyPinSalt) {
      res.status(400).json({ error: 'Emergency PIN has not been configured for this device' });
      return;
    }

    if (device.pinLockoutUntil && device.pinLockoutUntil > now) {
      const waitSec = Math.ceil((device.pinLockoutUntil - now) / 1000);
      res.status(429).json({
        error: `PIN locked due to too many failed attempts. Try again in ${waitSec}s.`,
        lockoutUntil: device.pinLockoutUntil,
      });
      return;
    }

    const valid = verifySecretScrypt(pin, device.emergencyPinSalt, device.emergencyPinHash);
    if (!valid) {
      device.pinFailedAttempts += 1;
      if (device.pinFailedAttempts >= 5) {
        device.pinLockoutUntil = now + 5 * 60 * 1000;
      }
      saveStore(store);

      appendAudit({
        actorType: 'owner_pin',
        actorLabel: `Device Owner (${device.name})`,
        deviceId: device.id,
        deviceName: device.name,
        action: 'EMERGENCY_PIN_FAILED',
        target: packageName || 'App Locker',
        status: 'denied',
        details: `Failed Owner Emergency PIN attempt (${device.pinFailedAttempts}/5)`,
      });

      broadcastToControllers({ type: 'device:updated', device: sanitizeDeviceForClient(device) }, device.ownerUserId);
      res.status(401).json({
        error: device.pinFailedAttempts >= 5
          ? 'Too many failed attempts. Emergency PIN locked for 5 minutes.'
          : `Incorrect Emergency PIN (${5 - device.pinFailedAttempts} attempts remaining)`,
        remainingAttempts: Math.max(0, 5 - device.pinFailedAttempts),
        lockoutUntil: device.pinLockoutUntil,
      });
      return;
    }

    device.pinFailedAttempts = 0;
    device.pinLockoutUntil = null;
    let unlockedCount = 0;
    for (const appItem of device.apps) {
      const normalized = normalizeAppItem(appItem);
      const isCurrentlyLocked = normalized.desiredLocked || normalized.locked || normalized.lockStatus === 'LOCKED_CONFIRMED' || normalized.lockStatus === 'LOCK_PENDING';
      if (packageName ? appItem.packageName === packageName : isCurrentlyLocked) {
        if (isCurrentlyLocked) {
          appItem.desiredLocked = false;
          appItem.locked = false;
          appItem.lockStatus = 'UNLOCKED';
          appItem.lockMode = 'NONE';
          appItem.lockError = null;
          appItem.lockedAt = null;
          appItem.lockedBy = null;
          unlockedCount++;
        }
      }
    }
    saveStore(store);

    appendAudit({
      actorType: 'owner_pin',
      actorLabel: `Device Owner (${device.name})`,
      deviceId: device.id,
      deviceName: device.name,
      action: 'EMERGENCY_PIN_UNLOCK',
      target: packageName || `${unlockedCount} locked app(s)`,
      status: 'success',
      details: 'Owner Emergency PIN verified; unlocked app access only (no controller privileges granted)',
    });

    const clientDev = sanitizeDeviceForClient(device);
    broadcastToControllers({ type: 'device:updated', device: clientDev }, device.ownerUserId);
    res.json({ ok: true, unlockedCount, device: clientDev });
  });

  app.post('/api/devices/:id/revoke', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const device = store.devices.find((d) => d.id === req.params.id && !d.revoked);
    if (!device) {
      res.status(404).json({ error: 'Device not found' });
      return;
    }
    if (!canUserAccessDevice(session, device)) {
      res.status(403).json({ error: 'Anda tidak memiliki izin akses untuk perangkat ini' });
      return;
    }
    device.revoked = true;
    for (const s of store.sessions) {
      if (s.deviceId === device.id) {
        s.revoked = true;
      }
    }
    saveStore(store);

    const ws = agentSockets.get(device.id);
    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify({ type: 'session:revoked', reason: 'Device revoked by Controller' }));
      ws.close(4003, 'Device revoked');
      agentSockets.delete(device.id);
    }

    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Controller',
      deviceId: device.id,
      deviceName: device.name,
      action: 'DEVICE_REVOKED',
      target: device.name,
      status: 'success',
      details: 'Revoked device credentials and closed active WebSocket session',
    });

    broadcastToControllers({ type: 'device:revoked', deviceId: device.id }, device.ownerUserId);
    res.json({ ok: true });
  });

  app.get('/api/sessions', requireControllerAuth, (req, res) => {
    const currentSession = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    const isMember = currentSession?.userRole === 'member';
    const ownedIds = isMember
      ? new Set(store.devices.filter((d) => !d.revoked && d.ownerUserId === currentSession.userId).map((d) => d.id))
      : null;

    const sessions = store.sessions
      .filter((s) => {
        if (!isMember) return true;
        if (s.role === 'controller') return s.userId === currentSession?.userId;
        return Boolean(s.deviceId && ownedIds?.has(s.deviceId));
      })
      .map((s) => ({
        id: s.id,
        role: s.role,
        label: s.label,
        deviceId: s.deviceId,
        ip: s.ip,
        createdAt: s.createdAt,
        lastSeenAt: s.lastSeenAt,
        activeWs: s.role === 'controller'
          ? (controllerSockets.get(s.id)?.size ?? 0) > 0
          : Boolean(s.deviceId && agentSockets.has(s.deviceId)),
        revoked: s.revoked,
      }));
    res.json({ sessions });
  });

  app.post('/api/sessions/emergency-disconnect', requireControllerAuth, (req, res) => {
    const currentSession = (req as Request & { controllerSession?: StoredSession }).controllerSession!;
    const isMember = currentSession.userRole === 'member';
    let closedAgents = 0;
    for (const [deviceId, ws] of agentSockets.entries()) {
      if (isMember) {
        const dev = store.devices.find((d) => d.id === deviceId);
        if (!dev || !canUserAccessDevice(currentSession, dev)) continue;
      }
      if (ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({ type: 'emergency:disconnect', reason: 'Emergency Disconnect triggered by Controller' }));
        ws.close(4009, 'Emergency disconnect');
        closedAgents++;
      }
      agentSockets.delete(deviceId);
    }

    appendAudit({
      actorType: 'controller',
      actorLabel: currentSession.label,
      deviceId: null,
      deviceName: isMember ? 'Owned Agents' : 'All Connected Agents',
      action: 'EMERGENCY_DISCONNECT',
      target: `${closedAgents} active agent socket(s)`,
      status: 'success',
      details: 'Immediately terminated active remote agent connections',
    }, isMember ? currentSession.userId : '__ADMIN_OR_OPERATOR__');

    broadcastToControllers(
      { type: 'devices:all_offline' },
      isMember ? currentSession.userId : undefined
    );
    res.json({ ok: true, closedAgents });
  });

  app.get('/api/audit-logs', requireControllerAuth, (req, res) => {
    const currentSession = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (currentSession?.userRole === 'member') {
      const ownedIds = new Set(
        store.devices.filter((d) => d.ownerUserId === currentSession.userId).map((d) => d.id)
      );
      const filtered = store.auditLogs.filter(
        (l) => (l.deviceId && ownedIds.has(l.deviceId)) || l.actorLabel === currentSession.label
      );
      res.json({ logs: filtered });
      return;
    }
    res.json({ logs: store.auditLogs });
  });

  // Project Source Explorer & Wispbyte Deploy APIs (Admin ONLY + strict path confinement inside /NEXUS-REMOTE/)
  app.get('/api/project/tree', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat mengakses kode sumber proyek' });
      return;
    }
    const tree = buildProjectTree(NEXUS_PROJECT_DIR, NEXUS_PROJECT_DIR);
    res.json({ root: 'NEXUS-REMOTE', tree });
  });

  app.get('/api/project/file', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat membaca file kode sumber' });
      return;
    }
    const relPath = typeof req.query.path === 'string' ? req.query.path : '';
    if (!relPath) {
      res.status(400).json({ error: 'Missing file path' });
      return;
    }
    const resolvedPath = path.resolve(NEXUS_PROJECT_DIR, relPath);
    if (!resolvedPath.startsWith(NEXUS_PROJECT_DIR + path.sep)) {
      res.status(403).json({ error: 'Path outside NEXUS-REMOTE repository' });
      return;
    }
    if (!fs.existsSync(resolvedPath) || fs.statSync(resolvedPath).isDirectory()) {
      res.status(404).json({ error: 'File not found' });
      return;
    }
    const content = fs.readFileSync(resolvedPath, 'utf-8');
    res.json({ path: relPath, content });
  });

  app.get('/api/admin/backend-update-status', requireControllerAuth, async (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat memeriksa status pembaruan backend' });
      return;
    }
    const forceRefresh = req.query.refresh === '1' || req.query.refresh === 'true';
    const statusPayload = await buildBackendUpdateStatus(forceRefresh);
    res.json(statusPayload);
  });

  app.post('/api/admin/backend-update-ack', requireControllerAuth, async (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (session?.userRole && session.userRole !== 'admin') {
      res.status(403).json({ error: 'Hanya Admin yang dapat menyinkronkan status pembaruan backend' });
      return;
    }
    const snapshot = computeWorkspaceBackendSnapshot();
    const remote = await fetchRemoteBackendManifest(!remoteManifestCache?.data).catch(() => null);
    const nowIso = new Date().toISOString();
    store.lastWispbyteExport = {
      filesHash: snapshot.filesHash,
      exportedAt: nowIso,
      backendVersion: snapshot.backendVersion,
      fileHashes: snapshot.fileHashes,
      distAssetHashes: store.lastWispbyteExport?.distAssetHashes,
      acknowledgedRemoteHash:
        remote?.backendBuildHash ?? store.lastWispbyteExport?.acknowledgedRemoteHash ?? null,
      acknowledgedRemoteVersion:
        remote?.backendVersion ?? remote?.versionName ?? store.lastWispbyteExport?.acknowledgedRemoteVersion ?? null,
    };
    saveStore(store);
    appendAudit({
      actorType: 'controller',
      actorLabel: session?.label || 'Admin',
      deviceId: null,
      deviceName: null,
      action: 'BACKEND_DEPLOY_SYNCED',
      target: 'Wispbyte Server',
      status: 'success',
      details: `Admin menandai file backend & website (hash ${snapshot.filesHash.slice(0, 12)}) sudah diperbarui di server`,
    });
    broadcastToControllers({ type: 'backend:update_status' }, '__ADMIN_ONLY__');
    const updatedStatus = await buildBackendUpdateStatus(false);
    res.json({ ok: true, status: updatedStatus });
  });

  app.post('/api/project/wispbyte-ticket', requireControllerAuth, (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (!session || (session.userRole && session.userRole !== 'admin')) {
      res.status(403).json({ error: 'Hanya Admin yang dapat membuat tiket unduhan Wispbyte' });
      return;
    }
    const dlToken = issueAdminDownloadTicket(session);
    res.json({ dlToken, expiresInSec: 1800 });
  });

  app.get('/api/project/download-zip', async (req, res) => {
    const auth = resolveAdminDownloadAuth(req);
    if (!auth.ok) {
      sendDownloadError(req, res, auth.status, auth.error);
      return;
    }
    if (!fs.existsSync(NEXUS_PROJECT_DIR)) {
      sendDownloadError(req, res, 404, 'NEXUS-REMOTE directory not found');
      return;
    }
    const zip = new JSZip();
    const rootFolder = zip.folder('NEXUS-REMOTE');
    if (rootFolder) {
      addDirToZip(rootFolder, NEXUS_PROJECT_DIR);
    }
    const buffer = await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' });
    res.setHeader('Content-Type', 'application/zip');
    res.setHeader('Content-Disposition', 'attachment; filename="NEXUS-REMOTE-project.zip"');
    res.send(buffer);
  });

  interface CachedWispbyteZip {
    cacheKey: string;
    buffer: Buffer;
    filename: string;
    mode: 'delta' | 'full';
    includedFiles: string[];
    snapshot: ReturnType<typeof computeWorkspaceBackendSnapshot>;
    nextDistAssetHashes: Record<string, string> | undefined;
    exportedAt: string;
  }

  let wispbyteZipCache: CachedWispbyteZip | null = null;
  let wispbyteBuildInFlight: Promise<
    | { ok: true; data: CachedWispbyteZip }
    | { ok: false; status: number; error: string; needsUpdate?: boolean }
  > | null = null;

  async function buildWispbyteZipPackage(
    forceFull: boolean
  ): Promise<
    | { ok: true; data: CachedWispbyteZip }
    | { ok: false; status: number; error: string; needsUpdate?: boolean }
  > {
    const serverTsPath = path.resolve(ROOT_DIR, 'server.ts');
    const fallbackDistDir = path.resolve(ROOT_DIR, 'dist');
    const envExamplePath = path.resolve(ROOT_DIR, '.env.example');
    const snapshot = computeWorkspaceBackendSnapshot();
    if (snapshot.mode !== 'workspace' || !fs.existsSync(serverTsPath)) {
      return {
        ok: false,
        status: 400,
        error:
          'Paket ZIP Wispbyte hanya dapat dibuat dari workspace pengembangan (tidak tersedia di server Wispbyte berjalan).',
      };
    }

    const lastExport = store.lastWispbyteExport ?? null;
    const isDelta = Boolean(lastExport) && !forceFull;

    const prevHashes = lastExport?.fileHashes ?? {};
    const allKeys = new Set([...Object.keys(snapshot.fileHashes), ...Object.keys(prevHashes)]);
    const changedSourceFiles = Array.from(allKeys).filter((k) => snapshot.fileHashes[k] !== prevHashes[k]);

    const needIndexJs = !isDelta || changedSourceFiles.includes('server.ts');
    const needDist =
      !isDelta ||
      changedSourceFiles.some((f) => f.startsWith('src/') || f === 'index.html' || f === 'vite.config.ts');
    const needPackageJson = !isDelta || changedSourceFiles.includes('package.json');
    const needEnvExample =
      fs.existsSync(envExamplePath) && (!isDelta || changedSourceFiles.includes('.env.example'));

    if (isDelta && !needIndexJs && !needDist && !needPackageJson && !needEnvExample) {
      return {
        ok: false,
        status: 409,
        error: 'Tidak ada file backend server yang berubah sejak sinkronisasi terakhir.',
        needsUpdate: false,
      };
    }

    const cacheKey = `${snapshot.filesHash}:${isDelta ? `delta:${lastExport?.filesHash ?? ''}` : 'full'}`;
    if (wispbyteZipCache && wispbyteZipCache.cacheKey === cacheKey) {
      return { ok: true, data: wispbyteZipCache };
    }

    if (wispbyteBuildInFlight) {
      const pending = await wispbyteBuildInFlight;
      if (pending.ok && pending.data.cacheKey === cacheKey) {
        return pending;
      }
    }

    const runBuild = async (): Promise<
      | { ok: true; data: CachedWispbyteZip }
      | { ok: false; status: number; error: string; needsUpdate?: boolean }
    > => {
      const wispbyteDistDir = path.resolve(ROOT_DIR, '.wispbyte-dist');
      try {
        const zip = new JSZip();
        const includedFiles: string[] = [];

        let nextDistAssetHashes: Record<string, string> | undefined = lastExport?.distAssetHashes;
        if (needDist) {
          let builtDistDir = fallbackDistDir;
          if (process.env.NEXUS_SKIP_VITE !== 'true' && fs.existsSync(path.resolve(ROOT_DIR, 'vite.config.ts'))) {
            const viteMod = 'vite';
            const { build } = await import(/* @vite-ignore */ viteMod);
            await build({
              root: ROOT_DIR,
              logLevel: 'silent',
              publicDir: hasNonAistudioPublicAssets() ? path.resolve(ROOT_DIR, 'public') : false,
              build: {
                outDir: wispbyteDistDir,
                emptyOutDir: true,
              },
            });
            builtDistDir = wispbyteDistDir;
          }
          if (fs.existsSync(builtDistDir)) {
            const distRelFiles: string[] = [];
            collectFilesRecursively(builtDistDir, builtDistDir, distRelFiles);
            distRelFiles.sort();

            const currentDistHashes: Record<string, string> = {};
            for (const rel of distRelFiles) {
              const abs = path.resolve(builtDistDir, rel);
              if (!abs.startsWith(builtDistDir + path.sep)) continue;
              currentDistHashes[rel] = crypto.createHash('sha256').update(fs.readFileSync(abs)).digest('hex');
            }
            const prevDistHashes = isDelta ? (lastExport?.distAssetHashes ?? {}) : {};
            const distZip = zip.folder('dist');
            let addedDistCount = 0;
            if (distZip) {
              for (const rel of distRelFiles) {
                const hashChanged =
                  !isDelta || !lastExport?.distAssetHashes || prevDistHashes[rel] !== currentDistHashes[rel];
                if (hashChanged || rel === 'index.html') {
                  const abs = path.resolve(builtDistDir, rel);
                  distZip.file(rel, fs.readFileSync(abs));
                  addedDistCount++;
                }
              }
            }
            nextDistAssetHashes = currentDistHashes;
            if (addedDistCount > 0) {
              includedFiles.push(
                isDelta && lastExport?.distAssetHashes ? `dist/ (${addedDistCount} file berubah)` : 'dist/'
              );
            }
          }
        }

        if (needIndexJs) {
          const esbuildMod = 'esbuild';
          const esbuild = await import(/* @vite-ignore */ esbuildMod);
          const compiled = await esbuild.build({
            entryPoints: [serverTsPath],
            bundle: true,
            platform: 'node',
            format: 'esm',
            target: 'node22',
            write: false,
            external: ['express', 'ws', 'qrcode', 'jszip', 'dotenv', 'vite', 'esbuild'],
          });

          const indexJsCode = compiled.outputFiles?.[0]?.text;
          if (!indexJsCode) {
            return { ok: false, status: 500, error: 'Gagal mengompilasi index.js untuk Wispbyte' };
          }
          zip.file('index.js', indexJsCode);
          includedFiles.push('index.js');
        }

        if (needPackageJson) {
          const wispbytePkg = {
            name: 'nexus-remote-wispbyte',
            version: '1.0.0',
            private: true,
            type: 'module',
            main: 'index.js',
            scripts: {
              start: 'node index.js',
            },
            dependencies: {
              dotenv: '^17.2.3',
              express: '^4.21.2',
              jszip: '^3.10.2',
              qrcode: '^1.5.4',
              ws: '^8.23.2',
            },
          };
          zip.file('package.json', JSON.stringify(wispbytePkg, null, 2));
          includedFiles.push('package.json');
        }

        if (needEnvExample && fs.existsSync(envExamplePath)) {
          zip.file('.env.example', fs.readFileSync(envExamplePath, 'utf-8'));
          includedFiles.push('.env.example');
        }

        const exportedAt = new Date().toISOString();
        const guideTxt = isDelta
          ? [
              'NEXUS REMOTE - PAKET PEMBARUAN DELTA WISPBYTE',
              '===============================================',
              `Mode: HANYA FILE YANG BERUBAH (${includedFiles.join(', ')})`,
              'File lain yang tidak berubah sengaja tidak disertakan agar upload cepat.',
              '',
              'Langkah update di Wispbyte:',
              '1. Buka panel Wispbyte -> File Manager (/home/container/).',
              '2. Upload & Extract/Timpa file dari ZIP ini ke /home/container/.',
              '3. Restart server Wispbyte jika index.js atau package.json diperbarui.',
              '',
            ].join('\n')
          : [
              'NEXUS REMOTE - PANDUAN UPLOAD LENGKAP KE WISPBYTE',
              '==================================================',
              '1. Buka panel Wispbyte Anda -> Data & Cadangan (File Manager).',
              '2. Upload file nexus-wispbyte-deploy.zip ke folder utama (/home/container/).',
              '3. Klik file ZIP tersebut lalu pilih Extract / Unarchive agar file berada di /home/container/.',
              '4. Pastikan Docker Image adalah nodejs_22 dan Startup menunjuk ke index.js.',
              '5. Klik Start / Mulai pada panel Wispbyte.',
              '',
            ].join('\n');

        const wispbyteBuildMeta = {
          backendVersion: snapshot.backendVersion,
          buildHash: snapshot.filesHash,
          exportedAt,
          updateMode: isDelta ? 'delta' : 'full',
          includedFiles,
        };

        zip.file('wispbyte-build.json', JSON.stringify(wispbyteBuildMeta, null, 2));
        zip.file('BACA-SAYA-WISPBYTE.txt', guideTxt);

        const buffer = await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' });
        const filename = isDelta ? 'nexus-wispbyte-update-delta.zip' : 'nexus-wispbyte-deploy.zip';
        const data: CachedWispbyteZip = {
          cacheKey,
          buffer,
          filename,
          mode: isDelta ? 'delta' : 'full',
          includedFiles,
          snapshot,
          nextDistAssetHashes,
          exportedAt,
        };
        wispbyteZipCache = data;
        return { ok: true, data };
      } catch (err) {
        return {
          ok: false,
          status: 500,
          error: err instanceof Error ? err.message : 'Gagal membuat paket ZIP Wispbyte',
        };
      } finally {
        if (fs.existsSync(wispbyteDistDir)) {
          fs.rmSync(wispbyteDistDir, { recursive: true, force: true });
        }
      }
    };

    const currentPromise = runBuild();
    wispbyteBuildInFlight = currentPromise;
    try {
      return await currentPromise;
    } finally {
      if (wispbyteBuildInFlight === currentPromise) {
        wispbyteBuildInFlight = null;
      }
    }
  }

  app.post('/api/project/prepare-wispbyte-zip', requireControllerAuth, async (req, res) => {
    const session = (req as Request & { controllerSession?: StoredSession }).controllerSession;
    if (!session || (session.userRole && session.userRole !== 'admin')) {
      res.status(403).json({ error: 'Hanya Admin yang dapat menyiapkan paket Wispbyte' });
      return;
    }
    const forceFull = req.query.full === '1' || req.query.full === 'true' || req.body?.full === true;
    const result = await buildWispbyteZipPackage(forceFull);
    if (!result.ok) {
      res.status(result.status).json({
        error: result.error,
        ...(result.needsUpdate !== undefined ? { needsUpdate: result.needsUpdate } : {}),
      });
      return;
    }
    res.json({
      ok: true,
      filename: result.data.filename,
      mode: result.data.mode,
      sizeBytes: result.data.buffer.length,
      includedFiles: result.data.includedFiles,
    });
  });

  app.get('/api/project/download-wispbyte-zip', async (req, res) => {
    const auth = resolveAdminDownloadAuth(req);
    if (!auth.ok) {
      sendDownloadError(req, res, auth.status, auth.error);
      return;
    }
    const forceFull = req.query.full === '1' || req.query.full === 'true';
    const result = await buildWispbyteZipPackage(forceFull);
    if (!result.ok) {
      if (typeof req.query.dlToken === 'string' && String(req.headers.accept || '').includes('text/html')) {
        sendDownloadError(req, res, result.status, result.error);
      } else {
        res.status(result.status).json({
          error: result.error,
          ...(result.needsUpdate !== undefined ? { needsUpdate: result.needsUpdate } : {}),
        });
      }
      return;
    }

    const remote = remoteManifestCache?.data ?? null;
    store.lastWispbyteExport = {
      filesHash: result.data.snapshot.filesHash,
      exportedAt: result.data.exportedAt,
      backendVersion: result.data.snapshot.backendVersion,
      fileHashes: result.data.snapshot.fileHashes,
      distAssetHashes: result.data.nextDistAssetHashes,
      acknowledgedRemoteHash:
        remote?.backendBuildHash ?? store.lastWispbyteExport?.acknowledgedRemoteHash ?? null,
      acknowledgedRemoteVersion:
        remote?.backendVersion ?? remote?.versionName ?? store.lastWispbyteExport?.acknowledgedRemoteVersion ?? null,
    };
    saveStore(store);
    wispbyteZipCache = null;
    broadcastToControllers({ type: 'backend:update_status' }, '__ADMIN_ONLY__');

    res.setHeader('Content-Type', 'application/zip');
    res.setHeader('Content-Length', String(result.data.buffer.length));
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Content-Disposition', `attachment; filename="${result.data.filename}"`);
    res.setHeader('X-Nexus-Wispbyte-Mode', result.data.mode);
    res.setHeader('X-Nexus-Wispbyte-Included', result.data.includedFiles.join(','));
    res.send(result.data.buffer);
  });

  // WebSocket Upgrade Handling on Port 3000
  server.on('upgrade', (request, socket, head) => {
    const url = new URL(request.url || '/', `http://${request.headers.host || 'localhost'}`);
    if (url.pathname !== '/ws') {
      socket.destroy();
      return;
    }

    const role = url.searchParams.get('role');
    if (role === 'controller') {
      const token = url.searchParams.get('token');
      const session = findValidControllerSession(token);
      if (!session) {
        socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
        socket.destroy();
        return;
      }
      wss.handleUpgrade(request, socket, head, (ws) => {
        const pendingCtrlTimer = liveDisconnectTimers.get(`controller:${session.id}`);
        if (pendingCtrlTimer) {
          clearTimeout(pendingCtrlTimer);
          liveDisconnectTimers.delete(`controller:${session.id}`);
        }
        if (!controllerSockets.has(session.id)) {
          controllerSockets.set(session.id, new Set());
        }
        controllerSockets.get(session.id)!.add(ws);

        ws.send(JSON.stringify({
          type: 'init',
          devices: store.devices.filter((d) => !d.revoked && canUserAccessDevice(session, d)).map(sanitizeDeviceForClient),
        }));

        for (const live of liveSessions.values()) {
          if (live.screenApproved && live.status !== 'STOPPED' && live.status !== 'REJECTED') {
            const dev = store.devices.find((d) => d.id === live.deviceId && !d.revoked);
            if (!dev || !agentSockets.has(dev.id)) continue;
            if (!canReclaimLiveSession(live, session, dev)) continue;
            const { rawControlToken, iceConfig } = resumeApprovedLiveSessionForController(live, session, dev);
            ws.send(JSON.stringify({
              type: 'live:approved',
              sessionId: live.sessionId,
              deviceId: live.deviceId,
              deviceName: dev.name,
              screenApproved: true,
              controlApproved: live.controlApproved,
              ...(rawControlToken ? { controlToken: rawControlToken } : {}),
              expiresAt: live.expiresAt,
              serverTimeMs: Date.now(),
              iceServers: iceConfig.iceServers,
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
              const targetDeviceId = typeof msg.deviceId === 'string' ? msg.deviceId.trim() : '';
              const targetDev = store.devices.find((d) => d.id === targetDeviceId && !d.revoked);
              if (!targetDev || !canUserAccessDevice(session, targetDev)) {
                ws.send(JSON.stringify({
                  type: 'live:error',
                  deviceId: targetDeviceId,
                  error: 'Perangkat target tidak ditemukan atau tidak diizinkan',
                }));
                return;
              }
              const wantControl = msg.requestedRemoteControl === true || msg.requestRemoteControl === true;
              const initiated = createOrInitiateLiveSession(session, targetDev, wantControl);
              if (!initiated.ok) {
                ws.send(JSON.stringify({
                  type: 'live:error',
                  deviceId: targetDeviceId,
                  error: initiated.error,
                }));
                return;
              }
              ws.send(JSON.stringify({
                type: 'live:requested',
                sessionId: initiated.live.sessionId,
                deviceId: targetDev.id,
                deviceName: targetDev.name,
                status: initiated.live.status,
                requestedRemoteControl: initiated.live.requestedRemoteControl,
                screenApproved: initiated.live.screenApproved,
                controlApproved: initiated.live.controlApproved,
                ...(initiated.controlToken ? { controlToken: initiated.controlToken } : {}),
                resumed: Boolean(initiated.resumed),
                expiresAt: initiated.live.expiresAt,
                serverTimeMs: Date.now(),
                iceServers: initiated.iceConfig.iceServers,
                hasTurn: initiated.iceConfig.hasTurn,
              }));
              return;
            }

            const sessionId = typeof msg.sessionId === 'string' ? msg.sessionId.trim() : '';
            if (!sessionId) return;
            const live = liveSessions.get(sessionId);
            if (!live || live.controllerSessionId !== session.id) {
              if (msgType.startsWith('live:')) {
                ws.send(JSON.stringify({
                  type: 'live:stopped',
                  sessionId,
                  reason: 'Sesi Live Screen tidak aktif atau sudah kedaluwarsa',
                }));
              }
              return;
            }

            if (live.expiresAt > 0 && Date.now() >= live.expiresAt) {
              stopLiveSession(sessionId, 'Batas waktu sesi Live Screen habis', 'system', 'NEXUS System');
              return;
            }

            if (msgType === 'live:stop') {
              const reason = typeof msg.reason === 'string' && msg.reason.trim()
                ? msg.reason.trim().slice(0, 120)
                : 'Sesi Live Screen dihentikan oleh Pengendali';
              stopLiveSession(sessionId, reason, 'controller', session.label);
              return;
            }

            if (msgType === 'live:answer') {
              if (!live.screenApproved) return;
              sendToAgent(live.deviceId, {
                type: 'live:answer',
                sessionId,
                sdp: msg.sdp,
              });
              return;
            }

            if (msgType === 'live:ice') {
              if (!live.screenApproved) return;
              sendToAgent(live.deviceId, {
                type: 'live:ice',
                sessionId,
                candidate: msg.candidate,
                sdpMid: msg.sdpMid,
                sdpMLineIndex: msg.sdpMLineIndex,
              });
              return;
            }

            if (msgType === 'live:lan_candidates') {
              if (!live.screenApproved) return;
              sendToAgent(live.deviceId, {
                type: 'live:lan_candidates',
                sessionId,
                candidates: Array.isArray(msg.candidates) ? msg.candidates.slice(0, 12) : [],
              });
              return;
            }

            if (msgType === 'live:quality_hint') {
              if (!live.screenApproved) return;
              const tier = msg.tier === 'HIGH' || msg.tier === 'LOW' ? msg.tier : 'BALANCED';
              live.qualityTier = tier;
              sendToAgent(live.deviceId, {
                type: 'live:quality_hint',
                sessionId,
                tier,
                maxBitrateKbps: typeof msg.maxBitrateKbps === 'number' ? msg.maxBitrateKbps : undefined,
                maxFps: typeof msg.maxFps === 'number' ? msg.maxFps : undefined,
                scaleDownBy: typeof msg.scaleDownBy === 'number' ? msg.scaleDownBy : undefined,
              });
              return;
            }

            if (msgType === 'live:heartbeat') {
              live.lastHeartbeatAt = Date.now();
              return;
            }

            if (msgType === 'live:relay_mode') {
              if (!live.screenApproved) return;
              sendToAgent(live.deviceId, {
                type: 'live:relay_mode',
                sessionId,
                enabled: Boolean(msg.enabled),
              });
              return;
            }

            if (msgType === 'live:control') {
              const validation = validateLiveControlFrame(live, msg);
              if (!validation.ok) {
                const targetDev = store.devices.find((d) => d.id === live.deviceId);
                appendAudit({
                  actorType: 'controller',
                  actorLabel: session.label,
                  deviceId: live.deviceId,
                  deviceName: targetDev?.name ?? live.deviceId,
                  action: validation.auditAction,
                  target: typeof msg.command === 'string' ? msg.command : 'REMOTE_CONTROL',
                  status: 'denied',
                  details: validation.reason,
                });
                ws.send(JSON.stringify({
                  type: 'live:control_ack',
                  sessionId,
                  seq: msg.seq ?? -1,
                  command: msg.command ?? '',
                  success: false,
                  message: validation.reason,
                }));
                return;
              }
              sendToAgent(live.deviceId, validation.sanitized);
            }
          } catch {
            // ignore malformed JSON
          }
        });

        ws.on('close', () => {
          controllerSockets.get(session.id)?.delete(ws);
          if ((controllerSockets.get(session.id)?.size ?? 0) === 0) {
            const hasLive = Array.from(liveSessions.values()).some((l) => l.controllerSessionId === session.id);
            if (hasLive) {
              const key = `controller:${session.id}`;
              const prev = liveDisconnectTimers.get(key);
              if (prev) clearTimeout(prev);
              const timer = setTimeout(() => {
                liveDisconnectTimers.delete(key);
                if ((controllerSockets.get(session.id)?.size ?? 0) > 0) return;
                for (const [liveId, live] of Array.from(liveSessions.entries())) {
                  if (live.controllerSessionId === session.id) {
                    stopLiveSession(
                      liveId,
                      'Koneksi Pengendali terputus dari server',
                      'system',
                      session.label
                    );
                  }
                }
              }, LIVE_RECONNECT_GRACE_MS);
              timer.unref();
              liveDisconnectTimers.set(key, timer);
            }
          }
        });
      });
      return;
    }

    if (role === 'pairing-wait') {
      const pairingId = url.searchParams.get('pairingId') || '';
      const waitToken = url.searchParams.get('waitToken') || '';
      const rec = pairingMap.get(pairingId);
      if (!rec || rec.agentWaitToken !== waitToken) {
        socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
        socket.destroy();
        return;
      }
      wss.handleUpgrade(request, socket, head, (ws) => {
        pairingWaitSockets.set(pairingId, ws);
        if (rec.status === 'approved') {
          ws.send(JSON.stringify({
            type: 'pairing:approved',
            deviceId: rec.issuedDeviceId,
            agentToken: rec.issuedAgentToken,
          }));
        }
        ws.on('close', () => {
          pairingWaitSockets.delete(pairingId);
        });
      });
      return;
    }

    if (role === 'agent') {
      const deviceId = url.searchParams.get('deviceId') || '';
      const agentToken = url.searchParams.get('token') || '';
      const tokenHash = sha256(agentToken);
      const device = store.devices.find(
        (d) => d.id === deviceId && d.agentTokenHash === tokenHash && !d.revoked
      );
      if (!device) {
        socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
        socket.destroy();
        return;
      }

      wss.handleUpgrade(request, socket, head, (ws) => {
        const pendingAgentTimer = liveDisconnectTimers.get(`agent:${device.id}`);
        if (pendingAgentTimer) {
          clearTimeout(pendingAgentTimer);
          liveDisconnectTimers.delete(`agent:${device.id}`);
        }
        const existing = agentSockets.get(device.id);
        const nowConnectedIso = new Date().toISOString();
        agentSockets.set(device.id, ws);
        if (existing && existing.readyState === WebSocket.OPEN) {
          existing.close(4000, 'Replaced by new connection');
        }
        device.lastSeenAt = nowConnectedIso;
        device.lastConnectedAt = nowConnectedIso;
        device.lastHeartbeatAt = nowConnectedIso;
        device.networkAvailable = true;
        device.reconnectRequestedAt = null;
        saveStore(store);

        // Send authoritative desired lock state and emergency PIN verifier to agent immediately on connect
        ws.send(JSON.stringify({
          type: 'agent:sync',
          device: sanitizeDeviceForClient(device),
          lockedPackages: device.apps
            .map(normalizeAppItem)
            .filter((a) => !a.isSystemCritical && (a.desiredLocked || a.lockStatus === 'LOCKED_CONFIRMED' || a.lockStatus === 'LOCK_PENDING'))
            .map((a) => a.packageName),
          geofences: Array.isArray(device.geofences) ? device.geofences : [],
          emergencyPinSalt: device.emergencyPinSalt,
          emergencyPinHash: device.emergencyPinHash,
          emergencyPinPbkdf2Salt: device.emergencyPinPbkdf2Salt ?? null,
          emergencyPinPbkdf2Hash: device.emergencyPinPbkdf2Hash ?? null,
        }));

        broadcastToControllers({
          type: 'device:updated',
          device: sanitizeDeviceForClient(device),
        }, device.ownerUserId);

        ws.on('message', (raw) => {
          try {
            const msg = JSON.parse(raw.toString());
            const nowFrameIso = new Date().toISOString();
            device.lastSeenAt = nowFrameIso;
            device.lastHeartbeatAt = nowFrameIso;

            if (msg?.type === 'ping') {
              saveStore(store);
              ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
              return;
            }

            if (msg?.type === 'device:telemetry') {
              const prevAccess = device.hasAccessibilityPermission;
              if (typeof msg.manufacturer === 'string') device.manufacturer = msg.manufacturer.slice(0, 64);
              if (typeof msg.sdkVersion === 'number') device.sdkVersion = msg.sdkVersion;
              if (typeof msg.uptimeMs === 'number') device.uptimeMs = msg.uptimeMs;
              if (typeof msg.agentVersion === 'string') device.agentVersion = msg.agentVersion.slice(0, 24);
              if (typeof msg.batteryLevel === 'number') device.batteryLevel = Math.max(0, Math.min(100, msg.batteryLevel));
              if (typeof msg.isCharging === 'boolean') device.isCharging = msg.isCharging;
              if (typeof msg.batteryHealth === 'string') device.batteryHealth = msg.batteryHealth.slice(0, 32);
              if (typeof msg.batteryTempC === 'number') device.batteryTempC = Number(msg.batteryTempC.toFixed(1));
              if (typeof msg.chargingSource === 'string') device.chargingSource = msg.chargingSource.slice(0, 24);
              if (typeof msg.networkType === 'string') device.networkType = msg.networkType;
              if (typeof msg.networkName === 'string') device.networkName = msg.networkName.slice(0, 64);
              if (typeof msg.wifiConnected === 'boolean') device.wifiConnected = msg.wifiConnected;
              if (typeof msg.mobileDataActive === 'boolean') device.mobileDataActive = msg.mobileDataActive;
              if (typeof msg.signalStrengthLevel === 'number' || msg.signalStrengthLevel === null) {
                device.signalStrengthLevel = msg.signalStrengthLevel;
              }
              if (typeof msg.networkAvailable === 'boolean') device.networkAvailable = msg.networkAvailable;
              if (typeof msg.storageUsedGb === 'number') device.storageUsedGb = msg.storageUsedGb;
              if (typeof msg.storageTotalGb === 'number') device.storageTotalGb = msg.storageTotalGb;
              if (typeof msg.storageAvailableGb === 'number') device.storageAvailableGb = msg.storageAvailableGb;
              if (typeof msg.ramTotalMb === 'number') device.ramTotalMb = Math.max(0, Math.round(msg.ramTotalMb));
              if (typeof msg.ramAvailableMb === 'number') device.ramAvailableMb = Math.max(0, Math.round(msg.ramAvailableMb));
              if (typeof msg.ramUsedMb === 'number') device.ramUsedMb = Math.max(0, Math.round(msg.ramUsedMb));
              if (typeof msg.flashlightOn === 'boolean') device.flashlightOn = msg.flashlightOn;
              if (typeof msg.volumeLevel === 'number') device.volumeLevel = Math.max(0, Math.min(100, msg.volumeLevel));
              if (typeof msg.isMuted === 'boolean') device.isMuted = msg.isMuted;
              if (typeof msg.screenLocked === 'boolean') device.screenLocked = msg.screenLocked;
              if (typeof msg.connectionType === 'string' && (msg.connectionType === 'internet' || msg.connectionType === 'wifi-local')) {
                device.connectionType = msg.connectionType;
              }
              if (typeof msg.activeForegroundApp === 'string' || msg.activeForegroundApp === null) {
                device.activeForegroundApp = msg.activeForegroundApp;
              }
              if (typeof msg.isDeviceOwner === 'boolean') device.isDeviceOwner = msg.isDeviceOwner;
              if (typeof msg.hasAccessibilityPermission === 'boolean') device.hasAccessibilityPermission = msg.hasAccessibilityPermission;
              if (typeof msg.hasOverlayPermission === 'boolean') device.hasOverlayPermission = msg.hasOverlayPermission;
              if (typeof msg.hasAdminPermission === 'boolean') device.hasAdminPermission = msg.hasAdminPermission;
              if (typeof msg.hasLocationPermission === 'boolean') device.hasLocationPermission = msg.hasLocationPermission;
              if (typeof msg.hasBackgroundLocationPermission === 'boolean') device.hasBackgroundLocationPermission = msg.hasBackgroundLocationPermission;
              if (typeof msg.gpsEnabled === 'boolean') device.gpsEnabled = msg.gpsEnabled;
              const incomingLocation = parseValidLocationPayload(msg.location, nowFrameIso);
              if (incomingLocation) {
                applyLocationAndEvaluateGeofences(device, incomingLocation, true);
              }
              if (typeof msg.appLockerActive === 'boolean') device.appLockerActive = msg.appLockerActive;
              if (typeof msg.enforcementMode === 'string') device.enforcementMode = msg.enforcementMode.slice(0, 32);
              if (typeof msg.accessibilityStatusReason === 'string' || msg.accessibilityStatusReason === null) {
                device.accessibilityStatusReason = msg.accessibilityStatusReason;
              }
              device.lastSyncAt = nowFrameIso;

              // Detect revoked Accessibility permission while not Device Owner
              if (prevAccess && !device.hasAccessibilityPermission && !device.isDeviceOwner) {
                let downgraded = 0;
                for (const appItem of device.apps) {
                  if (appItem.desiredLocked || appItem.locked || appItem.lockStatus === 'LOCKED_CONFIRMED') {
                    appItem.locked = false;
                    appItem.lockStatus = 'LOCK_FAILED';
                    appItem.lockMode = 'NONE';
                    appItem.lockError = 'Izin Aksesibilitas dicabut di perangkat target';
                    downgraded++;
                  }
                }
                if (downgraded > 0) {
                  appendAudit({
                    actorType: 'agent',
                    actorLabel: device.name,
                    deviceId: device.id,
                    deviceName: device.name,
                    action: 'ACCESSIBILITY_REVOKED',
                    target: `${downgraded} app(s)`,
                    status: 'denied',
                    details: `Izin Aksesibilitas dicabut di ${device.name}; ${downgraded} penguncian berstatus Gagal`,
                  });
                }
              }

              // Record telemetry history ring buffer (throttle >= 4s or significant battery change)
              if (!Array.isArray(device.monitoringHistory)) device.monitoringHistory = [];
              const lastPt = device.monitoringHistory[device.monitoringHistory.length - 1];
              const lastMs = lastPt ? (typeof lastPt.timestamp === 'number' ? lastPt.timestamp : Date.parse(String(lastPt.timestamp))) : 0;
              const storagePct = device.storageTotalGb > 0
                ? Math.min(100, Math.round((device.storageUsedGb / device.storageTotalGb) * 100))
                : 0;
              const ramPct = device.ramTotalMb > 0
                ? Math.min(100, Math.round((device.ramUsedMb / device.ramTotalMb) * 100))
                : 0;
              if (!lastPt || Date.now() - lastMs >= 4000 || lastPt.batteryLevel !== device.batteryLevel || lastPt.networkType !== device.networkType) {
                device.monitoringHistory.push({
                  timestamp: Date.now(),
                  batteryLevel: device.batteryLevel,
                  isCharging: device.isCharging,
                  storageUsedGb: device.storageUsedGb,
                  storageTotalGb: device.storageTotalGb,
                  storagePercent: storagePct,
                  ramUsedMb: device.ramUsedMb,
                  ramTotalMb: device.ramTotalMb,
                  ramPercent: ramPct,
                  online: true,
                  networkType: device.networkType,
                });
                if (device.monitoringHistory.length > 60) {
                  device.monitoringHistory = device.monitoringHistory.slice(-60);
                }
              }

              saveStore(store);
              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              return;
            }

            if (msg?.type === 'location:update') {
              if (typeof msg.hasLocationPermission === 'boolean') device.hasLocationPermission = msg.hasLocationPermission;
              if (typeof msg.hasBackgroundLocationPermission === 'boolean') device.hasBackgroundLocationPermission = msg.hasBackgroundLocationPermission;
              if (typeof msg.gpsEnabled === 'boolean') device.gpsEnabled = msg.gpsEnabled;
              const loc = parseValidLocationPayload(msg.location, nowFrameIso);
              if (loc) {
                applyLocationAndEvaluateGeofences(device, loc, true);
              }
              device.lastSyncAt = nowFrameIso;
              saveStore(store);
              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              return;
            }

            if (msg?.type === 'geofence:event') {
              const fenceId = typeof msg.fenceId === 'string' ? msg.fenceId : '';
              const eventType = msg.eventType === 'ENTER' || msg.eventType === 'EXIT' ? msg.eventType : '';
              const fence = fenceId ? (device.geofences || []).find((f) => f.id === fenceId) : undefined;
              if (fence && eventType) {
                const targetStatus: 'INSIDE' | 'OUTSIDE' = eventType === 'ENTER' ? 'INSIDE' : 'OUTSIDE';
                const lat = Number(msg.latitude ?? device.location?.latitude ?? fence.latitude);
                const lng = Number(msg.longitude ?? device.location?.longitude ?? fence.longitude);
                const distMeters = Number.isFinite(Number(msg.distanceMeters))
                  ? Math.round(Number(msg.distanceMeters))
                  : Math.round(haversineMeters(lat, lng, fence.latitude, fence.longitude));
                const eventTs = typeof msg.timestamp === 'string' && msg.timestamp ? msg.timestamp : nowFrameIso;
                if (fence.lastStatus !== targetStatus) {
                  fence.lastStatus = targetStatus;
                  fence.lastTriggeredAt = eventTs;
                  saveStore(store);
                  broadcastToControllers({
                    type: 'geofence:alert',
                    deviceId: device.id,
                    deviceName: device.name,
                    fenceId: fence.id,
                    fenceName: fence.name,
                    eventType,
                    distanceMeters: distMeters,
                    latitude: lat,
                    longitude: lng,
                    timestamp: eventTs,
                  }, device.ownerUserId);
                  appendAudit({
                    actorType: 'agent',
                    actorLabel: device.name,
                    deviceId: device.id,
                    deviceName: device.name,
                    action: eventType === 'ENTER' ? 'GEOFENCE_ENTER' : 'GEOFENCE_EXIT',
                    target: fence.name,
                    status: 'success',
                    details: `${device.name} ${eventType === 'ENTER' ? 'memasuki' : 'keluar dari'} zona "${fence.name}" (jarak ${distMeters} m)`,
                  });
                  broadcastToControllers({
                    type: 'device:updated',
                    device: sanitizeDeviceForClient(device),
                  }, device.ownerUserId);
                }
              }
              return;
            }

            if (msg?.type === 'app_lock:confirm') {
              const confirmed = new Set<string>(Array.isArray(msg.confirmedPackages) ? msg.confirmedPackages.map(String) : []);
              const failed = new Set<string>(Array.isArray(msg.failedPackages) ? msg.failedPackages.map(String) : []);
              const modeRaw = typeof msg.mode === 'string' ? msg.mode : 'ACCESSIBILITY_OVERLAY';
              const lockMode: AppLockMode =
                modeRaw === 'DEVICE_OWNER_SUSPEND'
                  ? 'DEVICE_OWNER_SUSPEND'
                  : modeRaw === 'ACCESSIBILITY_OVERLAY'
                  ? 'ACCESSIBILITY_OVERLAY'
                  : 'NONE';
              const errorReason = typeof msg.errorReason === 'string' && msg.errorReason.trim()
                ? msg.errorReason.trim()
                : 'Penghalang penguncian gagal diaktifkan di perangkat target';

              if (typeof msg.hasAccessibilityPermission === 'boolean') {
                device.hasAccessibilityPermission = msg.hasAccessibilityPermission;
              }
              if (typeof msg.appLockerActive === 'boolean') {
                device.appLockerActive = msg.appLockerActive;
              }

              let confirmedCount = 0;
              let failedCount = 0;
              for (const appItem of device.apps) {
                if (appItem.isSystemCritical) continue;
                if (confirmed.has(appItem.packageName)) {
                  appItem.desiredLocked = true;
                  appItem.locked = true;
                  appItem.lockStatus = 'LOCKED_CONFIRMED';
                  appItem.lockMode = lockMode;
                  appItem.lockError = null;
                  if (!appItem.lockedAt) appItem.lockedAt = nowFrameIso;
                  confirmedCount++;
                } else if (failed.has(appItem.packageName)) {
                  appItem.desiredLocked = true;
                  appItem.locked = false;
                  appItem.lockStatus = 'LOCK_FAILED';
                  appItem.lockMode = 'NONE';
                  appItem.lockError = errorReason;
                  failedCount++;
                }
              }

              if (confirmedCount > 0) {
                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'APPS_LOCKED_CONFIRMED',
                  target: `${confirmedCount} app(s)`,
                  status: 'success',
                  details: `Agen mengonfirmasi penghalang aktif (${lockMode}): ${Array.from(confirmed).join(', ')}`,
                });
              }
              if (failedCount > 0) {
                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'APPS_LOCK_FAILED',
                  target: `${failedCount} app(s)`,
                  status: 'denied',
                  details: `${errorReason} (${Array.from(failed).join(', ')})`,
                });
              }

              saveStore(store);
              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              return;
            }

            if (msg?.type === 'apps:sync' && Array.isArray(msg.apps)) {
              const existingLockMap = new Map(device.apps.map((a) => [a.packageName, normalizeAppItem(a)]));
              device.apps = msg.apps.slice(0, 120).map((a: Record<string, unknown>) => {
                const pkg = String(a?.packageName || '').trim();
                const prev = existingLockMap.get(pkg);
                const critical = SYSTEM_CRITICAL_PACKAGES.has(pkg);
                return {
                  packageName: pkg,
                  name: String(a?.name || pkg).slice(0, 80),
                  category: String(a?.category || 'App').slice(0, 40),
                  version: String(a?.version || '1.0').slice(0, 24),
                  isSystemCritical: critical,
                  locked: critical ? false : (prev ? prev.locked : false),
                  lockStatus: critical ? 'UNLOCKED' : (prev ? prev.lockStatus : 'UNLOCKED'),
                  lockMode: critical ? 'NONE' : (prev ? prev.lockMode : 'NONE'),
                  lockError: critical ? null : (prev ? prev.lockError : null),
                  desiredLocked: critical ? false : (prev ? prev.desiredLocked : false),
                  lockedAt: critical ? null : (prev ? prev.lockedAt : null),
                  lockedBy: critical ? null : (prev ? prev.lockedBy : null),
                  iconKey: String(a?.iconKey || 'app').slice(0, 32),
                };
              }).filter((a: TargetAppInfo) => a.packageName.length > 0);
              device.lastSyncAt = nowFrameIso;
              saveStore(store);
              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              return;
            }

            if (msg?.type === 'agent:offline_unlock_sync') {
              const unlocks = Array.isArray(msg.unlocks) ? msg.unlocks : [];
              const audits = Array.isArray(msg.audits) ? msg.audits : [];
              const unlockedPackages: string[] = [];

              for (const item of unlocks) {
                const pkg = typeof item?.packageName === 'string' ? item.packageName.trim() : '';
                if (!pkg || SYSTEM_CRITICAL_PACKAGES.has(pkg)) continue;
                const appItem = device.apps.find((a) => a.packageName === pkg);
                if (appItem && (appItem.desiredLocked || appItem.locked || appItem.lockStatus === 'LOCKED_CONFIRMED' || appItem.lockStatus === 'LOCK_PENDING')) {
                  appItem.desiredLocked = false;
                  appItem.locked = false;
                  appItem.lockStatus = 'UNLOCKED';
                  appItem.lockMode = 'NONE';
                  appItem.lockError = null;
                  appItem.lockedAt = null;
                  appItem.lockedBy = null;
                  unlockedPackages.push(pkg);
                }
              }

              if (unlockedPackages.length > 0) {
                appendAudit({
                  actorType: 'owner_pin',
                  actorLabel: `Device Owner (${device.name})`,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'EMERGENCY_PIN_OFFLINE_UNLOCK',
                  target: unlockedPackages.join(', '),
                  status: 'success',
                  details: `Synced ${unlockedPackages.length} offline Emergency PIN unlock(s) on Agent reconnect`,
                });
              }

              for (const rawAudit of audits.slice(0, 25)) {
                if (typeof rawAudit !== 'string' || !rawAudit.includes('|')) continue;
                const [tsRaw, actionRaw, detailsRaw] = rawAudit.split('|');
                if (actionRaw === 'EMERGENCY_PIN_FAILED') {
                  appendAudit({
                    actorType: 'owner_pin',
                    actorLabel: `Device Owner (${device.name})`,
                    deviceId: device.id,
                    deviceName: device.name,
                    action: 'EMERGENCY_PIN_FAILED_OFFLINE',
                    target: detailsRaw || 'App Locker',
                    status: 'denied',
                    details: `Offline failed PIN recorded at ${tsRaw}`,
                  });
                }
              }

              saveStore(store);
              ws.send(JSON.stringify({
                type: 'agent:offline_unlock_ack',
                unlockedPackages,
                lockedPackages: device.apps
                  .map(normalizeAppItem)
                  .filter((a) => !a.isSystemCritical && (a.desiredLocked || a.lockStatus === 'LOCKED_CONFIRMED' || a.lockStatus === 'LOCK_PENDING'))
                  .map((a) => a.packageName),
              }));
              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              return;
            }

            if (msg?.type === 'command:result') {
              if (typeof msg.activeForegroundApp === 'string') {
                device.activeForegroundApp = msg.activeForegroundApp;
              }
              if (typeof msg.flashlightOn === 'boolean') device.flashlightOn = msg.flashlightOn;
              if (typeof msg.volumeLevel === 'number') device.volumeLevel = Math.max(0, Math.min(100, msg.volumeLevel));
              if (typeof msg.isMuted === 'boolean') device.isMuted = msg.isMuted;
              if (typeof msg.screenLocked === 'boolean') device.screenLocked = msg.screenLocked;
              saveStore(store);

              if (!msg.success) {
                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: String(msg.action || 'COMMAND'),
                  target: device.name,
                  status: 'denied',
                  details: String(msg.message || 'Perintah ditolak atau gagal di perangkat target'),
                });
              }

              broadcastToControllers({
                type: 'device:updated',
                device: sanitizeDeviceForClient(device),
              }, device.ownerUserId);
              broadcastToControllers({
                type: 'command:result',
                deviceId: device.id,
                action: msg.action,
                success: Boolean(msg.success),
                message: String(msg.message || ''),
              }, device.ownerUserId);
              return;
            }

            if (typeof msg?.type === 'string' && msg.type.startsWith('live:')) {
              const liveId = typeof msg.sessionId === 'string' ? msg.sessionId.trim() : '';
              const live = liveId ? liveSessions.get(liveId) : undefined;
              if (!live || live.deviceId !== device.id) {
                return;
              }

              if (msg.type === 'live:approve') {
                if (live.expiresAt > 0 && Date.now() >= live.expiresAt) {
                  stopLiveSession(live.sessionId, 'Permintaan Live Screen kedaluwarsa sebelum disetujui', 'system', device.name);
                  return;
                }
                const screenApproved = msg.screenApproved === true;
                const controlApproved = screenApproved && live.requestedRemoteControl && msg.controlApproved === true;

                if (!screenApproved) {
                  live.status = 'REJECTED';
                  liveSessions.delete(live.sessionId);
                  sendToControllerSession(live.controllerSessionId, {
                    type: 'live:rejected',
                    sessionId: live.sessionId,
                    deviceId: device.id,
                    reason: typeof msg.reason === 'string' && msg.reason.trim()
                      ? msg.reason.trim()
                      : 'Permintaan Live Screen ditolak oleh pemilik perangkat target',
                  });
                  appendAudit({
                    actorType: 'agent',
                    actorLabel: device.name,
                    deviceId: device.id,
                    deviceName: device.name,
                    action: 'LIVE_SCREEN_REJECTED',
                    target: live.actorLabel,
                    status: 'denied',
                    details: 'Pemilik perangkat target menolak permintaan Live Screen',
                  });
                  return;
                }

                const rawControlToken = controlApproved ? crypto.randomBytes(24).toString('hex') : null;
                live.screenApproved = true;
                live.controlApproved = controlApproved;
                live.controlTokenHash = rawControlToken ? sha256(rawControlToken) : null;
                live.status = 'APPROVED';
                live.lastHeartbeatAt = Date.now();

                const approvedPayload = {
                  type: 'live:approved',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  screenApproved: true,
                  controlApproved,
                  controlToken: rawControlToken,
                  expiresAt: live.expiresAt,
                  serverTimeMs: Date.now(),
                };
                sendToControllerSession(live.controllerSessionId, approvedPayload);
                ws.send(JSON.stringify(approvedPayload));

                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'LIVE_SCREEN_APPROVED',
                  target: live.actorLabel,
                  status: 'success',
                  details: controlApproved
                    ? 'Pemilik target menyetujui Live Screen DAN Remote Control'
                    : 'Pemilik target menyetujui Live Screen (mode lihat saja, Remote Control nonaktif)',
                });
                return;
              }

              if (msg.type === 'live:reject') {
                live.status = 'REJECTED';
                liveSessions.delete(live.sessionId);
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:rejected',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  reason: typeof msg.reason === 'string' && msg.reason.trim()
                    ? msg.reason.trim()
                    : 'Permintaan Live Screen ditolak oleh pemilik perangkat target',
                });
                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'LIVE_SCREEN_REJECTED',
                  target: live.actorLabel,
                  status: 'denied',
                  details: typeof msg.reason === 'string' && msg.reason.trim()
                    ? msg.reason.trim()
                    : 'Pemilik perangkat target menolak sesi Live Screen',
                });
                return;
              }

              if (msg.type === 'live:revoke_control') {
                live.controlApproved = false;
                live.controlTokenHash = null;
                const reason = typeof msg.reason === 'string' && msg.reason.trim()
                  ? msg.reason.trim()
                  : 'Izin Remote Control dicabut oleh pemilik perangkat target';
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:control_revoked',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  reason,
                });
                appendAudit({
                  actorType: 'agent',
                  actorLabel: device.name,
                  deviceId: device.id,
                  deviceName: device.name,
                  action: 'LIVE_PERMISSION_REVOKED',
                  target: live.actorLabel,
                  status: 'denied',
                  details: reason,
                });
                return;
              }

              if (msg.type === 'live:stop') {
                const reason = typeof msg.reason === 'string' && msg.reason.trim()
                  ? msg.reason.trim().slice(0, 120)
                  : 'Berbagi layar dihentikan oleh pemilik perangkat target';
                stopLiveSession(live.sessionId, reason, 'agent', device.name);
                return;
              }

              if (msg.type === 'live:offer') {
                if (!live.screenApproved) return;
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:offer',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  sdp: msg.sdp,
                });
                return;
              }

              if (msg.type === 'live:ice') {
                if (!live.screenApproved) return;
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:ice',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  candidate: msg.candidate,
                  sdpMid: msg.sdpMid,
                  sdpMLineIndex: msg.sdpMLineIndex,
                });
                return;
              }

              if (msg.type === 'live:lan_candidates') {
                if (!live.screenApproved) return;
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:lan_candidates',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  candidates: Array.isArray(msg.candidates) ? msg.candidates.slice(0, 12) : [],
                });
                return;
              }

              if (msg.type === 'live:stream_state') {
                live.lastHeartbeatAt = Date.now();
                const statusRaw = typeof msg.status === 'string' ? msg.status.toUpperCase() : 'STREAMING';
                if (statusRaw === 'STREAMING') {
                  live.status = 'STREAMING';
                  if (!live.startedAudited) {
                    live.startedAudited = true;
                    appendAudit({
                      actorType: 'agent',
                      actorLabel: device.name,
                      deviceId: device.id,
                      deviceName: device.name,
                      action: 'LIVE_SCREEN_STARTED',
                      target: live.actorLabel,
                      status: 'success',
                      details: 'MediaProjection WebRTC streaming aktif menuju Pengendali',
                    });
                  }
                } else if (statusRaw === 'RECONNECTING') {
                  live.status = 'RECONNECTING';
                }
                if (typeof msg.connectionMode === 'string') {
                  if (msg.connectionMode === 'direct-lan' || msg.connectionMode === 'direct-p2p' || msg.connectionMode === 'turn-relay' || msg.connectionMode === 'ws-relay') {
                    live.connectionMode = msg.connectionMode;
                  }
                }
                if (msg.stats && typeof msg.stats === 'object') {
                  live.lastStats = msg.stats as Record<string, unknown>;
                }
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:stream_state',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  status: live.status,
                  connectionMode: live.connectionMode,
                  stats: live.lastStats,
                });
                return;
              }

              if (msg.type === 'live:frame') {
                if (!live.screenApproved) return;
                const data = typeof msg.data === 'string' ? msg.data : '';
                if (!data || data.length > 500_000) return;
                live.lastHeartbeatAt = Date.now();
                if (live.status !== 'STREAMING') {
                  live.status = 'STREAMING';
                }
                if (live.connectionMode === 'unknown') {
                  live.connectionMode = 'ws-relay';
                }
                if (!live.startedAudited) {
                  live.startedAudited = true;
                  appendAudit({
                    actorType: 'agent',
                    actorLabel: device.name,
                    deviceId: device.id,
                    deviceName: device.name,
                    action: 'LIVE_SCREEN_STARTED',
                    target: live.actorLabel,
                    status: 'success',
                    details: 'MediaProjection streaming aktif via Relay Server menuju Pengendali',
                  });
                }
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:frame',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  width: typeof msg.width === 'number' ? msg.width : 0,
                  height: typeof msg.height === 'number' ? msg.height : 0,
                  rotation: typeof msg.rotation === 'number' ? msg.rotation : 0,
                  seq: typeof msg.seq === 'number' ? msg.seq : 0,
                  ts: typeof msg.ts === 'number' ? msg.ts : Date.now(),
                  fps: typeof msg.fps === 'number' ? msg.fps : 0,
                  bitrateKbps: typeof msg.bitrateKbps === 'number' ? msg.bitrateKbps : 0,
                  data,
                });
                return;
              }

              if (msg.type === 'live:control_ack') {
                sendToControllerSession(live.controllerSessionId, {
                  type: 'live:control_ack',
                  sessionId: live.sessionId,
                  deviceId: device.id,
                  seq: msg.seq ?? -1,
                  command: msg.command ?? '',
                  success: Boolean(msg.success),
                  message: String(msg.message || ''),
                });
              }
            }
          } catch {
            // ignore malformed WS frames
          }
        });

        ws.on('close', () => {
          if (agentSockets.get(device.id) === ws) {
            agentSockets.delete(device.id);
          }
          if (agentSockets.has(device.id)) {
            return;
          }
          const hasLive = Array.from(liveSessions.values()).some((l) => l.deviceId === device.id);
          if (hasLive) {
            const key = `agent:${device.id}`;
            const prev = liveDisconnectTimers.get(key);
            if (prev) clearTimeout(prev);
            const timer = setTimeout(() => {
              liveDisconnectTimers.delete(key);
              if (agentSockets.has(device.id)) return;
              for (const [liveId, live] of Array.from(liveSessions.entries())) {
                if (live.deviceId === device.id) {
                  stopLiveSession(
                    liveId,
                    'Koneksi NEXUS Agen terputus',
                    'system',
                    device.name
                  );
                }
              }
            }, LIVE_RECONNECT_GRACE_MS);
            timer.unref();
            liveDisconnectTimers.set(key, timer);
          }
          const closedAt = new Date().toISOString();
          device.lastSeenAt = closedAt;
          device.networkAvailable = false;
          if (!Array.isArray(device.monitoringHistory)) device.monitoringHistory = [];
          const storagePct = device.storageTotalGb > 0
            ? Math.min(100, Math.round((device.storageUsedGb / device.storageTotalGb) * 100))
            : 0;
          const ramPct = device.ramTotalMb > 0
            ? Math.min(100, Math.round((device.ramUsedMb / device.ramTotalMb) * 100))
            : 0;
          device.monitoringHistory.push({
            timestamp: Date.now(),
            batteryLevel: device.batteryLevel,
            isCharging: device.isCharging,
            storageUsedGb: device.storageUsedGb,
            storageTotalGb: device.storageTotalGb,
            storagePercent: storagePct,
            ramUsedMb: device.ramUsedMb,
            ramTotalMb: device.ramTotalMb,
            ramPercent: ramPct,
            online: false,
            networkType: 'Offline',
          });
          if (device.monitoringHistory.length > 60) {
            device.monitoringHistory = device.monitoringHistory.slice(-60);
          }
          saveStore(store);
          broadcastToControllers({
            type: 'device:updated',
            device: sanitizeDeviceForClient(device),
          }, device.ownerUserId);
        });
      });
      return;
    }

    socket.write('HTTP/1.1 400 Bad Request\r\n\r\n');
    socket.destroy();
  });

  setInterval(() => {
    const now = Date.now();
    for (const [liveId, live] of Array.from(liveSessions.entries())) {
      if (live.expiresAt > 0 && now >= live.expiresAt) {
        stopLiveSession(liveId, 'Batas waktu sesi Live Screen habis', 'system', 'NEXUS System');
      } else if (live.status === 'WAITING_APPROVAL' && now - live.createdAt > 15 * 60_000) {
        stopLiveSession(liveId, 'Permintaan Live Screen tidak ditanggapi (15 menit)', 'system', 'NEXUS System');
      }
    }
  }, 30_000).unref();

  const distDir = path.resolve(ROOT_DIR, 'dist');
  const hasViteConfig = fs.existsSync(path.resolve(ROOT_DIR, 'vite.config.ts'));

  if (process.env.NEXUS_SKIP_VITE === 'true') {
    // Headless API + WebSocket mode for automated backend integration tests
  } else if (process.env.NODE_ENV !== 'production' && hasViteConfig) {
    const viteMod = 'vite';
    const { createServer: createViteServer } = await import(/* @vite-ignore */ viteMod);
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else if (fs.existsSync(distDir)) {
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.resolve(distDir, 'index.html'));
    });
  }

  server.listen(PORT, '0.0.0.0', () => {
    console.log(`NEXUS REMOTE server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start NEXUS REMOTE server:', err);
  process.exit(1);
});
