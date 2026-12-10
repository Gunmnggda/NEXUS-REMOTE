import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Camera,
  CheckCircle2,
  CheckSquare,
  Clock,
  Globe,
  Info,
  Lock,
  Mail,
  MessageSquare,
  Phone,
  Search,
  Settings,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Square,
  Unlock,
} from 'lucide-react';
import type { AuditLogEntry, DeviceTelemetry, TargetAppInfo } from '../types/nexus';

interface AppManagerViewProps {
  token: string;
  device: DeviceTelemetry | null;
  auditLogs: AuditLogEntry[];
  onDeviceUpdated: (device: DeviceTelemetry) => void;
}

function renderAppIcon(iconKey: string) {
  switch (iconKey) {
    case 'message':
      return <MessageSquare className="w-4 h-4 text-cyan-300" />;
    case 'camera':
      return <Camera className="w-4 h-4 text-violet-300" />;
    case 'mail':
      return <Mail className="w-4 h-4 text-blue-300" />;
    case 'globe':
      return <Globe className="w-4 h-4 text-sky-300" />;
    case 'settings':
      return <Settings className="w-4 h-4 text-slate-300" />;
    case 'phone':
      return <Phone className="w-4 h-4 text-emerald-300" />;
    case 'shield':
      return <ShieldCheck className="w-4 h-4 text-indigo-300" />;
    default:
      return <Smartphone className="w-4 h-4 text-cyan-200" />;
  }
}

