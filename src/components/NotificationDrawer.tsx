import React, { useMemo, useState } from 'react';
import { Bell, Check, CheckCheck, ShieldAlert, X } from 'lucide-react';
import type { AuditLogEntry, PairingSession } from '../types/nexus';

interface NotificationDrawerProps {
  open: boolean;
  onClose: () => void;
  pendingPairings: PairingSession[];
  auditLogs: AuditLogEntry[];
  unreadCount: number;
  onMarkAllRead: () => void;
  onApprovePairing: (pairingId: string) => void;
  onRejectPairing: (pairingId: string) => void;
}

const ACTION_LABELS: Record<string, string> = {
  APPS_LOCKED: 'Aplikasi Terkunci Aktif',
  APPS_LOCK_REQUESTED: 'Permintaan Kunci Aplikasi',
  APPS_LOCKED_FAILED: 'Penguncian Aplikasi Gagal',
  APPS_LOCK_FAILED: 'Penguncian Aplikasi Gagal',
  APPS_UNLOCKED: 'Kunci Aplikasi Dibuka',
  ACCESSIBILITY_REVOKED: 'Izin Aksesibilitas Dicabut',
  ACCESSIBILITY_RESTORED: 'Izin Aksesibilitas Aktif Kembali',
  PAIRING_REQUESTED: 'Permintaan Pemasangan Baru',
  PAIRING_APPROVED: 'Perangkat Disetujui',
  PAIRING_REJECTED: 'Pemasangan Ditolak',
  DEVICE_REVOKED: 'Akses Perangkat Dicabut',
  HARDWARE_COMMAND: 'Perintah Kendali Perangkat',
  COMMAND_EXECUTED: 'Perintah Selesai Dijalankan',
  EMERGENCY_PIN_UPDATED: 'PIN Darurat Diperbarui',
  EMERGENCY_UNLOCK_OFFLINE: 'Buka Kunci Darurat Luring',
  EMERGENCY_PIN_FAILED_OFFLINE: 'Percobaan PIN Darurat Gagal',
  EMERGENCY_DISCONNECT: 'Putus Darurat Semua Perangkat',
  CONTROLLER_LOGIN: 'Konsol Pengendali Dibuka',
  CONTROLLER_LOGIN_FAILED: 'Gagal Masuk Konsol',
  ADMIN_PASSCODE_CLAIMED: 'Kode Akses Admin Dibuat',
};

