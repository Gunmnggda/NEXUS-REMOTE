import 'dotenv/config';
import express, { type NextFunction, type Request, type Response } from 'express';
import http from 'http';
import crypto from 'crypto';
import { Pool } from 'pg';
import { WebSocketServer, WebSocket } from 'ws';
import QRCode from 'qrcode';

const PORT = Number(process.env.PORT || process.env.SERVER_PORT || 3000);
const pool = new Pool({ connectionString: process.env.DATABASE_URL });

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

async function getSanitizedDevice(deviceId: string) {
  const devRes = await pool.query(`SELECT * FROM devices WHERE id = $1 AND revoked = FALSE`, [deviceId]);
  if (devRes.rowCount === 0) return null;
  const d = devRes.rows[0];
  const appsRes = await pool.query(`SELECT * FROM device_apps WHERE device_id = $1 ORDER BY app_name ASC`, [deviceId]);
  return {
    id: d.id,
    name: d.name,
    model: d.model,
    androidVersion: d.android_version,
    online: agentSockets.has(d.id),
    connectionType: d.connection_type,
    batteryLevel: Number(d.battery_level),
    isCharging: Boolean(d.is_charging),
    networkType: d.network_type,
    networkName: d.network_name,
    storageUsedGb: Number(d.storage_used_gb),
    storageTotalGb: Number(d.storage_total_gb),
    flashlightOn: Boolean(d.flashlight_on),
    volumeLevel: Number(d.volume_level),
    isMuted: Boolean(d.is_muted),
    screenLocked: Boolean(d.screen_locked),
    isDeviceOwner: Boolean(d.is_device_owner),
    hasAccessibilityPermission: Boolean(d.has_accessibility_permission),
    hasOverlayPermission: Boolean(d.has_overlay_permission),
    emergencyPinConfigured: Boolean(d.emergency_pin_hash && d.emergency_pin_salt),
    pinFailedAttempts: Number(d.pin_failed_attempts || 0),
    pinLockoutUntil: d.pin_lockout_until ? new Date(d.pin_lockout_until).getTime() : null,
    pairedAt: d.paired_at,
    lastSeenAt: d.last_seen_at,
    apps: appsRes.rows.map((a: Record<string, unknown>) => ({
      packageName: a.package_name,
      name: a.app_name,
      category: a.category,
      version: a.version,
      isSystemCritical: Boolean(a.is_system_critical),
      locked: Boolean(a.locked),
      lockedAt: a.locked_at,
      lockedBy: a.locked_by,
    })),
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
     SET status = 'pending_approval', device_name = $1, model = $2, android_version = $3,
         connection_type = $4, is_device_owner = $5, apps_json = $6, emergency_pin_temp = $7
     WHERE id = $8`,
    [
      deviceName,
      model,
      androidVersion,
      connectionType,
      Boolean(req.body?.isDeviceOwner),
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
       id, name, model, android_version, connection_type, is_device_owner,
       emergency_pin_salt, emergency_pin_hash, emergency_pin_pbkdf2_salt, emergency_pin_pbkdf2_hash, agent_token_hash
     ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)`,
    [
      deviceId,
      rec.device_name,
      rec.model,
      rec.android_version,
      rec.connection_type || 'internet',
      rec.is_device_owner,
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

  const devCheck = await pool.query(`SELECT id, name, volume_level, is_muted FROM devices WHERE id = $1 AND revoked = FALSE`, [req.params.id]);
  if (devCheck.rowCount === 0) {
    res.status(404).json({ error: 'Device not found' });
    return;
  }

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
    await pool.query(
      `UPDATE device_apps SET locked = TRUE, locked_at = NOW(), locked_by = $1
       WHERE device_id = $2 AND package_name = ANY($3::text[]) AND is_system_critical = FALSE`,
      [sess.label, req.params.id, packages]
    );
  } else if (action === 'UNLOCK_APPS') {
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, locked_at = NULL, locked_by = NULL
       WHERE device_id = $1 AND package_name = ANY($2::text[])`,
      [req.params.id, packages]
    );
  } else {
    if (!delivered) {
      res.status(409).json({
        error: 'Target device is offline. Connect the Agent before sending live hardware commands.',
      });
      return;
    }
    if (action === 'FLASHLIGHT_ON') {
      await pool.query(`UPDATE devices SET flashlight_on = TRUE WHERE id = $1`, [req.params.id]);
    } else if (action === 'FLASHLIGHT_OFF') {
      await pool.query(`UPDATE devices SET flashlight_on = FALSE WHERE id = $1`, [req.params.id]);
    } else if (action === 'VOLUME_UP') {
      const nextVol = Math.min(100, Number(devCheck.rows[0].volume_level || 50) + 10);
      await pool.query(`UPDATE devices SET is_muted = FALSE, volume_level = $1 WHERE id = $2`, [nextVol, req.params.id]);
    } else if (action === 'VOLUME_DOWN') {
      const nextVol = Math.max(0, Number(devCheck.rows[0].volume_level || 50) - 10);
      await pool.query(`UPDATE devices SET volume_level = $1 WHERE id = $2`, [nextVol, req.params.id]);
    } else if (action === 'VOLUME_MUTE') {
      await pool.query(`UPDATE devices SET is_muted = NOT is_muted WHERE id = $1`, [req.params.id]);
    } else if (action === 'LOCK_SCREEN') {
      await pool.query(`UPDATE devices SET screen_locked = TRUE WHERE id = $1`, [req.params.id]);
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

  await appendAuditLog({
    actorType: 'controller',
    actorLabel: sess.label,
    deviceId: req.params.id,
    action: action === 'LOCK_APPS' ? 'APPS_LOCKED' : action === 'UNLOCK_APPS' ? 'REMOTE_UNLOCK_APPS' : action,
    target: packages.join(',') || targetPackage || req.params.id,
    status: 'success',
    details: `Delivered=${delivered}`,
  });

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
      `UPDATE device_apps SET locked = FALSE, locked_at = NULL, locked_by = NULL WHERE device_id = $1 AND package_name = $2`,
      [device.id, packageName]
    );
  } else {
    await pool.query(
      `UPDATE device_apps SET locked = FALSE, locked_at = NULL, locked_by = NULL WHERE device_id = $1`,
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

server.on('upgrade', async (req, socket, head) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  if (url.pathname !== '/ws') {
    socket.destroy();
    return;
  }
  const role = url.searchParams.get('role');
  const token = url.searchParams.get('token') || '';

  if (role === 'controller') {
    const sess = await pool.query(
      `SELECT id FROM sessions WHERE token_hash = $1 AND role = 'controller' AND revoked = FALSE AND expires_at > NOW()`,
      [sha256(token)]
    );
    if (sess.rowCount === 0) {
      socket.destroy();
      return;
    }
    const sessId = sess.rows[0].id;
    wss.handleUpgrade(req, socket, head, async (ws) => {
      if (!controllerSockets.has(sessId)) controllerSockets.set(sessId, new Set());
      controllerSockets.get(sessId)!.add(ws);

      const devices = await getAllSanitizedDevices();
      ws.send(JSON.stringify({ type: 'init', devices }));

      ws.on('message', (raw) => {
        try {
          const msg = JSON.parse(raw.toString());
          if (msg?.type === 'ping') {
            ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
          }
        } catch {
          // ignore invalid JSON
        }
      });

      ws.on('close', () => controllerSockets.get(sessId)?.delete(ws));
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
      const existing = agentSockets.get(deviceId);
      if (existing && existing.readyState === WebSocket.OPEN) {
        existing.close(4000, 'Replaced by new connection');
      }
      agentSockets.set(deviceId, ws);
      await pool.query(`UPDATE devices SET last_seen_at = NOW() WHERE id = $1`, [deviceId]);

      const lockedRes = await pool.query(
        `SELECT package_name FROM device_apps WHERE device_id = $1 AND locked = TRUE`,
        [deviceId]
      );
      const initialDevice = await getSanitizedDevice(deviceId);

      ws.send(
        JSON.stringify({
          type: 'agent:sync',
          device: initialDevice,
          lockedPackages: lockedRes.rows.map((r: { package_name: string }) => r.package_name),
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
          await pool.query(`UPDATE devices SET last_seen_at = NOW() WHERE id = $1`, [deviceId]);

          if (msg?.type === 'ping') {
            ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
            return;
          }

          if (msg?.type === 'device:telemetry') {
            await pool.query(
              `UPDATE devices SET
                battery_level = COALESCE($1, battery_level),
                is_charging = COALESCE($2, is_charging),
                network_type = COALESCE($3, network_type),
                network_name = COALESCE($4, network_name),
                storage_used_gb = COALESCE($5, storage_used_gb),
                storage_total_gb = COALESCE($6, storage_total_gb),
                flashlight_on = COALESCE($7, flashlight_on),
                volume_level = COALESCE($8, volume_level),
                is_muted = COALESCE($9, is_muted),
                screen_locked = COALESCE($10, screen_locked),
                is_device_owner = COALESCE($11, is_device_owner),
                has_accessibility_permission = COALESCE($12, has_accessibility_permission),
                has_overlay_permission = COALESCE($13, has_overlay_permission)
               WHERE id = $14`,
              [
                typeof msg.batteryLevel === 'number' ? msg.batteryLevel : null,
                typeof msg.isCharging === 'boolean' ? msg.isCharging : null,
                typeof msg.networkType === 'string' ? msg.networkType : null,
                typeof msg.networkName === 'string' ? msg.networkName.slice(0, 80) : null,
                typeof msg.storageUsedGb === 'number' ? msg.storageUsedGb : null,
                typeof msg.storageTotalGb === 'number' ? msg.storageTotalGb : null,
                typeof msg.flashlightOn === 'boolean' ? msg.flashlightOn : null,
                typeof msg.volumeLevel === 'number' ? msg.volumeLevel : null,
                typeof msg.isMuted === 'boolean' ? msg.isMuted : null,
                typeof msg.screenLocked === 'boolean' ? msg.screenLocked : null,
                typeof msg.isDeviceOwner === 'boolean' ? msg.isDeviceOwner : null,
                typeof msg.hasAccessibilityPermission === 'boolean' ? msg.hasAccessibilityPermission : null,
                typeof msg.hasOverlayPermission === 'boolean' ? msg.hasOverlayPermission : null,
                deviceId,
              ]
            );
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
                   locked = CASE WHEN EXCLUDED.is_system_critical THEN FALSE ELSE device_apps.locked END`,
                [deviceId, pkg, String(a?.name || pkg).slice(0, 80), String(a?.category || 'Aplikasi').slice(0, 40), String(a?.version || '1.0').slice(0, 24), critical]
              );
            }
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
                `UPDATE device_apps SET locked = FALSE, locked_at = NULL, locked_by = NULL
                 WHERE device_id = $1 AND package_name = $2 AND locked = TRUE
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
              `SELECT package_name FROM device_apps WHERE device_id = $1 AND locked = TRUE`,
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
            broadcastToControllers({
              type: 'command:result',
              deviceId,
              action: msg.action,
              success: Boolean(msg.success),
              message: String(msg.message || ''),
            });
          }
        } catch {
          // ignore malformed WS frames
        }
      });

      ws.on('close', async () => {
        if (agentSockets.get(deviceId) === ws) {
          agentSockets.delete(deviceId);
        }
        await pool.query(`UPDATE devices SET last_seen_at = NOW() WHERE id = $1`, [deviceId]);
        const updated = await getSanitizedDevice(deviceId);
        broadcastToControllers({ type: 'device:updated', device: updated });
      });
    });
    return;
  }

  socket.destroy();
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`NEXUS REMOTE backend running on http://0.0.0.0:${PORT}`);
});
