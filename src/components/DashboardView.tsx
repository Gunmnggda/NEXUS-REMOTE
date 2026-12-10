import React from 'react';
import {
  Activity,
  BatteryCharging,
  BatteryMedium,
  FolderCode,
  Lock,
  Plus,
  Settings,
  ShieldCheck,
  Sliders,
  Smartphone,
  Wifi,
  WifiOff,
} from 'lucide-react';
import type { AuditLogEntry, DeviceTelemetry } from '../types/nexus';

type WebTab =
  | 'dashboard'
  | 'add-device'
  | 'app-locker'
  | 'device-monitor'
  | 'remote-control'
  | 'settings'
  | 'blueprint';

interface DashboardViewProps {
  devices: DeviceTelemetry[];
  selectedDeviceId: string | null;
  onSelectDevice: (id: string) => void;
  onNavigate: (tab: WebTab) => void;
  recentLogs: AuditLogEntry[];
}

function getGreeting(): string {
  const hour = new Date().getHours();
  if (hour >= 4 && hour < 11) return 'Selamat Pagi';
  if (hour >= 11 && hour < 15) return 'Selamat Siang';
  if (hour >= 15 && hour < 18) return 'Selamat Sore';
  return 'Selamat Malam';
}

export const DashboardView: React.FC<DashboardViewProps> = ({
  devices,
  selectedDeviceId,
  onSelectDevice,
  onNavigate,
  recentLogs,
}) => {
  const onlineCount = devices.filter((d) => d.online).length;
  const totalConfirmedLocked = devices.reduce(
    (sum, d) => sum + d.apps.filter((a) => a.lockStatus === 'LOCKED_CONFIRMED').length,
    0
  );
  const totalIssueLocks = devices.reduce(
    (sum, d) =>
      sum + d.apps.filter((a) => a.lockStatus === 'LOCK_PENDING' || a.lockStatus === 'LOCK_FAILED').length,
    0
  );

  return (
    <div className="space-y-8">
      {/* Hero Greeting & Status */}
      <section className="glass-panel p-6 sm:p-7 flex flex-col lg:flex-row lg:items-center justify-between gap-6">
        <div className="space-y-2 max-w-2xl">
          <div className="text-xs font-semibold text-cyan-300 uppercase tracking-wider">
            {getGreeting()} · NEXUS REMOTE
          </div>
          <h2 className="text-2xl font-semibold tracking-tight text-white text-balance">
            Konsol Kendali Perangkat, Monitor & Pengunci Aplikasi
          </h2>
          <p className="text-sm text-slate-300 leading-relaxed">
            Kelola perangkat Android terpasang secara real-time, pantau baterai, RAM, penyimpanan, jaringan, dan status blokir aplikasi terkonfirmasi.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={() => onNavigate('add-device')}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-blue-600 via-cyan-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-xs font-medium text-white inline-flex items-center gap-2 transition-all cursor-pointer whitespace-nowrap shrink-0"
          >
            <Plus className="w-4 h-4" />
            <span>Tambah Perangkat</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('device-monitor')}
            className="px-4 py-2.5 rounded-xl glass-interactive text-xs font-medium text-cyan-200 inline-flex items-center gap-2 cursor-pointer whitespace-nowrap shrink-0"
          >
            <Activity className="w-4 h-4 text-cyan-300" />
            <span>Device Monitor</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('blueprint')}
            className="px-4 py-2.5 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-2 cursor-pointer whitespace-nowrap shrink-0"
          >
            <FolderCode className="w-4 h-4 text-cyan-300" />
            <span>Sumber Android & Backend</span>
          </button>
        </div>
      </section>

      {/* Status Kesiapan & Panduan Ringkas */}
      {devices.length === 0 ? (
        <section className="glass-panel p-5 border-cyan-400/30 space-y-3">
          <div className="text-sm font-semibold text-white">Cara Mulai Menggunakan (3 Langkah)</div>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs text-slate-300">
            <div className="glass-surface rounded-xl p-3.5 border border-white/10">
              <div className="font-semibold text-cyan-300 mb-1">1. Buat PIN & QR</div>
              <div>Buka menu Perangkat & Pairing lalu ketuk tombol Pasangkan HP Target Baru.</div>
            </div>
            <div className="glass-surface rounded-xl p-3.5 border border-white/10">
              <div className="font-semibold text-cyan-300 mb-1">2. Aktifkan Izin di Agen</div>
              <div>Di HP Target, buka NEXUS AGEN lalu aktifkan 2 izin WAJIB (Aksesibilitas & Tampil di Atas) dan scan QR.</div>
            </div>
            <div className="glass-surface rounded-xl p-3.5 border border-white/10">
              <div className="font-semibold text-cyan-300 mb-1">3. Setujui & Kendalikan</div>
              <div>Setujui pemasangan di konsol ini. Status Monitor, Kunci Aplikasi, dan notifikasi langsung aktif.</div>
            </div>
          </div>
        </section>
      ) : (() => {
        const current = devices.find((d) => d.id === selectedDeviceId) || devices[0];
        const ready = Boolean(
          current && (current.isDeviceOwner || (current.hasAccessibilityPermission && current.hasOverlayPermission))
        );
        if (!current) return null;
        return (
          <section
            className={`glass-panel p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${
              ready ? 'border-emerald-400/30' : 'border-amber-400/40'
            }`}
          >
            <div className="space-y-1">
              <div className={`text-xs font-semibold ${ready ? 'text-emerald-300' : 'text-amber-300'}`}>
                {ready
                  ? `Target Aktif: ${current.name} — Semua Izin Utama Siap`
                  : `Perhatian untuk ${current.name} — Izin Agen Belum Lengkap`}
              </div>
              <p className="text-xs text-slate-300">
                {ready
                  ? 'Anda dapat langsung memantau baterai, jaringan, serta mengunci atau membuka aplikasi secara real-time.'
                  : 'Aktifkan izin Aksesibilitas & Tampil di Atas pada aplikasi NEXUS AGEN di HP target agar Pengunci Aplikasi dapat bekerja.'}
              </p>
            </div>
            {!ready && (
              <button
                type="button"
                onClick={() => onNavigate('app-locker')}
                className="px-3.5 py-2 rounded-xl bg-amber-500/20 border border-amber-400/40 text-xs font-medium text-amber-200 whitespace-nowrap cursor-pointer shrink-0"
              >
                Periksa App Locker
              </button>
            )}
          </section>
        );
      })()}

      {/* Metrics Row */}
      <section className="grid grid-cols-2 lg:grid-cols-4 gap-4 tabular-nums">
        <div className="glass-panel p-5">
          <div className="text-xs text-slate-400">Perangkat Terpasang</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{devices.length}</div>
          <div className="text-xs text-slate-400 mt-1">
            {onlineCount} aktif · {devices.length - onlineCount} terputus
          </div>
        </div>
        <div className="glass-panel p-5">
          <div className="text-xs text-slate-400">Kunci Terkonfirmasi</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{totalConfirmedLocked}</div>
          <div className="text-xs text-slate-400 mt-1">
            {totalIssueLocks > 0 ? `${totalIssueLocks} tertunda/gagal` : 'Dikonfirmasi oleh Agen'}
          </div>
        </div>
        <div className="glass-panel p-5">
          <div className="text-xs text-slate-400">Protokol Sinkron</div>
          <div className="text-2xl font-semibold text-white mt-1.5">WSS Relay</div>
          <div className="text-xs text-slate-400 mt-1">Internet & Wi-Fi Lokal</div>
        </div>
        <div className="glass-panel p-5">
          <div className="text-xs text-slate-400">Aktivitas Keamanan</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{recentLogs.length}</div>
          <div className="text-xs text-slate-400 mt-1">Tercatat dengan aktor & waktu</div>
        </div>
      </section>

      {/* Quick Navigation Actions */}
      <section className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
        <button
          type="button"
          onClick={() => onNavigate('add-device')}
          className="glass-panel glass-interactive p-5 text-left cursor-pointer"
        >
          <Plus className="w-5 h-5 text-cyan-300 mb-3" />
          <div className="text-sm font-semibold text-white">Manajer Perangkat</div>
          <div className="text-xs text-slate-400 mt-1">Kode QR & PIN pemasangan 6 digit</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('device-monitor')}
          className="glass-panel glass-interactive p-5 text-left cursor-pointer"
        >
          <Activity className="w-5 h-5 text-emerald-300 mb-3" />
          <div className="text-sm font-semibold text-white">Device Monitor</div>
          <div className="text-xs text-slate-400 mt-1">Baterai, RAM, penyimpanan, jaringan</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('app-locker')}
          className="glass-panel glass-interactive p-5 text-left cursor-pointer"
        >
          <Lock className="w-5 h-5 text-blue-300 mb-3" />
          <div className="text-sm font-semibold text-white">App Locker</div>
          <div className="text-xs text-slate-400 mt-1">Kunci, buka & verifikasi status blokir</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('remote-control')}
          className="glass-panel glass-interactive p-5 text-left cursor-pointer"
        >
          <Sliders className="w-5 h-5 text-violet-300 mb-3" />
          <div className="text-sm font-semibold text-white">Kendali Perangkat</div>
          <div className="text-xs text-slate-400 mt-1">Senter, volume, layar & peluncur app</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('settings')}
          className="glass-panel glass-interactive p-5 text-left cursor-pointer"
        >
          <Settings className="w-5 h-5 text-amber-300 mb-3" />
          <div className="text-sm font-semibold text-white">Kustomisasi & PIN</div>
          <div className="text-xs text-slate-400 mt-1">Liquid Glass, PIN Darurat & audit</div>
        </button>
      </section>

      {/* Connected Devices */}
      <section className="space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-base font-semibold text-white">Perangkat Terhubung</h3>
          <button
            type="button"
            onClick={() => onNavigate('add-device')}
            className="text-xs font-medium text-cyan-300 hover:text-cyan-200 transition-colors cursor-pointer"
          >
            Pasangkan Perangkat Baru
          </button>
        </div>

        {devices.length === 0 ? (
          <div className="glass-panel p-10 text-center space-y-3">
            <Smartphone className="w-9 h-9 text-slate-400 mx-auto" />
            <h4 className="text-sm font-semibold text-white">Belum Ada Perangkat Terhubung</h4>
            <p className="text-xs text-slate-400 max-w-md mx-auto leading-relaxed">
              Buat Kode QR & PIN di Manajer Perangkat, lalu hubungkan aplikasi NEXUS AGEN Android atau Klien Agen Web.
            </p>
            <div className="pt-2">
              <button
                type="button"
                onClick={() => onNavigate('add-device')}
                className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 text-xs font-medium text-white cursor-pointer"
              >
                Pasangkan Perangkat Pertama
              </button>
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {devices.map((device) => {
              const isSelected = device.id === selectedDeviceId;
              const lockedCount = device.apps.filter((a) => a.lockStatus === 'LOCKED_CONFIRMED').length;
              return (
                <div
                  key={device.id}
                  onClick={() => onSelectDevice(device.id)}
                  className={`glass-panel p-5 cursor-pointer transition-all ${
                    isSelected ? 'border-cyan-400/50 bg-slate-900/75' : 'hover:border-white/25'
                  }`}
                >
                  <div className="flex items-start justify-between gap-4">
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="w-10 h-10 rounded-xl bg-white/5 border border-white/10 flex items-center justify-center shrink-0">
                        <Smartphone className="w-5 h-5 text-cyan-300" />
                      </div>
                      <div className="min-w-0">
                        <div className="text-sm font-semibold text-white truncate">{device.name}</div>
                        <div className="text-xs text-slate-400 truncate">
                          {device.manufacturer} {device.model} · Android {device.androidVersion}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-1.5 text-xs font-medium shrink-0">
                      {device.online ? (
                        <>
                          <Wifi className="w-3.5 h-3.5 text-emerald-400" />
                          <span className="text-emerald-300">Aktif</span>
                        </>
                      ) : (
                        <>
                          <WifiOff className="w-3.5 h-3.5 text-slate-400" />
                          <span className="text-slate-400">Terputus</span>
                        </>
                      )}
                    </div>
                  </div>

                  <div className="mt-4 pt-4 border-t border-white/10 flex flex-wrap items-center justify-between gap-3 text-xs text-slate-300 tabular-nums">
                    <div className="flex items-center gap-3">
                      <span className="inline-flex items-center gap-1.5">
                        {device.isCharging ? (
                          <BatteryCharging className="w-4 h-4 text-emerald-300" />
                        ) : (
                          <BatteryMedium className="w-4 h-4 text-cyan-300" />
                        )}
                        <span>{device.batteryLevel}%</span>
                      </span>
                      <span aria-hidden="true" className="text-slate-600">·</span>
                      <span>{lockedCount} terkunci</span>
                      <span aria-hidden="true" className="text-slate-600">·</span>
                      <span>{device.networkType}</span>
                    </div>

                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onSelectDevice(device.id);
                          onNavigate('device-monitor');
                        }}
                        className="px-3 py-1.5 rounded-lg glass-interactive text-xs font-medium text-emerald-200 cursor-pointer"
                      >
                        Monitor
                      </button>
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onSelectDevice(device.id);
                          onNavigate('app-locker');
                        }}
                        className="px-3 py-1.5 rounded-lg glass-interactive text-xs font-medium text-white cursor-pointer"
                      >
                        Kunci App
                      </button>
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onSelectDevice(device.id);
                          onNavigate('remote-control');
                        }}
                        className="px-3 py-1.5 rounded-lg glass-interactive text-xs font-medium text-cyan-200 cursor-pointer"
                      >
                        Kendali
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Recent Activities */}
      {recentLogs.length > 0 && (
        <section className="glass-panel p-6 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-cyan-300" />
              <h3 className="text-sm font-semibold text-white">Aktivitas Keamanan & Perintah Terbaru</h3>
            </div>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="text-xs text-cyan-300 hover:text-cyan-200 cursor-pointer"
            >
              Lihat Semua Log
            </button>
          </div>

          <div className="divide-y divide-white/8">
            {recentLogs.slice(0, 5).map((log) => (
              <div key={log.id} className="py-2.5 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">
                <div className="flex items-center gap-2.5 min-w-0">
                  <span className="font-mono text-[11px] text-slate-400 shrink-0 tabular-nums">
                    {new Date(log.timestamp).toLocaleTimeString()}
                  </span>
                  <span className="font-medium text-white shrink-0">{log.action}</span>
                  <span className="text-slate-400 truncate">{log.details}</span>
                </div>
                <span
                  className={`text-[11px] font-medium shrink-0 ${
                    log.status === 'success'
                      ? 'text-emerald-300'
                      : log.status === 'pending' || log.status === 'blocked'
                      ? 'text-amber-300'
                      : 'text-rose-300'
                  }`}
                >
                  {log.status.toUpperCase()}
                </span>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};
