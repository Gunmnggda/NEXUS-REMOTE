import React, { useState } from 'react';
import {
  BatteryCharging,
  BatteryMedium,
  ExternalLink,
  Flashlight,
  HardDrive,
  Lock,
  Power,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Volume2,
  VolumeX,
  Wifi,
} from 'lucide-react';
import type { CommandAction, DeviceTelemetry } from '../types/nexus';

interface RemoteControlViewProps {
  token: string;
  device: DeviceTelemetry | null;
  onDeviceUpdated: (device: DeviceTelemetry) => void;
}

export const RemoteControlView: React.FC<RemoteControlViewProps> = ({
  token,
  device,
  onDeviceUpdated,
}) => {
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  if (!device) {
    return (
      <div className="glass-panel rounded-2xl p-10 text-center space-y-2">
        <Smartphone className="w-8 h-8 text-slate-400 mx-auto" />
        <h3 className="text-sm font-semibold text-white">No Device Selected</h3>
        <p className="text-xs text-slate-400">Pair or select an online Android target device to send remote hardware commands.</p>
      </div>
    );
  }

  const sendCommand = async (action: CommandAction, packageName?: string) => {
    setBusyAction(action + (packageName || ''));
    setFeedback(null);
    try {
      const res = await fetch(`/api/devices/${device.id}/command`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ action, packageName }),
      });
      const data = await res.json();
      if (!res.ok) {
        setFeedback({ type: 'err', text: data.error || 'Command failed' });
        return;
      }
      onDeviceUpdated(data.device);
      setFeedback({ type: 'ok', text: `Dispatched ${action}${packageName ? ` (${packageName})` : ''}` });
    } catch {
      setFeedback({ type: 'err', text: 'Failed to communicate with server.' });
    } finally {
      setBusyAction(null);
    }
  };

  const storagePercent = Math.min(
    100,
    Math.round((device.storageUsedGb / Math.max(1, device.storageTotalGb)) * 100)
  );

  return (
    <div className="space-y-6">
      {feedback && (
        <div
          className={`px-4 py-2.5 rounded-xl text-xs border ${
            feedback.type === 'ok'
              ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
              : 'bg-rose-500/10 border-rose-400/30 text-rose-200'
          }`}
        >
          {feedback.text}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Left: Hardware & Power Controls */}
        <div className="lg:col-span-7 space-y-6">
          {/* Flashlight Control */}
          <div className="glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-3">
                <div className="w-10 h-10 rounded-xl bg-amber-500/15 border border-amber-400/25 flex items-center justify-center">
                  <Flashlight className="w-5 h-5 text-amber-300" />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-white">Flashlight (CameraManager)</h3>
                  <p className="text-xs text-slate-400">
                    Current status: <span className="text-white font-medium">{device.flashlightOn ? 'ON' : 'OFF'}</span>
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('FLASHLIGHT_ON')}
                  className={`px-4 py-2 rounded-xl text-xs font-medium cursor-pointer disabled:opacity-40 ${
                    device.flashlightOn
                      ? 'bg-amber-500 text-slate-950 font-semibold'
                      : 'glass-interactive text-white'
                  }`}
                >
                  Flashlight ON
                </button>
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('FLASHLIGHT_OFF')}
                  className={`px-4 py-2 rounded-xl text-xs font-medium cursor-pointer disabled:opacity-40 ${
                    !device.flashlightOn
                      ? 'bg-slate-800 text-white border border-white/15'
                      : 'glass-interactive text-slate-200'
                  }`}
                >
                  Flashlight OFF
                </button>
              </div>
            </div>
          </div>

          {/* Volume Control */}
          <div className="glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-3">
                <div className="w-10 h-10 rounded-xl bg-cyan-500/15 border border-cyan-400/25 flex items-center justify-center">
                  {device.isMuted ? (
                    <VolumeX className="w-5 h-5 text-rose-300" />
                  ) : (
                    <Volume2 className="w-5 h-5 text-cyan-300" />
                  )}
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-white">Audio & Volume (AudioManager)</h3>
                  <p className="text-xs text-slate-400 tabular-nums">
                    Level: <span className="text-white font-medium">{device.isMuted ? 'Muted' : `${device.volumeLevel}%`}</span>
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('VOLUME_DOWN')}
                  className="px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer disabled:opacity-40"
                >
                  Volume -
                </button>
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('VOLUME_UP')}
                  className="px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer disabled:opacity-40"
                >
                  Volume +
                </button>
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('VOLUME_MUTE')}
                  className={`px-3.5 py-2 rounded-xl text-xs font-medium cursor-pointer disabled:opacity-40 ${
                    device.isMuted
                      ? 'bg-rose-600/80 text-white'
                      : 'glass-interactive text-slate-200'
                  }`}
                >
                  {device.isMuted ? 'Unmute' : 'Mute'}
                </button>
              </div>
            </div>

            <div className="h-2 rounded-full bg-slate-950/70 overflow-hidden border border-white/10">
              <div
                className="h-full bg-gradient-to-r from-blue-500 to-cyan-400 transition-all"
                style={{ width: `${device.isMuted ? 0 : device.volumeLevel}%` }}
              />
            </div>
          </div>

          {/* Power Control */}
          <div className="glass-panel rounded-2xl p-6 space-y-4">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-xl bg-violet-500/15 border border-violet-400/25 flex items-center justify-center">
                <Power className="w-5 h-5 text-violet-300" />
              </div>
              <div>
                <h3 className="text-sm font-semibold text-white">Power & Lock Controls (DevicePolicyManager)</h3>
                <p className="text-xs text-slate-400">
                  {device.isDeviceOwner
                    ? 'Device Owner active: Lock Screen and Reboot permitted.'
                    : 'Standard permissions: Lock Screen supported via Accessibility/Admin; Reboot requires Device Owner.'}
                </p>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2.5 pt-1">
              <button
                type="button"
                disabled={!device.online || busyAction !== null}
                onClick={() => sendCommand('LOCK_SCREEN')}
                className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
              >
                <Lock className="w-3.5 h-3.5" />
                <span>Lock Screen</span>
              </button>

              <button
                type="button"
                disabled={!device.online || !device.isDeviceOwner || busyAction !== null}
                onClick={() => sendCommand('RESTART_DEVICE')}
                className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                <span>Restart (Device Owner)</span>
              </button>

              <button
                type="button"
                disabled={!device.online || busyAction !== null}
                onClick={() => sendCommand('SHUTDOWN_DEVICE')}
                className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-300 inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
              >
                <Power className="w-3.5 h-3.5" />
                <span>Shutdown (System Privilege)</span>
              </button>
            </div>
          </div>

          {/* Remote App Launcher */}
          <div className="glass-panel rounded-2xl p-6 space-y-4">
            <h3 className="text-sm font-semibold text-white">Launch Application Remotely</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {device.apps.slice(0, 6).map((app) => (
                <button
                  key={app.packageName}
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('LAUNCH_APP', app.packageName)}
                  className="p-3 rounded-xl glass-interactive flex items-center justify-between gap-2 text-left cursor-pointer disabled:opacity-40"
                >
                  <div className="min-w-0">
                    <div className="text-xs font-medium text-white truncate">{app.name}</div>
                    <div className="text-[11px] font-mono text-slate-400 truncate">{app.packageName}</div>
                  </div>
                  <ExternalLink className="w-3.5 h-3.5 text-cyan-300 shrink-0" />
                </button>
              ))}
            </div>
          </div>
        </div>

        {/* Right: Device Information Panel */}
        <div className="lg:col-span-5 glass-panel rounded-2xl p-6 space-y-5 tabular-nums">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-white">Device Information</h3>
            <span className={`text-xs font-medium ${device.online ? 'text-emerald-300' : 'text-slate-400'}`}>
              {device.online ? 'Online' : 'Offline'}
            </span>
          </div>

          <dl className="divide-y divide-white/8 text-xs">
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Device Name</dt>
              <dd className="text-white font-medium">{device.name}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Model</dt>
              <dd className="text-white font-medium">{device.model}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Android Version</dt>
              <dd className="text-white font-medium">Android {device.androidVersion}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Battery & Charging</dt>
              <dd className="text-white font-medium inline-flex items-center gap-1.5">
                {device.isCharging ? (
                  <BatteryCharging className="w-4 h-4 text-emerald-300" />
                ) : (
                  <BatteryMedium className="w-4 h-4 text-cyan-300" />
                )}
                <span>{device.batteryLevel}% · {device.isCharging ? 'Charging' : 'Discharging'}</span>
              </dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Network Status</dt>
              <dd className="text-white font-medium inline-flex items-center gap-1.5">
                <Wifi className="w-3.5 h-3.5 text-cyan-300" />
                <span>{device.networkType} ({device.networkName})</span>
              </dd>
            </div>
            <div className="py-3 space-y-2">
              <div className="flex items-center justify-between gap-4">
                <dt className="text-slate-400 inline-flex items-center gap-1.5">
                  <HardDrive className="w-3.5 h-3.5" />
                  <span>Allowed Storage</span>
                </dt>
                <dd className="text-white font-medium">
                  {device.storageUsedGb} GB / {device.storageTotalGb} GB ({storagePercent}%)
                </dd>
              </div>
              <div className="h-1.5 rounded-full bg-slate-950/70 overflow-hidden">
                <div
                  className="h-full bg-gradient-to-r from-cyan-500 to-indigo-500"
                  style={{ width: `${storagePercent}%` }}
                />
              </div>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">AccessibilityService</dt>
              <dd className="text-emerald-300 font-medium inline-flex items-center gap-1">
                <ShieldCheck className="w-3.5 h-3.5" />
                <span>{device.hasAccessibilityPermission ? 'Granted' : 'Missing'}</span>
              </dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Device Owner Mode</dt>
              <dd className="text-white font-medium">{device.isDeviceOwner ? 'Enabled' : 'Standard User'}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Emergency PIN</dt>
              <dd className="text-white font-medium">
                {device.emergencyPinConfigured ? 'Configured (scrypt)' : 'Not Set'}
              </dd>
            </div>
          </dl>
        </div>
      </div>
    </div>
  );
};
