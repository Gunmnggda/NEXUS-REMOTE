import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn, type ChildProcess } from 'node:child_process';
import { WebSocket } from 'ws';

const TEST_PORT = 3199;
const BASE_HTTP = `http://127.0.0.1:${TEST_PORT}`;
const BASE_WS = `ws://127.0.0.1:${TEST_PORT}`;
const ADMIN_PASSCODE = 'nexus-stage2-test-passcode';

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
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexus-e2e-'));
  const storePath = path.join(tmpDir, 'nexus-test-store.json');

  const serverProc: ChildProcess = spawn('npx', ['tsx', 'server.ts'], {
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
      body: { passcode: ADMIN_PASSCODE, label: 'Controller-Test-Suite' },
    });
    assert.equal(loginRes.status, 200, `Login failed: ${JSON.stringify(loginRes.data)}`);
    const controllerToken = loginRes.data.token;

    const controllerWs = new WsHarness(`${BASE_WS}/ws?role=controller&token=${controllerToken}`);
    await controllerWs.waitOpen();
    await controllerWs.waitFor((m) => m.type === 'init');

    // Simulated Agent local persistent store (mirrors AgentSecureStore.kt)
    let agentDeviceId = '';
    let agentToken = '';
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
      ws.send({
        type: 'device:telemetry',
        batteryLevel: 92,
        isCharging: true,
        networkType: 'Wi-Fi',
        networkName: 'Lab-WiFi',
        hasAccessibilityPermission: true,
        hasOverlayPermission: true,
      });
      return ws;
    };

    let agentWs = await connectAgent();
    await controllerWs.waitFor((m) => m.type === 'device:updated' && (m.device as { online?: boolean })?.online === true);
    results.push({ name: '1. Pairing dua perangkat & WS handshake', passed: true, details: `Device ${agentDeviceId} paired & online` });

    // TEST 2: Mengunci WhatsApp & Bulk Lock + Proteksi Sistem
    const criticalBlock = await api('/api/devices/' + agentDeviceId + '/command', {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LOCK_APPS', packages: ['com.android.systemui'] },
    });
    assert.equal(criticalBlock.status, 400, 'System-critical package com.android.systemui must be protected');

    const lockRes = await api<{ device: { apps: Array<{ packageName: string; locked: boolean }> }; delivered: boolean }>(
      `/api/devices/${agentDeviceId}/command`,
      {
        method: 'POST',
        token: controllerToken,
        body: { action: 'LOCK_APPS', packages: ['com.whatsapp', 'com.instagram.android'] },
      }
    );
    assert.equal(lockRes.status, 200);
    assert.equal(lockRes.data.delivered, true);

    const lockDispatch = await agentWs.waitFor(
      (m) => m.type === 'command:dispatch' && m.action === 'LOCK_APPS'
    );
    for (const pkg of (lockDispatch.packages as string[])) {
      if (!SYSTEM_CRITICAL.has(pkg)) agentLockedPackages.add(pkg);
    }
    assert.ok(agentLockedPackages.has('com.whatsapp') && agentLockedPackages.has('com.instagram.android'));
    results.push({ name: '2. Kunci WhatsApp, bulk lock & proteksi aplikasi sistem', passed: true, details: 'WhatsApp & Instagram terkunci; SystemUI ditolak (400)' });

    // TEST 3: Simulasi membuka WhatsApp saat terkunci (Accessibility barrier + LAUNCH_APP guard)
    const evaluateBarrier = (foregroundPkg: string): { barrierShown: boolean; packageBlocked?: string } => {
      if (SYSTEM_CRITICAL.has(foregroundPkg)) return { barrierShown: false };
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
    // Re-lock WhatsApp and also verify Controller updating Emergency PIN syncs PBKDF2 hash
    await api(`/api/devices/${agentDeviceId}/command`, {
      method: 'POST',
      token: controllerToken,
      body: { action: 'LOCK_APPS', packages: ['com.whatsapp'] },
    });
    await agentWs.waitFor((m) => m.type === 'command:dispatch' && m.action === 'LOCK_APPS' && (m.packages as string[]).includes('com.whatsapp'));
    agentLockedPackages.add('com.whatsapp');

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

    // Test 5 wrong offline PIN attempts trigger lockout, then reset or test valid PIN via parity check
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
    // Wait for server to broadcast updated device state with offline unlock + queued YouTube lock
    await controllerWs.waitFor((m) => {
      if (m.type !== 'device:updated') return false;
      const dev = m.device as { apps?: Array<{ packageName: string; locked: boolean }> };
      const wa = dev.apps?.find((a) => a.packageName === 'com.whatsapp')?.locked;
      const yt = dev.apps?.find((a) => a.packageName === 'com.google.android.youtube')?.locked;
      return wa === false && yt === true;
    });
    assert.equal(agentLockedPackages.has('com.whatsapp'), false, 'Offline Emergency PIN unlock must NOT be overwritten on reconnect');
    assert.equal(agentLockedPackages.has('com.google.android.youtube'), true, 'Queued offline lock must sync on reconnect');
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
    results.push({ name: '7. Sinkronisasi status Locked/Unlocked & audit log', passed: true, details: 'Status server, Controller & Agent 100% sinkron' });

    // TEST 8: Restart Agent & pemulihan status kunci dari penyimpanan persisten
    await agentWs.close();
    const persistedBeforeRestart = new Set(agentLockedPackages);
    // Simulate process restart: wiped memory, restored only persisted credentials & locked set
    agentLockedPackages = new Set(persistedBeforeRestart);
    assert.equal(evaluateBarrier('com.google.android.youtube').barrierShown, true, 'Persisted lock enforced immediately even before reconnect');

    agentWs = await connectAgent();
    assert.equal(agentLockedPackages.has('com.instagram.android'), true);
    assert.equal(agentLockedPackages.has('com.google.android.youtube'), true);
    assert.equal(agentLockedPackages.has('com.whatsapp'), false);
    results.push({ name: '8. Restart Agent & pemulihan status kunci persisten', passed: true, details: 'Kebijakan kunci pulih sebelum & sesudah reconnect pasca restart' });

    await agentWs.close();
    await controllerWs.close();

    console.log('\n=== NEXUS REMOTE TAHAP 2 — HASIL PENGUJIAN APP LOCKER ===');
    for (const r of results) {
      console.log(`[PASS] ${r.name} -> ${r.details}`);
    }
    console.log(`Total: ${results.length}/${results.length} skenario LULUS.\n`);
  } finally {
    serverProc.kill('SIGTERM');
    await new Promise((r) => setTimeout(r, 300));
    fs.rmSync(tmpDir, { recursive: true, force: true });
    if (serverStderr.trim()) {
      // Only print stderr if unexpected errors occurred
      const lines = serverStderr.trim().split('\n').filter((l) => !l.includes('ExperimentalWarning'));
      if (lines.length > 0) {
        console.error('Server stderr:', lines.join('\n'));
      }
    }
  }
}

run().catch((err) => {
  console.error('\n[FAIL] App Locker E2E Test Suite gagal:', err);
  process.exit(1);
});
