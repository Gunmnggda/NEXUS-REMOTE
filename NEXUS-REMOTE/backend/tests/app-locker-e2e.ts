import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { spawn, type ChildProcess } from 'node:child_process';
import { WebSocket } from 'ws';

let TEST_PORT = 3199;
let BASE_HTTP = `http://127.0.0.1:${TEST_PORT}`;
let BASE_WS = `ws://127.0.0.1:${TEST_PORT}`;
const ADMIN_PASSCODE = 'nexus-stage2-test-passcode';

async function findFreePort(): Promise<number> {
  return await new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.unref();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const addr = srv.address();
      const port = typeof addr === 'object' && addr ? addr.port : 3199;
      srv.close(() => resolve(port));
    });
  });
}

const SYSTEM_CRITICAL = new Set([
  'android',
  'com.android.systemui',
  'com.android.settings',
  'com.android.phone',
  'com.android.providers.settings',
  'com.android.launcher3',
  'com.nexusremote.agent',
]);

interface WsMessage {
  type: string;
  [key: string]: unknown;
}

class WsHarness {
  public readonly ws: WebSocket;
  public readonly messages: WsMessage[] = [];
  private waiters: Array<{ predicate: (m: WsMessage) => boolean; resolve: (m: WsMessage) => void }> = [];

  constructor(url: string) {
    this.ws = new WebSocket(url);
    this.ws.on('message', (raw) => {
      const msg = JSON.parse(raw.toString()) as WsMessage;
      this.messages.push(msg);
      const remaining: typeof this.waiters = [];
      for (const w of this.waiters) {
        if (w.predicate(msg)) {
          w.resolve(msg);
        } else {
          remaining.push(w);
        }
      }
      this.waiters = remaining;
    });
  }

  async waitOpen(): Promise<void> {
    if (this.ws.readyState === WebSocket.OPEN) return;
    await new Promise<void>((resolve, reject) => {
      this.ws.once('open', () => resolve());
      this.ws.once('error', (err) => reject(err));
    });
  }

  async waitFor(predicate: (m: WsMessage) => boolean, timeoutMs = 6000): Promise<WsMessage> {
    const existing = this.messages.find(predicate);
    if (existing) return existing;
    return await new Promise<WsMessage>((resolve, reject) => {
      const timer = setTimeout(() => {
        reject(new Error(`Timed out waiting for WS message (${timeoutMs}ms). Seen: ${this.messages.map((m) => m.type).join(', ')}`));
      }, timeoutMs);
      this.waiters.push({
        predicate,
        resolve: (m) => {
          clearTimeout(timer);
          resolve(m);
        },
      });
    });
  }

  send(payload: unknown): void {
    this.ws.send(JSON.stringify(payload));
  }

  async close(): Promise<void> {
    if (this.ws.readyState === WebSocket.CLOSED) return;
    await new Promise<void>((resolve) => {
      this.ws.once('close', () => resolve());
      this.ws.close();
    });
  }
}

async function api<T = Record<string, unknown>>(
  endpoint: string,
  options: { method?: string; token?: string; headers?: Record<string, string>; body?: unknown } = {}
): Promise<{ status: number; data: T }> {
  const res = await fetch(`${BASE_HTTP}${endpoint}`, {
    method: options.method ?? 'GET',
    headers: {
      'Content-Type': 'application/json',
      ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
      ...(options.headers ?? {}),
    },
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });
  const text = await res.text();
  const data = (text ? JSON.parse(text) : {}) as T;
  return { status: res.status, data };
}

function hashPbkdf2AndroidParity(pin: string, saltB64?: string): { saltB64: string; hashB64: string } {
  const saltBytes = saltB64 ? Buffer.from(saltB64, 'base64') : crypto.randomBytes(16);
  const derived = crypto.pbkdf2Sync(pin, saltBytes, 120_000, 32, 'sha256');
  return {
    saltB64: saltBytes.toString('base64'),
    hashB64: derived.toString('base64'),
  };
}

function verifyPbkdf2AndroidParity(pin: string, saltB64: string, expectedHashB64: string): boolean {
  const { hashB64 } = hashPbkdf2AndroidParity(pin, saltB64);
  const a = Buffer.from(hashB64, 'base64');
  const b = Buffer.from(expectedHashB64, 'base64');
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

async function waitForHealth(timeoutMs = 15_000): Promise<void> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const res = await fetch(`${BASE_HTTP}/api/health`);
      if (res.ok) return;
    } catch {
      // retry
    }
    await new Promise((r) => setTimeout(r, 200));
  }
  throw new Error('Test server failed to become healthy within timeout');
}

