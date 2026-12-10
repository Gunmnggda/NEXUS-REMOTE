import React, { useState } from 'react';
import {
  Activity,
  BatteryCharging,
  BatteryMedium,
  CheckCircle2,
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
  XCircle,
} from 'lucide-react';
import type { CommandAction, CommandFeedback, DeviceTelemetry } from '../types/nexus';

interface RemoteControlViewProps {
  token: string;
  device: DeviceTelemetry | null;
  lastFeedback: CommandFeedback | null;
  onDeviceUpdated: (device: DeviceTelemetry) => void;
  onOpenDeviceMonitor: () => void;
}

export const RemoteControlView: React.FC<RemoteControlViewProps> = ({
  token,
  device,
  lastFeedback,
  onDeviceUpdated,
  onOpenDeviceMonitor,
}) => {
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  if (!device) {
    return (
      <div className="glass-panel p-10 text-center space-y-2">
        <Smartphone className="w-8 h-8 text-slate-400 mx-auto" />
        <h3 className="text-sm font-semibold text-white">Belum Ada Perangkat Dipilih</h3>
        <p className="text-xs text-slate-400">Pilih perangkat online untuk mengirim perintah kendali jarak jauh.</p>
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
        setFeedback({ type: 'err', text: data.error || 'Perintah ditolak' });
        return;
      }
      onDeviceUpdated(data.device);
      setFeedback({ type: 'ok', text: `Perintah ${action} dikirim · Menunggu konfirmasi Agen` });
    } catch {
      setFeedback({ type: 'err', text: 'Gagal berkomunikasi dengan server.' });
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

      {lastFeedback && lastFeedback.action !== 'REQUEST_TELEMETRY' && (
        <div
          className={`glass-panel px-4 py-3 flex items-center gap-3 text-xs border ${
            lastFeedback.success ? 'border-emerald-400/35 text-emerald-200' : 'border-rose-400/35 text-rose-200'
          }`}
        >
          {lastFeedback.success ? (
            <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
          ) : (
            <XCircle className="w-4 h-4 text-rose-300 shrink-0" />
          )}
          <div>
            <span className="font-semibold">Konfirmasi Agen ({lastFeedback.action}): </span>
            <span>{lastFeedback.message}</span>
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-7 space-y-6">
          {/* Flashlight */}
          <div className="glass-panel p-6 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div className="flex items-center gap-3">
                <div className="w-10 h-10 rounded-xl bg-amber-500/15 border border-amber-400/25 flex items-center justify-center">
                  <Flashlight className="w-5 h-5 text-amber-300" />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-white">Senter (CameraManager)</h3>
                  <p className="text-xs text-slate-400">
                    Status terkonfirmasi Agen: <span className="text-white font-medium">{device.flashlightOn ? 'NYALA' : 'MATI'}</span>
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
                  Nyalakan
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
                  Matikan
                </button>
              </div>
            </div>
          </div>

          {/* Volume */}
          <div className="glass-panel p-6 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-4">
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
                    Tingkat: <span className="text-white font-medium">{device.isMuted ? 'Dibisukan' : `${device.volumeLevel}%`}</span>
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
                  Turun -
                </button>
                <button
                  type="button"
                  disabled={!device.online || busyAction !== null}
                  onClick={() => sendCommand('VOLUME_UP')}
                  className="px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-white cursor-pointer disabled:opacity-40"
                >
                  Naik +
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
                  {device.isMuted ? 'Bunyikan' : 'Bisukan'}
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
          <div className="glass-panel p-6 space-y-4">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-xl bg-violet-500/15 border border-violet-400/25 flex items-center justify-center">
                <Power className="w-5 h-5 text-violet-300" />
              </div>
              <div>
                <h3 className="text-sm font-semibold text-white">Daya & Kunci Layar</h3>
                <p className="text-xs text-slate-400">
                  Kunci Layar memerlukan izin Admin Perangkat; Mulai Ulang hanya tersedia pada Mode Device Owner; Matikan memerlukan hak sistem OS.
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
                <span>Kunci Layar</span>
              </button>

              <button
                type="button"
                disabled={!device.online || !device.isDeviceOwner || busyAction !== null}
                onClick={() => sendCommand('RESTART_DEVICE')}
                className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                <span>Mulai Ulang (Device Owner)</span>
              </button>

              <button
                type="button"
                disabled
                title="Matikan perangkat memerlukan hak akses sistem pabrikan Android"
                className="px-4 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-400 inline-flex items-center gap-1.5 opacity-45 cursor-not-allowed"
              >
                <Power className="w-3.5 h-3.5" />
                <span>Matikan (Hanya Sistem OS)</span>
              </button>
            </div>
          </div>

          {/* App Launcher */}
          <div className="glass-panel p-6 space-y-4">
            <h3 className="text-sm font-semibold text-white">Buka Aplikasi Jarak Jauh</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {device.apps.filter((a) => !a.isSystemCritical).slice(0, 6).map((app) => {
                const locked = app.lockStatus === 'LOCKED_CONFIRMED';
                return (
                  <button
                    key={app.packageName}
                    type="button"
                    disabled={!device.online || locked || busyAction !== null}
                    onClick={() => sendCommand('LAUNCH_APP', app.packageName)}
                    className="p-3 rounded-xl glass-interactive flex items-center justify-between gap-2 text-left cursor-pointer disabled:opacity-40"
                  >
                    <div className="min-w-0">
                      <div className="text-xs font-medium text-white truncate">{app.name}</div>
                      <div className="text-[11px] font-mono text-slate-400 truncate">
                        {locked ? 'Terkunci' : app.packageName}
                      </div>
                    </div>
                    <ExternalLink className="w-3.5 h-3.5 text-cyan-300 shrink-0" />
                  </button>
                );
              })}
            </div>
          </div>
        </div>

        {/* Right: Summary & Shortcut to Device Monitor */}
        <div className="lg:col-span-5 glass-panel p-6 space-y-5 tabular-nums">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-white">Ringkasan Perangkat</h3>
            <button
              type="button"
              onClick={onOpenDeviceMonitor}
              className="px-3 py-1.5 rounded-lg glass-interactive text-xs font-medium text-cyan-200 inline-flex items-center gap-1.5 cursor-pointer"
            >
              <Activity className="w-3.5 h-3.5" />
              <span>Buka Device Monitor</span>
            </button>
          </div>

          <dl className="divide-y divide-white/8 text-xs">
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Nama Perangkat</dt>
              <dd className="text-white font-medium">{device.name}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Model</dt>
              <dd className="text-white font-medium">{device.manufacturer} {device.model}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Versi Android</dt>
              <dd className="text-white font-medium">Android {device.androidVersion}</dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Baterai</dt>
              <dd className="text-white font-medium inline-flex items-center gap-1.5">
                {device.isCharging ? (
                  <BatteryCharging className="w-4 h-4 text-emerald-300" />
                ) : (
                  <BatteryMedium className="w-4 h-4 text-cyan-300" />
                )}
                <span>{device.batteryLevel}% · {device.isCharging ? 'Mengisi' : 'Normal'}</span>
              </dd>
            </div>
            <div className="py-3 flex items-center justify-between gap-4">
              <dt className="text-slate-400">Jaringan</dt>
              <dd className="text-white font-medium inline-flex items-center gap-1.5">
                <Wifi className="w-3.5 h-3.5 text-cyan-300" />
                <span>{device.networkType}</span>
              </dd>
            </div>
            <div className="py-3 space-y-2">
              <div className="flex items-center justify-between gap-4">
                <dt className="text-slate-400 inline-flex items-center gap-1.5">
                  <HardDrive className="w-3.5 h-3.5" />
                  <span>Penyimpanan</span>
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
              <dt className="text-slate-400">Layanan Aksesibilitas</dt>
              <dd className={`font-medium inline-flex items-center gap-1 ${device.hasAccessibilityPermission ? 'text-emerald-300' : 'text-rose-300'}`}>
                <ShieldCheck className="w-3.5 h-3.5" />
                <span>{device.hasAccessibilityPermission ? 'Aktif' : 'Belum Aktif'}</span>
              </dd>
            </div>
          </dl>
        </div>
      </div>
    </div>
  );
};
