import React, { useMemo, useState } from 'react';
import { KeyRound, Search, Trash2, UserPlus, Users } from 'lucide-react';
import type { UserAccountInfo } from '../types/nexus';

interface AdminUsersViewProps {
  token: string;
  users: UserAccountInfo[];
  onRefreshAll: () => void;
}

export const AdminUsersView: React.FC<AdminUsersViewProps> = ({
  token,
  users,
  onRefreshAll,
}) => {
  const [search, setSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState<'all' | 'member' | 'operator' | 'admin'>('all');

  const [newName, setNewName] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newRole, setNewRole] = useState<'member' | 'operator' | 'admin'>('member');
  const [saving, setSaving] = useState(false);

  const [editingUserId, setEditingUserId] = useState<string | null>(null);
  const [editPassword, setEditPassword] = useState('');
  const [statusMsg, setStatusMsg] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const filteredUsers = useMemo(() => {
    const q = search.trim().toLowerCase();
    return users.filter((u) => {
      if (roleFilter !== 'all' && u.role !== roleFilter) return false;
      if (q && !u.name.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [users, search, roleFilter]);

  const handleAddUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setStatusMsg(null);
    const cleanName = newName.trim();
    const cleanPass = newPassword.trim();
    if (cleanName.length < 3) {
      setStatusMsg({ type: 'err', text: 'Nama pengguna minimal 3 karakter.' });
      return;
    }
    if (cleanPass.length < 6) {
      setStatusMsg({ type: 'err', text: 'Kata sandi / PIN minimal 6 karakter.' });
      return;
    }
    setSaving(true);
    try {
      const res = await fetch('/api/users', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ name: cleanName, pin: cleanPass, role: newRole }),
      });
      const data = await res.json();
      if (!res.ok) {
        setStatusMsg({ type: 'err', text: data.error || 'Gagal menambahkan pengguna.' });
        return;
      }
      setNewName('');
      setNewPassword('');
      setStatusMsg({ type: 'ok', text: `Akun '${cleanName}' berhasil dibuat.` });
      onRefreshAll();
    } catch {
      setStatusMsg({ type: 'err', text: 'Kesalahan jaringan saat menambah akun.' });
    } finally {
      setSaving(false);
    }
  };

  const handleSavePassword = async (userId: string) => {
    setStatusMsg(null);
    const cleanPass = editPassword.trim();
    if (cleanPass.length < 6) {
      setStatusMsg({ type: 'err', text: 'Kata sandi baru minimal 6 karakter.' });
      return;
    }
    try {
      const res = await fetch(`/api/users/${userId}/pin`, {
        method: 'PUT',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ pin: cleanPass }),
      });
      const data = await res.json();
      if (!res.ok) {
        setStatusMsg({ type: 'err', text: data.error || 'Gagal mengubah kata sandi.' });
        return;
      }
      setEditingUserId(null);
      setEditPassword('');
      setStatusMsg({ type: 'ok', text: data.message || 'Kata sandi berhasil diperbarui.' });
      onRefreshAll();
    } catch {
      setStatusMsg({ type: 'err', text: 'Kesalahan jaringan saat memperbarui kata sandi.' });
    }
  };

  const handleRoleChange = async (userId: string, role: 'member' | 'operator' | 'admin') => {
    setStatusMsg(null);
    try {
      const res = await fetch(`/api/users/${userId}/role`, {
        method: 'PUT',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ role }),
      });
      const data = await res.json();
      if (!res.ok) {
        setStatusMsg({ type: 'err', text: data.error || 'Gagal mengubah peran.' });
        return;
      }
      setStatusMsg({ type: 'ok', text: 'Peran pengguna diperbarui.' });
      onRefreshAll();
    } catch {
      setStatusMsg({ type: 'err', text: 'Kesalahan jaringan saat mengubah peran.' });
    }
  };

  const handleDeleteUser = async (userId: string, name: string) => {
    setStatusMsg(null);
    try {
      const res = await fetch(`/api/users/${userId}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${token}` },
      });
      const data = await res.json();
      if (!res.ok) {
        setStatusMsg({ type: 'err', text: data.error || 'Gagal menghapus pengguna.' });
        return;
      }
      setStatusMsg({ type: 'ok', text: `Akun '${name}' dihapus & sesinya dicabut.` });
      onRefreshAll();
    } catch {
      setStatusMsg({ type: 'err', text: 'Kesalahan jaringan saat menghapus akun.' });
    }
  };

  return (
    <div className="space-y-6">
      {/* Add User Card */}
      <section className="glass-panel p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <Users className="w-5 h-5 text-cyan-300" />
            <div>
              <h2 className="text-base font-semibold text-white">Tambah Akun Pengguna Baru</h2>
              <p className="text-xs text-slate-400">
                Pengguna juga dapat mendaftar sendiri langsung dari halaman login aplikasi Android dengan nama pengguna & kata sandi mereka.
              </p>
            </div>
          </div>
          <span className="font-mono text-xs text-cyan-300">{users.length} Terdaftar</span>
        </div>

        <form onSubmit={handleAddUser} className="grid grid-cols-1 md:grid-cols-12 gap-3 text-xs">
          <input
            type="text"
            value={newName}
            onChange={(e) => setNewName(e.target.value)}
            placeholder="Nama pengguna (unik)"
            className="md:col-span-4 px-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
          />
          <input
            type="password"
            maxLength={64}
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            placeholder="Kata sandi / PIN (min 6 karakter)"
            className="md:col-span-3 px-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
          />
          <select
            value={newRole}
            onChange={(e) => setNewRole(e.target.value as 'member' | 'operator' | 'admin')}
            className="md:col-span-3 px-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
          >
            <option value="member">Mandiri (HP Sendiri)</option>
            <option value="operator">Operator Bersama</option>
            <option value="admin">Admin</option>
          </select>
          <button
            type="submit"
            disabled={saving}
            className="md:col-span-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 hover:from-blue-500 hover:to-cyan-500 font-medium text-white inline-flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-50"
          >
            <UserPlus className="w-3.5 h-3.5" />
            <span>{saving ? 'Menyimpan...' : 'Tambah'}</span>
          </button>
        </form>

        {statusMsg && (
          <div
            className={`text-xs px-3.5 py-2.5 rounded-xl border ${
              statusMsg.type === 'ok'
                ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
                : 'bg-rose-500/10 border-rose-400/30 text-rose-200'
            }`}
          >
            {statusMsg.text}
          </div>
        )}
      </section>

      {/* User Directory */}
      <section className="glass-panel p-6 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <h3 className="text-sm font-semibold text-white">Daftar Akun Pengguna Aplikasi</h3>
          <div className="flex flex-wrap items-center gap-2.5 text-xs">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Cari nama pengguna..."
                className="pl-8 pr-3 py-1.5 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
              />
            </div>
            <select
              value={roleFilter}
              onChange={(e) => setRoleFilter(e.target.value as typeof roleFilter)}
              className="px-3 py-1.5 rounded-xl bg-slate-950/60 border border-white/12 text-white focus:outline-none focus:border-cyan-400/60"
            >
              <option value="all">Semua Peran</option>
              <option value="member">Mandiri</option>
              <option value="operator">Operator</option>
              <option value="admin">Admin</option>
            </select>
          </div>
        </div>

        {filteredUsers.length === 0 ? (
          <div className="text-xs text-slate-400 py-8 text-center">
            Tidak ada akun pengguna yang cocok dengan filter saat ini.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs tabular-nums">
              <thead>
                <tr className="border-b border-white/10 text-slate-400">
                  <th className="py-2.5 pr-4 font-medium">Pengguna</th>
                  <th className="py-2.5 pr-4 font-medium">Peran</th>
                  <th className="py-2.5 pr-4 font-medium">Sumber</th>
                  <th className="py-2.5 pr-4 font-medium">Perangkat</th>
                  <th className="py-2.5 pr-4 font-medium">Aktivitas</th>
                  <th className="py-2.5 pr-4 font-medium">Login Terakhir</th>
                  <th className="py-2.5 font-medium text-right">Kelola</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/8">
                {filteredUsers.map((u) => (
                  <tr key={u.id} className="hover:bg-white/[0.02]">
                    <td className="py-3 pr-4">
                      <div className="flex items-center gap-2">
                        <span
                          className={`w-2 h-2 rounded-full shrink-0 ${
                            u.onlineNow
                              ? 'bg-emerald-400'
                              : (u.activeSessions ?? 0) > 0
                              ? 'bg-cyan-400'
                              : 'bg-slate-600'
                          }`}
                        />
                        <span className="font-medium text-white">{u.name}</span>
                      </div>
                      <div className="text-[11px] text-slate-400 mt-0.5">
                        Daftar: {new Date(u.createdAt).toLocaleDateString('id-ID')}
                      </div>
                    </td>

                    <td className="py-3 pr-4">
                      <select
                        value={u.role}
                        onChange={(e) =>
                          handleRoleChange(u.id, e.target.value as 'member' | 'operator' | 'admin')
                        }
                        aria-label={`Ubah peran ${u.name}`}
                        className="px-2.5 py-1 rounded-lg bg-slate-900/80 border border-white/12 text-cyan-200 font-medium focus:outline-none focus:border-cyan-400/60"
                      >
                        <option value="member">Mandiri</option>
                        <option value="operator">Operator</option>
                        <option value="admin">Admin</option>
                      </select>
                    </td>

                    <td className="py-3 pr-4 text-slate-300">
                      {u.registeredVia === 'apk' ? 'Daftar di APK' : 'Ditambah Admin'}
                    </td>

                    <td className="py-3 pr-4 text-slate-200">{u.deviceCount ?? 0} HP</td>

                    <td className="py-3 pr-4 text-slate-200">{u.activityCount ?? 0} aksi</td>

                    <td className="py-3 pr-4 font-mono text-slate-400 whitespace-nowrap">
                      {u.lastLoginAt ? new Date(u.lastLoginAt).toLocaleString('id-ID') : 'Belum masuk'}
                    </td>

                    <td className="py-3 text-right">
                      {editingUserId === u.id ? (
                        <div className="inline-flex items-center gap-2">
                          <input
                            type="password"
                            maxLength={64}
                            value={editPassword}
                            onChange={(e) => setEditPassword(e.target.value)}
                            placeholder="Sandi baru (min 6)"
                            className="w-36 px-2.5 py-1.5 rounded-lg bg-slate-950/70 border border-white/15 text-white"
                          />
                          <button
                            type="button"
                            onClick={() => handleSavePassword(u.id)}
                            className="px-3 py-1.5 rounded-lg bg-cyan-500 text-slate-950 font-semibold cursor-pointer"
                          >
                            Simpan
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setEditingUserId(null);
                              setEditPassword('');
                            }}
                            className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-300 cursor-pointer"
                          >
                            Batal
                          </button>
                        </div>
                      ) : (
                        <div className="inline-flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setEditingUserId(u.id);
                              setEditPassword('');
                            }}
                            className="px-2.5 py-1.5 rounded-lg glass-interactive text-slate-200 hover:text-white inline-flex items-center gap-1 cursor-pointer"
                          >
                            <KeyRound className="w-3.5 h-3.5 text-cyan-300" />
                            <span>Sandi</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDeleteUser(u.id, u.name)}
                            className="px-2.5 py-1.5 rounded-lg glass-interactive text-rose-200 hover:text-white inline-flex items-center gap-1 cursor-pointer"
                            title={`Hapus ${u.name}`}
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      )}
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
