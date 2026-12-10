import React, { useEffect, useState } from 'react';
import {
  Activity,
  BatteryCharging,
  BatteryMedium,
  Cpu,
  HardDrive,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Wifi,
  WifiOff,
} from 'lucide-react';
import type { DeviceTelemetry } from '../types/nexus';
import { useGlassTheme } from '../context/GlassThemeContext';

interface DeviceMonitorViewProps {
  token: string;
  device: DeviceTelemetry | null;
  wsOnline: boolean;
  onDeviceUpdated: (device: DeviceTelemetry) => void;
}

function formatUptime(uptimeMs: number): string {
  if (!uptimeMs || uptimeMs <= 0) return 'Belum tersedia';
  const totalSec = Math.floor(uptimeMs / 1000);
  const hours = Math.floor(totalSec / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  return `${hours}j ${mins}m ${secs}d`;
}

function SvgSparkline({
  values,
  maxValue,
  stroke,
}: {
  values: number[];
  maxValue: number;
  stroke: string;
}) {
  if (values.length < 2) {
    return (
      <div className="h-16 rounded-xl bg-slate-950/40 border border-white/8 flex items-center justify-center text-[11px] text-slate-400">
        Menunggu titik riwayat berikutnya...
      </div>
    );
  }
  const safeMax = Math.max(1, maxValue);
  const width = 320;
  const height = 64;
  const stepX = width / Math.max(1, values.length - 1);
  const points = values
    .map((v, i) => {
      const x = (i * stepX).toFixed(1);
      const y = (height - 6 - (Math.max(0, Math.min(1, v / safeMax)) * (height - 12))).toFixed(1);
      return `${x},${y}`;
    })
    .join(' ');

  return (
    <svg
      viewBox={`0 0 ${width} ${height}`}
      className="w-full h-16 rounded-xl bg-slate-950/40 border border-white/8 p-1.5"
      preserveAspectRatio="none"
    >
      <polyline
        fill="none"
        stroke={stroke}
        strokeWidth="2.5"
        strokeLinecap="round"
        strokeLinejoin="round"
        points={points}
      />
    </svg>
  );
}

export const DeviceMonitorView: React.FC<DeviceMonitorViewProps> = ({
  token,
  device,
  wsOnline,
  onDeviceUpdated,
}) => {
  const { config, updateConfig } = useGlassTheme();
  const [refreshing, setRefreshing] = useState(false);
  const [errorText, setErrorText] = useState<string | null>(null);

  const triggerTelemetryRefresh = async (silent = false) => {
    if (!device || !device.online) return;
    setRefreshing(true);
    if (!silent) setErrorText(null);
    try {
      const res = await fetch(`/api/devices/${device.id}/command`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ action: 'REQUEST_TELEMETRY' }),
      });
      const data = await res.json();
      if (res.ok && data.device) {
        onDeviceUpdated(data.device);
      } else if (!silent) {
        setErrorText(data.error || 'Gagal meminta telemetri terbaru.');
      }
    } catch {
      if (!silent) setErrorText('Gagal menghubungi server backend.');
    } finally {
      setRefreshing(false);
    }
  };

  useEffect(() => {
    if (!device?.id || !device.online || !config.autoRefreshEnabled) return;
    const timer = window.setInterval(() => {
      void triggerTelemetryRefresh(true);
    }, config.autoRefreshIntervalSec * 1000);
    return () => window.clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [device?.id, device?.online, config.autoRefreshEnabled, config.autoRefreshIntervalSec]);

  if (!device) {
    return (
      <div className="glass-panel p-10 text-center space-y-2">
        <Smartphone className="w-8 h-8 text-slate-400 mx-auto" />
        <h3 className="text-sm font-semibold text-white">Belum Ada Perangkat Dipilih</h3>
        <p className="text-xs text-slate-400">Pasangkan atau pilih HP target untuk memantau telemetri nyata.</p>
      </div>
    );
  }

  const history = (device.monitoringHistory || []).slice(-config.monitoringRetentionCap);
  const storagePct =
    device.storageTotalGb > 0
      ? Math.min(100, Math.round((device.storageUsedGb / device.storageTotalGb) * 100))
      : 0;
  const ramPct =
    device.ramTotalMb > 0 ? Math.min(100, Math.round((device.ramUsedMb / device.ramTotalMb) * 100)) : 0;

  return (
    <div className="space-y-6 tabular-nums">
      {/* Live Monitoring Toolbar */}
      <section className="glass-panel p-5 sm:p-6 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div className="space-y-1">
            <div className="flex items-center gap-2.5">
              <Activity className="w-5 h-5 text-cyan-300" />
              <h2 className="text-base font-semibold text-white">Device Monitor — {device.name}</h2>
              <span
                className={`text-[11px] font-medium px-2.5 py-0.5 rounded-full border ${
                  device.online && wsOnline
                    ? 'bg-emerald-500/15 border-emerald-400/35 text-emerald-300'
                    : 'bg-amber-500/15 border-amber-400/35 text-amber-200'
                }`}
              >
                {device.online && wsOnline ? 'Live Aktif' : 'Agen Luring'}
              </span>
            </div>
            <p className="text-xs text-slate-400">
              Sinkron terakhir: {device.lastSyncAt ? new Date(device.lastSyncAt).toLocaleString() : 'Menunggu data Agen'}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <label className="inline-flex items-center gap-2 px-3 py-1.5 rounded-xl glass-interactive text-xs text-slate-200 cursor-pointer">
              <input
                type="checkbox"
                checked={config.autoRefreshEnabled}
                onChange={(e) => updateConfig({ autoRefreshEnabled: e.target.checked })}
                className="rounded border-white/20 bg-slate-950 text-cyan-400"
              />
              <span>Auto-Refresh</span>
            </label>

            <div className="flex items-center gap-1 p-1 rounded-xl bg-slate-950/60 border border-white/10">
              {[10, 20, 30].map((sec) => (
                <button
                  key={sec}
                  type="button"
                  onClick={() => updateConfig({ autoRefreshIntervalSec: sec })}
                  className={`px-2.5 py-1 rounded-lg text-xs cursor-pointer ${
                    config.autoRefreshIntervalSec === sec
                      ? 'bg-cyan-500/30 text-cyan-200 font-semibold'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  {sec}d
                </button>
              ))}
            </div>

            <button
              type="button"
              disabled={!device.online || refreshing}
              onClick={() => triggerTelemetryRefresh(false)}
              className="px-4 py-2 rounded-xl bg-gradient-to-r from-cyan-500 to-blue-600 text-xs font-semibold text-white inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? 'animate-spin' : ''}`} />
              <span>Segarkan Telemetri</span>
            </button>
          </div>
        </div>

        {!device.online && (
          <div className="px-3.5 py-2 rounded-xl bg-amber-500/10 border border-amber-400/30 text-xs text-amber-200">
            Perangkat sedang offline. Menampilkan telemetri terakhir yang dikirim oleh NEXUS Agen.
          </div>
        )}
        {errorText && (
          <div className="px-3.5 py-2 rounded-xl bg-rose-500/10 border border-rose-400/30 text-xs text-rose-200">
            {errorText}
          </div>
        )}
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* A. Info Perangkat */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-white">
            <Smartphone className="w-4 h-4 text-blue-300" />
            <h3>Info Perangkat</h3>
          </div>
          <dl className="divide-y divide-white/8 text-xs">
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">Nama Perangkat</dt>
              <dd className="text-white font-medium">{device.name}</dd>
            </div>
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">Pabrikan & Model</dt>
              <dd className="text-white font-medium">{device.manufacturer} {device.model}</dd>
            </div>
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">Versi Android & SDK</dt>
              <dd className="text-white font-medium">Android {device.androidVersion} (API {device.sdkVersion || '-'})</dd>
            </div>
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">Waktu Aktif (Uptime)</dt>
              <dd className="text-white font-medium">{formatUptime(device.uptimeMs)}</dd>
            </div>
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">Versi Aplikasi Agen</dt>
              <dd className="text-white font-medium font-mono">{device.agentVersion || '1.0.0'}</dd>
            </div>
            <div className="py-2.5 flex justify-between gap-4">
              <dt className="text-slate-400">ID Perangkat Non-Sensitif</dt>
              <dd className="text-slate-300 font-mono truncate max-w-[200px]">{device.id}</dd>
            </div>
          </dl>
        </section>

        {/* B. Monitor Baterai */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3.5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-sm font-semibold text-white">
              {device.isCharging ? (
                <BatteryCharging className="w-4 h-4 text-emerald-300" />
              ) : (
                <BatteryMedium className="w-4 h-4 text-emerald-300" />
              )}
              <h3>Monitor Baterai</h3>
            </div>
            <span className="text-xl font-bold text-emerald-300">{device.batteryLevel}%</span>
          </div>
          <div className="h-2 rounded-full bg-slate-950/70 overflow-hidden border border-white/10">
            <div
              className="h-full bg-gradient-to-r from-emerald-500 to-cyan-400"
              style={{ width: `${Math.min(100, Math.max(0, device.batteryLevel))}%` }}
            />
          </div>
          <div className="grid grid-cols-2 gap-2 text-xs">
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-slate-400">Status & Sumber</div>
              <div className="text-white font-medium mt-0.5">
                {device.isCharging ? `Mengisi (${device.chargingSource})` : 'Tidak Mengisi'}
              </div>
            </div>
            <div className="glass-surface rounded-xl p-2.5">
              <div className="text-slate-400">Kesehatan & Suhu</div>
              <div className="text-white font-medium mt-0.5">
                {device.batteryHealth} {device.batteryTempC !== null ? `· ${device.batteryTempC} °C` : ''}
              </div>
            </div>
          </div>
          <SvgSparkline
            values={history.map((h) => h.batteryLevel)}
            maxValue={100}
            stroke="#34d399"
          />
        </section>

        {/* C. Monitor Penyimpanan */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3.5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-sm font-semibold text-white">
              <HardDrive className="w-4 h-4 text-cyan-300" />
              <h3>Monitor Penyimpanan</h3>
            </div>
            <span className="text-sm font-semibold text-cyan-200">{storagePct}% Terpakai</span>
          </div>
          <div className="h-2 rounded-full bg-slate-950/70 overflow-hidden border border-white/10">
            <div
              className="h-full bg-gradient-to-r from-cyan-400 to-blue-500"
              style={{ width: `${storagePct}%` }}
            />
          </div>
          <div className="flex justify-between text-xs text-slate-300">
            <span>Terpakai: {device.storageUsedGb} GB / {device.storageTotalGb} GB</span>
            <span>Tersedia: {device.storageAvailableGb} GB</span>
          </div>
          <SvgSparkline
            values={history.map((h) =>
              h.storageTotalGb > 0
                ? Math.round((h.storageUsedGb / h.storageTotalGb) * 100)
                : (h.storagePercent ?? 0)
            )}
            maxValue={100}
            stroke="#22d3ee"
          />
        </section>

        {/* D. Monitor Memori (RAM) */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3.5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-sm font-semibold text-white">
              <Cpu className="w-4 h-4 text-violet-300" />
              <h3>Monitor Memori (RAM)</h3>
            </div>
            <span className="text-sm font-semibold text-violet-200">{ramPct}% Terpakai</span>
          </div>
          <div className="h-2 rounded-full bg-slate-950/70 overflow-hidden border border-white/10">
            <div
              className="h-full bg-gradient-to-r from-violet-400 to-fuchsia-500"
              style={{ width: `${ramPct}%` }}
            />
          </div>
          <div className="flex justify-between text-xs text-slate-300">
            <span>Estimasi Terpakai: {device.ramUsedMb} / {device.ramTotalMb} MB</span>
            <span>Tersedia: {device.ramAvailableMb} MB</span>
          </div>
          <p className="text-[11px] text-slate-400">
            Catatan transparan: Angka RAM dibaca dari ActivityManager.MemoryInfo resmi Android (bukan pembacaan kernel tersembunyi).
          </p>
          <SvgSparkline
            values={history.map((h) =>
              h.ramTotalMb > 0 ? Math.round((h.ramUsedMb / h.ramTotalMb) * 100) : (h.ramPercent ?? 0)
            )}
            maxValue={100}
            stroke="#a78bfa"
          />
        </section>

        {/* E. Monitor Jaringan */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-white">
            {device.online ? <Wifi className="w-4 h-4 text-cyan-300" /> : <WifiOff className="w-4 h-4 text-slate-400" />}
            <h3>Monitor Jaringan</h3>
          </div>
          <dl className="divide-y divide-white/8 text-xs">
            <div className="py-2 flex justify-between">
              <dt className="text-slate-400">Status Perangkat</dt>
              <dd className={device.online ? 'text-emerald-300 font-semibold' : 'text-slate-400'}>
                {device.online ? 'Online' : 'Offline'}
              </dd>
            </div>
            <div className="py-2 flex justify-between">
              <dt className="text-slate-400">Wi-Fi / Data Seluler</dt>
              <dd className="text-white">
                Wi-Fi: {device.wifiConnected ? 'Terhubung' : 'Tidak'} · Seluler: {device.mobileDataActive ? 'Aktif' : 'Tidak'}
              </dd>
            </div>
            <div className="py-2 flex justify-between">
              <dt className="text-slate-400">Jenis Koneksi & Sinyal</dt>
              <dd className="text-white">
                {device.networkType} · {device.signalStrengthLevel !== null ? `${device.signalStrengthLevel}/4 bar` : 'Tidak tersedia'}
              </dd>
            </div>
            <div className="py-2 flex justify-between">
              <dt className="text-slate-400">Koneksi / Sinkron Terakhir</dt>
              <dd className="text-slate-300">
                {device.lastConnectedAt ? new Date(device.lastConnectedAt).toLocaleTimeString() : '-'}
              </dd>
            </div>
          </dl>
        </section>

        {/* F. Status Layanan Perangkat & H. Linimasa */}
        <section className="lg:col-span-6 glass-panel p-6 space-y-3.5">
          <div className="flex items-center gap-2 text-sm font-semibold text-white">
            <ShieldCheck className="w-4 h-4 text-emerald-300" />
            <h3>Status Layanan & Riwayat Koneksi</h3>
          </div>
          <div className="grid grid-cols-2 gap-2 text-xs">
            <div className="glass-surface rounded-xl p-2.5 flex justify-between">
              <span className="text-slate-400">Aksesibilitas</span>
              <span className={device.hasAccessibilityPermission ? 'text-emerald-300 font-semibold' : 'text-rose-300 font-semibold'}>
                {device.hasAccessibilityPermission ? 'Aktif' : 'Nonaktif'}
              </span>
            </div>
            <div className="glass-surface rounded-xl p-2.5 flex justify-between">
              <span className="text-slate-400">Overlay</span>
              <span className={device.hasOverlayPermission ? 'text-emerald-300 font-semibold' : 'text-amber-300 font-semibold'}>
                {device.hasOverlayPermission ? 'Aktif' : 'Nonaktif'}
              </span>
            </div>
            <div className="glass-surface rounded-xl p-2.5 flex justify-between">
              <span className="text-slate-400">Admin Layar</span>
              <span className={device.hasAdminPermission ? 'text-emerald-300 font-semibold' : 'text-slate-400'}>
                {device.hasAdminPermission ? 'Aktif' : 'Nonaktif'}
              </span>
            </div>
            <div className="glass-surface rounded-xl p-2.5 flex justify-between">
              <span className="text-slate-400">App Locker</span>
              <span className={device.appLockerActive ? 'text-cyan-300 font-semibold' : 'text-rose-300 font-semibold'}>
                {device.appLockerActive ? 'Siap Blokir' : 'Terhenti'}
              </span>
            </div>
          </div>

          {device.accessibilityStatusReason && (
            <div className="text-[11px] text-slate-300 bg-slate-950/45 border border-white/10 rounded-xl px-3 py-2">
              {device.accessibilityStatusReason}
            </div>
          )}

          <div className="space-y-1.5">
            <div className="flex items-center justify-between text-[11px] text-slate-400">
              <span>Linimasa Online / Offline ({history.length} titik)</span>
              <div className="flex items-center gap-1">
                {[15, 30, 60].map((cap) => (
                  <button
                    key={cap}
                    type="button"
                    onClick={() => updateConfig({ monitoringRetentionCap: cap })}
                    className={`px-2 py-0.5 rounded text-[10px] cursor-pointer ${
                      config.monitoringRetentionCap === cap
                        ? 'bg-cyan-500/25 text-cyan-200'
                        : 'text-slate-400 hover:text-white'
                    }`}
                  >
                    {cap}
                  </button>
                ))}
              </div>
            </div>
            <div className="flex items-center gap-0.5 h-3 bg-slate-950/50 rounded-full p-0.5">
              {history.length === 0 ? (
                <div className="text-[10px] text-slate-500 px-2">Kosong</div>
              ) : (
                history.map((pt, i) => (
                  <div
                    key={`${pt.timestamp}-${i}`}
                    title={`${new Date(pt.timestamp).toLocaleTimeString()} · ${pt.online ? 'Online' : 'Offline'}`}
                    className={`flex-1 h-2 rounded-full ${pt.online ? 'bg-emerald-400' : 'bg-rose-400/75'}`}
                  />
                ))
              )}
            </div>
          </div>
        </section>
      </div>
    </div>
  );
};