export const NotificationDrawer: React.FC<NotificationDrawerProps> = ({
  open,
  onClose,
  pendingPairings,
  auditLogs,
  unreadCount,
  onMarkAllRead,
  onApprovePairing,
  onRejectPairing,
}) => {
  const [filterMode, setFilterMode] = useState<'all' | 'alerts'>('all');

  const visibleLogs = useMemo(() => {
    const sliced = auditLogs.slice(0, 30);
    if (filterMode === 'alerts') {
      return sliced.filter(
        (log) =>
          log.status !== 'success' ||
          log.action === 'ACCESSIBILITY_REVOKED' ||
          log.action === 'APPS_LOCKED_FAILED' ||
          log.action === 'APPS_LOCK_FAILED'
      );
    }
    return sliced;
  }, [auditLogs, filterMode]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <div className="fixed inset-0 bg-black/55 backdrop-blur-sm" onClick={onClose} />
      <div className="nexus-drawer-enter relative z-10 w-full max-w-md h-full glass-panel rounded-none border-l border-white/15 p-5 flex flex-col gap-4 overflow-hidden">
        <div className="flex items-center justify-between pb-3 border-b border-white/10">
          <div className="flex items-center gap-2.5">
            <Bell className="w-4 h-4 text-cyan-300" />
            <div>
              <h3 className="text-sm font-semibold text-white">Notifikasi & Aktivitas Real-Time</h3>
              <p className="text-[11px] text-slate-400">
                {unreadCount > 0 ? `${unreadCount} aktivitas baru belum dibaca` : 'Semua aktivitas sudah dibaca'}
              </p>
            </div>
          </div>
          <div className="flex items-center gap-1.5">
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={onMarkAllRead}
                className="px-2.5 py-1 rounded-lg glass-interactive text-[11px] text-cyan-300 inline-flex items-center gap-1 cursor-pointer"
              >
                <CheckCheck className="w-3.5 h-3.5" />
                <span>Tandai Dibaca</span>
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-lg glass-interactive text-slate-300 hover:text-white cursor-pointer"
              aria-label="Tutup panel notifikasi"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setFilterMode('all')}
            className={`px-3 py-1.5 rounded-xl text-xs font-medium cursor-pointer transition-colors ${
              filterMode === 'all'
                ? 'bg-cyan-500/25 text-white border border-cyan-400/40'
                : 'glass-interactive text-slate-300'
            }`}
          >
            Semua ({auditLogs.slice(0, 30).length + pendingPairings.length})
          </button>
          <button
            type="button"
            onClick={() => setFilterMode('alerts')}
            className={`px-3 py-1.5 rounded-xl text-xs font-medium cursor-pointer transition-colors ${
              filterMode === 'alerts'
                ? 'bg-rose-500/25 text-rose-100 border border-rose-400/40'
                : 'glass-interactive text-slate-300'
            }`}
          >
            Peringatan
          </button>
        </div>

        <div className="flex-1 overflow-y-auto space-y-3 pr-1">
          {pendingPairings.map((p) => (
            <div key={p.id} className="glass-surface rounded-xl p-3.5 border border-amber-400/35 space-y-2.5">
              <div className="flex items-center gap-2 text-xs font-semibold text-amber-200">
                <ShieldAlert className="w-4 h-4" />
                <span>Permintaan Pemasangan: {p.deviceName || 'Perangkat Android'}</span>
              </div>
              <div className="text-[11px] text-slate-300">
                {p.model} · Android {p.androidVersion} · PIN {p.pin}
              </div>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => onApprovePairing(p.id)}
                  className="flex-1 py-1.5 rounded-lg bg-emerald-600/90 hover:bg-emerald-500 text-xs font-medium text-white inline-flex items-center justify-center gap-1 cursor-pointer"
                >
                  <Check className="w-3.5 h-3.5" />
                  <span>Setujui</span>
                </button>
                <button
                  type="button"
                  onClick={() => onRejectPairing(p.id)}
                  className="px-3 py-1.5 rounded-lg glass-interactive text-xs text-rose-200 cursor-pointer"
                >
                  Tolak
                </button>
              </div>
            </div>
          ))}

          {visibleLogs.map((log) => {
            const isWarning =
              log.status !== 'success' ||
              log.action === 'ACCESSIBILITY_REVOKED' ||
              log.action === 'APPS_LOCKED_FAILED' ||
              log.action === 'APPS_LOCK_FAILED';
            const friendlyTitle = ACTION_LABELS[log.action] || log.action;
            return (
              <div
                key={log.id}
                className={`glass-surface rounded-xl p-3 space-y-1 border ${
                  isWarning ? 'border-rose-400/35' : 'border-white/10'
                }`}
              >
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className={`font-semibold ${isWarning ? 'text-rose-300' : 'text-cyan-300'}`}>
                    {friendlyTitle}
                  </span>
                  <span className="text-[10px] font-mono text-slate-400">
                    {new Date(log.timestamp).toLocaleTimeString('id-ID')}
                  </span>
                </div>
                <p className="text-xs text-slate-200">{log.details}</p>
                <div className="text-[10px] text-slate-400">
                  {log.actorLabel} · Status: {log.status.toUpperCase()}
                </div>
              </div>
            );
          })}

          {pendingPairings.length === 0 && visibleLogs.length === 0 && (
            <div className="py-12 text-center text-xs text-slate-400">
              {filterMode === 'alerts'
                ? 'Tidak ada peringatan keamanan saat ini.'
                : 'Belum ada aktivitas terbaru.'}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
