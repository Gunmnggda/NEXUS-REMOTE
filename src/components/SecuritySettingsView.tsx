import React, { useState } from 'react';
import { KeyRound, Palette, PowerOff, RotateCcw, ShieldAlert, ShieldCheck, Trash2, UserPlus, Users, Wifi } from 'lucide-react';
import type { ActiveSessionInfo, AuditLogEntry, DeviceTelemetry, UserAccountInfo } from '../types/nexus';
import { useGlassTheme, type WebBackgroundStyle } from '../context/GlassThemeContext';

interface SecuritySettingsViewProps {
  token: string;
  devices: DeviceTelemetry[];
  selectedDevice: DeviceTelemetry | null;
  sessions: ActiveSessionInfo[];
  auditLogs: AuditLogEntry[];
  currentUser: UserAccountInfo | null;
  users: UserAccountInfo[];
  onRefreshAll: () => void;
  onDeviceUpdated: (device: DeviceTelemetry) => void;
}

const BG_OPTIONS: Array<{ id: WebBackgroundStyle; label: string }> = [
  { id: 'AURORA_BIRU', label: 'Aurora Biru' },
  { id: 'KACA_HITAM', label: 'Kaca Hitam' },
  { id: 'SIAN_ELEKTRIK', label: 'Sian Elektrik' },
  { id: 'UNGU_KOSMIK', label: 'Ungu Kosmik' },
];

