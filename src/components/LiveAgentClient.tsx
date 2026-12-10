import React, { useEffect, useRef, useState } from 'react';
import {
  BatteryCharging,
  BellRing,
  Camera,
  CheckCircle2,
  Flashlight,
  Globe,
  HardDrive,
  Lock,
  Mail,
  MessageSquare,
  Phone,
  Power,
  Settings,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Unlock,
  Volume2,
  VolumeX,
  Wifi,
  X,
} from 'lucide-react';
import type { ConnectionType, TargetAppInfo } from '../types/nexus';

interface LiveAgentClientProps {
  initialPin?: string;
  compact?: boolean;
  onExitAgentMode?: () => void;
}

const DEFAULT_ANDROID_APPS: Omit<
  TargetAppInfo,
  'locked' | 'lockStatus' | 'lockMode' | 'lockError' | 'lockedAt' | 'lockedBy'
>[] = [
  { packageName: 'com.whatsapp', name: 'WhatsApp', category: 'Perpesanan', version: '2.26.4', isSystemCritical: false, iconKey: 'message' },
  { packageName: 'com.instagram.android', name: 'Instagram', category: 'Sosial', version: '342.0', isSystemCritical: false, iconKey: 'camera' },
  { packageName: 'com.google.android.youtube', name: 'YouTube', category: 'Media', version: '19.44', isSystemCritical: false, iconKey: 'play' },
  { packageName: 'com.bank.mobile', name: 'Mobile Banking', category: 'Keuangan', version: '5.12', isSystemCritical: false, iconKey: 'shield' },
  { packageName: 'com.google.android.gm', name: 'Gmail', category: 'Produktivitas', version: '2026.08', isSystemCritical: false, iconKey: 'mail' },
  { packageName: 'com.android.chrome', name: 'Chrome', category: 'Peramban', version: '132.0', isSystemCritical: false, iconKey: 'globe' },
  { packageName: 'org.telegram.messenger', name: 'Telegram', category: 'Perpesanan', version: '11.5', isSystemCritical: false, iconKey: 'message' },
  { packageName: 'com.android.settings', name: 'Pengaturan', category: 'Sistem', version: '15.0', isSystemCritical: true, iconKey: 'settings' },
  { packageName: 'com.android.systemui', name: 'System UI', category: 'Sistem', version: '15.0', isSystemCritical: true, iconKey: 'system' },
  { packageName: 'com.android.phone', name: 'Layanan Telepon', category: 'Sistem', version: '15.0', isSystemCritical: true, iconKey: 'phone' },
];

function renderAppIcon(iconKey: string) {
  switch (iconKey) {
    case 'message':
      return <MessageSquare className="w-5 h-5 text-cyan-300" />;
    case 'camera':
      return <Camera className="w-5 h-5 text-violet-300" />;
    case 'mail':
      return <Mail className="w-5 h-5 text-blue-300" />;
    case 'globe':
      return <Globe className="w-5 h-5 text-sky-300" />;
    case 'settings':
      return <Settings className="w-5 h-5 text-slate-300" />;
    case 'phone':
      return <Phone className="w-5 h-5 text-emerald-300" />;
    case 'shield':
      return <ShieldCheck className="w-5 h-5 text-indigo-300" />;
    default:
      return <Smartphone className="w-5 h-5 text-cyan-200" />;
  }
}