export const AppManagerView: React.FC<AppManagerViewProps> = ({
  token,
  device,
  auditLogs,
  onDeviceUpdated,
}) => {
  const [search, setSearch] = useState('');
  const [filter, setFilter] = useState<'all' | 'locked' | 'issues' | 'unlocked'>('all');
  const [selectedPackages, setSelectedPackages] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [showModeInfo, setShowModeInfo] = useState(false);
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const filteredApps = useMemo(() => {
    if (!device) return [];
    const q = search.trim().toLowerCase();
    return device.apps.filter((app) => {
      const st = app.lockStatus || (app.locked ? 'LOCKED_CONFIRMED' : 'UNLOCKED');
      if (filter === 'locked' && st !== 'LOCKED_CONFIRMED') return false;
      if (filter === 'issues' && st !== 'LOCK_PENDING' && st !== 'LOCK_FAILED') return false;
      if (filter === 'unlocked' && st !== 'UNLOCKED') return false;
      if (q && !app.name.toLowerCase().includes(q) && !app.packageName.toLowerCase().includes(q)) {
        return false;
      }
      return true;
    });
  }, [device, search, filter]);

  const selectableVisible = filteredApps.filter((a) => !a.isSystemCritical);

  const lockHistory = useMemo(() => {
    if (!device) return [];
    return auditLogs.filter(
      (l) =>
        l.deviceId === device.id &&
        (l.action.includes('LOCK') || l.action.includes('EMERGENCY_PIN') || l.action.includes('ACCESSIBILITY'))
    );
  }, [auditLogs, device]);

  if (!device) {
    return (
      <div className="glass-panel p-10 text-center space-y-2">
        <Smartphone className="w-8 h-8 text-slate-400 mx-auto" />
        <h3 className="text-sm font-semibold text-white">Belum Ada Perangkat Dipilih</h3>
        <p className="text-xs text-slate-400">Pasangkan atau pilih HP target untuk mengelola penguncian aplikasi.</p>
      </div>
    );
  }

  const confirmedCount = device.apps.filter((a) => a.lockStatus === 'LOCKED_CONFIRMED').length;
  const pendingCount = device.apps.filter((a) => a.lockStatus === 'LOCK_PENDING').length;
  const failedCount = device.apps.filter((a) => a.lockStatus === 'LOCK_FAILED').length;
  const lockerReady = device.isDeviceOwner || device.hasAccessibilityPermission;

  const dispatchAppLock = async (action: 'LOCK_APPS' | 'UNLOCK_APPS', packages: string[]) => {
    if (packages.length === 0) return;
    setBusy(true);
    setFeedback(null);
    try {
      const res = await fetch(`/api/devices/${device.id}/command`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ action, packages }),
      });
      const data = await res.json();
      if (!res.ok) {
        setFeedback({ type: 'err', text: data.error || 'Perintah gagal' });
        return;
      }
      onDeviceUpdated(data.device);
      setSelectedPackages([]);
      setFeedback({
        type: 'ok',
        text:
          action === 'LOCK_APPS'
            ? `Permintaan kunci dikirim untuk ${packages.length} aplikasi · Menunggu konfirmasi mekanisme blokir Agen`
            : `Berhasil membuka kunci ${packages.length} aplikasi`,
      });
    } catch {
      setFeedback({ type: 'err', text: 'Gagal mengirim perintah penguncian.' });
    } finally {
      setBusy(false);
    }
  };

  const togglePackageSelection = (pkg: string) => {
    setSelectedPackages((prev) =>
      prev.includes(pkg) ? prev.filter((p) => p !== pkg) : [...prev, pkg]
    );
  };

  const toggleSelectAllVisible = () => {
    if (selectedPackages.length === selectableVisible.length && selectableVisible.length > 0) {
      setSelectedPackages([]);
    } else {
      setSelectedPackages(selectableVisible.map((a) => a.packageName));
    }
  };

  return (
    <div className="space-y-6">
      {/* Status & Toolbar */}
      <div className="glass-panel p-5 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2.5">
              <h2 className="text-base font-semibold text-white">Pengunci Aplikasi — {device.name}</h2>
              <span
                className={`text-[11px] font-medium px-2.5 py-0.5 rounded-full border ${
                  lockerReady
                    ? 'bg-cyan-500/15 border-cyan-400/35 text-cyan-200'
                    : 'bg-rose-500/15 border-rose-400/35 text-rose-200'
                }`}
              >
                {device.enforcementMode === 'DEVICE_OWNER_SUSPEND'
                  ? 'Mode Device Owner'
                  : device.enforcementMode === 'ACCESSIBILITY_OVERLAY'
                  ? 'Mode Normal (Aksesibilitas + Overlay)'
                  : 'Penghalang Belum Aktif'}
              </span>
            </div>
            <p className="text-xs text-slate-400">
              {confirmedCount} Terkonfirmasi · {pendingCount} Menunggu Konfirmasi · {failedCount} Gagal Mengunci
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-1 p-1 rounded-xl bg-slate-950/60 border border-white/10 self-start lg:self-auto">
            {([
              ['all', 'Semua'],
              ['locked', 'Terkunci'],
              ['issues', 'Tertunda/Gagal'],
              ['unlocked', 'Terbuka'],
            ] as const).map(([tab, label]) => (
              <button
                key={tab}
                type="button"
                onClick={() => setFilter(tab)}
                className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors cursor-pointer whitespace-nowrap ${
                  filter === tab
                    ? 'bg-gradient-to-r from-blue-600/80 to-cyan-600/80 text-white'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        {!lockerReady && (
          <div className="px-4 py-3 rounded-xl bg-rose-500/12 border border-rose-400/35 flex items-start gap-2.5 text-xs text-rose-200">
            <AlertTriangle className="w-4 h-4 text-rose-300 shrink-0 mt-0.5" />
            <div>
              <div className="font-semibold">Penjaga Kunci Aplikasi Tidak Aktif di HP Target</div>
              <div className="text-rose-200/85 mt-0.5">
                {device.accessibilityStatusReason ||
                  'Izin Aksesibilitas belum aktif atau dicabut. Status tidak akan pernah ditandai Terkunci sebelum Agen mengonfirmasi penghalang aktif.'}
              </div>
            </div>
          </div>
        )}

        <div className="flex flex-col md:flex-row items-stretch md:items-center justify-between gap-3">
          <div className="relative flex-1 max-w-md">
            <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Cari nama aplikasi atau paket..."
              className="w-full pl-10 pr-3.5 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs text-white placeholder:text-slate-500 focus:outline-none focus:border-cyan-400/60"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setShowModeInfo((v) => !v)}
              className="px-3 py-2 rounded-xl glass-interactive text-xs font-medium text-cyan-200 inline-flex items-center gap-1.5 cursor-pointer"
            >
              <Info className="w-3.5 h-3.5" />
              <span>{showModeInfo ? 'Tutup Info Mode' : 'Mode Normal vs Device Owner'}</span>
            </button>

            <button
              type="button"
              onClick={toggleSelectAllVisible}
              className="px-3 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap"
            >
              {selectedPackages.length === selectableVisible.length && selectableVisible.length > 0 ? (
                <CheckSquare className="w-3.5 h-3.5 text-cyan-300" />
              ) : (
                <Square className="w-3.5 h-3.5 text-slate-400" />
              )}
              <span>Pilih Semua ({selectableVisible.length})</span>
            </button>

            <button
              type="button"
              disabled={busy || selectedPackages.length === 0}
              onClick={() => dispatchAppLock('LOCK_APPS', selectedPackages)}
              className="px-3.5 py-2 rounded-xl bg-rose-600/85 hover:bg-rose-500 disabled:opacity-40 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap"
            >
              <Lock className="w-3.5 h-3.5" />
              <span>Kunci ({selectedPackages.length})</span>
            </button>

            <button
              type="button"
              disabled={busy || selectedPackages.length === 0}
              onClick={() => dispatchAppLock('UNLOCK_APPS', selectedPackages)}
              className="px-3.5 py-2 rounded-xl bg-emerald-600/85 hover:bg-emerald-500 disabled:opacity-40 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap"
            >
              <Unlock className="w-3.5 h-3.5" />
              <span>Buka Terpilih</span>
            </button>
          </div>
        </div>

        {showModeInfo && (
          <div className="glass-surface rounded-xl p-4 space-y-2 text-xs text-slate-300">
            <div>
              <strong className="text-white">Mode Normal (AccessibilityService + Overlay):</strong> Memantau jendela foreground dan Recent Apps, lalu menutup akses aplikasi dengan layar penghalang instan + Dual Unlock (Remote & PIN Darurat offline). Keterbatasan: pemilik HP tetap dapat mencabut izin Aksesibilitas melalui Setelan Android (status langsung berubah menjadi GAGAL MENGUNCI).
            </div>
            <div>
              <strong className="text-white">Mode Pemilik Perangkat (Device Owner):</strong> Menggunakan API sistem <code className="text-cyan-300">setPackagesSuspended</code> sehingga ikon aplikasi dibekukan langsung oleh OS. Jauh lebih kebal bypass, tetapi hanya tersedia pada perangkat terkelola/provisioning ADB.
            </div>
          </div>
        )}

        {feedback && (
          <div
            className={`px-3.5 py-2 rounded-xl text-xs border ${
              feedback.type === 'ok'
                ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
                : 'bg-rose-500/10 border-rose-400/30 text-rose-200'
            }`}
          >
            {feedback.text}
          </div>
        )}
      </div>

      {/* App List */}
      <div className="glass-panel overflow-hidden">
        {filteredApps.length === 0 ? (
          <div className="p-10 text-center text-xs text-slate-400">
            Tidak ada aplikasi yang sesuai dengan filter.
          </div>
        ) : (
          <div className="divide-y divide-white/8">
            {filteredApps.map((app: TargetAppInfo) => {
              const checked = selectedPackages.includes(app.packageName);
              const st = app.lockStatus || (app.locked ? 'LOCKED_CONFIRMED' : 'UNLOCKED');
              return (
                <div key={app.packageName} className="px-5 py-3.5 space-y-1.5 hover:bg-white/[0.03] transition-colors">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div className="flex items-center gap-3.5 min-w-0">
                      <button
                        type="button"
                        disabled={app.isSystemCritical}
                        onClick={() => togglePackageSelection(app.packageName)}
                        aria-label={`Pilih ${app.name}`}
                        className="text-slate-400 hover:text-cyan-300 disabled:opacity-30 cursor-pointer shrink-0"
                      >
                        {checked ? <CheckSquare className="w-4 h-4 text-cyan-300" /> : <Square className="w-4 h-4" />}
                      </button>

                      <div className="w-9 h-9 rounded-xl bg-white/5 border border-white/10 flex items-center justify-center shrink-0">
                        {renderAppIcon(app.iconKey)}
                      </div>

                      <div className="min-w-0">
                        <div className="text-sm font-medium text-white truncate">{app.name}</div>
                        <div className="text-xs font-mono text-slate-400 truncate">
                          {app.packageName} · v{app.version}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center justify-between sm:justify-end gap-4 shrink-0">
                      <div className="text-xs font-medium flex items-center gap-1.5">
                        {app.isSystemCritical ? (
                          <>
                            <ShieldAlert className="w-3.5 h-3.5 text-slate-400" />
                            <span className="text-slate-400">Sistem Dilindungi</span>
                          </>
                        ) : st === 'LOCKED_CONFIRMED' ? (
                          <>
                            <CheckCircle2 className="w-3.5 h-3.5 text-cyan-300" />
                            <span className="text-cyan-200">Terkunci · Terkonfirmasi</span>
                          </>
                        ) : st === 'LOCK_PENDING' ? (
                          <>
                            <Clock className="w-3.5 h-3.5 text-amber-300" />
                            <span className="text-amber-200">Menunggu Konfirmasi</span>
                          </>
                        ) : st === 'LOCK_FAILED' ? (
                          <>
                            <AlertTriangle className="w-3.5 h-3.5 text-rose-300" />
                            <span className="text-rose-300">Gagal Mengunci</span>
                          </>
                        ) : (
                          <>
                            <Unlock className="w-3.5 h-3.5 text-emerald-300" />
                            <span className="text-emerald-200">Terbuka</span>
                          </>
                        )}
                      </div>

                      {app.isSystemCritical ? (
                        <span className="text-[11px] text-slate-500 px-3 py-1.5">Tidak Dapat Dikunci</span>
                      ) : st === 'LOCKED_CONFIRMED' || st === 'LOCK_PENDING' ? (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => dispatchAppLock('UNLOCK_APPS', [app.packageName])}
                          className="px-3.5 py-1.5 rounded-xl bg-emerald-600/80 hover:bg-emerald-500 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap"
                        >
                          <Unlock className="w-3.5 h-3.5" />
                          <span>Buka</span>
                        </button>
                      ) : (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => dispatchAppLock('LOCK_APPS', [app.packageName])}
                          className="px-3.5 py-1.5 rounded-xl glass-interactive text-xs font-medium text-rose-200 hover:text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap"
                        >
                          <Lock className="w-3.5 h-3.5" />
                          <span>{st === 'LOCK_FAILED' ? 'Coba Lagi' : 'Kunci'}</span>
                        </button>
                      )}
                    </div>
                  </div>
                  {app.lockError && (
                    <div className="text-[11px] text-rose-300 bg-rose-500/10 border border-rose-400/25 rounded-lg px-3 py-1.5">
                      Alasan gagal: {app.lockError}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* Lock History */}
      <div className="glass-panel p-5 space-y-3">
        <h3 className="text-sm font-semibold text-white">Riwayat Penguncian & Dual Unlock</h3>
        {lockHistory.length === 0 ? (
          <p className="text-xs text-slate-400">Belum ada aktivitas penguncian pada perangkat ini.</p>
        ) : (
          <div className="divide-y divide-white/8">
            {lockHistory.slice(0, 12).map((entry) => (
              <div key={entry.id} className="py-2.5 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">
                <div className="min-w-0">
                  <span className="font-medium text-white">{entry.action}</span>
                  <span className="text-slate-500 mx-2">·</span>
                  <span className="text-slate-300">{entry.details}</span>
                </div>
                <div className="text-[11px] text-slate-400 font-mono shrink-0 tabular-nums">
                  {entry.actorLabel} · {new Date(entry.timestamp).toLocaleString()}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
