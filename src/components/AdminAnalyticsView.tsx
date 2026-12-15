import React, { useMemo, useState } from 'react';
import { BarChart3, PowerOff, Search, ShieldCheck, Smartphone, Trash2, Wifi } from 'lucide-react';
import type { ActiveSessionInfo, AuditLogEntry, DeviceTelemetry } from '../types/nexus';

interface AdminAnalyticsViewProps {
  token: string;
  devices: DeviceTelemetry[];
  sessions: ActiveSessionInfo[];
  auditLogs: AuditLogEntry[];
  onRefreshAll: () => void;
}

const ACTION_LABELS: Record<string, string> = {
  CONTROLLER_LOGIN: 'Login Aplikasi',
  USER_REGISTERED: 'Daftar Akun Baru',
  CONTROLLER_LOGIN_FAILED: 'Gagal Login',
  WEB_ADMIN_ACCESS_DENIED: 'Akses Web Ditolak',
  PAIRING_CODE_GENERATED: 'Buat QR Pairing',
  PAIRING_APPROVED: 'Pairing Disetujui',
  APPS_LOCKED_CONFIRMED: 'Kunci Aplikasi',
  UNLOCK_APPS: 'Buka Kunci App',
  EMERGENCY_PIN_OFFLINE_UNLOCK: 'Buka PIN Darurat',
  REQUEST_TELEMETRY: 'Sinkron Telemetri',
  LIVE_SCREEN_REQUESTED: 'Minta Live Screen',
  LIVE_SCREEN_APPROVED: 'Live Screen Disetujui',
  LIVE_SCREEN_REJECTED: 'Live Screen Ditolak',
  LIVE_SCREEN_STARTED: 'Live Screen Dimulai',
  LIVE_SCREEN_STOPPED: 'Live Screen Dihentikan',
  LIVE_CONTROL_DENIED: 'Kontrol Layar Ditolak',
  LIVE_PERMISSION_REVOKED: 'Izin Kontrol Dicabut',
  LIVE_REPLAY_BLOCKED: 'Replay Kontrol Diblokir',
};

