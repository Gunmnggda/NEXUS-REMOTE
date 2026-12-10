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

const DEFAULT_ANDROID_APPS: Omit<TargetAppInfo, 'locked' | 'lockedAt' | 'lockedBy'>[] = [
  { packageName: 'com.whatsapp', name: 'WhatsApp', category: 'Messaging', version: '2.26.4', isSystemCritical: false, iconKey: 'message' },
  { packageName: 'com.instagram.android', name: 'Instagram', category: 'Social', version: '342.0', isSystemCritical: false, iconKey: 'camera' },
  { packageName: 'com.google.android.youtube', name: 'YouTube', category: 'Media', version: '19.44', isSystemCritical: false, iconKey: 'play' },
  { packageName: 'com.bank.mobile', name: 'Mobile Banking', category: 'Finance', version: '5.12', isSystemCritical: false, iconKey: 'shield' },
  { packageName: 'com.google.android.gm', name: 'Gmail', category: 'Productivity', version: '2026.08', isSystemCritical: false, iconKey: 'mail' },
  { packageName: 'com.android.chrome', name: 'Chrome', category: 'Browser', version: '132.0', isSystemCritical: false, iconKey: 'globe' },
  { packageName: 'org.telegram.messenger', name: 'Telegram', category: 'Messaging', version: '11.5', isSystemCritical: false, iconKey: 'message' },
  { packageName: 'com.android.settings', name: 'Settings', category: 'System', version: '15.0', isSystemCritical: true, iconKey: 'settings' },
  { packageName: 'com.android.systemui', name: 'System UI', category: 'System', version: '15.0', isSystemCritical: true, iconKey: 'system' },
  { packageName: 'com.android.phone', name: 'Phone Services', category: 'System', version: '15.0', isSystemCritical: true, iconKey: 'phone' },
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
    DEFAULT_ANDROID_APPS.map((a) => ({ ...a, locked: false, lockedAt: null, lockedBy: null }))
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

  useEffect(() => {
    if (initialPin) {
      setPinInput(initialPin);
    }
  }, [initialPin]);

  const sendTelemetry = (overrides: Record<string, unknown> = {}) => {
    if (!wsRef.current || wsRef.current.readyState !== WebSocket.OPEN) return;
    wsRef.current.send(
      JSON.stringify({
        type: 'device:telemetry',
        batteryLevel,
        isCharging,
        networkType: connectionType === 'wifi-local' ? 'Wi-Fi' : '5G',
        networkName: connectionType === 'wifi-local' ? 'Office-WiFi-5G' : '5G Carrier',
        storageUsedGb: 54.2,
        storageTotalGb: 128,
        flashlightOn,
        volumeLevel,
        isMuted,
        screenLocked,
        connectionType,
        isDeviceOwner,
        hasAccessibilityPermission: true,
        hasOverlayPermission: true,
        activeForegroundApp: activeAppRef.current,
        ...overrides,
      })
    );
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
        setStatusNotice('Foreground Service Active · Connected to NEXUS Server');
        ws.send(JSON.stringify({ type: 'apps:sync', apps: appsRef.current }));
        sendTelemetry();
      };

      ws.onmessage = (evt) => {
        try {
          const msg = JSON.parse(evt.data);
          if (msg.type === 'agent:sync' && msg.device) {
            const lockedSet = new Set<string>(msg.lockedPackages || []);
            setApps((prev) =>
              prev.map((a) => ({
                ...a,
                locked: lockedSet.has(a.packageName),
              }))
            );
            if (activeAppRef.current && lockedSet.has(activeAppRef.current)) {
              const found = appsRef.current.find((a) => a.packageName === activeAppRef.current);
              if (found) {
                setActiveApp(null);
                setBlockedApp({ ...found, locked: true });
              }
            }
          } else if (msg.type === 'command:dispatch') {
            handleRemoteCommand(msg);
          } else if (msg.type === 'session:revoked' || msg.type === 'emergency:disconnect') {
            setStatusNotice(msg.reason || 'Remote session terminated by Controller.');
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
        setStatusNotice('CameraManager: Flashlight turned ON remotely');
        sendTelemetry({ flashlightOn: true });
        break;
      case 'FLASHLIGHT_OFF':
        setFlashlightOn(false);
        setStatusNotice('CameraManager: Flashlight turned OFF remotely');
        sendTelemetry({ flashlightOn: false });
        break;
      case 'VOLUME_UP':
        setIsMuted(false);
        setVolumeLevel((prev) => {
          const next = Math.min(100, prev + 10);
          sendTelemetry({ volumeLevel: next, isMuted: false });
          return next;
        });
        setStatusNotice('AudioManager: Volume increased');
        break;
      case 'VOLUME_DOWN':
        setVolumeLevel((prev) => {
          const next = Math.max(0, prev - 10);
          sendTelemetry({ volumeLevel: next });
          return next;
        });
        setStatusNotice('AudioManager: Volume decreased');
        break;
      case 'VOLUME_MUTE':
        setIsMuted((prev) => {
          const next = !prev;
          sendTelemetry({ isMuted: next });
          return next;
        });
        setStatusNotice('AudioManager: Mute toggled');
        break;
      case 'LOCK_SCREEN':
        setScreenLocked(true);
        setStatusNotice('DevicePolicyManager: Screen locked remotely');
        sendTelemetry({ screenLocked: true });
        break;
      case 'RESTART_DEVICE':
        if (isDeviceOwner) {
          setStatusNotice('DevicePolicyManager.reboot(): Reboot command accepted (Device Owner active)');
        } else {
          setStatusNotice('Restart declined: Android requires Device Owner or system privilege');
        }
        break;
      case 'SHUTDOWN_DEVICE':
        setStatusNotice('Shutdown unavailable: Restricted to OEM system-signed apps');
        break;
      case 'LAUNCH_APP':
        if (cmd.packageName) {
          const target = appsRef.current.find((a) => a.packageName === cmd.packageName);
          if (target?.locked) {
            setBlockedApp(target);
            setStatusNotice(`Blocked launch of locked app: ${target.name}`);
          } else {
            setActiveApp(cmd.packageName);
            setStatusNotice(`Launched ${target?.name || cmd.packageName}`);
            sendTelemetry({ activeForegroundApp: cmd.packageName });
          }
        }
        break;
      case 'LOCK_APPS': {
        const lockSet = new Set(cmd.packages || []);
        setApps((prev) =>
          prev.map((a) =>
            lockSet.has(a.packageName) && !a.isSystemCritical
              ? { ...a, locked: true, lockedAt: new Date().toISOString() }
              : a
          )
        );
        if (activeAppRef.current && lockSet.has(activeAppRef.current)) {
          const current = appsRef.current.find((a) => a.packageName === activeAppRef.current);
          if (current) {
            setActiveApp(null);
            setBlockedApp({ ...current, locked: true });
          }
        }
        setStatusNotice(`AccessibilityService: Locked ${lockSet.size} app(s)`);
        break;
      }
      case 'UNLOCK_APPS': {
        const unlockSet = new Set(cmd.packages || []);
        setApps((prev) =>
          prev.map((a) => (unlockSet.has(a.packageName) ? { ...a, locked: false, lockedAt: null } : a))
        );
        if (blockedApp && unlockSet.has(blockedApp.packageName)) {
          setBlockedApp(null);
        }
        setStatusNotice(`Remote Unlock: Unlocked ${unlockSet.size} app(s)`);
        break;
      }
    }
  };

  const handleRequestPairing = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (!/^\d{6}$/.test(pinInput.trim())) {
      setError('Enter the 6-digit Pairing PIN generated in NEXUS CONTROLLER.');
      return;
    }
    if (emergencyPinSetup && !/^\d{6,8}$/.test(emergencyPinSetup.trim())) {
      setError('Owner Emergency PIN must be 6 to 8 digits.');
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
          hasAccessibilityPermission: true,
          hasOverlayPermission: true,
          emergencyPin: emergencyPinSetup.trim(),
          apps,
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || 'Pairing request failed');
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
          setError('Pairing request was rejected by Controller.');
          setPhase('pair');
          waitWs.close();
        }
      };
    } catch {
      setError('Network error while contacting NEXUS server.');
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
        setEmergencyError(data.error || 'Incorrect Emergency PIN');
        return;
      }
      setApps((prev) =>
        prev.map((a) => (a.packageName === blockedApp.packageName ? { ...a, locked: false } : a))
      );
      setShowEmergencyModal(false);
      setEmergencyInput('');
      setActiveApp(blockedApp.packageName);
      setBlockedApp(null);
      setStatusNotice('Owner Emergency PIN verified: App unlocked (no controller permissions granted)');
    } catch {
      setEmergencyError('Unable to verify Emergency PIN.');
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
      {/* Flashlight visual glow when active */}
      {flashlightOn && (
        <div className="px-3 py-2 rounded-xl bg-amber-400/15 border border-amber-300/35 flex items-center justify-between text-xs text-amber-200">
          <span className="inline-flex items-center gap-2 font-medium">
            <Flashlight className="w-4 h-4 text-amber-300" />
            Hardware Flashlight Active
          </span>
          <span>ON</span>
        </div>
      )}

      {/* Agent Top Bar */}
      <div className="flex items-center justify-between gap-3 pb-3 border-b border-white/10">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-cyan-500/30 to-blue-600/30 border border-white/15 flex items-center justify-center shrink-0">
            <Smartphone className="w-4 h-4 text-cyan-300" />
          </div>
          <div className="min-w-0">
            <h2 className="text-sm font-semibold text-white truncate">NEXUS AGENT</h2>
            <p className="text-[11px] text-slate-400 truncate">
              {phase === 'connected'
                ? `${wsConnected ? 'Online' : 'Reconnecting'} · ${connectionType === 'wifi-local' ? 'Wi-Fi Local' : 'Internet'}`
                : 'Target Device Client'}
            </p>
          </div>
        </div>
        {onExitAgentMode && (
          <button
            type="button"
            onClick={onExitAgentMode}
            className="px-3 py-1.5 rounded-lg text-xs font-medium text-slate-300 hover:text-white glass-interactive cursor-pointer whitespace-nowrap shrink-0"
          >
            Controller View
          </button>
        )}
      </div>

      {phase === 'pair' && (
        <form onSubmit={handleRequestPairing} className="space-y-3.5">
          <div className="text-xs text-slate-300 leading-relaxed">
            Pair this target device with <span className="text-white font-medium">NEXUS CONTROLLER</span> using the 6-digit Pairing PIN.
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">6-Digit Pairing PIN</label>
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
              <label className="block text-[11px] text-slate-400 mb-1">Owner Emergency PIN</label>
              <input
                type="password"
                inputMode="numeric"
                maxLength={8}
                value={emergencyPinSetup}
                onChange={(e) => setEmergencyPinSetup(e.target.value.replace(/\D/g, ''))}
                placeholder="6-8 digits"
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-sm font-mono text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Device Name</label>
              <input
                type="text"
                value={deviceName}
                onChange={(e) => setDeviceName(e.target.value)}
                required
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Device Model</label>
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
              <label className="block text-[11px] text-slate-400 mb-1">Android OS</label>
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
              <label className="block text-[11px] text-slate-400 mb-1">Network Mode</label>
              <select
                value={connectionType}
                onChange={(e) => setConnectionType(e.target.value as ConnectionType)}
                className="w-full px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60"
              >
                <option value="internet">Internet (WSS)</option>
                <option value="wifi-local">Wi-Fi Local</option>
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
            <span>Provisioned as Managed Device Owner (DPM)</span>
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
            Request Pairing Approval
          </button>
        </form>
      )}

      {phase === 'waiting' && (
        <div className="py-8 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-cyan-500/15 border border-cyan-400/30 flex items-center justify-center mx-auto">
            <ShieldCheck className="w-6 h-6 text-cyan-300" />
          </div>
          <h3 className="text-sm font-semibold text-white">Awaiting Controller Approval</h3>
          <p className="text-xs text-slate-400 max-w-xs mx-auto">
            Approve this device (<span className="text-slate-200">{deviceName}</span>) in NEXUS CONTROLLER to start the encrypted remote session.
          </p>
        </div>
      )}

      {phase === 'revoked' && (
        <div className="py-8 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-red-500/15 border border-red-400/30 flex items-center justify-center mx-auto">
            <Power className="w-6 h-6 text-red-300" />
          </div>
          <h3 className="text-sm font-semibold text-white">Session Terminated</h3>
          <p className="text-xs text-slate-400">{statusNotice || 'This device session was disconnected.'}</p>
          <button
            type="button"
            onClick={() => {
              setPhase('pair');
              setDeviceId(null);
              setAgentToken(null);
            }}
            className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer"
          >
            Pair Again
          </button>
        </div>
      )}

      {phase === 'connected' && (
        <div className="space-y-3.5">
          {/* Foreground Service Transparent Notification */}
          <div className="px-3 py-2.5 rounded-xl bg-blue-500/10 border border-blue-400/25 flex items-start gap-2.5">
            <BellRing className="w-4 h-4 text-cyan-300 shrink-0 mt-0.5" />
            <div className="min-w-0 flex-1">
              <div className="text-xs font-medium text-white">Active Remote Control Session</div>
              <div className="text-[11px] text-slate-300 truncate">
                {statusNotice || 'AccessibilityService & Foreground Service running'}
              </div>
            </div>
          </div>

          {/* Live Device Telemetry Strip */}
          <div className="grid grid-cols-3 gap-2 text-xs tabular-nums">
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                <BatteryCharging className="w-3.5 h-3.5 text-emerald-300" />
                <span>Battery</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">{batteryLevel}%</div>
            </div>
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                {isMuted ? <VolumeX className="w-3.5 h-3.5 text-amber-300" /> : <Volume2 className="w-3.5 h-3.5 text-cyan-300" />}
                <span>Volume</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">
                {isMuted ? 'Muted' : `${volumeLevel}%`}
              </div>
            </div>
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-[11px] text-slate-400 flex items-center gap-1">
                <Wifi className="w-3.5 h-3.5 text-indigo-300" />
                <span>Storage</span>
              </div>
              <div className="text-sm font-semibold text-white mt-0.5">54 / 128G</div>
            </div>
          </div>

          {/* Controls to simulate local battery / charging telemetry updates */}
          <div className="flex items-center justify-between gap-2 text-[11px] text-slate-400">
            <button
              type="button"
              onClick={() => {
                const next = !isCharging;
                setIsCharging(next);
                sendTelemetry({ isCharging: next });
              }}
              className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-200 cursor-pointer"
            >
              {isCharging ? 'Unplug Charger' : 'Plug Charger'}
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
              Battery -8%
            </button>
            <span className="inline-flex items-center gap-1 text-slate-400">
              <HardDrive className="w-3 h-3" />
              <span>{isDeviceOwner ? 'Device Owner' : 'Standard'}</span>
            </span>
          </div>

          {/* Installed App Launcher (Read-only lock status; cannot be unlocked here without Emergency PIN) */}
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-xs font-medium text-slate-200">Target Apps</span>
              <span className="text-[11px] text-slate-400">
                {apps.filter((a) => a.locked).length} locked by Controller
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
                          <span className="text-rose-200">Locked</span>
                        </>
                      ) : app.isSystemCritical ? (
                        <span>System</span>
                      ) : (
                        <span>Open</span>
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
                  <span>Running: {apps.find((a) => a.packageName === activeApp)?.name || activeApp}</span>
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
                aria-label="Close app"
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
          <h3 className="text-base font-semibold text-white">Device Screen Locked</h3>
          <p className="text-xs text-slate-400 max-w-xs">
            Locked remotely via Android DevicePolicyManager.lockNow().
          </p>
          <button
            type="button"
            onClick={() => {
              setScreenLocked(false);
              sendTelemetry({ screenLocked: false });
            }}
            className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer"
          >
            Wake & Unlock Device Screen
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
            <h3 className="text-base font-semibold text-white">App Locked</h3>
            <p className="text-xs text-slate-300">{blockedApp.name}</p>
            <p className="text-[11px] font-mono text-slate-400">{blockedApp.packageName}</p>
          </div>
          <p className="text-xs text-slate-400 max-w-xs leading-relaxed">
            Access to this application is restricted by NEXUS CONTROLLER. Closing and reopening will keep this lock active.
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
              <span>Owner Emergency PIN</span>
            </button>
            <button
              type="button"
              onClick={() => setBlockedApp(null)}
              className="w-full py-2 px-4 rounded-xl glass-interactive text-xs text-slate-300 cursor-pointer"
            >
              Return Home
            </button>
          </div>

          {showEmergencyModal && (
            <form
              onSubmit={handleVerifyEmergencyPin}
              className="w-full max-w-[260px] glass-panel rounded-2xl p-4 space-y-3 mt-2 text-left"
            >
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-white">Verify Emergency PIN</span>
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
                placeholder="Enter 6-8 digit PIN"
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
                {verifyingPin ? 'Verifying...' : 'Unlock This App'}
              </button>
            </form>
          )}
        </div>
      )}
    </div>
  );

  if (compact) {
    return <div className={containerClass}>{content}</div>;
  }

  return <div className={containerClass}>{content}</div>;
};