export const SecuritySettingsView: React.FC<SecuritySettingsViewProps> = ({
  token,
  devices,
  selectedDevice,
  sessions,
  auditLogs,
  currentUser,
  users,
  onRefreshAll,
  onDeviceUpdated,
}) => {
  const { config, updateConfig, resetConfig } = useGlassTheme();
  const [newPin, setNewPin] = useState('');
  const [pinMsg, setPinMsg] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);
  const [savingPin, setSavingPin] = useState(false);
  const [disconnecting, setDisconnecting] = useState(false);

  const [newUserName, setNewUserName] = useState('');
  const [newUserPin, setNewUserPin] = useState('');
  const [newUserRole, setNewUserRole] = useState<'member' | 'operator' | 'admin'>('member');
  const [userMsg, setUserMsg] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);
  const [savingUser, setSavingUser] = useState(false);
  const [editingUserId, setEditingUserId] = useState<string | null>(null);
  const [editUserPin, setEditUserPin] = useState('');

  const isAdmin = !currentUser || currentUser.role === 'admin';

  const handleUpdateEmergencyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedDevice) return;
    setPinMsg(null);
    if (!/^\d{6,8}$/.test(newPin.trim())) {
      setPinMsg({ type: 'err', text: 'PIN Darurat Pemilik harus 6 sampai 8 digit angka.' });
      return;
    }
    setSavingPin(true);
    try {
      const res = await fetch(`/api/devices/${selectedDevice.id}/emergency-pin`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ pin: newPin.trim() }),
      });
      const data = await res.json();
      if (!res.ok) {
        setPinMsg({ type: 'err', text: data.error || 'Gagal memperbarui PIN' });
        return;
      }
      onDeviceUpdated(data.device);
      setNewPin('');
      setPinMsg({ type: 'ok', text: 'PIN Darurat berhasil di-hash & disinkronkan ke Agen.' });
    } catch {
      setPinMsg({ type: 'err', text: 'Kesalahan jaringan saat menyimpan PIN.' });
    } finally {
      setSavingPin(false);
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

  const handleAddUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setUserMsg(null);
    const cleanName = newUserName.trim();
    const cleanPin = newUserPin.trim();
    if (cleanName.length < 2) {
      setUserMsg({ type: 'err', text: 'Nama pengguna minimal 2 karakter.' });
      return;
    }
    if (!/^\d{6,12}$/.test(cleanPin)) {
      setUserMsg({ type: 'err', text: 'PIN pribadi harus 6 sampai 12 digit angka.' });
      return;
    }
    setSavingUser(true);
    try {
      const res = await fetch('/api/users', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ name: cleanName, pin: cleanPin, role: newUserRole }),
      });
      const data = await res.json();
      if (!res.ok) {
        setUserMsg({ type: 'err', text: data.error || 'Gagal menambahkan pengguna.' });
        return;
      }
      setNewUserName('');
      setNewUserPin('');
      setUserMsg({ type: 'ok', text: `Pengguna '${cleanName}' berhasil ditambahkan dengan PIN pribadi.` });
      onRefreshAll();
    } catch {
      setUserMsg({ type: 'err', text: 'Kesalahan jaringan saat menambah pengguna.' });
    } finally {
      setSavingUser(false);
    }
  };

  const handleSaveUserPin = async (userId: string) => {
    setUserMsg(null);
    const cleanPin = editUserPin.trim();
    if (!/^\d{6,12}$/.test(cleanPin)) {
      setUserMsg({ type: 'err', text: 'PIN baru harus 6 sampai 12 digit angka.' });
      return;
    }
    try {
      const res = await fetch(`/api/users/${userId}/pin`, {
        method: 'PUT',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ pin: cleanPin }),
      });
      const data = await res.json();
      if (!res.ok) {
        setUserMsg({ type: 'err', text: data.error || 'Gagal memperbarui PIN.' });
        return;
      }
      setEditingUserId(null);
      setEditUserPin('');
      setUserMsg({ type: 'ok', text: data.message || 'PIN berhasil diperbarui.' });
      onRefreshAll();
    } catch {
      setUserMsg({ type: 'err', text: 'Kesalahan jaringan saat memperbarui PIN.' });
    }
  };

  const handleDeleteUser = async (userId: string, name: string) => {
    setUserMsg(null);
    try {
      const res = await fetch(`/api/users/${userId}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${token}` },
      });
      const data = await res.json();
      if (!res.ok) {
        setUserMsg({ type: 'err', text: data.error || 'Gagal menghapus pengguna.' });
        return;
      }
      setUserMsg({ type: 'ok', text: `Pengguna '${name}' dihapus.` });
      onRefreshAll();
    } catch {
      setUserMsg({ type: 'err', text: 'Kesalahan jaringan saat menghapus pengguna.' });
    }
  };

  return (
    <div className="space-y-6">
      {/* Studio Kustomisasi Liquid Glass (8 Pengaturan Lengkap) */}
      <section className="glass-panel p-6 space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <Palette className="w-5 h-5 text-cyan-300" />
            <div>
              <h3 className="text-sm font-semibold text-white">Studio Kustomisasi Liquid Glass</h3>
              <p className="text-xs text-slate-400">
                Ubah transparansi, blur, border, glow, animasi, sudut, latar belakang, dan efek cahaya secara langsung.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={resetConfig}
            className="px-3 py-1.5 rounded-xl glass-interactive text-xs text-slate-200 inline-flex items-center gap-1.5 cursor-pointer"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Reset Standar</span>
          </button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 text-xs">
          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>1. Transparansi Kaca</span>
              <span className="font-mono text-cyan-300">{Math.round(config.glassTransparency * 100)}%</span>
            </div>
            <input
              type="range"
              min={0.35}
              max={0.92}
              step={0.01}
              value={config.glassTransparency}
              onChange={(e) => updateConfig({ glassTransparency: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>

          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>2. Intensitas Blur</span>
              <span className="font-mono text-cyan-300">{config.blurIntensity}px</span>
            </div>
            <input
              type="range"
              min={0}
              max={36}
              step={1}
              value={config.blurIntensity}
              onChange={(e) => updateConfig({ blurIntensity: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>

          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>3. Opasitas Garis Kaca</span>
              <span className="font-mono text-cyan-300">{Math.round(config.borderOpacity * 100)}%</span>
            </div>
            <input
              type="range"
              min={0.08}
              max={0.60}
              step={0.01}
              value={config.borderOpacity}
              onChange={(e) => updateConfig({ borderOpacity: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>

          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>4. Intensitas Glow</span>
              <span className="font-mono text-cyan-300">{Math.round(config.glowIntensity * 100)}%</span>
            </div>
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={config.glowIntensity}
              onChange={(e) => updateConfig({ glowIntensity: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>

          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>5. Kecepatan Animasi</span>
              <span className="font-mono text-cyan-300">{config.animationSpeed.toFixed(1)}x</span>
            </div>
            <input
              type="range"
              min={0.4}
              max={2.0}
              step={0.1}
              value={config.animationSpeed}
              onChange={(e) => updateConfig({ animationSpeed: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>

          <label className="glass-surface rounded-xl p-3.5 space-y-2">
            <div className="flex justify-between">
              <span>6. Radius Sudut Kaca</span>
              <span className="font-mono text-cyan-300">{config.glassRadius}px</span>
            </div>
            <input
              type="range"
              min={12}
              max={32}
              step={1}
              value={config.glassRadius}
              onChange={(e) => updateConfig({ glassRadius: Number(e.target.value) })}
              className="w-full accent-cyan-400"
            />
          </label>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 pt-1 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-slate-400 mr-1">7. Gaya Latar Belakang:</span>
            {BG_OPTIONS.map((bg) => (
              <button
                key={bg.id}
                type="button"
                onClick={() => updateConfig({ backgroundStyle: bg.id })}
                className={`px-3 py-1.5 rounded-xl border cursor-pointer ${
                  config.backgroundStyle === bg.id
                    ? 'bg-cyan-500/25 border-cyan-400/50 text-cyan-200 font-semibold'
                    : 'glass-interactive text-slate-300'
                }`}
              >
                {bg.label}
              </button>
            ))}
          </div>

          <div className="flex flex-wrap items-center gap-4">
            <label className="inline-flex items-center gap-2 cursor-pointer text-slate-200">
              <input
                type="checkbox"
                checked={config.dynamicLightEffects}
                onChange={(e) => updateConfig({ dynamicLightEffects: e.target.checked })}
                className="rounded border-white/20 bg-slate-950 text-cyan-400"
              />
              <span>8. Efek Cahaya Dinamis</span>
            </label>
            <label className="inline-flex items-center gap-2 cursor-pointer text-slate-200">
              <input
                type="checkbox"
                checked={config.reducedAnimation}
                onChange={(e) => updateConfig({ reducedAnimation: e.target.checked })}
                className="rounded border-white/20 bg-slate-950 text-cyan-400"
              />
              <span>Kurangi Animasi</span>
            </label>
          </div>
        </div>
      </section>

      {/* Multi-Pengguna & PIN Pribadi */}
      <section className="glass-panel p-6 space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <Users className="w-5 h-5 text-cyan-300" />
            <div>
              <h3 className="text-sm font-semibold text-white">Pengelolaan Multi-Pengguna & PIN Pribadi</h3>
              <p className="text-xs text-slate-400">
                {currentUser
                  ? `Masuk sebagai ${currentUser.name} (${currentUser.role.toUpperCase()}). Berikan PIN unik untuk teman agar dapat masuk ke aplikasi.`
                  : 'Tambahkan pengguna dengan PIN pribadi masing-masing agar teman/operator dapat memakai NEXUS REMOTE.'}
              </p>
            </div>
          </div>
          <span className="text-xs font-mono text-cyan-300">{users.length} Akun</span>
        </div>

        {isAdmin && (
          <form onSubmit={handleAddUser} className="grid grid-cols-1 md:grid-cols-12 gap-3 text-xs">
            <input
              type="text"
              value={newUserName}
              onChange={(e) => setNewUserName(e.target.value)}
              placeholder="Nama teman / pengguna"
              className="md:col-span-4 px-3.5 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
            />
            <input
              type="password"
              inputMode="numeric"
              maxLength={12}
              value={newUserPin}
              onChange={(e) => setNewUserPin(e.target.value.replace(/\D/g, ''))}
              placeholder="PIN pribadi 6-12 digit"
              className="md:col-span-3 px-3.5 py-2 rounded-xl bg-slate-950/60 border border-white/12 font-mono text-white focus:outline-none focus:border-cyan-400/60"
            />
            <select
              value={newUserRole}
              onChange={(e) => setNewUserRole(e.target.value as 'member' | 'operator' | 'admin')}
              className="md:col-span-3 px-3 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
            >
              <option value="member">Mandiri (HP Sendiri)</option>
              <option value="operator">Operator Bersama</option>
              <option value="admin">Admin Penuh</option>
            </select>
            <button
              type="submit"
              disabled={savingUser}
              className="md:col-span-2 px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 font-medium text-white inline-flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-50"
            >
              <UserPlus className="w-3.5 h-3.5" />
              <span>{savingUser ? 'Proses...' : 'Tambah'}</span>
            </button>
          </form>
        )}

        {userMsg && (
          <div
            className={`text-xs px-3 py-2 rounded-xl border ${
              userMsg.type === 'ok'
                ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
                : 'bg-rose-500/10 border-rose-400/30 text-rose-200'
            }`}
          >
            {userMsg.text}
          </div>
        )}

        <div className="divide-y divide-white/8">
          {users.length === 0 ? (
            <div className="text-xs text-slate-400 py-2">Belum ada akun pengguna terdaftar.</div>
          ) : (
            users.map((u) => (
              <div key={u.id} className="py-3 flex flex-wrap items-center justify-between gap-3 text-xs">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <span className="text-white font-medium">{u.name}</span>
                    <span className="px-2 py-0.5 rounded-md bg-cyan-500/15 text-cyan-200 text-[10px] font-mono uppercase">
                      {u.role === 'member' ? 'Mandiri' : u.role === 'operator' ? 'Operator' : 'Admin'}
                    </span>
                  </div>
                  <div className="text-slate-400 mt-0.5">
                    {u.lastLoginAt ? `Login terakhir: ${new Date(u.lastLoginAt).toLocaleString()}` : 'Belum pernah masuk'}
                  </div>
                </div>

                <div className="flex items-center gap-2">
                  {editingUserId === u.id ? (
                    <div className="flex items-center gap-2">
                      <input
                        type="password"
                        inputMode="numeric"
                        maxLength={12}
                        value={editUserPin}
                        onChange={(e) => setEditUserPin(e.target.value.replace(/\D/g, ''))}
                        placeholder="PIN baru 6-12 digit"
                        className="w-36 px-2.5 py-1.5 rounded-lg bg-slate-950/70 border border-white/15 font-mono text-white"
                      />
                      <button
                        type="button"
                        onClick={() => handleSaveUserPin(u.id)}
                        className="px-3 py-1.5 rounded-lg bg-cyan-500 text-slate-950 font-semibold cursor-pointer"
                      >
                        Simpan
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEditingUserId(null);
                          setEditUserPin('');
                        }}
                        className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-300 cursor-pointer"
                      >
                        Batal
                      </button>
                    </div>
                  ) : (
                    <>
                      <button
                        type="button"
                        onClick={() => {
                          setEditingUserId(u.id);
                          setEditUserPin('');
                        }}
                        className="px-3 py-1.5 rounded-lg glass-interactive text-slate-200 hover:text-white cursor-pointer"
                      >
                        Ubah PIN
                      </button>
                      {isAdmin && !(u.role === 'admin' && users.filter((x) => x.role === 'admin').length <= 1) && (
                        <button
                          type="button"
                          onClick={() => handleDeleteUser(u.id, u.name)}
                          className="px-2.5 py-1.5 rounded-lg glass-interactive text-rose-200 hover:text-white inline-flex items-center gap-1 cursor-pointer"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </>
                  )}
                </div>
              </div>
            ))
          )}
        </div>
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Owner Emergency PIN */}
        <div className="lg:col-span-6 glass-panel p-6 space-y-4">
          <div className="flex items-center gap-3">
            <KeyRound className="w-5 h-5 text-cyan-300" />
            <div>
              <h3 className="text-sm font-semibold text-white">PIN Darurat Pemilik</h3>
              <p className="text-xs text-slate-400">
                Memungkinkan pemilik HP target membuka aplikasi terkunci saat luring (dibatasi 5 percobaan salah).
              </p>
            </div>
          </div>

          {selectedDevice ? (
            <form onSubmit={handleUpdateEmergencyPin} className="space-y-3 pt-1">
              <div className="text-xs text-slate-300">
                Perangkat: <span className="font-medium text-white">{selectedDevice.name}</span> ·{' '}
                {selectedDevice.emergencyPinConfigured ? 'PIN Terkonfigurasi' : 'PIN Belum Diatur'}
              </div>
              <div className="flex flex-col sm:flex-row gap-2.5">
                <input
                  type="password"
                  inputMode="numeric"
                  maxLength={8}
                  value={newPin}
                  onChange={(e) => setNewPin(e.target.value.replace(/\D/g, ''))}
                  placeholder="PIN Darurat 6-8 digit"
                  className="flex-1 px-3.5 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs font-mono text-white focus:outline-none focus:border-cyan-400/60"
                />
                <button
                  type="submit"
                  disabled={savingPin}
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 text-xs font-medium text-white cursor-pointer disabled:opacity-50 whitespace-nowrap"
                >
                  {savingPin ? 'Menyimpan...' : 'Simpan & Sinkronkan PIN'}
                </button>
              </div>
              {pinMsg && (
                <div
                  className={`text-xs px-3 py-2 rounded-xl border ${
                    pinMsg.type === 'ok'
                      ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
                      : 'bg-rose-500/10 border-rose-400/30 text-rose-200'
                  }`}
                >
                  {pinMsg.text}
                </div>
              )}
            </form>
          ) : (
            <div className="text-xs text-slate-400">Pilih perangkat terpasang untuk mengelola PIN Darurat.</div>
          )}
        </div>

        {/* Emergency Disconnect & Revocation */}
        <div className="lg:col-span-6 glass-panel p-6 space-y-4">
          <div className="flex items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <ShieldAlert className="w-5 h-5 text-rose-300" />
              <div>
                <h3 className="text-sm font-semibold text-white">Pemutusan Darurat & Pencabutan</h3>
                <p className="text-xs text-slate-400">
                  Putuskan seluruh koneksi aktif atau cabut kredensial perangkat.
                </p>
              </div>
            </div>
            <button
              type="button"
              disabled={disconnecting}
              onClick={handleEmergencyDisconnect}
              className="px-3.5 py-2 rounded-xl bg-rose-600/85 hover:bg-rose-500 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap shrink-0"
            >
              <PowerOff className="w-3.5 h-3.5" />
              <span>Putuskan Semua</span>
            </button>
          </div>

          {devices.length === 0 ? (
            <div className="text-xs text-slate-400 pt-2">Tidak ada perangkat terdaftar.</div>
          ) : (
            <div className="divide-y divide-white/8">
              {devices.map((d) => (
                <div key={d.id} className="py-2.5 flex items-center justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <div className="text-white font-medium truncate">{d.name}</div>
                    <div className="text-slate-400 truncate">
                      {d.model} · {d.online ? 'Aktif' : 'Terputus'}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleRevokeDevice(d.id)}
                    className="px-3 py-1.5 rounded-lg glass-interactive text-xs text-rose-200 hover:text-white inline-flex items-center gap-1 cursor-pointer shrink-0"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Cabut</span>
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Sessions */}
      <div className="glass-panel p-6 space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Wifi className="w-4 h-4 text-cyan-300" />
            <h3 className="text-sm font-semibold text-white">Manajemen Sesi</h3>
          </div>
          <button
            type="button"
            onClick={onRefreshAll}
            className="text-xs text-cyan-300 hover:text-cyan-200 cursor-pointer"
          >
            Segarkan
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs tabular-nums">
            <thead>
              <tr className="border-b border-white/10 text-slate-400">
                <th className="py-2.5 pr-4 font-medium">Peran</th>
                <th className="py-2.5 pr-4 font-medium">Identitas</th>
                <th className="py-2.5 pr-4 font-medium">Terakhir Aktif</th>
                <th className="py-2.5 font-medium text-right">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {sessions.slice(0, 12).map((s) => (
                <tr key={s.id} className="hover:bg-white/[0.02]">
                  <td className="py-2.5 pr-4 font-mono text-slate-300 uppercase">{s.role}</td>
                  <td className="py-2.5 pr-4 text-white">{s.label}</td>
                  <td className="py-2.5 pr-4 text-slate-400 font-mono">
                    {new Date(s.lastSeenAt).toLocaleString()}
                  </td>
                  <td className="py-2.5 text-right">
                    {s.revoked ? (
                      <span className="text-rose-300">Dicabut</span>
                    ) : s.activeWs ? (
                      <span className="text-emerald-300">Terhubung</span>
                    ) : (
                      <span className="text-slate-400">Siaga</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Audit Logs */}
      <div className="glass-panel p-6 space-y-4">
        <div className="flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 text-cyan-300" />
          <h3 className="text-sm font-semibold text-white">Log Audit Keamanan</h3>
        </div>

        {auditLogs.length === 0 ? (
          <div className="text-xs text-slate-400">Belum ada aktivitas audit tercatat.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs tabular-nums">
              <thead>
                <tr className="border-b border-white/10 text-slate-400">
                  <th className="py-2.5 pr-4 font-medium">Waktu</th>
                  <th className="py-2.5 pr-4 font-medium">Aktor</th>
                  <th className="py-2.5 pr-4 font-medium">Aksi</th>
                  <th className="py-2.5 pr-4 font-medium">Detail</th>
                  <th className="py-2.5 font-medium text-right">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/8">
                {auditLogs.slice(0, 30).map((log) => (
                  <tr key={log.id} className="hover:bg-white/[0.02]">
                    <td className="py-2.5 pr-4 font-mono text-slate-400 whitespace-nowrap">
                      {new Date(log.timestamp).toLocaleString()}
                    </td>
                    <td className="py-2.5 pr-4 text-slate-200 whitespace-nowrap">{log.actorLabel}</td>
                    <td className="py-2.5 pr-4 font-mono text-cyan-200 whitespace-nowrap">{log.action}</td>
                    <td className="py-2.5 pr-4 text-slate-300">{log.details}</td>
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
      </div>
    </div>
  );
};