export const LiveAgentClient: React.FC<LiveAgentClientProps> = ({
  initialPin = '',
  compact = false,
  onExitAgentMode,
}) => {
  const [phase, setPhase] = useState<'pair' | 'waiting' | 'connected' | 'revoked'>('pair');
  const [pinInput, setPinInput] = useState(initialPin);
  const [deviceName, setDeviceName] = useState('Work Pixel 8');
  const [model, setModel] = useState('Pixel 8 Pro');
  const [androidVersion, setAndroidVersion] = useState('15');
  const [connectionType, setConnectionType] = useState<ConnectionType>('internet');
  const [emergencyPinSetup, setEmergencyPinSetup] = useState('258046');
  const [isDeviceOwner, setIsDeviceOwner] = useState(false);
  const [hasAccessibilityPermission, setHasAccessibilityPermission] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  const [deviceId, setDeviceId] = useState<string | null>(null);
  const [agentToken, setAgentToken] = useState<string | null>(null);
  const [wsConnected, setWsConnected] = useState(false);

  // Target device runtime state
  const [batteryLevel, setBatteryLevel] = useState(86);
  const [isCharging, setIsCharging] = useState(false);
  const [flashlightOn, setFlashlightOn] = useState(false);
  const [volumeLevel, setVolumeLevel] = useState(65);
  const [isMuted, setIsMuted] = useState(false);
  const [screenLocked, setScreenLocked] = useState(false);
  const [activeApp, setActiveApp] = useState<string | null>(null);
  const [blockedApp, setBlockedApp] = useState<TargetAppInfo | null>(null);
  const [apps, setApps] = useState<TargetAppInfo[]>(() =>
    DEFAULT_ANDROID_APPS.map((a) => ({
      ...a,
      locked: false,
      lockStatus: 'UNLOCKED',
      lockMode: null,
      lockError: null,
      lockedAt: null,
      lockedBy: null,
    }))
  );

  // Owner Emergency PIN Unlock Modal state
  const [showEmergencyModal, setShowEmergencyModal] = useState(false);
  const [emergencyInput, setEmergencyInput] = useState('');
  const [emergencyError, setEmergencyError] = useState<string | null>(null);
  const [verifyingPin, setVerifyingPin] = useState(false);

  const wsRef = useRef<WebSocket | null>(null);
  const reconnectTimerRef = useRef<number | null>(null);
  const appsRef = useRef(apps);
  appsRef.current = apps;
  const activeAppRef = useRef(activeApp);
  activeAppRef.current = activeApp;
  const accessPermRef = useRef(hasAccessibilityPermission);
  accessPermRef.current = hasAccessibilityPermission;
  const deviceOwnerRef = useRef(isDeviceOwner);
  deviceOwnerRef.current = isDeviceOwner;

  useEffect(() => {
    if (initialPin) {
      setPinInput(initialPin);
    }
  }, [initialPin]);

  const sendWs = (payload: Record<string, unknown>) => {
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify(payload));
    }
  };

  const sendTelemetry = (overrides: Record<string, unknown> = {}) => {
    if (!wsRef.current || wsRef.current.readyState !== WebSocket.OPEN) return;
    const accessOk =
      typeof overrides.hasAccessibilityPermission === 'boolean'
        ? overrides.hasAccessibilityPermission
        : accessPermRef.current;
    const ownerOk =
      typeof overrides.isDeviceOwner === 'boolean' ? overrides.isDeviceOwner : deviceOwnerRef.current;
    const enforcementMode = ownerOk
      ? 'DEVICE_OWNER_SUSPEND'
      : accessOk
      ? 'ACCESSIBILITY_OVERLAY'
      : 'NONE';

    wsRef.current.send(
      JSON.stringify({
        type: 'device:telemetry',
        manufacturer: 'Google',
        sdkVersion: Number(androidVersion) + 20,
        uptimeMs: Math.round(performance.now()),
        agentVersion: '1.0.0',
        batteryLevel,
        isCharging,
        batteryHealth: 'Baik',
        batteryTempC: 32.4,
        chargingSource: isCharging ? 'USB' : 'Baterai',
        networkType: connectionType === 'wifi-local' ? 'Wi-Fi' : '5G',
        networkName: connectionType === 'wifi-local' ? 'Wi-Fi Lokal' : '5G Seluler',
        wifiConnected: connectionType === 'wifi-local',
        mobileDataActive: connectionType !== 'wifi-local',
        signalStrengthLevel: 4,
        networkAvailable: true,
        storageUsedGb: 54.2,
        storageAvailableGb: 73.8,
        storageTotalGb: 128,
        ramTotalMb: 8192,
        ramAvailableMb: 4480,
        ramUsedMb: 3712,
        flashlightOn,
        volumeLevel,
        isMuted,
        screenLocked,
        connectionType,
        isDeviceOwner: ownerOk,
        hasAccessibilityPermission: accessOk,
        hasOverlayPermission: true,
        hasAdminPermission: true,
        appLockerActive: ownerOk || accessOk,
        enforcementMode,
        accessibilityStatusReason: accessOk
          ? 'Layanan Aksesibilitas & Tampil di Atas aktif'
          : 'Izin Aksesibilitas dicabut di perangkat target',
        activeForegroundApp: activeAppRef.current,
        ...overrides,
      })
    );
  };

  const confirmLocksToServer = (
    packages: string[],
    accessOk: boolean = accessPermRef.current,
    ownerOk: boolean = deviceOwnerRef.current
  ) => {
    if (packages.length === 0) return;
    const canEnforce = ownerOk || accessOk;
    const mode = ownerOk
      ? 'DEVICE_OWNER_SUSPEND'
      : accessOk
      ? 'ACCESSIBILITY_OVERLAY'
      : 'NONE';
    sendWs({
      type: 'app_lock:confirm',
      confirmedPackages: canEnforce ? packages : [],
      failedPackages: canEnforce ? [] : packages,
      mode,
      errorReason: canEnforce ? null : 'Izin Aksesibilitas dicabut atau nonaktif di perangkat target',
      hasAccessibilityPermission: accessOk,
      appLockerActive: canEnforce,
    });
  };

  useEffect(() => {
    if (phase !== 'connected' || !deviceId || !agentToken) return;
    let cancelled = false;

    const connectWs = () => {
      if (cancelled) return;
      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const url = `${proto}//${window.location.host}/ws?role=agent&deviceId=${encodeURIComponent(deviceId)}&token=${encodeURIComponent(agentToken)}`;
      const ws = new WebSocket(url);
      wsRef.current = ws;

      ws.onopen = () => {
        setWsConnected(true);
        setStatusNotice('Layanan Latar Depan Aktif · Terhubung ke Server NEXUS');
        ws.send(JSON.stringify({ type: 'apps:sync', apps: appsRef.current }));
        sendTelemetry();
      };

      ws.onmessage = (evt) => {
        try {
          const msg = JSON.parse(evt.data);
          if (msg.type === 'agent:sync' && msg.device) {
            const lockedArr: string[] = Array.isArray(msg.lockedPackages) ? msg.lockedPackages : [];
            const lockedSet = new Set<string>(lockedArr);
            const canEnforce = deviceOwnerRef.current || accessPermRef.current;
            const mode = deviceOwnerRef.current
              ? 'DEVICE_OWNER_SUSPEND'
              : accessPermRef.current
              ? 'ACCESSIBILITY_OVERLAY'
              : 'NONE';

            setApps((prev) =>
              prev.map((a) => {
                if (!lockedSet.has(a.packageName) || a.isSystemCritical) {
                  return { ...a, locked: false, lockStatus: 'UNLOCKED', lockMode: 'NONE', lockError: null };
                }
                return canEnforce
                  ? { ...a, locked: true, lockStatus: 'LOCKED_CONFIRMED', lockMode: mode, lockError: null }
                  : {
                      ...a,
                      locked: false,
                      lockStatus: 'LOCK_FAILED',
                      lockMode: 'NONE',
                      lockError: 'Izin Aksesibilitas nonaktif di perangkat target',
                    };
              })
            );
            confirmLocksToServer(lockedArr);
            if (canEnforce && activeAppRef.current && lockedSet.has(activeAppRef.current)) {
              const found = appsRef.current.find((a) => a.packageName === activeAppRef.current);
              if (found) {
                setActiveApp(null);
                setBlockedApp({ ...found, locked: true });
              }
            }
          } else if (msg.type === 'command:dispatch') {
            handleRemoteCommand(msg);
          } else if (msg.type === 'session:revoked' || msg.type === 'emergency:disconnect') {
            setStatusNotice(msg.reason || 'Sesi remote diputus oleh Controller.');
            setPhase('revoked');
            setWsConnected(false);
          }
        } catch {
          // ignore malformed messages
        }
      };

      ws.onclose = (ev) => {
        setWsConnected(false);
        if (!cancelled && ev.code !== 4003 && ev.code !== 4009) {
          reconnectTimerRef.current = window.setTimeout(connectWs, 2500);
        }
      };
    };

    connectWs();

    const heartbeat = window.setInterval(() => {
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(JSON.stringify({ type: 'ping' }));
      }
    }, 15000);

    return () => {
      cancelled = true;
      window.clearInterval(heartbeat);
      if (reconnectTimerRef.current) window.clearTimeout(reconnectTimerRef.current);
      wsRef.current?.close();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [phase, deviceId, agentToken]);

  const handleRemoteCommand = (cmd: {
    action: string;
    packages?: string[];
    packageName?: string;
  }) => {
    switch (cmd.action) {
      case 'FLASHLIGHT_ON':
        setFlashlightOn(true);
        setStatusNotice('CameraManager: Senter dinyalakan dari jarak jauh');
        sendWs({
          type: 'command:result',
          action: 'FLASHLIGHT_ON',
          success: true,
          message: 'Senter perangkat dinyalakan.',
          flashlightOn: true,
        });
        sendTelemetry({ flashlightOn: true });
        break;
      case 'FLASHLIGHT_OFF':
        setFlashlightOn(false);
        setStatusNotice('CameraManager: Senter dimatikan dari jarak jauh');
        sendWs({
          type: 'command:result',
          action: 'FLASHLIGHT_OFF',
          success: true,
          message: 'Senter perangkat dimatikan.',
          flashlightOn: false,
        });
        sendTelemetry({ flashlightOn: false });
        break;
      case 'VOLUME_UP':
        setIsMuted(false);
        setVolumeLevel((prev) => {
          const next = Math.min(100, prev + 10);
          sendWs({
            type: 'command:result',
            action: 'VOLUME_UP',
            success: true,
            message: `Volume dinaikkan ke ${next}%.`,
            volumeLevel: next,
            isMuted: false,
          });
          sendTelemetry({ volumeLevel: next, isMuted: false });
          return next;
        });
        setStatusNotice('AudioManager: Volume dinaikkan');
        break;
      case 'VOLUME_DOWN':
        setVolumeLevel((prev) => {
          const next = Math.max(0, prev - 10);
          sendWs({
            type: 'command:result',
            action: 'VOLUME_DOWN',
            success: true,
            message: `Volume diturunkan ke ${next}%.`,
            volumeLevel: next,
          });
          sendTelemetry({ volumeLevel: next });
          return next;
        });
        setStatusNotice('AudioManager: Volume diturunkan');
        break;
      case 'VOLUME_MUTE':
        setIsMuted((prev) => {
          const next = !prev;
          sendWs({
            type: 'command:result',
            action: 'VOLUME_MUTE',
            success: true,
            message: next ? 'Audio perangkat dibisukan.' : 'Audio perangkat diaktifkan kembali.',
            isMuted: next,
          });
          sendTelemetry({ isMuted: next });
          return next;
        });
        setStatusNotice('AudioManager: Status bisu diubah');
        break;
      case 'LOCK_SCREEN':
        setScreenLocked(true);
        setStatusNotice('DevicePolicyManager: Layar dikunci dari jarak jauh');
        sendWs({
          type: 'command:result',
          action: 'LOCK_SCREEN',
          success: true,
          message: 'Layar perangkat berhasil dikunci (DevicePolicyManager.lockNow).',
          screenLocked: true,
        });
        sendTelemetry({ screenLocked: true });
        break;
      case 'RESTART_DEVICE':
        if (deviceOwnerRef.current) {
          setStatusNotice('DevicePolicyManager.reboot(): Perintah restart diterima (Device Owner aktif)');
          sendWs({
            type: 'command:result',
            action: 'RESTART_DEVICE',
            success: true,
            message: 'Perintah restart perangkat diproses melalui Device Owner.',
          });
        } else {
          setStatusNotice('Restart ditolak: Android mewajibkan mode Device Owner atau hak sistem');
          sendWs({
            type: 'command:result',
            action: 'RESTART_DEVICE',
            success: false,
            message: 'Restart tidak didukung pada Normal Mode (wajib Device Owner).',
          });
        }
        break;
      case 'SHUTDOWN_DEVICE':
        setStatusNotice('Shutdown tidak tersedia: Dibatasi oleh OS Android');
        sendWs({
          type: 'command:result',
          action: 'SHUTDOWN_DEVICE',
          success: false,
          message: 'Matikan daya (Shutdown) hanya tersedia untuk aplikasi sistem bertanda tangan OEM.',
        });
        break;
      case 'REQUEST_TELEMETRY':
        setStatusNotice('Mengirim snapshot telemetri terbaru ke Controller');
        sendTelemetry();
        sendWs({
          type: 'command:result',
          action: 'REQUEST_TELEMETRY',
          success: true,
          message: 'Telemetri perangkat terbaru dikirim.',
        });
        break;
      case 'LAUNCH_APP':
        if (cmd.packageName) {
          const target = appsRef.current.find((a) => a.packageName === cmd.packageName);
          if (target?.locked) {
            setBlockedApp(target);
            setStatusNotice(`Peluncuran diblokir: ${target.name} sedang dikunci`);
            sendWs({
              type: 'command:result',
              action: 'LAUNCH_APP',
              success: false,
              message: `Peluncuran ditolak karena ${target.name} sedang dikunci.`,
            });
          } else {
            setActiveApp(cmd.packageName);
            setStatusNotice(`Membuka ${target?.name || cmd.packageName}`);
            sendWs({
              type: 'command:result',
              action: 'LAUNCH_APP',
              success: true,
              message: `Aplikasi ${target?.name || cmd.packageName} dibuka di latar depan.`,
              activeForegroundApp: cmd.packageName,
            });
            sendTelemetry({ activeForegroundApp: cmd.packageName });
          }
        }
        break;
      case 'LOCK_APPS': {
        const pkgList = (cmd.packages || []).filter(Boolean);
        const lockSet = new Set(pkgList);
        const canEnforce = deviceOwnerRef.current || accessPermRef.current;
        const mode = deviceOwnerRef.current
          ? 'DEVICE_OWNER_SUSPEND'
          : accessPermRef.current
          ? 'ACCESSIBILITY_OVERLAY'
          : 'NONE';

        setApps((prev) =>
          prev.map((a) => {
            if (!lockSet.has(a.packageName) || a.isSystemCritical) return a;
            return canEnforce
              ? {
                  ...a,
                  locked: true,
                  lockStatus: 'LOCKED_CONFIRMED',
                  lockMode: mode,
                  lockError: null,
                  lockedAt: new Date().toISOString(),
                }
              : {
                  ...a,
                  locked: false,
                  lockStatus: 'LOCK_FAILED',
                  lockMode: 'NONE',
                  lockError: 'Izin Aksesibilitas nonaktif di perangkat target',
                };
          })
        );
        if (canEnforce && activeAppRef.current && lockSet.has(activeAppRef.current)) {
          const current = appsRef.current.find((a) => a.packageName === activeAppRef.current);
          if (current) {
            setActiveApp(null);
            setBlockedApp({ ...current, locked: true });
          }
        }
        confirmLocksToServer(pkgList);
        sendWs({
          type: 'command:result',
          action: 'LOCK_APPS',
          success: canEnforce,
          message: canEnforce
            ? `${lockSet.size} aplikasi dikonfirmasi terkunci (${mode}).`
            : 'Gagal mengunci aplikasi: Izin Aksesibilitas nonaktif.',
        });
        setStatusNotice(
          canEnforce
            ? `App Locker: ${lockSet.size} aplikasi dikonfirmasi terkunci`
            : 'App Locker Gagal: Izin Aksesibilitas belum aktif'
        );
        break;
      }
      case 'UNLOCK_APPS': {
        const unlockSet = new Set(cmd.packages || []);
        setApps((prev) =>
          prev.map((a) =>
            unlockSet.has(a.packageName)
              ? { ...a, locked: false, lockStatus: 'UNLOCKED', lockMode: 'NONE', lockError: null, lockedAt: null }
              : a
          )
        );
        if (blockedApp && unlockSet.has(blockedApp.packageName)) {
          setBlockedApp(null);
        }
        sendWs({
          type: 'command:result',
          action: 'UNLOCK_APPS',
          success: true,
          message: `${unlockSet.size} aplikasi dibuka kuncinya dari jarak jauh.`,
        });
        setStatusNotice(`Remote Unlock: ${unlockSet.size} aplikasi dibuka`);
        break;
      }
    }
  };

  const handleToggleAccessibility = () => {
    const next = !hasAccessibilityPermission;
    setHasAccessibilityPermission(next);
    accessPermRef.current = next;

    const guardedPackages = appsRef.current
      .filter((a) => !a.isSystemCritical && (a.locked || a.lockStatus === 'LOCKED_CONFIRMED' || a.lockStatus === 'LOCK_FAILED'))
      .map((a) => a.packageName);

    if (!next && !deviceOwnerRef.current) {
      setBlockedApp(null);
      setApps((prev) =>
        prev.map((a) =>
          a.locked || a.lockStatus === 'LOCKED_CONFIRMED'
            ? {
                ...a,
                locked: false,
                lockStatus: 'LOCK_FAILED',
                lockMode: 'NONE',
                lockError: 'Izin Aksesibilitas dicabut di perangkat target',
              }
            : a
        )
      );
      setStatusNotice('Peringatan: Izin Aksesibilitas dicabut — penguncian Normal Mode berhenti');
    } else if (next) {
      setApps((prev) =>
        prev.map((a) =>
          a.lockStatus === 'LOCK_FAILED'
            ? {
                ...a,
                locked: true,
                lockStatus: 'LOCKED_CONFIRMED',
                lockMode: deviceOwnerRef.current ? 'DEVICE_OWNER_SUSPEND' : 'ACCESSIBILITY_OVERLAY',
                lockError: null,
              }
            : a
        )
      );
      setStatusNotice('Izin Aksesibilitas diaktifkan kembali — proteksi App Locker pulih');
    }

    sendTelemetry({ hasAccessibilityPermission: next });
    if (guardedPackages.length > 0) {
      confirmLocksToServer(guardedPackages, next, deviceOwnerRef.current);
    }
  };

  const handleRequestPairing = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (!/^\d{6}$/.test(pinInput.trim())) {
      setError('Masukkan 6 digit PIN Pemasangan dari NEXUS CONTROLLER.');
      return;
    }
    if (emergencyPinSetup && !/^\d{6,8}$/.test(emergencyPinSetup.trim())) {
      setError('PIN Darurat Pemilik harus 6 sampai 8 digit angka.');
      return;
    }

    try {
      const res = await fetch('/api/pairing/agent-request', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          pin: pinInput.trim(),
          deviceName: deviceName.trim(),
          model: model.trim(),
          androidVersion,
          connectionType,
          isDeviceOwner,
          hasAccessibilityPermission,
          hasOverlayPermission: true,
          emergencyPin: emergencyPinSetup.trim(),
          apps,
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || 'Permintaan pemasangan gagal');
        return;
      }

      setPhase('waiting');
      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const waitWs = new WebSocket(
        `${proto}//${window.location.host}/ws?role=pairing-wait&pairingId=${encodeURIComponent(data.pairingId)}&waitToken=${encodeURIComponent(data.waitToken)}`
      );

      waitWs.onmessage = (evt) => {
        const msg = JSON.parse(evt.data);
        if (msg.type === 'pairing:approved') {
          setDeviceId(msg.deviceId);
          setAgentToken(msg.agentToken);
          setPhase('connected');
          waitWs.close();
        } else if (msg.type === 'pairing:rejected') {
          setError('Permintaan pemasangan ditolak oleh Controller.');
          setPhase('pair');
          waitWs.close();
        }
      };
    } catch {
      setError('Kesalahan jaringan saat menghubungi server NEXUS.');
    }
  };

  const handleOpenApp = (app: TargetAppInfo) => {
    if (app.locked) {
      setBlockedApp(app);
      setActiveApp(null);
      return;
    }
    setActiveApp(app.packageName);
    sendTelemetry({ activeForegroundApp: app.packageName });
  };

  const handleVerifyEmergencyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!agentToken || !blockedApp) return;
    setEmergencyError(null);
    setVerifyingPin(true);
    try {
      const res = await fetch('/api/agent/verify-emergency-pin', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${agentToken}`,
        },
        body: JSON.stringify({
          pin: emergencyInput.trim(),
          packageName: blockedApp.packageName,
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setEmergencyError(data.error || 'PIN Darurat salah');
        return;
      }
      setApps((prev) =>
        prev.map((a) =>
          a.packageName === blockedApp.packageName
            ? { ...a, locked: false, lockStatus: 'UNLOCKED', lockMode: 'NONE', lockError: null }
            : a
        )
      );
      setShowEmergencyModal(false);
      setEmergencyInput('');
      setActiveApp(blockedApp.packageName);
      setBlockedApp(null);
      setStatusNotice('PIN Darurat Pemilik terverifikasi: Aplikasi dibuka tanpa izin Controller');
    } catch {
      setEmergencyError('Tidak dapat memverifikasi PIN Darurat.');
    } finally {
      setVerifyingPin(false);
    }
  };

  const containerClass = compact
    ? 'glass-panel rounded-3xl p-4 w-full max-w-[390px] mx-auto relative overflow-hidden'
    : 'min-h-screen nexus-canvas flex items-center justify-center p-4 sm:p-6';

  const phoneShellClass = compact
    ? 'space-y-4'
    : 'w-full max-w-[410px] glass-panel rounded-3xl p-5 relative overflow-hidden space-y-4';

  const content = (
    <div className={phoneShellClass}>
      {flashlightOn && (
        <div className="px-3 py-2 rounded-xl bg-amber-400/15 border border-amber-300/35 flex items-center justify-between text-xs text-amber-200">
          <span className="inline-flex items-center gap-2 font-medium">
            <Flashlight className="w-4 h-4 text-amber-300" />
            Senter Perangkat Aktif
          </span>
          <span>NYALA</span>
        </div>
      )}

      {/* Agent Top Bar */}
      <div className="flex items-center justify-between gap-3 pb-3 border-b border-white/10">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-cyan-500/30 to-blue-600/30 border border-white/15 flex items-center justify-center shrink-0">
            <Smartphone className="w-4 h-4 text-cyan-300" />
          </div>
          <div className="min-w-0">
            <h2 className="text-sm font-semibold text-white truncate">NEXUS AGEN</h2>
            <p className="text-[11px] text-slate-400 truncate">
              {phase === 'connected'
                ? `${wsConnected ? 'Online' : 'Menghubungkan ulang'} · ${connectionType === 'wifi-local' ? 'Wi-Fi Lokal' : 'Internet'}`
                : 'Klien Perangkat Target'}
            </p>
          </div>
        </div>
        {onExitAgentMode && (
          <button
            type="button"
            onClick={onExitAgentMode}
            className="px-3 py-1.5 rounded-lg text-xs font-medium text-slate-300 hover:text-white glass-interactive cursor-pointer whitespace-nowrap shrink-0"
          >
            Mode Controller
          </button>
        )}
      </div>

      {phase === 'pair' && (
        <form onSubmit={handleRequestPairing} className="space-y-3.5">
          <div className="text-xs text-slate-300 leading-relaxed">
            Pasangkan perangkat target ini dengan <span className="text-white font-medium">NEXUS CONTROLLER</span> memakai 6 digit PIN Pemasangan.
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">6 Digit PIN Pairing</label>
              <input
                type="text"
                inputMode="numeric"
                maxLength={6}
                value={pinInput}
                onChange={(e) => setPinInput(e.target.value.replace(/\D/g, ''))}
                placeholder="123456"
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-sm font-mono tracking-widest text-cyan-200 focus:outline-none focus:border-cyan-400/60"
              />
            </div>
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">PIN Darurat Pemilik</label>
              <input
                type="password"
                inputMode="numeric"
                maxLength={8}
                value={emergencyPinSetup}
                onChange={(e) => setEmergencyPinSetup(e.target.value.replace(/\D/g, ''))}
                placeholder="6-8 digit"
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-sm font-mono text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Nama Perangkat</label>
              <input
                type="text"
                value={deviceName}
                onChange={(e) => setDeviceName(e.target.value)}
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Model Perangkat</label>
              <input
                type="text"
                value={model}
                onChange={(e) => setModel(e.target.value)}
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">OS Android</label>
              <select
                value={androidVersion}
                onChange={(e) => setAndroidVersion(e.target.value)}
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              >
                <option value="15">Android 15</option>
                <option value="14">Android 14</option>
                <option value="13">Android 13</option>
                <option value="12">Android 12</option>
              </select>
            </div>
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Mode Jaringan</label>
              <select
                value={connectionType}
                onChange={(e) => setConnectionType(e.target.value as ConnectionType)}
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              >
                <option value="internet">Internet (WSS)</option>
                <option value="wifi-local">Wi-Fi Lokal</option>
              </select>
            </div>
          </div>

          <label className="flex items-center gap-2.5 text-xs text-slate-300 cursor-pointer pt-1">
            <input
              type="checkbox"
              checked={isDeviceOwner}
              onChange={(e) => setIsDeviceOwner(e.target.checked)}
              className="rounded border-white/20 bg-slate-950 text-cyan-500"
            />
            <span>Mode Terkelola Device Owner (DPM)</span>
          </label>

          {error && (
            <div className="px-3 py-2 rounded-xl bg-red-500/10 border border-red-400/30 text-xs text-red-200">
              {error}
            </div>
          )}

          <button
            type="submit"
            className="w-full py-2.5 px-4 rounded-xl bg-gradient-to-r from-cyan-600 to-blue-600 hover:from-cyan-500 hover:to-blue-500 text-xs font-medium text-white cursor-pointer transition-all"
          >
            Kirim Permintaan Pemasangan
          </button>
        </form>
      )}

      {phase === 'waiting' && (
        <div className="py-8 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-cyan-500/15 border border-cyan-400/30 flex items-center justify-center mx-auto">
            <ShieldCheck className="w-6 h-6 text-cyan-300" />
          </div>
          <h3 className="text-sm font-semibold text-white">Menunggu Persetujuan Controller</h3>
          <p className="text-xs text-slate-400 max-w-xs mx-auto">
            Setujui perangkat (<span className="text-slate-200">{deviceName}</span>) di NEXUS CONTROLLER untuk memulai sesi remote terenkripsi.
          </p>
        </div>
      )}

      {phase === 'revoked' && (
        <div className="py-8 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-red-500/15 border border-red-400/30 flex items-center justify-center mx-auto">
            <Power className="w-6 h-6 text-red-300" />
          </div>
          <h3 className="text-sm font-semibold text-white">Sesi Diputus</h3>
          <p className="text-xs text-slate-400">{statusNotice || 'Sesi perangkat ini telah diputus.'}</p>
          <button
            type="button"
            onClick={() => {
              setPhase('pair');
              setDeviceId(null);
              setAgentToken(null);
            }}
            className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer"
          >
            Pasangkan Ulang
          </button>
        </div>
      )}

      {phase === 'connected' && (
        <div className="space-y-3.5">
          {/* Foreground Service Transparent Notification */}
          <div className="px-3 py-2.5 rounded-xl bg-blue-500/10 border border-blue-400/25 flex items-start gap-2.5">
            <BellRing className="w-4 h-4 text-cyan-300 shrink-0 mt-0.5" />
            <div className="min-w-0 flex-1">
              <div className="text-xs font-medium text-white">Sesi Kendali Jarak Jauh Aktif</div>
              <div className="text-[11px] text-slate-300 truncate">
                {statusNotice || 'AccessibilityService & Foreground Service berjalan'}
              </div>
            </div>
          </div>

          {/* Live Device Telemetry Strip */}
          <div className="grid grid-cols-3 gap-2 text-xs tabular-nums">
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                <BatteryCharging className="w-3.5 h-3.5 text-emerald-300" />
                <span>Baterai</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">{batteryLevel}%</div>
            </div>
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                {isMuted ? <VolumeX className="w-3.5 h-3.5 text-amber-300" /> : <Volume2 className="w-3.5 h-3.5 text-cyan-300" />}
                <span>Volume</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">
                {isMuted ? 'Bisu' : `${volumeLevel}%`}
              </div>
            </div>
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                <Wifi className="w-3.5 h-3.5 text-indigo-300" />
                <span>Memori</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">54 / 128G</div>
            </div>
          </div>

          {/* Controls to simulate local telemetry & accessibility permission */}
          <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-400">
            <button
              type="button"
              onClick={() => {
                const next = !isCharging;
                setIsCharging(next);
                sendTelemetry({ isCharging: next, chargingSource: next ? 'USB' : 'Baterai' });
              }}
              className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-200 cursor-pointer"
            >
              {isCharging ? 'Cabut Charger' : 'Isi Daya'}
            </button>
            <button
              type="button"
              onClick={() => {
                const next = Math.max(10, batteryLevel - 8);
                setBatteryLevel(next);
                sendTelemetry({ batteryLevel: next });
              }}
              className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-200 cursor-pointer"
            >
              Baterai -8%
            </button>
            <button
              type="button"
              onClick={handleToggleAccessibility}
              className={`px-2.5 py-1.5 rounded-lg border text-[11px] font-medium cursor-pointer ${
                hasAccessibilityPermission
                  ? 'bg-emerald-500/15 border-emerald-400/35 text-emerald-200'
                  : 'bg-rose-500/15 border-rose-400/35 text-rose-200'
              }`}
            >
              Aksesibilitas: {hasAccessibilityPermission ? 'Aktif' : 'Dicabut'}
            </button>
          </div>

          <div className="flex items-center justify-between text-[11px] text-slate-400 px-1">
            <span className="inline-flex items-center gap-1">
              <HardDrive className="w-3 h-3" />
              <span>{isDeviceOwner ? 'Mode Device Owner' : 'Mode Normal'}</span>
            </span>
            <span>{apps.filter((a) => a.locked).length} dikunci aktif</span>
          </div>

          {/* Installed App Launcher */}
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-xs font-medium text-slate-200">Aplikasi Target</span>
              <span className="text-[11px] text-slate-400">
                {apps.filter((a) => a.locked).length} dikunci Controller
              </span>
            </div>
            <div className="grid grid-cols-2 gap-2">
              {apps.map((app) => (
                <button
                  key={app.packageName}
                  type="button"
                  onClick={() => handleOpenApp(app)}
                  className={`p-2.5 rounded-xl text-left flex items-center gap-2.5 glass-interactive cursor-pointer ${
                    app.locked ? 'border-rose-400/35 bg-rose-950/20' : ''
                  }`}
                >
                  <div className="w-8 h-8 rounded-lg bg-white/5 border border-white/10 flex items-center justify-center shrink-0">
                    {renderAppIcon(app.iconKey)}
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="text-xs font-medium text-white truncate">{app.name}</div>
                    <div className="text-[10px] text-slate-400 flex items-center gap-1">
                      {app.locked ? (
                        <>
                          <Lock className="w-3 h-3 text-rose-300" />
                          <span className="text-rose-200">Terkunci</span>
                        </>
                      ) : app.isSystemCritical ? (
                        <span>Sistem</span>
                      ) : (
                        <span>Buka</span>
                      )}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          </div>

          {/* Active App Preview */}
          {activeApp && !blockedApp && (
            <div className="glass-surface rounded-xl p-3 flex items-center justify-between">
              <div className="min-w-0">
                <div className="text-xs font-medium text-emerald-200 flex items-center gap-1.5">
                  <CheckCircle2 className="w-3.5 h-3.5" />
                  <span>Berjalan: {apps.find((a) => a.packageName === activeApp)?.name || activeApp}</span>
                </div>
                <div className="text-[11px] font-mono text-slate-400 truncate">{activeApp}</div>
              </div>
              <button
                type="button"
                onClick={() => {
                  setActiveApp(null);
                  sendTelemetry({ activeForegroundApp: null });
                }}
                className="p-1.5 rounded-lg glass-interactive text-slate-300 cursor-pointer"
                aria-label="Tutup aplikasi"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          )}
        </div>
      )}

      {/* Remote Lock Screen Overlay */}
      {screenLocked && (
        <div className="absolute inset-0 z-30 bg-slate-950/92 backdrop-blur-2xl flex flex-col items-center justify-center p-6 text-center space-y-4">
          <Lock className="w-10 h-10 text-cyan-300" />
          <h3 className="text-base font-semibold text-white">Layar Perangkat Terkunci</h3>
          <p className="text-xs text-slate-400 max-w-xs">
            Dikunci jarak jauh melalui Android DevicePolicyManager.lockNow().
          </p>
          <button
            type="button"
            onClick={() => {
              setScreenLocked(false);
              sendTelemetry({ screenLocked: false });
            }}
            className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer"
          >
            Nyalakan & Buka Kunci Layar
          </button>
        </div>
      )}

      {/* AccessibilityService App Locked Blocking Page */}
      {blockedApp && (
        <div className="absolute inset-0 z-40 bg-[#060B18]/95 backdrop-blur-2xl flex flex-col items-center justify-center p-6 text-center space-y-4">
          <div className="w-14 h-14 rounded-2xl bg-rose-500/15 border border-rose-400/35 flex items-center justify-center">
            <ShieldAlert className="w-7 h-7 text-rose-300" />
          </div>
          <div className="space-y-1">
            <h3 className="text-base font-semibold text-white">Aplikasi Dikunci</h3>
            <p className="text-xs text-slate-300">{blockedApp.name}</p>
            <p className="text-[11px] font-mono text-slate-400">{blockedApp.packageName}</p>
          </div>
          <p className="text-xs text-slate-400 max-w-xs leading-relaxed">
            Akses ke aplikasi ini dibatasi oleh NEXUS CONTROLLER. Menutup dan membuka kembali tetap mengaktifkan kunci ini.
          </p>

          <div className="flex flex-col gap-2 w-full max-w-[240px] pt-2">
            <button
              type="button"
              onClick={() => {
                setShowEmergencyModal(true);
                setEmergencyError(null);
              }}
              className="w-full py-2.5 px-4 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 text-xs font-medium text-white flex items-center justify-center gap-2 cursor-pointer"
            >
              <Unlock className="w-3.5 h-3.5" />
              <span>PIN Darurat Pemilik</span>
            </button>
            <button
              type="button"
              onClick={() => setBlockedApp(null)}
              className="w-full py-2 px-4 rounded-xl glass-interactive text-xs text-slate-300 cursor-pointer"
            >
              Kembali ke Beranda
            </button>
          </div>

          {showEmergencyModal && (
            <form
              onSubmit={handleVerifyEmergencyPin}
              className="w-full max-w-[260px] glass-panel rounded-2xl p-4 space-y-3 mt-2 text-left"
            >
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-white">Verifikasi PIN Darurat</span>
                <button
                  type="button"
                  onClick={() => setShowEmergencyModal(false)}
                  className="text-slate-400 hover:text-white cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <input
                type="password"
                inputMode="numeric"
                maxLength={8}
                value={emergencyInput}
                onChange={(e) => setEmergencyInput(e.target.value.replace(/\D/g, ''))}
                placeholder="Masukkan 6-8 digit PIN"
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/70 border border-white/15 text-sm font-mono tracking-widest text-white focus:outline-none focus:border-cyan-400/60"
              />
              {emergencyError && (
                <div className="text-[11px] text-rose-300">{emergencyError}</div>
              )}
              <button
                type="submit"
                disabled={verifyingPin}
                className="w-full py-2 rounded-xl bg-cyan-600 hover:bg-cyan-500 text-xs font-medium text-white cursor-pointer disabled:opacity-50"
              >
                {verifyingPin ? 'Memverifikasi...' : 'Buka Kunci Aplikasi Ini'}
              </button>
            </form>
          )}
        </div>
      )}
    </div>
  );

  return <div className={containerClass}>{content}</div>;
};
