import 'dotenv/config';
import express, { type NextFunction, type Request, type Response } from 'express';
import http from 'http';
import crypto from 'crypto';
import { Pool } from 'pg';
import { WebSocketServer, WebSocket } from 'ws';
import QRCode from 'qrcode';

const PORT = Number(process.env.PORT || 3000);
const pool = new Pool({ connectionString: process.env.DATABASE_URL });

const SYSTEM_CRITICAL_PACKAGES = new Set([
  'android',
  'com.android.systemui',
  'com.android.settings',
  'com.android.phone',
  'com.android.providers.settings',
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
    apps: appsRes.rows.map((a) => ({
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

app.get('/api/auth/status', async (_req, res) => {
  const envConfigured = isEnvPasscodeConfigured();
  const cfg = await pool.query(`SELECT id FROM controller_config WHERE id = 1`);
  res.json({
    needsSetup: !envConfigured && cfg.rowCount === 0,
    envConfigured,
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
  const devRows = await pool.query(`SELECT id FROM devices WHERE revoked = FALSE ORDER BY paired_at DESC`);
  const devices = [];
  for (const row of devRows.rows) {
    const item = await getSanitizedDevice(row.id);
    if (item) devices.push(item);
  }
  res.json({ devices });
});

app.post('/api/pairing/create', requireControllerAuth, async (_req, res) => {
  const id = crypto.randomUUID();
  const pin = String(crypto.randomInt(100000, 999999));
  const waitToken = crypto.randomBytes(24).toString('hex');
  const payload = JSON.stringify({ type: 'NEXUS_REMOTE_PAIR_V1', pairingId: id, pin });
  const qrDataUrl = await QRCode.toDataURL(payload);
  await pool.query(
    `INSERT INTO pairing_requests (id, pin, qr_payload, status, wait_token, expires_at)
     VALUES ($1, $2, $3, 'waiting_agent', $4, NOW() + INTERVAL '5 minutes')`,
    [id, pin, payload, waitToken]
  );
  res.json({ pairing: { id, pin, qrPayload: payload, qrDataUrl, status: 'waiting_agent' } });
});

app.get('/api/pairing/pending', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(
    `SELECT id, pin, qr_payload, status, device_name, model, android_version, connection_type, created_at, expires_at
     FROM pairing_requests WHERE expires_at > NOW() AND status IN ('waiting_agent', 'pending_approval')`
  );
  res.json({
    pairings: rows.rows.map((r) => ({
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
  const recRes = await pool.query(
    `SELECT * FROM pairing_requests WHERE pin = $1 AND status = 'waiting_agent' AND expires_at > NOW() LIMIT 1`,
    [pin]
  );
  if (recRes.rowCount === 0) {
    res.status(404).json({ error: 'Invalid or expired pairing PIN' });
    return;
  }
  const rec = recRes.rows[0];
  const deviceName = String(req.body?.deviceName || 'Android Target').slice(0, 80);
  const model = String(req.body?.model || 'Android').slice(0, 80);
  const androidVersion = String(req.body?.androidVersion || '15').slice(0, 20);
  const apps = Array.isArray(req.body?.apps) ? req.body.apps.slice(0, 120) : [];
  const emergencyPin = typeof req.body?.emergencyPin === 'string' ? req.body.emergencyPin.trim() : null;

  await pool.query(
    `UPDATE pairing_requests
     SET status = 'pending_approval', device_name = $1, model = $2, android_version = $3,
         is_device_owner = $4, apps_json = $5, emergency_pin_temp = $6
     WHERE id = $7`,
    [deviceName, model, androidVersion, Boolean(req.body?.isDeviceOwner), JSON.stringify(apps), emergencyPin, rec.id]
  );

  broadcastToControllers({
    type: 'pairing:pending_approval',
    pairing: { id: rec.id, pin: rec.pin, status: 'pending_approval', deviceName, model, androidVersion },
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

  await pool.query(
    `INSERT INTO devices (id, name, model, android_version, is_device_owner, emergency_pin_salt, emergency_pin_hash, agent_token_hash)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8)`,
    [deviceId, rec.device_name, rec.model, rec.android_version, rec.is_device_owner, pinPair?.salt ?? null, pinPair?.hash ?? null, sha256(agentToken)]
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

  const waitWs = pairingWaitSockets.get(pairingId);
  if (waitWs && waitWs.readyState === WebSocket.OPEN) {
    waitWs.send(JSON.stringify({ type: 'pairing:approved', deviceId, agentToken }));
  }

  const device = await getSanitizedDevice(deviceId);
  broadcastToControllers({ type: 'device:paired', device });
  res.json({ device });
});

app.post('/api/pairing/reject', requireControllerAuth, async (req, res) => {
  await pool.query(`UPDATE pairing_requests SET status = 'rejected' WHERE id = $1`, [String(req.body?.pairingId || '')]);
  res.json({ ok: true });
});

app.post('/api/devices/:id/command', requireControllerAuth, async (req, res) => {
  const sess = (req as Request & { controllerSession?: { id: string; label: string } }).controllerSession!;
  const action = String(req.body?.action || '');
  const packages: string[] = Array.isArray(req.body?.packages) ? req.body.packages : [];

  if (action === 'LOCK_APPS') {
    const blocked = packages.filter((p) => SYSTEM_CRITICAL_PACKAGES.has(p));
    if (blocked.length > 0) {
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
  }

  const ws = agentSockets.get(req.params.id);
  const delivered = Boolean(ws && ws.readyState === WebSocket.OPEN);
  if (delivered && ws) {
    ws.send(JSON.stringify({ type: 'command:dispatch', action, packages, packageName: req.body?.packageName }));
  }

  await pool.query(
    `INSERT INTO audit_logs (id, actor_type, actor_label, device_id, action, target, status, details)
     VALUES ($1, 'controller', $2, $3, $4, $5, 'success', $6)`,
    [crypto.randomUUID(), sess.label, req.params.id, action, packages.join(',') || req.params.id, `Delivered=${delivered}`]
  );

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
  await pool.query(
    `UPDATE devices SET emergency_pin_salt = $1, emergency_pin_hash = $2, pin_failed_attempts = 0, pin_lockout_until = NULL WHERE id = $3`,
    [salt, hash, req.params.id]
  );
  const device = await getSanitizedDevice(req.params.id);
  res.json({ device });
});

app.post('/api/devices/:id/revoke', requireControllerAuth, async (req, res) => {
  await pool.query(`UPDATE devices SET revoked = TRUE WHERE id = $1`, [req.params.id]);
  await pool.query(`UPDATE sessions SET revoked = TRUE WHERE device_id = $1`, [req.params.id]);
  const ws = agentSockets.get(req.params.id);
  if (ws) {
    ws.close(4003, 'Revoked');
    agentSockets.delete(req.params.id);
  }
  broadcastToControllers({ type: 'device:revoked', deviceId: req.params.id });
  res.json({ ok: true });
});

app.get('/api/sessions', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(`SELECT id, role, label, device_id, ip, last_seen_at, revoked FROM sessions ORDER BY created_at DESC LIMIT 50`);
  res.json({
    sessions: rows.rows.map((s) => ({
      id: s.id,
      role: s.role,
      label: s.label,
      deviceId: s.device_id,
      ip: s.ip,
      lastSeenAt: s.last_seen_at,
      activeWs: s.role === 'controller' ? (controllerSockets.get(s.id)?.size ?? 0) > 0 : Boolean(s.device_id && agentSockets.has(s.device_id)),
      revoked: s.revoked,
    })),
  });
});

app.post('/api/sessions/emergency-disconnect', requireControllerAuth, async (_req, res) => {
  for (const [id, ws] of agentSockets.entries()) {
    ws.close(4009, 'Emergency disconnect');
    agentSockets.delete(id);
  }
  broadcastToControllers({ type: 'devices:all_offline' });
  res.json({ ok: true });
});

app.get('/api/audit-logs', requireControllerAuth, async (_req, res) => {
  const rows = await pool.query(`SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 100`);
  res.json({
    logs: rows.rows.map((l) => ({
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
  const devRes = await pool.query(`SELECT * FROM devices WHERE agent_token_hash = $1 AND revoked = FALSE`, [sha256(auth)]);
  if (devRes.rowCount === 0) {
    res.status(401).json({ error: 'Unauthorized agent' });
    return;
  }
  const device = devRes.rows[0];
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
    res.status(401).json({ error: 'Incorrect Emergency PIN', remainingAttempts: Math.max(0, 5 - nextFails) });
    return;
  }
  await pool.query(`UPDATE devices SET pin_failed_attempts = 0, pin_lockout_until = NULL WHERE id = $1`, [device.id]);
  await pool.query(`UPDATE device_apps SET locked = FALSE WHERE device_id = $1`, [device.id]);
  res.json({ ok: true });
});

server.on('upgrade', async (req, socket, head) => {
  const url = new URL(req.url || '/', `http://${req.headers.host}`);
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
    wss.handleUpgrade(req, socket, head, (ws) => {
      if (!controllerSockets.has(sessId)) controllerSockets.set(sessId, new Set());
      controllerSockets.get(sessId)!.add(ws);
      ws.on('close', () => controllerSockets.get(sessId)?.delete(ws));
    });
    return;
  }
  if (role === 'agent') {
    const deviceId = url.searchParams.get('deviceId') || '';
    const dev = await pool.query(`SELECT id FROM devices WHERE id = $1 AND agent_token_hash = $2 AND revoked = FALSE`, [deviceId, sha256(token)]);
    if (dev.rowCount === 0) {
      socket.destroy();
      return;
    }
    wss.handleUpgrade(req, socket, head, (ws) => {
      agentSockets.set(deviceId, ws);
      ws.on('close', () => agentSockets.delete(deviceId));
    });
    return;
  }
  socket.destroy();
});

server.listen(PORT, () => {
  console.log(`NEXUS REMOTE backend running on port ${PORT}`);
});