export const AdminAnalyticsView: React.FC<AdminAnalyticsViewProps> = ({
  token,
  devices,
  sessions,
  auditLogs,
  onRefreshAll,
}) => {
  const [logSearch, setLogSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'success' | 'denied' | 'blocked'>('all');
  const [disconnecting, setDisconnecting] = useState(false);

  // Action breakdown chart
  const actionBreakdown = useMemo(() => {
    const counts = new Map<string, number>();
    for (const log of auditLogs) {
      counts.set(log.action, (counts.get(log.action) ?? 0) + 1);
    }
    const items = Array.from(counts.entries())
      .map(([action, count]) => ({
        action,
        label: ACTION_LABELS[action] || action,
        count,
      }))
      .sort((a, b) => b.count - a.count)
      .slice(0, 8);
    const maxCount = Math.max(1, ...items.map((i) => i.count));
    return { items, maxCount };
  }, [auditLogs]);

  // Filtered audit logs
  const filteredLogs = useMemo(() => {
    const q = logSearch.trim().toLowerCase();
    return auditLogs.filter((l) => {
      if (statusFilter !== 'all' && l.status !== statusFilter) return false;
      if (
        q &&
        !l.actorLabel.toLowerCase().includes(q) &&
        !l.action.toLowerCase().includes(q) &&
        !l.details.toLowerCase().includes(q)
      ) {
        return false;
      }
      return true;
    });
  }, [auditLogs, logSearch, statusFilter]);

  const handleEmergencyDisconnect = async () => {
    setDisconnecting(true);
    try {
      await fetch('/api/sessions/emergency-disconnect', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      });
      onRefreshAll();
    } finally {
      setDisconnecting(false);
    }
  };

  const handleRevokeDevice = async (deviceId: string) => {
    try {
      await fetch(`/api/devices/${deviceId}/revoke`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      });
      onRefreshAll();
    } catch {
      // ignore
    }
  };

  return (
    <div className="space-y-6">
      {/* Action Statistics Bar Chart + Active Devices Oversight */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <section className="lg:col-span-6 glass-panel p-5 sm:p-6 space-y-4">
          <div className="flex items-center gap-2.5">
            <BarChart3 className="w-5 h-5 text-white" />
            <div>
              <h3 className="text-sm font-semibold text-white">Statistik Distribusi Aktivitas Sistem</h3>
              <p className="text-xs text-zinc-400">Frekuensi kejadian terbanyak yang tercatat di server</p>
            </div>
          </div>

          {actionBreakdown.items.length === 0 ? (
            <div className="text-xs text-zinc-400 py-6">Belum ada data statistik aktivitas.</div>
          ) : (
            <div className="space-y-3 tabular-nums">
              {actionBreakdown.items.map((item) => {
                const widthPct = Math.max(6, Math.round((item.count / actionBreakdown.maxCount) * 100));
                const isAlert =
                  item.action.includes('FAILED') ||
                  item.action.includes('DENIED') ||
                  item.action.includes('BLOCKED');
                return (
                  <div key={item.action} className="space-y-1 text-xs">
                    <div className="flex items-center justify-between">
                      <span className="text-zinc-200 font-medium">{item.label}</span>
                      <span className="font-mono text-zinc-300">{item.count}</span>
                    </div>
                    <div className="h-2 rounded-full bg-white/8 border border-white/12 overflow-hidden">
                      <div
                        style={{ width: `${widthPct}%` }}
                        className={`h-full rounded-full ${
                          isAlert
                            ? 'bg-gradient-to-r from-rose-400 to-amber-300'
                            : 'bg-gradient-to-r from-white/85 to-zinc-300/75'
                        }`}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Registered Devices Oversight */}
        <section className="lg:col-span-6 glass-panel p-5 sm:p-6 space-y-4">
          <div className="flex items-center justify-between gap-3">
            <div className="flex items-center gap-2.5">
              <Smartphone className="w-5 h-5 text-white" />
              <div>
                <h3 className="text-sm font-semibold text-white">Pengawasan Perangkat Terdaftar</h3>
                <p className="text-xs text-zinc-300/80">
                  Ringkasan perangkat milik pengguna (kendali perangkat dilakukan di APK)
                </p>
              </div>
            </div>
            <span className="font-mono text-xs text-white px-2.5 py-0.5 rounded-full bg-white/12 border border-white/22">{devices.length} HP</span>
          </div>

          {devices.length === 0 ? (
            <div className="text-xs text-zinc-400 py-6">Belum ada perangkat Android terhubung.</div>
          ) : (
            <div className="divide-y divide-white/8 max-h-72 overflow-y-auto pr-1">
              {devices.map((d) => {
                const lockedCount = d.apps.filter((a) => a.lockStatus === 'LOCKED_CONFIRMED').length;
                return (
                  <div key={d.id} className="py-2.5 flex items-center justify-between gap-3 text-xs tabular-nums">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-medium text-white truncate">{d.name}</span>
                        <span className={d.online ? 'text-emerald-300 text-[11px]' : 'text-zinc-400 text-[11px]'}>
                          {d.online ? 'Online' : 'Offline'}
                        </span>
                      </div>
                      <div className="text-zinc-400 truncate mt-0.5">
                        Pemilik: <span className="text-zinc-200">{d.ownerName || 'Admin Utama'}</span> · {d.model} · Baterai {d.batteryLevel}% · {lockedCount} app terkunci
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => handleRevokeDevice(d.id)}
                      className="px-3 py-1.5 rounded-full glass-interactive text-rose-200 hover:text-white inline-flex items-center gap-1 cursor-pointer shrink-0 whitespace-nowrap"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      <span>Cabut</span>
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      </div>

      {/* Sessions */}
      <section className="glass-panel p-5 sm:p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <Wifi className="w-4 h-4 text-white" />
            <div>
              <h3 className="text-sm font-semibold text-white">Manajemen Sesi Aktif</h3>
              <p className="text-xs text-zinc-300/80">Pantau koneksi pengguna aplikasi dan agen yang sedang terhubung</p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2 max-w-full">
            <button
              type="button"
              onClick={onRefreshAll}
              className="px-3.5 py-1.5 rounded-full glass-interactive text-xs text-zinc-100 cursor-pointer whitespace-nowrap"
            >
              Segarkan
            </button>
            <button
              type="button"
              disabled={disconnecting}
              onClick={handleEmergencyDisconnect}
              className="px-4 py-1.5 rounded-full bg-rose-500/80 hover:bg-rose-400 border border-white/35 shadow-[inset_0_1.5px_0_rgba(255,255,255,0.45)] text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
            >
              <PowerOff className="w-3.5 h-3.5 shrink-0" />
              <span>Putuskan Semua</span>
            </button>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs tabular-nums">
            <thead>
              <tr className="border-b border-white/12 text-zinc-300/80">
                <th className="py-2.5 pr-4 font-medium">Tipe</th>
                <th className="py-2.5 pr-4 font-medium">Nama Pengguna / Sesi</th>
                <th className="py-2.5 pr-4 font-medium">Terakhir Aktif</th>
                <th className="py-2.5 font-medium text-right">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {sessions.slice(0, 15).map((s) => (
                <tr key={s.id} className="hover:bg-white/[0.04]">
                  <td className="py-2.5 pr-4 font-mono text-zinc-300 uppercase">{s.role}</td>
                  <td className="py-2.5 pr-4 text-white font-medium">{s.label}</td>
                  <td className="py-2.5 pr-4 text-zinc-400 font-mono whitespace-nowrap">
                    {new Date(s.lastSeenAt).toLocaleString('id-ID')}
                  </td>
                  <td className="py-2.5 text-right whitespace-nowrap">
                    {s.revoked ? (
                      <span className="text-rose-300">Dicabut</span>
                    ) : s.activeWs ? (
                      <span className="text-emerald-300">Terhubung</span>
                    ) : (
                      <span className="text-zinc-400">Siaga</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Full Audit Logs */}
      <section className="glass-panel p-5 sm:p-6 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-white" />
            <h3 className="text-sm font-semibold text-white">Log Aktivitas & Audit Server</h3>
          </div>
          <div className="flex flex-wrap items-center gap-2.5 text-xs max-w-full">
            <div className="relative min-w-0 flex-1 sm:flex-initial">
              <Search className="w-3.5 h-3.5 text-zinc-300 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={logSearch}
                onChange={(e) => setLogSearch(e.target.value)}
                placeholder="Cari pengguna atau aksi..."
                className="w-full sm:w-52 pl-8 pr-3 py-1.5 rounded-full glass-input text-white placeholder:text-zinc-400"
              />
            </div>
            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)}
              className="px-3.5 py-1.5 rounded-full glass-input text-white"
            >
              <option value="all" className="bg-zinc-900">Semua Status</option>
              <option value="success" className="bg-zinc-900">Berhasil</option>
              <option value="denied" className="bg-zinc-900">Ditolak</option>
              <option value="blocked" className="bg-zinc-900">Diblokir</option>
            </select>
          </div>
        </div>

        {filteredLogs.length === 0 ? (
          <div className="text-xs text-zinc-400 py-4">Tidak ada log audit yang sesuai.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs tabular-nums">
              <thead>
                <tr className="border-b border-white/12 text-zinc-300/80">
                  <th className="py-2.5 pr-4 font-medium">Waktu</th>
                  <th className="py-2.5 pr-4 font-medium">Pengguna / Aktor</th>
                  <th className="py-2.5 pr-4 font-medium">Aksi</th>
                  <th className="py-2.5 pr-4 font-medium">Detail</th>
                  <th className="py-2.5 font-medium text-right">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/8">
                {filteredLogs.slice(0, 40).map((log) => (
                  <tr key={log.id} className="hover:bg-white/[0.04]">
                    <td className="py-2.5 pr-4 font-mono text-zinc-400 whitespace-nowrap">
                      {new Date(log.timestamp).toLocaleString('id-ID')}
                    </td>
                    <td className="py-2.5 pr-4 text-zinc-100 font-medium whitespace-nowrap">
                      {log.actorLabel}
                    </td>
                    <td className="py-2.5 pr-4 font-mono text-zinc-200 whitespace-nowrap">
                      {log.action}
                    </td>
                    <td className="py-2.5 pr-4 text-zinc-300">{log.details}</td>
                    <td className="py-2.5 text-right whitespace-nowrap">
                      <span
                        className={
                          log.status === 'success'
                            ? 'text-emerald-300'
                            : log.status === 'pending' || log.status === 'blocked'
                            ? 'text-amber-300'
                            : 'text-rose-300'
                        }
                      >
                        {log.status.toUpperCase()}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
};