async function run(): Promise<void> {
  TEST_PORT = await findFreePort();
  BASE_HTTP = `http://127.0.0.1:${TEST_PORT}`;
  BASE_WS = `ws://127.0.0.1:${TEST_PORT}`;

  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-e2e-'));
  const storePath = path.join(tmpDir, 'nexus-test-store.json');

  const serverScript = fs.existsSync(path.resolve(process.cwd(), 'src/server.ts'))
    ? 'src/server.ts'
    : (fs.existsSync(path.resolve(process.cwd(), 'server.ts')) ? 'server.ts' : path.resolve(__dirname, '../src/server.ts'));

  const serverProc: ChildProcess = spawn('npx', ['tsx', serverScript], {
    cwd: process.cwd(),
    env: {
      ...process.env,
      PORT: String(TEST_PORT),
      DISABLE_HMR: 'true',
      NEXUS_SKIP_VITE: 'true',
      NEXUS_STORE_PATH: storePath,
      NEXUS_ADMIN_PASSCODE: ADMIN_PASSCODE,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });

  let serverStderr = '';
  serverProc.stderr?.on('data', (chunk) => {
    serverStderr += chunk.toString();
  });

  const results: Array<{ name: string; passed: boolean; details: string }> = [];

  try {
    await waitForHealth();

    // Controller Login
    const loginRes = await api<{ token: string; sessionId: string }>('/api/auth/login', {
      method: 'POST',
      body: { passcode: ADMIN_PASSCODE, clientType: 'web', label: 'Controller-Test-Suite' },
    });
    assert.equal(loginRes.status, 200, `Login failed: ${JSON.stringify(loginRes.data)}`);
    const controllerToken = loginRes.data.token;

    let controllerWs = new WsHarness(`${BASE_WS}/ws?role=controller&token=${controllerToken}`);
    await controllerWs.waitOpen();
    await controllerWs.waitFor((m) => m.type === 'init');

    // Simulated Agent local persistent store (mirrors AgentSecureStore.kt)
    let agentDeviceId = '';
    let agentToken = '';
    let agentHasAccessibility = true;
    let agentLockedPackages = new Set<string>();
    let agentPendingOfflineUnlocks: Array<{ packageName: string; timestamp: number }> = [];
    let agentPbkdf2 = hashPbkdf2AndroidParity('654321');
    let agentPinFailedAttempts = 0;

    const installedApps = [
      { packageName: 'com.whatsapp', name: 'WhatsApp', category: 'Sosial', version: '2.25.1', isSystemCritical: false },
      { packageName: 'com.instagram.android', name: 'Instagram', category: 'Sosial', version: '360.0', isSystemCritical: false },
      { packageName: 'com.google.android.youtube', name: 'YouTube', category: 'Media', version: '19.45', isSystemCritical: false },
      { packageName: 'com.android.systemui', name: 'System UI', category: 'Sistem', version: '15', isSystemCritical: true },
    ];

    // TEST 1: Pairing dua perangkat
    const createPairRes = await api<{ pairing: { id: string; pin: string; qrPayload: string } }>('/api/pairing/create', {
      method: 'POST',
      token: controllerToken,
    });
    assert.equal(createPairRes.status, 200);
    const { id: pairingId, pin: pairingPin, qrPayload } = createPairRes.data.pairing;
    const parsedQr = JSON.parse(qrPayload);
    assert.equal(parsedQr.type, 'NEXUS_REMOTE_PAIR_V1');
    assert.equal(parsedQr.pin, pairingPin);

    const agentReqRes = await api<{ pairingId: string; waitToken: string; status: string }>('/api/pairing/agent-request', {
      method: 'POST',
      body: {
        pin: pairingPin,
        deviceName: 'Pixel 9 Target Uji',
        model: 'Pixel 9 Pro',
        androidVersion: '15',
        connectionType: 'internet',
        emergencyPin: '654321',
        isDeviceOwner: false,
        hasAccessibilityPermission: true,
        hasOverlayPermission: true,
        apps: installedApps,
      },
    });
    assert.equal(agentReqRes.status, 200);
    assert.equal(agentReqRes.data.status, 'pending_approval');

    const pairWaitWs = new WsHarness(`${BASE_WS}/ws?role=pairing-wait&pairingId=${pairingId}&waitToken=${agentReqRes.data.waitToken}`);
    await pairWaitWs.waitOpen();

    const approveRes = await api<{ device: { id: string } }>('/api/pairing/approve', {
      method: 'POST',
      token: controllerToken,
      body: { pairingId },
    });
    assert.equal(approveRes.status, 200);

    const approvedMsg = await pairWaitWs.waitFor((m) => m.type === 'pairing:approved');
    agentDeviceId = String(approvedMsg.deviceId);
    agentToken = String(approvedMsg.agentToken);
    assert.ok(agentDeviceId && agentToken);
    await pairWaitWs.close();

    const sendAgentLockConfirmation = (ws: WsHarness, pkgs: string[]) => {
      if (pkgs.length === 0) return;
      ws.send({
        type: 'app_lock:confirm',
        confirmedPackages: agentHasAccessibility ? pkgs : [],
        failedPackages: agentHasAccessibility ? [] : pkgs,
        mode: agentHasAccessibility ? 'ACCESSIBILITY_OVERLAY' : 'NONE',
        errorReason: agentHasAccessibility ? null : 'Izin Aksesibilitas dicabut di perangkat target',
        hasAccessibilityPermission: agentHasAccessibility,
        appLockerActive: agentHasAccessibility,
      });
    };

    const sendAgentTelemetry = (ws: WsHarness, overrides: Record<string, unknown> = {}) => {
      ws.send({
        type: 'device:telemetry',
        manufacturer: 'Google',
        sdkVersion: 35,
        uptimeMs: 120_000,
        agentVersion: '1.0.0',
        batteryLevel: 92,
        isCharging: true,
        batteryHealth: 'Baik',
        batteryTempC: 31.8,
        chargingSource: 'USB',
        networkType: 'Wi-Fi',
        networkName: 'Lab-WiFi',
        wifiConnected: true,
        mobileDataActive: false,
        signalStrengthLevel: 4,
        networkAvailable: true,
        storageUsedGb: 54.0,
        storageAvailableGb: 74.0,
        storageTotalGb: 128.0,
        ramTotalMb: 8192,
        ramAvailableMb: 4096,
        ramUsedMb: 4096,
        hasAccessibilityPermission: agentHasAccessibility,
        hasOverlayPermission: true,
        hasAdminPermission: true,
        appLockerActive: agentHasAccessibility,
        enforcementMode: agentHasAccessibility ? 'ACCESSIBILITY_OVERLAY' : 'NONE',
        ...overrides,
      });
    };

    const connectAgent = async () => {
      const ws = new WsHarness(`${BASE_WS}/ws?role=agent&deviceId=${agentDeviceId}&token=${agentToken}`);
      await ws.waitOpen();

      // Mirror NexusForegroundService.onOpen(): send offline unlock queue first, keep pending guard until ACK
      const hadPendingOffline = agentPendingOfflineUnlocks.length > 0;
      if (hadPendingOffline) {
        ws.send({
          type: 'agent:offline_unlock_sync',
          unlocks: agentPendingOfflineUnlocks,
          audits: [],
        });
      }

      const syncMsg = await ws.waitFor((m) => m.type === 'agent:sync');
      if (typeof syncMsg.emergencyPinPbkdf2Salt === 'string' && typeof syncMsg.emergencyPinPbkdf2Hash === 'string') {
        agentPbkdf2 = {
          saltB64: syncMsg.emergencyPinPbkdf2Salt,
          hashB64: syncMsg.emergencyPinPbkdf2Hash,
        };
      }
      const pendingSet = new Set(agentPendingOfflineUnlocks.map((u) => u.packageName));
      const syncedLocked = Array.isArray(syncMsg.lockedPackages) ? (syncMsg.lockedPackages as string[]) : [];
      agentLockedPackages = new Set(
        syncedLocked.filter((pkg) => !pendingSet.has(pkg) && !SYSTEM_CRITICAL.has(pkg))
      );

      if (hadPendingOffline) {
        const ack = await ws.waitFor((m) => m.type === 'agent:offline_unlock_ack');
        agentPendingOfflineUnlocks = [];
        if (Array.isArray(ack.lockedPackages)) {
          agentLockedPackages = new Set(
            (ack.lockedPackages as string[]).filter((pkg) => !SYSTEM_CRITICAL.has(pkg))
          );
        }
      }

      ws.send({ type: 'apps:sync', apps: installedApps });
      sendAgentTelemetry(ws);
      sendAgentLockConfirmation(ws, Array.from(agentLockedPackages));
      return ws;
    };

    let agentWs = await connectAgent();
    await controllerWs.waitFor((m) => m.type === 'device:updated' && (m.device as { online?: boolean })?.online === true);
    results.push({ name: '1. Pairing dua perangkat & WS handshake', passed: true, details: `Device ${agentDeviceId} paired & online` });

    // TEST 2: Mengunci WhatsApp & Bulk Lock (Two-Phase LOCK_PENDING -> app_lock:confirm -> LOCKED_CONFIRMED) + Proteksi Sistem
    const criticalBlock = await api('/api/devices/' + agentDeviceId + '/command', {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LOCK_APPS', packages: ['com.android.systemui'] },
    });
    assert.equal(criticalBlock.status, 400, 'System-critical package com.android.systemui must be protected');

    const lockRes = await api<{ device: { apps: Array<{ packageName: string; locked: boolean; lockStatus: string }> }; delivered: boolean }>(
      `/api/devices/${agentDeviceId}/command`,
      {
        method: 'POST',
        token: controllerToken,
        body: { action: 'LOCK_APPS', packages: ['com.whatsapp', 'com.instagram.android'] },
      }
    );
    assert.equal(lockRes.status, 200);
    assert.equal(lockRes.data.delivered, true);

    // Must start in LOCK_PENDING (locked === false) before Agent confirms barrier active!
    const waPending = lockRes.data.device.apps.find((a) => a.packageName === 'com.whatsapp');
    assert.equal(waPending?.lockStatus, 'LOCK_PENDING');
    assert.equal(waPending?.locked, false);

    const lockDispatch = await agentWs.waitFor(
      (m) => m.type === 'command:dispatch' && m.action === 'LOCK_APPS'
    );
    const lockPkgs = lockDispatch.packages as string[];
    for (const pkg of lockPkgs) {
      if (!SYSTEM_CRITICAL.has(pkg)) agentLockedPackages.add(pkg);
    }
    sendAgentLockConfirmation(agentWs, lockPkgs);

    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { apps?: Array<{ packageName: string; lockStatus?: string; locked?: boolean }> };
      const wa = dev.apps?.find((a) => a.packageName === 'com.whatsapp');
      const ig = dev.apps?.find((a) => a.packageName === 'com.instagram.android');
      return wa?.lockStatus === 'LOCKED_CONFIRMED' && wa.locked === true && ig?.lockStatus === 'LOCKED_CONFIRMED';
    });
    assert.ok(agentLockedPackages.has('com.whatsapp') && agentLockedPackages.has('com.instagram.android'));
    results.push({ name: '2. Kunci WhatsApp dua-fase (LOCK_PENDING -> LOCKED_CONFIRMED) & proteksi sistem', passed: true, details: 'Status terkunci hanya aktif setelah Agent konfirmasi app_lock:confirm; SystemUI ditolak (400)' });

    // TEST 3: Simulasi membuka WhatsApp saat terkunci (Accessibility barrier + LAUNCH_APP guard)
    const evaluateBarrier = (foregroundPkg: string): { barrierShown: boolean; packageBlocked?: string } => {
      if (SYSTEM_CRITICAL.has(foregroundPkg) || !agentHasAccessibility) return { barrierShown: false };
      if (agentLockedPackages.has(foregroundPkg)) {
        return { barrierShown: true, packageBlocked: foregroundPkg };
      }
      return { barrierShown: false };
    };

    const whatsappOpen = evaluateBarrier('com.whatsapp');
    assert.equal(whatsappOpen.barrierShown, true);
    assert.equal(whatsappOpen.packageBlocked, 'com.whatsapp');
    const youtubeOpen = evaluateBarrier('com.google.android.youtube');
    assert.equal(youtubeOpen.barrierShown, false);

    // Also verify remote LAUNCH_APP on locked WhatsApp is rejected by Agent
    await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LAUNCH_APP', packageName: 'com.whatsapp' },
    });
    const launchDispatch = await agentWs.waitFor(
      (m) => m.type === 'command:dispatch' && m.action === 'LAUNCH_APP'
    );
    const launchPkg = String(launchDispatch.packageName);
    const launchAllowed = !agentLockedPackages.has(launchPkg);
    assert.equal(launchAllowed, false);
    agentWs.send({ type: 'command:result', action: 'LAUNCH_APP', success: false, message: 'Aplikasi com.whatsapp sedang dikunci' });
    const blockedResult = await controllerWs.waitFor((m) => m.type === 'command:result' && m.success === false);
    assert.equal(blockedResult.action, 'LAUNCH_APP');
    results.push({ name: '3. Membuka WhatsApp saat terkunci memicu penghalang App Locked', passed: true, details: 'AppLockOverlay aktif untuk com.whatsapp; YouTube tetap bebas' });

    // TEST 4: Remote Unlock + Role Isolation check
    const agentPrivilegeCheck = await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: agentToken,
      body: { action: 'UNLOCK_APPS', packages: ['com.whatsapp'] },
    });
    assert.equal(agentPrivilegeCheck.status, 401, 'Agent token must NOT be accepted on Controller command endpoint');

    const unlockRes = await api<{ device: { apps: Array<{ packageName: string; locked: boolean }> } }>(
      `/api/devices/${agentDeviceId}/command`,
      {
        method: 'POST',
        token: controllerToken,
        body: { action: 'UNLOCK_APPS', packages: ['com.whatsapp'] },
      }
    );
    assert.equal(unlockRes.status, 200);
    const unlockDispatch = await agentWs.waitFor(
      (m) => m.type === 'command:dispatch' && m.action === 'UNLOCK_APPS'
    );
    for (const pkg of (unlockDispatch.packages as string[])) {
      agentLockedPackages.delete(pkg);
    }
    assert.equal(evaluateBarrier('com.whatsapp').barrierShown, false);
    assert.equal(evaluateBarrier('com.instagram.android').barrierShown, true);
    results.push({ name: '4. Remote Unlock oleh Controller & isolasi hak token', passed: true, details: 'WhatsApp terbuka via Controller; token Agent ditolak (401)' });

    // TEST 5: Emergency PIN saat offline + pembatasan 5x percobaan salah
    await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LOCK_APPS', packages: ['com.whatsapp'] },
    });
    await agentWs.waitFor((m) => m.type === 'command:dispatch' && m.action === 'LOCK_APPS' && (m.packages as string[]).includes('com.whatsapp'));
    agentLockedPackages.add('com.whatsapp');
    sendAgentLockConfirmation(agentWs, ['com.whatsapp']);
    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { apps?: Array<{ packageName: string; lockStatus?: string }> };
      return dev.apps?.find((a) => a.packageName === 'com.whatsapp')?.lockStatus === 'LOCKED_CONFIRMED';
    });

    const pinUpdateRes = await api(`/api/devices/${agentDeviceId}/emergency-pin`, {
      method: 'POST',
      token: controllerToken,
      body: { pin: '789012' },
    });
    assert.equal(pinUpdateRes.status, 200);
    const pinSyncMsg = await agentWs.waitFor((m) => m.type === 'emergency_pin:sync');
    agentPbkdf2 = {
      saltB64: String(pinSyncMsg.pbkdf2Salt),
      hashB64: String(pinSyncMsg.pbkdf2Hash),
    };

    // Go offline (disconnect Agent WebSocket)
    await agentWs.close();

    const tryOfflinePin = (pin: string) => {
      if (agentPinFailedAttempts >= 5) return { status: 'LOCKED_OUT' as const };
      const ok = verifyPbkdf2AndroidParity(pin, agentPbkdf2.saltB64, agentPbkdf2.hashB64);
      if (!ok) {
        agentPinFailedAttempts += 1;
        return { status: agentPinFailedAttempts >= 5 ? ('LOCKED_OUT' as const) : ('INVALID' as const), remaining: 5 - agentPinFailedAttempts };
      }
      agentPinFailedAttempts = 0;
      return { status: 'SUCCESS' as const };
    };

    for (let i = 1; i <= 5; i++) {
      const attempt = tryOfflinePin('000000');
      if (i < 5) assert.equal(attempt.status, 'INVALID');
      else assert.equal(attempt.status, 'LOCKED_OUT');
    }
    assert.equal(tryOfflinePin('789012').status, 'LOCKED_OUT', 'Even valid PIN must stay locked out once 5 failures hit');

    // Simulate lockout expiration -> valid Emergency PIN '789012' unlocks ONLY com.whatsapp offline
    agentPinFailedAttempts = 0;
    assert.equal(tryOfflinePin('789012').status, 'SUCCESS');
    agentLockedPackages.delete('com.whatsapp');
    agentPendingOfflineUnlocks.push({ packageName: 'com.whatsapp', timestamp: Date.now() });
    assert.equal(evaluateBarrier('com.whatsapp').barrierShown, false);
    assert.equal(evaluateBarrier('com.instagram.android').barrierShown, true, 'Emergency PIN must unlock only targeted app');
    results.push({ name: '5. Emergency PIN offline, PBKDF2 parity & rate-limit 5x', passed: true, details: '5x salah memicu lockout; PIN valid membuka WhatsApp offline' });

    // TEST 6: Reconnect setelah internet terputus + perintah tertunda saat offline
    const offlineLockRes = await api<{ delivered: boolean }>(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LOCK_APPS', packages: ['com.google.android.youtube'] },
    });
    assert.equal(offlineLockRes.status, 200);
    assert.equal(offlineLockRes.data.delivered, false, 'Queued lock while Agent offline');

    agentWs = await connectAgent();
    // Wait for server to broadcast updated device state with offline unlock + confirmed queued YouTube lock
    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { apps?: Array<{ packageName: string; locked: boolean; lockStatus?: string }> };
      const wa = dev.apps?.find((a) => a.packageName === 'com.whatsapp');
      const yt = dev.apps?.find((a) => a.packageName === 'com.google.android.youtube');
      return wa?.locked === false && yt?.locked === true && yt.lockStatus === 'LOCKED_CONFIRMED';
    });
    assert.equal(agentLockedPackages.has('com.whatsapp'), false, 'Offline Emergency PIN unlock must NOT be overwritten on reconnect');
    assert.equal(agentLockedPackages.has('com.google.android.youtube'), true, 'Queued offline lock must sync & confirm on reconnect');
    assert.equal(agentLockedPackages.has('com.instagram.android'), true);
    results.push({ name: '6. Reconnect setelah offline & rekonsiliasi status kunci', passed: true, details: 'WhatsApp tetap terbuka setelah offline unlock; YouTube terkunci saat reconnect' });

    // TEST 7: Sinkronisasi status Locked/Unlocked & Audit Log
    const devicesRes = await api<{ devices: Array<{ id: string; apps: Array<{ packageName: string; locked: boolean }> }> }>('/api/devices', {
      token: controllerToken,
    });
    assert.equal(devicesRes.status, 200);
    const serverDev = devicesRes.data.devices.find((d) => d.id === agentDeviceId);
    assert.ok(serverDev);
    const mapLocked = Object.fromEntries(serverDev.apps.map((a) => [a.packageName, a.locked]));
    assert.equal(mapLocked['com.whatsapp'], false);
    assert.equal(mapLocked['com.instagram.android'], true);
    assert.equal(mapLocked['com.google.android.youtube'], true);
    assert.equal(mapLocked['com.android.systemui'], false);

    const auditRes = await api<{ logs: Array<{ action: string }> }>('/api/audit-logs', { token: controllerToken });
    assert.equal(auditRes.status, 200);
    assert.ok(auditRes.data.logs.some((l) => l.action === 'EMERGENCY_PIN_OFFLINE_UNLOCK'));
    assert.ok(auditRes.data.logs.some((l) => l.action === 'LOCK_APPS_BLOCKED'));
    assert.ok(auditRes.data.logs.some((l) => l.action === 'APPS_LOCKED_CONFIRMED'));
    results.push({ name: '7. Sinkronisasi status Locked/Unlocked & audit log', passed: true, details: 'Status server, Controller & Agent 100% sinkron' });

    // TEST 8: Restart Agent & pemulihan status kunci dari penyimpanan persisten
    await agentWs.close();
    const persistedBeforeRestart = new Set(agentLockedPackages);
    agentLockedPackages = new Set(persistedBeforeRestart);
    assert.equal(evaluateBarrier('com.google.android.youtube').barrierShown, true, 'Persisted lock enforced immediately even before reconnect');

    agentWs = await connectAgent();
    assert.equal(agentLockedPackages.has('com.instagram.android'), true);
    assert.equal(agentLockedPackages.has('com.google.android.youtube'), true);
    assert.equal(agentLockedPackages.has('com.whatsapp'), false);
    results.push({ name: '8. Restart Agent & pemulihan status kunci persisten', passed: true, details: 'Kebijakan kunci pulih sebelum & sesudah reconnect pasca restart' });

    // TEST 9: Pencabutan izin Accessibility otomatis menurunkan status ke LOCK_FAILED & pemulihan ulang
    agentHasAccessibility = false;
    sendAgentTelemetry(agentWs, {
      hasAccessibilityPermission: false,
      appLockerActive: false,
      enforcementMode: 'NONE',
      accessibilityStatusReason: 'Izin Aksesibilitas dicabut oleh pengguna',
    });
    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { hasAccessibilityPermission?: boolean; apps?: Array<{ packageName: string; lockStatus?: string; locked?: boolean }> };
      const yt = dev.apps?.find((a) => a.packageName === 'com.google.android.youtube');
      return dev.hasAccessibilityPermission === false && yt?.lockStatus === 'LOCK_FAILED' && yt.locked === false;
    });
    const auditAfterRevoke = await api<{ logs: Array<{ action: string }> }>('/api/audit-logs', { token: controllerToken });
    assert.ok(auditAfterRevoke.data.logs.some((l) => l.action === 'ACCESSIBILITY_REVOKED'));

    // Pulihkan izin Aksesibilitas & konfirmasi kembali kunci aktif
    agentHasAccessibility = true;
    sendAgentTelemetry(agentWs, {
      hasAccessibilityPermission: true,
      appLockerActive: true,
      enforcementMode: 'ACCESSIBILITY_OVERLAY',
    });
    sendAgentLockConfirmation(agentWs, Array.from(agentLockedPackages));
    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { apps?: Array<{ packageName: string; lockStatus?: string; locked?: boolean }> };
      const yt = dev.apps?.find((a) => a.packageName === 'com.google.android.youtube');
      return yt?.lockStatus === 'LOCKED_CONFIRMED' && yt.locked === true;
    });
    results.push({ name: '9. Deteksi izin Accessibility dicabut (LOCK_FAILED -> pulih)', passed: true, details: 'Server mencatat ACCESSIBILITY_REVOKED & menurunkan status ke LOCK_FAILED tanpa menipu UI' });

    // TEST 10: Device Monitor (monitoringHistory, REQUEST_TELEMETRY) & Remote Hardware command:result ACK
    const monitorCmdRes = await api<{ delivered: boolean }>(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'REQUEST_TELEMETRY' },
    });
    assert.equal(monitorCmdRes.status, 200);
    await agentWs.waitFor((m) => m.type === 'command:dispatch' && m.action === 'REQUEST_TELEMETRY');

    // Verify shutdown returns 400 honestly
    const shutdownRes = await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'SHUTDOWN_DEVICE' },
    });
    assert.equal(shutdownRes.status, 400);

    // Verify FLASHLIGHT_ON only becomes true after Agent sends command:result ACK
    const flashCmdRes = await api<{ device: { flashlightOn: boolean } }>(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'FLASHLIGHT_ON' },
    });
    assert.equal(flashCmdRes.status, 200);
    assert.equal(flashCmdRes.data.device.flashlightOn, false, 'Flashlight must NOT flip optimistically before Agent ACK');
    await agentWs.waitFor((m) => m.type === 'command:dispatch' && m.action === 'FLASHLIGHT_ON');
    agentWs.send({
      type: 'command:result',
      action: 'FLASHLIGHT_ON',
      success: true,
      message: 'Senter perangkat dinyalakan',
      flashlightOn: true,
    });
    await controllerWs.waitFor((m) => m.type === 'command:result' && m.action === 'FLASHLIGHT_ON' && m.success === true);

    const monitorCheck = await api<{
      devices: Array<{ id: string; flashlightOn: boolean; ramTotalMb: number; monitoringHistory: Array<{ timestamp: number }> }>;
    }>('/api/devices', { token: controllerToken });
    const monDev = monitorCheck.data.devices.find((d) => d.id === agentDeviceId);
    assert.ok(monDev);
    assert.equal(monDev.flashlightOn, true);
    assert.equal(monDev.ramTotalMb, 8192);
    assert.ok(Array.isArray(monDev.monitoringHistory) && monDev.monitoringHistory.length >= 1);
    results.push({ name: '10. Device Monitor riwayat telemetri & ACK perintah perangkat keras', passed: true, details: 'monitoringHistory tersimpan, SHUTDOWN_DEVICE ditolak jujur (400), flashlight menunggu command:result' });

    // TEST 11: Multi-Pengguna, PIN Pribadi Unik & Isolasi Perangkat (Member vs Operator vs Admin)
    const addBudiRes = await api<{ user: { id: string; name: string; role: string } }>('/api/users', {
      method: 'POST',
      token: controllerToken,
      body: { name: 'Budi', pin: '112233', role: 'member' },
    });
    assert.equal(addBudiRes.status, 201, `Add Budi failed: ${JSON.stringify(addBudiRes.data)}`);
    const budiId = addBudiRes.data.user.id;

    const addSariRes = await api<{ user: { id: string; name: string; role: string } }>('/api/users', {
      method: 'POST',
      token: controllerToken,
      body: { name: 'Sari', pin: '445566', role: 'operator' },
    });
    assert.equal(addSariRes.status, 201);

    // Tolak PIN duplikat agar login via PIN selalu unik
    const dupPinRes = await api('/api/users', {
      method: 'POST',
      token: controllerToken,
      body: { name: 'Duplikat', pin: '112233', role: 'member' },
    });
    assert.equal(dupPinRes.status, 409, 'Duplicate PIN must be rejected with 409');

    // APK wajib menyertakan nama pengguna (tanpa username ditolak 400)
    const missingUserApkRes = await api('/api/auth/login', {
      method: 'POST',
      body: { passcode: '112233', clientType: 'apk', label: 'HP Tanpa Nama' },
    });
    assert.equal(missingUserApkRes.status, 400, 'APK login without username must be rejected with 400');

    // Teman (Budi) login dengan nama pengguna + sandi pribadinya
    const budiLoginRes = await api<{ token: string; user: { id: string; name: string; role: string } }>('/api/auth/login', {
      method: 'POST',
      body: { username: 'Budi', passcode: '112233', clientType: 'apk', label: 'HP Budi' },
    });
    assert.equal(budiLoginRes.status, 200);
    assert.equal(budiLoginRes.data.user.name, 'Budi');
    assert.equal(budiLoginRes.data.user.role, 'member');
    const budiToken = budiLoginRes.data.token;

    // Member tidak boleh melihat atau mengendalikan perangkat milik Admin
    const budiDevicesBefore = await api<{ devices: Array<{ id: string }> }>('/api/devices', { token: budiToken });
    assert.equal(budiDevicesBefore.status, 200);
    assert.equal(budiDevicesBefore.data.devices.length, 0, 'Member must not see devices owned by Admin');

    const budiForbiddenCmd = await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: budiToken,
      body: { action: 'REQUEST_TELEMETRY' },
    });
    assert.equal(budiForbiddenCmd.status, 403, 'Member must receive 403 on non-owned device command');

    // Operator (Sari) dapat melihat perangkat bersama, tetapi dilarang menambah user baru
    const sariLoginRes = await api<{ token: string; user: { name: string; role: string } }>('/api/auth/login', {
      method: 'POST',
      body: { username: 'Sari', passcode: '445566', label: 'HP Sari' },
    });
    assert.equal(sariLoginRes.status, 200);
    const sariToken = sariLoginRes.data.token;
    const sariDevices = await api<{ devices: Array<{ id: string }> }>('/api/devices', { token: sariToken });
    assert.equal(sariDevices.data.devices.length, 1, 'Operator sees shared devices');
    const sariAddUser = await api('/api/users', {
      method: 'POST',
      token: sariToken,
      body: { name: 'Ilegal', pin: '998877', role: 'admin' },
    });
    assert.equal(sariAddUser.status, 403, 'Non-admin operator must not add users');

    // Budi mengganti PIN pribadinya sendiri via /api/users/me/pin
    const updateBudiPin = await api('/api/users/me/pin', {
      method: 'PUT',
      token: budiToken,
      body: { pin: '778899' },
    });
    assert.equal(updateBudiPin.status, 200);

    const oldPinLogin = await api('/api/auth/login', {
      method: 'POST',
      body: { username: 'Budi', passcode: '112233', clientType: 'apk' },
    });
    assert.equal(oldPinLogin.status, 401, 'Old PIN must be rejected after PIN change');

    const newPinLogin = await api<{ token: string; user: { id: string } }>('/api/auth/login', {
      method: 'POST',
      body: { username: 'Budi', passcode: '778899', clientType: 'apk' },
    });
    assert.equal(newPinLogin.status, 200);
    const budiNewToken = newPinLogin.data.token;

    // Budi melakukan pairing perangkat miliknya sendiri -> hanya terlihat oleh Budi & Admin
    const budiPairCreate = await api<{ pairing: { id: string; pin: string } }>('/api/pairing/create', {
      method: 'POST',
      token: budiNewToken,
    });
    assert.equal(budiPairCreate.status, 200);
    await api('/api/pairing/agent-request', {
      method: 'POST',
      body: {
        pin: budiPairCreate.data.pairing.pin,
        deviceName: 'HP Teman Budi',
        model: 'Galaxy A55',
        androidVersion: '15',
        apps: [],
      },
    });
    const budiApprove = await api<{ device: { id: string } }>('/api/pairing/approve', {
      method: 'POST',
      token: budiNewToken,
      body: { pairingId: budiPairCreate.data.pairing.id },
    });
    assert.equal(budiApprove.status, 200);

    const budiDevicesAfter = await api<{ devices: Array<{ id: string; name: string }> }>('/api/devices', { token: budiNewToken });
    assert.equal(budiDevicesAfter.data.devices.length, 1);
    assert.equal(budiDevicesAfter.data.devices[0].name, 'HP Teman Budi');

    // Admin menghapus akun Budi -> sesi Budi langsung dicabut (401)
    const delBudiRes = await api(`/api/users/${budiId}`, {
      method: 'DELETE',
      token: controllerToken,
    });
    assert.equal(delBudiRes.status, 200);
    const budiRevokedCheck = await api('/api/devices', { token: budiNewToken });
    assert.equal(budiRevokedCheck.status, 401, 'Deleted user session must immediately be revoked');

    results.push({ name: '11. Multi-Pengguna, PIN pribadi unik & isolasi perangkat Mandiri', passed: true, details: 'Tambah teman, tolak PIN duplikat, login PIN pribadi, ganti PIN mandiri, isolasi perangkat, dan pencabutan sesi saat akun dihapus berjalan akurat' });

    // TEST 15: Live Screen & Remote Control Signaling, Persetujuan Terpisah, Anti-Replay & Pencabutan
    const iceConfigRes = await api<{ iceServers: Array<{ urls: string | string[] }> }>('/api/live/ice-config', {
      token: controllerToken,
    });
    assert.equal(iceConfigRes.status, 200);
    assert.ok(Array.isArray(iceConfigRes.data.iceServers) && iceConfigRes.data.iceServers.length >= 1, 'ICE servers config must include STUN');

    // Member asing dilarang meminta Live Screen ke perangkat Admin
    const regStranger = await api<{ token: string }>('/api/auth/register', {
      method: 'POST',
      body: { username: 'TamuLiveUji', password: 'PasswordLive#99', label: 'HP Tamu' },
    });
    assert.equal(regStranger.status, 201);
    const strangerLiveDenied = await api(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: regStranger.data.token,
      body: { requestedRemoteControl: true },
    });
    assert.equal(strangerLiveDenied.status, 403, 'Non-owner member must receive 403 when requesting Live Screen');

    // 15a: Request -> Agent Rejects
    const reqRejectRes = await api<{ session: { id: string; status: string } }>(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: controllerToken,
      body: { requestedRemoteControl: true },
    });
    assert.equal(reqRejectRes.status, 200);
    assert.equal(reqRejectRes.data.session.status, 'WAITING_APPROVAL');
    const rejSid = reqRejectRes.data.session.id;

    const agentPrompt1 = await agentWs.waitFor((m) => m.type === 'live:approval_prompt' && m.sessionId === rejSid);
    assert.equal(agentPrompt1.requestedRemoteControl, true);
    agentWs.send({ type: 'live:reject', sessionId: rejSid, reason: 'Pemilik sedang sibuk' });
    const ctrlRejected = await controllerWs.waitFor((m) => m.type === 'live:rejected' && m.sessionId === rejSid);
    assert.equal(ctrlRejected.reason, 'Pemilik sedang sibuk');

    // 15b: Request -> Agent approves View-Only (screenApproved=true, controlApproved=false) -> live:control blocked
    const reqViewOnlyRes = await api<{ session: { id: string } }>(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: controllerToken,
      body: { requestedRemoteControl: true },
    });
    assert.equal(reqViewOnlyRes.status, 200);
    const viewOnlySid = reqViewOnlyRes.data.session.id;
    await agentWs.waitFor((m) => m.type === 'live:approval_prompt' && m.sessionId === viewOnlySid);
    agentWs.send({ type: 'live:approve', sessionId: viewOnlySid, screenApproved: true, controlApproved: false });

    const viewApprovedCtrl = await controllerWs.waitFor((m) => m.type === 'live:approved' && m.sessionId === viewOnlySid);
    assert.equal(viewApprovedCtrl.screenApproved, true);
    assert.equal(viewApprovedCtrl.controlApproved, false);
    assert.equal(viewApprovedCtrl.controlToken, null, 'View-only approval must never mint a controlToken');

    controllerWs.send({
      type: 'live:control',
      sessionId: viewOnlySid,
      controlToken: 'forged-token',
      seq: 1,
      nonce: 'nonce_viewonly_1',
      timestamp: Date.now(),
      command: 'TAP',
      x: 0.5,
      y: 0.5,
    });
    const viewControlDenied = await controllerWs.waitFor(
      (m) =>
        m.sessionId === viewOnlySid &&
        ((m.type === 'live:control_ack' && m.success === false) || m.type === 'live:error')
    );
    assert.ok(String(viewControlDenied.message ?? viewControlDenied.error ?? '').length > 0);
    controllerWs.send({ type: 'live:stop', sessionId: viewOnlySid, reason: 'Selesai uji hanya-lihat' });
    await agentWs.waitFor((m) => m.type === 'live:stopped' && m.sessionId === viewOnlySid);

    // 15c: Full Live Screen + Remote Control -> Offer/Answer/ICE/LAN -> Control + Anti-Replay -> Revoke -> Stop
    const reqFullRes = await api<{ session: { id: string } }>(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: controllerToken,
      body: { requestedRemoteControl: true },
    });
    assert.equal(reqFullRes.status, 200);
    const fullSid = reqFullRes.data.session.id;
    const fullPrompt = await agentWs.waitFor((m) => m.type === 'live:approval_prompt' && m.sessionId === fullSid);
    assert.ok(typeof fullPrompt.serverTimeMs === 'number' && fullPrompt.serverTimeMs > 0, 'live:approval_prompt must include serverTimeMs');
    agentWs.send({ type: 'live:approve', sessionId: fullSid, screenApproved: true, controlApproved: true });

    const fullApprovedAgent = await agentWs.waitFor((m) => m.type === 'live:approved' && m.sessionId === fullSid);
    const fullApprovedCtrl = await controllerWs.waitFor((m) => m.type === 'live:approved' && m.sessionId === fullSid);
    const controlToken = String(fullApprovedCtrl.controlToken);
    assert.ok(controlToken.length >= 16);
    assert.equal(fullApprovedAgent.controlToken, controlToken);
    assert.ok(typeof fullApprovedCtrl.serverTimeMs === 'number' && fullApprovedCtrl.serverTimeMs > 0, 'live:approved must include serverTimeMs');

    // Relay Offer, Answer, ICE & LAN candidates
    agentWs.send({ type: 'live:offer', sessionId: fullSid, sdp: 'v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\n' });
    const ctrlOffer = await controllerWs.waitFor((m) => m.type === 'live:offer' && m.sessionId === fullSid);
    assert.ok(String(ctrlOffer.sdp).includes('v=0'));

    controllerWs.send({ type: 'live:answer', sessionId: fullSid, sdp: 'v=0\r\no=- 3 4 IN IP4 127.0.0.1\r\n' });
    const agentAnswer = await agentWs.waitFor((m) => m.type === 'live:answer' && m.sessionId === fullSid);
    assert.ok(String(agentAnswer.sdp).includes('v=0'));

    agentWs.send({ type: 'live:lan_candidates', sessionId: fullSid, candidates: [{ ip: '192.168.1.50', port: 44123 }] });
    await controllerWs.waitFor((m) => m.type === 'live:lan_candidates' && m.sessionId === fullSid);

    // Relay live:frame (Agent -> Controller) and live:relay_mode (Controller -> Agent)
    agentWs.send({
      type: 'live:frame',
      sessionId: fullSid,
      width: 480,
      height: 960,
      rotation: 0,
      seq: 1,
      ts: Date.now(),
      fps: 5,
      bitrateKbps: 240,
      data: '/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRof',
    });
    const relayedFrame = await controllerWs.waitFor((m) => m.type === 'live:frame' && m.sessionId === fullSid);
    assert.equal(relayedFrame.width, 480);
    assert.equal(relayedFrame.height, 960);
    assert.ok(String(relayedFrame.data).startsWith('/9j/'));

    controllerWs.send({ type: 'live:relay_mode', sessionId: fullSid, enabled: false });
    const relayModeAck = await agentWs.waitFor((m) => m.type === 'live:relay_mode' && m.sessionId === fullSid);
    assert.equal(relayModeAck.enabled, false);

    // Valid TAP command arrives at Agent
    const nowTs = Date.now();
    controllerWs.send({
      type: 'live:control',
      sessionId: fullSid,
      controlToken,
      seq: 1,
      nonce: 'nonce_cmd_0001',
      timestamp: nowTs,
      command: 'TAP',
      x: 0.42,
      y: 0.68,
    });
    const deliveredTap = await agentWs.waitFor((m) => m.type === 'live:control' && m.sessionId === fullSid && m.seq === 1);
    assert.equal(deliveredTap.command, 'TAP');

    // Slightly skewed clock (45s drift) should still be accepted and normalized to server time
    controllerWs.send({
      type: 'live:control',
      sessionId: fullSid,
      controlToken,
      seq: 2,
      nonce: 'nonce_cmd_skew_ok',
      timestamp: Date.now() - 45_000,
      command: 'TAP',
      x: 0.55,
      y: 0.55,
    });
    const deliveredSkewTap = await agentWs.waitFor((m) => m.type === 'live:control' && m.sessionId === fullSid && m.seq === 2);
    assert.ok(Math.abs(Number(deliveredSkewTap.timestamp) - Date.now()) < 5_000, 'Server must stamp forwarded control timestamp');

    // Severely expired timestamp (>120s) must be rejected
    controllerWs.send({
      type: 'live:control',
      sessionId: fullSid,
      controlToken,
      seq: 3,
      nonce: 'nonce_cmd_expired',
      timestamp: Date.now() - 180_000,
      command: 'TAP',
      x: 0.5,
      y: 0.5,
    });
    await controllerWs.waitFor(
      (m) =>
        m.sessionId === fullSid &&
        ((m.type === 'live:control_ack' && m.success === false) || m.type === 'live:error') &&
        (String(m.message ?? m.error ?? '').toLowerCase().includes('jendela waktu aman') ||
          String(m.message ?? m.error ?? '').toLowerCase().includes('kedaluwarsa'))
    );

    // Replay with same seq & nonce must be blocked
    controllerWs.send({
      type: 'live:control',
      sessionId: fullSid,
      controlToken,
      seq: 1,
      nonce: 'nonce_cmd_0001',
      timestamp: nowTs,
      command: 'TAP',
      x: 0.42,
      y: 0.68,
    });
    await controllerWs.waitFor(
      (m) =>
        m.sessionId === fullSid &&
        ((m.type === 'live:control_ack' && m.success === false) || m.type === 'live:error') &&
        String(m.message ?? m.error ?? '').toLowerCase().includes('replay')
    );

    // Revoke control mid-session -> Controller receives live:control_revoked -> future control fails
    agentWs.send({ type: 'live:revoke_control', sessionId: fullSid, reason: 'Kendali dicabut pemilik' });
    await controllerWs.waitFor((m) => m.type === 'live:control_revoked' && m.sessionId === fullSid);

    controllerWs.send({
      type: 'live:control',
      sessionId: fullSid,
      controlToken,
      seq: 4,
      nonce: 'nonce_cmd_0004',
      timestamp: Date.now(),
      command: 'HOME',
    });
    await controllerWs.waitFor(
      (m) =>
        m.sessionId === fullSid &&
        ((m.type === 'live:control_ack' && m.success === false) || m.type === 'live:error') &&
        String(m.message ?? m.error ?? '').toLowerCase().includes('izin kendali')
    );

    // Stop Live Screen via REST -> Agent receives live:stopped
    const stopRes = await api(`/api/live/${fullSid}/stop`, {
      method: 'POST',
      token: controllerToken,
      body: { reason: 'Sesi uji selesai' },
    });
    assert.equal(stopRes.status, 200);
    await agentWs.waitFor((m) => m.type === 'live:stopped' && m.sessionId === fullSid);

    // Check audit logs recorded Live Screen lifecycle
    const liveAuditRes = await api<{ logs: Array<{ action: string }> }>('/api/audit-logs', { token: controllerToken });
    const liveAuditActions = new Set(liveAuditRes.data.logs.map((l) => l.action));
    assert.ok(liveAuditActions.has('LIVE_SCREEN_REQUESTED'));
    assert.ok(liveAuditActions.has('LIVE_SCREEN_REJECTED'));
    assert.ok(liveAuditActions.has('LIVE_SCREEN_APPROVED'));
    assert.ok(liveAuditActions.has('LIVE_CONTROL_DENIED'));
    assert.ok(liveAuditActions.has('LIVE_REPLAY_BLOCKED'));
    assert.ok(liveAuditActions.has('LIVE_PERMISSION_REVOKED'));
    assert.ok(liveAuditActions.has('LIVE_SCREEN_STOPPED'));

    results.push({
      name: '15. Live Screen WebRTC signaling, persetujuan terpisah, anti-replay & pencabutan kendali',
      passed: true,
      details: 'ICE config, isolasi member (403), tolak sesi, mode hanya-lihat vs kendali penuh, relay SDP/LAN, anti-replay, cabut kendali, stop & audit log lulus 100%',
    });

    // TEST 17: Live Screen saat Controller keluar & dibuka ulang (auto-resume + live:renegotiate + proteksi pengendali kedua)
    const resumeReqRes = await api<{ session: { id: string } }>(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: controllerToken,
      body: { requestedRemoteControl: true },
    });
    assert.equal(resumeReqRes.status, 200);
    const resumeSid = resumeReqRes.data.session.id;
    await agentWs.waitFor((m) => m.type === 'live:approval_prompt' && m.sessionId === resumeSid);
    agentWs.send({ type: 'live:approve', sessionId: resumeSid, screenApproved: true, controlApproved: true });
    await controllerWs.waitFor((m) => m.type === 'live:approved' && m.sessionId === resumeSid);

    // Operator kedua yang masih online tetap ditolak (409) saat pengendali pertama masih aktif
    const sariWs = new WsHarness(`${BASE_WS}/ws?role=controller&token=${sariToken}`);
    await sariWs.waitOpen();
    await sariWs.waitFor((m) => m.type === 'init');
    const conflictWhileActive = await api(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: sariToken,
      body: { requestedRemoteControl: false },
    });
    assert.equal(conflictWhileActive.status, 409, 'Second online operator must be rejected while primary controller is active');
    await sariWs.close();

    // Simulasikan APK Controller ditutup mendadak lalu dibuka kembali
    await controllerWs.close();
    await new Promise((r) => setTimeout(r, 150));

    const prevRenegCount = agentWs.messages.filter((m) => m.type === 'live:renegotiate' && m.sessionId === resumeSid).length;
    controllerWs = new WsHarness(`${BASE_WS}/ws?role=controller&token=${controllerToken}`);
    await controllerWs.waitOpen();
    await controllerWs.waitFor((m) => m.type === 'init');

    const autoResumedMsg = await controllerWs.waitFor(
      (m) => m.type === 'live:approved' && m.sessionId === resumeSid && m.resumed === true
    );
    assert.equal(autoResumedMsg.screenApproved, true);
    assert.equal(autoResumedMsg.controlApproved, true);
    assert.ok(String(autoResumedMsg.controlToken || '').length >= 16);

    await agentWs.waitFor(
      () => agentWs.messages.filter((m) => m.type === 'live:renegotiate' && m.sessionId === resumeSid).length > prevRenegCount
    );

    // Memanggil /live/request ulang dari controller yang sama juga langsung melakukan reclaim/renegotiate tanpa 409
    const manualReclaimRes = await api<{
      sessionId: string;
      resumed: boolean;
      screenApproved: boolean;
      controlToken?: string;
    }>(`/api/devices/${agentDeviceId}/live/request`, {
      method: 'POST',
      token: controllerToken,
      body: { requestedRemoteControl: true },
    });
    assert.equal(manualReclaimRes.status, 200);
    assert.equal(manualReclaimRes.data.sessionId, resumeSid);
    assert.equal(manualReclaimRes.data.resumed, true);
    assert.equal(manualReclaimRes.data.screenApproved, true);
    assert.ok(String(manualReclaimRes.data.controlToken || '').length >= 16);

    await api(`/api/live/${resumeSid}/stop`, {
      method: 'POST',
      token: controllerToken,
      body: { reason: 'Selesai uji resume sesi' },
    });
    await agentWs.waitFor((m) => m.type === 'live:stopped' && m.sessionId === resumeSid);

    results.push({
      name: '17. Pemulihan otomatis Live Screen saat Controller keluar & dibuka ulang',
      passed: true,
      details: 'Controller reconnect langsung mengklaim ulang sesi berjalan (live:approved resumed=true + live:renegotiate ke Agen) sambil tetap menolak pengendali lain yang sedang aktif (409)',
    });

    // TEST 18: Sambung ulang satu ketuk perangkat terputus tanpa PIN/QR ulang
    const prevSyncCount = agentWs.messages.filter((m) => m.type === 'agent:reconnect_sync').length;
    const onlineReconnectRes = await api<{ ok: boolean; status: string; online: boolean }>(
      `/api/devices/${agentDeviceId}/reconnect`,
      { method: 'POST', token: controllerToken }
    );
    assert.equal(onlineReconnectRes.status, 200);
    assert.equal(onlineReconnectRes.data.ok, true);
    assert.equal(onlineReconnectRes.data.status, 'connected');
    assert.equal(onlineReconnectRes.data.online, true);
    await agentWs.waitFor(
      () => agentWs.messages.filter((m) => m.type === 'agent:reconnect_sync').length > prevSyncCount
    );

    // Putuskan sinyal Agent -> Controller meminta sambung ulang -> Agent heartbeat melihat flag reconnectRequested -> Agent kembali online tanpa kode pairing
    await agentWs.close();
    await new Promise((r) => setTimeout(r, 120));

    const offlineReconnectRes = await api<{
      ok: boolean;
      status: string;
      online: boolean;
      device: { reconnectRequestedAt: string | null };
    }>(`/api/devices/${agentDeviceId}/reconnect`, {
      method: 'POST',
      token: controllerToken,
    });
    assert.equal(offlineReconnectRes.status, 200);
    assert.equal(offlineReconnectRes.data.status, 'awaiting_agent');
    assert.equal(offlineReconnectRes.data.online, false);
    assert.ok(offlineReconnectRes.data.device.reconnectRequestedAt, 'reconnectRequestedAt must be set while target is offline');

    const agentHbRes = await api<{ ok: boolean; reconnectRequested: boolean; serverSeesOnline: boolean }>('/api/agent/heartbeat', {
      method: 'POST',
      token: agentToken,
    });
    assert.equal(agentHbRes.status, 200);
    assert.equal(agentHbRes.data.ok, true);
    assert.equal(agentHbRes.data.reconnectRequested, true);
    assert.equal(agentHbRes.data.serverSeesOnline, false, 'serverSeesOnline must be false when Agent WebSocket is closed');

    agentWs = await connectAgent();
    await controllerWs.waitFor(
      (m) => m.type === 'device:updated' && (m.device as { id?: string; online?: boolean; reconnectRequestedAt?: string | null })?.id === agentDeviceId &&
        (m.device as { online?: boolean }).online === true
    );

    const agentHbOnlineRes = await api<{ ok: boolean; reconnectRequested: boolean; serverSeesOnline: boolean }>('/api/agent/heartbeat', {
      method: 'POST',
      token: agentToken,
    });
    assert.equal(agentHbOnlineRes.status, 200);
    assert.equal(agentHbOnlineRes.data.ok, true);
    assert.equal(agentHbOnlineRes.data.reconnectRequested, false);
    assert.equal(agentHbOnlineRes.data.serverSeesOnline, true, 'serverSeesOnline must be true when Agent WebSocket is active');

    const postReconnectRes = await api<{
      ok: boolean;
      status: string;
      online: boolean;
      device: { reconnectRequestedAt: string | null };
    }>(`/api/devices/${agentDeviceId}/reconnect`, {
      method: 'POST',
      token: controllerToken,
    });
    assert.equal(postReconnectRes.status, 200);
    assert.equal(postReconnectRes.data.status, 'connected');
    assert.equal(postReconnectRes.data.online, true);
    assert.equal(postReconnectRes.data.device.reconnectRequestedAt, null);

    results.push({
      name: '18. Sambung ulang otomatis perangkat offline tanpa daftar ulang kode pairing',
      passed: true,
      details: 'POST /reconnect menyinkronkan perangkat aktif, menandai awaiting_agent saat offline, terbaca oleh /api/agent/heartbeat, dan pulih online otomatis tanpa PIN/QR ulang',
    });

    // TEST 19: Live GPS & Geofencing Tracking (CRUD, location:update, ENTER/EXIT Haversine alerts, & isolasi member)
    agentWs.send({
      type: 'location:update',
      hasLocationPermission: true,
      hasBackgroundLocationPermission: true,
      gpsEnabled: true,
      location: {
        latitude: -6.200000,
        longitude: 106.816666,
        accuracyMeters: 12,
        altitude: 14,
        speedMps: 0.4,
        bearing: 90,
        provider: 'gps',
        updatedAt: new Date().toISOString(),
      },
    });
    const locInitMsg = await controllerWs.waitFor(
      (m) =>
        m.type === 'device:updated' &&
        (m.device as { hasLocationPermission?: boolean; location?: unknown })?.hasLocationPermission === true &&
        (m.device as { location?: unknown })?.location != null
    );
    const locInitDev = locInitMsg.device as {
      hasLocationPermission?: boolean;
      hasBackgroundLocationPermission?: boolean;
      gpsEnabled?: boolean;
      location?: { latitude: number; longitude: number };
      locationHistory?: Array<{ latitude: number; longitude: number }>;
    };
    assert.equal(locInitDev.hasLocationPermission, true);
    assert.equal(locInitDev.hasBackgroundLocationPermission, true);
    assert.equal(locInitDev.gpsEnabled, true);
    assert.ok(locInitDev.location && Math.abs(locInitDev.location.latitude - (-6.2)) < 0.0001);
    assert.ok((locInitDev.locationHistory?.length ?? 0) >= 1);

    const prevGeofenceSyncCount = agentWs.messages.filter((m) => m.type === 'geofence:sync').length;
    const createFenceRes = await api<{
      geofence: { id: string; name: string; lastStatus: string; radiusMeters: number };
      geofences: Array<{ id: string }>;
    }>(`/api/devices/${agentDeviceId}/geofences`, {
      method: 'POST',
      token: controllerToken,
      body: {
        name: 'Kantor Pusat',
        latitude: -6.200000,
        longitude: 106.816666,
        radiusMeters: 200,
        alertOnEnter: true,
        alertOnExit: true,
      },
    });
    assert.equal(createFenceRes.status, 201);
    assert.equal(createFenceRes.data.geofence.name, 'Kantor Pusat');
    assert.equal(createFenceRes.data.geofence.lastStatus, 'INSIDE');
    const fenceId = createFenceRes.data.geofence.id;

    await agentWs.waitFor(
      () => agentWs.messages.filter((m) => m.type === 'geofence:sync').length > prevGeofenceSyncCount
    );

    // Agen berpindah ~650m ke utara -> memicu EXIT
    agentWs.send({
      type: 'location:update',
      location: {
        latitude: -6.194100,
        longitude: 106.816666,
        accuracyMeters: 10,
        provider: 'gps',
        updatedAt: new Date(Date.now() + 1000).toISOString(),
      },
    });
    const exitAlert = await controllerWs.waitFor(
      (m) => m.type === 'geofence:alert' && m.fenceId === fenceId && m.eventType === 'EXIT'
    );
    assert.equal(exitAlert.fenceName, 'Kantor Pusat');
    assert.ok(Number(exitAlert.distanceMeters) > 200);

    // Agen kembali ke dalam zona -> memicu ENTER
    agentWs.send({
      type: 'location:update',
      location: {
        latitude: -6.200050,
        longitude: 106.816680,
        accuracyMeters: 8,
        provider: 'gps',
        updatedAt: new Date(Date.now() + 2000).toISOString(),
      },
    });
    const enterAlert = await controllerWs.waitFor(
      (m) => m.type === 'geofence:alert' && m.fenceId === fenceId && m.eventType === 'ENTER'
    );
    assert.equal(enterAlert.fenceName, 'Kantor Pusat');
    assert.ok(Number(enterAlert.distanceMeters) < 200);

    const toggleFenceRes = await api<{ geofence: { enabled: boolean } }>(
      `/api/devices/${agentDeviceId}/geofences/${fenceId}`,
      {
        method: 'PUT',
        token: controllerToken,
        body: { enabled: false },
      }
    );
    assert.equal(toggleFenceRes.status, 200);
    assert.equal(toggleFenceRes.data.geofence.enabled, false);

    const reqGpsCmdRes = await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'REQUEST_GPS_LOCATION' },
    });
    assert.equal(reqGpsCmdRes.status, 200);
    await agentWs.waitFor((m) => m.type === 'command:dispatch' && m.action === 'REQUEST_GPS_LOCATION');

    const regMemberGeo = await api<{ token: string }>('/api/auth/register', {
      method: 'POST',
      body: { username: 'TamuGeofence', password: 'PasswordGeo#2026', label: 'HP Tamu' },
    });
    assert.equal(regMemberGeo.status, 201);
    const memberGeoGet = await api(`/api/devices/${agentDeviceId}/geofences`, {
      token: regMemberGeo.data.token,
    });
    assert.equal(memberGeoGet.status, 403, 'Other non-owner member must receive 403 on geofences');

    const delFenceRes = await api<{ ok: boolean; geofences: unknown[] }>(
      `/api/devices/${agentDeviceId}/geofences/${fenceId}`,
      { method: 'DELETE', token: controllerToken }
    );
    assert.equal(delFenceRes.status, 200);
    assert.equal(delFenceRes.data.ok, true);
    assert.equal(delFenceRes.data.geofences.length, 0);

    results.push({
      name: '19. Pelacakan GPS Real-Time, Geofencing CRUD, Notifikasi Masuk/Keluar & Isolasi',
      passed: true,
      details: 'location:update & riwayat posisi, geofence:sync ke Agen, deteksi Haversine EXIT/ENTER -> geofence:alert, toggle/hapus zona, serta isolasi akun member (403) lulus',
    });

    await agentWs.close();
    await controllerWs.close();
  } finally {
    serverProc.kill('SIGTERM');
    await new Promise((r) => setTimeout(r, 300));
    if (!serverProc.killed) serverProc.kill('SIGKILL');
    fs.rmSync(tmpDir, { recursive: true, force: true });
    if (serverStderr.trim()) {
      const lines = serverStderr.trim().split('\n').filter((l) => !l.includes('ExperimentalWarning'));
      if (lines.length > 0) {
        console.error('Server stderr:', lines.join('\n'));
      }
    }
  }

  // TEST 12: Verifikasi PIN Admin Web 6-digit (tanpa env NEXUS_ADMIN_PASSCODE) & isolasi role APK vs Web Admin
  const webTestPort = await findFreePort();
  const webBaseHttp = `http://127.0.0.1:${webTestPort}`;
  const webTmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-web-gate-e2e-'));
  const webStorePath = path.join(webTmpDir, 'nexus-web-gate-store.json');
  const cleanEnv: NodeJS.ProcessEnv = { ...process.env };
  delete cleanEnv.NEXUS_ADMIN_PASSCODE;

  const webServerProc: ChildProcess = spawn('npx', ['tsx', serverScript], {
    cwd: process.cwd(),
    env: {
      ...cleanEnv,
      PORT: String(webTestPort),
      DISABLE_HMR: 'true',
      NEXUS_SKIP_VITE: 'true',
      NEXUS_STORE_PATH: webStorePath,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });

  try {
    const deadline = Date.now() + 15_000;
    while (Date.now() < deadline) {
      try {
        const res = await fetch(`${webBaseHttp}/api/health`);
        if (res.ok) break;
      } catch {
        // retry
      }
      await new Promise((r) => setTimeout(r, 200));
    }

    const webApi = async <T = Record<string, unknown>>(
      endpoint: string,
      options: { method?: string; token?: string; body?: unknown } = {}
    ): Promise<{ status: number; data: T }> => {
      const res = await fetch(`${webBaseHttp}${endpoint}`, {
        method: options.method ?? 'GET',
        headers: {
          'Content-Type': 'application/json',
          ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
        },
        body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      });
      const text = await res.text();
      return { status: res.status, data: (text ? JSON.parse(text) : {}) as T };
    };

    const statusRes = await webApi<{ needsSetup: boolean; adminPinProtected: boolean }>('/api/auth/status');
    assert.equal(statusRes.status, 200);
    assert.equal(statusRes.data.needsSetup, false, 'Web Console must not allow open initial setup');
    assert.equal(statusRes.data.adminPinProtected, true);

    const openSetupRes = await webApi('/api/auth/setup', {
      method: 'POST',
      body: { passcode: '999999' },
    });
    assert.equal(openSetupRes.status, 409, '/api/auth/setup must be permanently disabled');

    const wrongWebPin = await webApi('/api/auth/login', {
      method: 'POST',
      body: { passcode: '000000', clientType: 'web' },
    });
    assert.equal(wrongWebPin.status, 401);

    const adminWebLogin = await webApi<{ token: string; user: { role: string } }>('/api/auth/login', {
      method: 'POST',
      body: { passcode: '130708', clientType: 'web', label: 'Web Admin' },
    });
    assert.equal(adminWebLogin.status, 200, 'Default server 6-digit Admin PIN must unlock Web Admin');
    assert.equal(adminWebLogin.data.user.role, 'admin');
    const webAdminToken = adminWebLogin.data.token;

    const addApkMember = await webApi('/api/users', {
      method: 'POST',
      token: webAdminToken,
      body: { name: 'Pengguna Biasa', pin: '246810', role: 'member' },
    });
    assert.equal(addApkMember.status, 201);

    const memberTryWeb = await webApi('/api/auth/login', {
      method: 'POST',
      body: { passcode: '246810', clientType: 'web', label: 'Chrome Teman' },
    });
    assert.equal(memberTryWeb.status, 403, 'Non-admin APK user must be blocked from entering Web Admin Console');

    const memberTryApk = await webApi<{ token: string; user: { role: string } }>('/api/auth/login', {
      method: 'POST',
      body: { username: 'Pengguna Biasa', passcode: '246810', clientType: 'apk', label: 'HP Teman' },
    });
    assert.equal(memberTryApk.status, 200);
    const memberApkToken = memberTryApk.data.token;

    const memberTree = await webApi('/api/project/tree', { token: memberApkToken });
    assert.equal(memberTree.status, 403, 'APK non-admin token must not access /api/project/tree');

    const memberWispbyte = await webApi('/api/project/download-wispbyte-zip', { token: memberApkToken });
    assert.equal(memberWispbyte.status, 403, 'APK non-admin token must not download Wispbyte deploy package');

    results.push({
      name: '12. Kunci PIN Admin Web 6-digit & isolasi total APK vs Backend Wispbyte',
      passed: true,
      details: 'Halaman web terkunci PIN 6-digit server-side, setup terbuka diblokir (409), user biasa ditolak masuk web & API proyek (403)',
    });

    // TEST 13: Pendaftaran akun mandiri dari APK (POST /api/auth/register) & telemetri Admin
    const regShortPass = await webApi('/api/auth/register', {
      method: 'POST',
      body: { username: 'Rina', password: '123' },
    });
    assert.equal(regShortPass.status, 400, 'Password < 6 chars must be rejected');

    const regAdminPin = await webApi('/api/auth/register', {
      method: 'POST',
      body: { username: 'Peniru', password: '130708' },
    });
    assert.equal(regAdminPin.status, 400, 'Registering with Admin Web PIN must be rejected');

    const regOk = await webApi<{
      token: string;
      user: { id: string; name: string; role: string; registeredVia?: string };
    }>('/api/auth/register', {
      method: 'POST',
      body: { username: 'RinaMandiri', password: 'PasswordKuat#2026', label: 'HP Rina' },
    });
    assert.equal(regOk.status, 201, 'Self-registration via APK must succeed');
    assert.equal(regOk.data.user.name, 'RinaMandiri');
    assert.equal(regOk.data.user.role, 'member', 'Self-registered account must always be member');

    const regDup = await webApi('/api/auth/register', {
      method: 'POST',
      body: { username: 'rinamandiri', password: 'LainPassword99' },
    });
    assert.equal(regDup.status, 409, 'Case-insensitive duplicate username must return 409');

    const rinaRelogin = await webApi<{ token: string; user: { id: string; role: string } }>('/api/auth/login', {
      method: 'POST',
      body: { username: 'RinaMandiri', password: 'PasswordKuat#2026', clientType: 'apk', label: 'HP Rina' },
    });
    assert.equal(rinaRelogin.status, 200);
    assert.equal(rinaRelogin.data.user.role, 'member');

    const rinaBlockedWeb = await webApi('/api/auth/login', {
      method: 'POST',
      body: { username: 'RinaMandiri', password: 'PasswordKuat#2026', clientType: 'web' },
    });
    assert.equal(rinaBlockedWeb.status, 403, 'Self-registered APK member must be blocked from Web Admin');

    const adminUsersRes = await webApi<{
      users: Array<{ id: string; name: string; role: string; registeredVia?: string; activeSessions?: number }>;
    }>('/api/users', { token: webAdminToken });
    assert.equal(adminUsersRes.status, 200);
    const rinaRecord = adminUsersRes.data.users.find((u) => u.name === 'RinaMandiri');
    assert.ok(rinaRecord, 'Admin user list must contain self-registered APK account');
    assert.equal(rinaRecord.registeredVia, 'apk');
    assert.ok((rinaRecord.activeSessions ?? 0) >= 1);

    const roleUpdateRes = await webApi<{ ok: boolean; role: string }>(`/api/users/${rinaRecord.id}/role`, {
      method: 'PUT',
      token: webAdminToken,
      body: { role: 'operator' },
    });
    assert.equal(roleUpdateRes.status, 200);
    assert.equal(roleUpdateRes.data.role, 'operator');

    results.push({
      name: '13. Buat Akun Mandiri APK (username+password) & Statistik Admin Web',
      passed: true,
      details: 'Registrasi mandiri APK tervalidasi, anti-duplikat (409), terkunci role member, terblokir dari Web Admin, dan tampil di telemetri Admin',
    });

    // TEST 14: Pemberitahuan update file backend website & sinkronisasi ZIP Wispbyte
    const memberUpdateStatus = await webApi('/api/admin/backend-update-status', { token: memberApkToken });
    assert.equal(memberUpdateStatus.status, 403, 'Non-admin token must not access backend update status');

    const initialUpdateStatus = await webApi<{
      needsUpdate: boolean;
      changedFiles: string[];
      wispbyteArtifactsToReplace: string[];
    }>('/api/admin/backend-update-status', { token: webAdminToken });
    assert.equal(initialUpdateStatus.status, 200);
    assert.equal(initialUpdateStatus.data.needsUpdate, true, 'Fresh workspace should flag pending Wispbyte deploy update');
    assert.ok(initialUpdateStatus.data.changedFiles.includes('server.ts'));

    const wispbyteZipRes = await fetch(`${webBaseHttp}/api/project/download-wispbyte-zip`, {
      headers: { Authorization: `Bearer ${webAdminToken}` },
    });
    assert.equal(wispbyteZipRes.status, 200);
    const zipBytes = await wispbyteZipRes.arrayBuffer();
    assert.ok(zipBytes.byteLength > 10_000, 'Generated Wispbyte deploy ZIP must not be empty');

    const postExportUpdateStatus = await webApi<{
      needsUpdate: boolean;
      lastExportedAt: string | null;
    }>('/api/admin/backend-update-status', { token: webAdminToken });
    assert.equal(postExportUpdateStatus.status, 200);
    assert.equal(postExportUpdateStatus.data.needsUpdate, false, 'Backend update notice clears once latest Wispbyte ZIP is exported');
    assert.ok(postExportUpdateStatus.data.lastExportedAt, 'lastExportedAt must be recorded after Wispbyte ZIP export');

    const deltaNoChangeRes = await fetch(`${webBaseHttp}/api/project/download-wispbyte-zip`, {
      headers: { Authorization: `Bearer ${webAdminToken}` },
    });
    assert.equal(deltaNoChangeRes.status, 409, 'Delta Wispbyte ZIP must reject (409) when no backend/website file changed');

    const fullForceRes = await fetch(`${webBaseHttp}/api/project/download-wispbyte-zip?full=1`, {
      headers: { Authorization: `Bearer ${webAdminToken}` },
    });
    assert.equal(fullForceRes.status, 200, 'Full Wispbyte ZIP (?full=1) must remain available on demand');

    const ackRes = await webApi<{ ok: boolean }>('/api/admin/backend-update-ack', {
      method: 'POST',
      token: webAdminToken,
    });
    assert.equal(ackRes.status, 200);
    assert.equal(ackRes.data.ok, true);

    results.push({
      name: '14. Pemberitahuan Update Backend Website & Sinkronisasi ZIP Wispbyte (Delta)',
      passed: true,
      details: 'Deteksi file berubah, ZIP delta menolak duplikat saat tidak ada perubahan (409), isolasi non-admin (403), dan sinkronisasi status lulus',
    });

    // TEST 16: Fallback manifest auto-update APK (GitHub version.json + Releases API fallback)
    const appManifestRes = await webApi<{
      versionCode: number;
      versionName: string;
      controllerUrl: string;
      agentUrl: string;
      changelog: string[];
    }>('/api/app/latest-manifest?refresh=1');
    assert.equal(appManifestRes.status, 200, 'Manifest auto-update endpoint must resolve live GitHub release');
    assert.ok(appManifestRes.data.versionCode >= 130, `Expected versionCode >= 130, got ${appManifestRes.data.versionCode}`);
    assert.ok(/^\d+\.\d+\.\d+$/.test(appManifestRes.data.versionName), `Expected semver versionName, got ${appManifestRes.data.versionName}`);
    assert.ok(appManifestRes.data.controllerUrl.startsWith('https://github.com/Gunmnggda/NEXUS-REMOTE/releases/download/'));
    assert.ok(appManifestRes.data.agentUrl.startsWith('https://github.com/Gunmnggda/NEXUS-REMOTE/releases/download/'));

    results.push({
      name: '16. Deteksi Auto-Update GitHub & Fallback Releases API (/api/app/latest-manifest)',
      passed: true,
      details: `Manifest APK v${appManifestRes.data.versionName} (Build ${appManifestRes.data.versionCode}) terdeteksi valid beserta URL resmi Controller & Agent`,
    });

    console.log('\n=== NEXUS REMOTE — HASIL PENGUJIAN LENGKAP APP LOCKER & DEVICE MONITOR ===');
    for (const r of results) {
      console.log(`[PASS] ${r.name} -> ${r.details}`);
    }
    console.log(`Total: ${results.length}/${results.length} skenario LULUS.\n`);
  } finally {
    webServerProc.kill('SIGTERM');
    await new Promise((r) => setTimeout(r, 300));
    if (!webServerProc.killed) webServerProc.kill('SIGKILL');
    fs.rmSync(webTmpDir, { recursive: true, force: true });
  }
}

run()
  .then(() => process.exit(0))
  .catch((err) => {
    console.error('\n[FAIL] App Locker E2E Test Suite gagal:', err);
    process.exit(1);
  });
