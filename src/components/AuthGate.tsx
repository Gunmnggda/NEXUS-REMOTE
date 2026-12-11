import React, { useState } from 'react';
import { Shield, Lock, KeyRound, ArrowRight, Smartphone } from 'lucide-react';

interface AuthGateProps {
  needsSetup: boolean;
  envConfigured: boolean;
  onAuthenticated: (token: string) => void;
  onSwitchToAgent: () => void;
}

export const AuthGate: React.FC<AuthGateProps> = ({
  needsSetup,
  envConfigured,
  onAuthenticated,
  onSwitchToAgent,
}) => {
  const [passcode, setPasscode] = useState('');
  const [confirmPasscode, setConfirmPasscode] = useState('');
  const [label, setLabel] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (needsSetup) {
      if (passcode.trim().length < 6) {
        setError('PIN angka minimal 6 digit.');
        return;
      }
      if (passcode !== confirmPasscode) {
        setError('Konfirmasi PIN tidak cocok.');
        return;
      }
    }

    setSubmitting(true);
    try {
      const endpoint = needsSetup ? '/api/auth/setup' : '/api/auth/login';
      const cleanName = label.trim();
      const payload = needsSetup
        ? { passcode: passcode.trim(), label: cleanName || 'Pengendali Utama' }
        : {
            passcode: passcode.trim(),
            label: cleanName || 'Konsol Web',
            ...(cleanName ? { username: cleanName } : {}),
          };
      const res = await fetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || 'Autentikasi gagal');
        return;
      }
      onAuthenticated(data.token);
    } catch {
      setError('Tidak dapat terhubung ke server backend NEXUS REMOTE.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen nexus-canvas flex items-center justify-center p-6">
      <div className="w-full max-w-md glass-panel rounded-2xl p-8">
        <div className="flex items-center gap-3 mb-6">
          <div className="w-11 h-11 rounded-xl bg-gradient-to-br from-blue-500/30 via-cyan-500/25 to-violet-500/30 border border-white/15 flex items-center justify-center">
            <Shield className="w-5 h-5 text-cyan-300" />
          </div>
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-white">NEXUS REMOTE</h1>
            <p className="text-xs text-slate-400">
              {needsSetup ? 'Pengaturan Admin & PIN Awal' : 'Masuk Konsol Multi-Pengguna'}
            </p>
          </div>
        </div>

        <p className="text-sm text-slate-300 leading-relaxed mb-6">
          {needsSetup
            ? 'Buat PIN angka pertama (minimal 6 digit) untuk akun Admin utama. Anda dapat menambahkan akun teman dengan PIN masing-masing setelah masuk.'
            : envConfigured
            ? 'Masukkan PIN pribadi Anda (atau isi Nama + PIN) untuk membuka konsol kendali jarak jauh.'
            : 'Masukkan PIN pribadi Anda untuk membuka kendali perangkat dan telemetri real-time.'}
        </p>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label htmlFor="controller-label" className="block text-xs font-medium text-slate-300 mb-1.5">
              {needsSetup ? 'Nama Admin Utama' : 'Nama Pengguna (opsional)'}
            </label>
            <input
              id="controller-label"
              type="text"
              value={label}
              onChange={(e) => setLabel(e.target.value)}
              placeholder={needsSetup ? 'Pengendali Utama' : 'Kosongkan jika masuk dengan PIN saja'}
              className="w-full px-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-sm text-white placeholder:text-slate-500 focus:outline-none focus:border-cyan-400/60"
            />
          </div>

          <div>
            <label htmlFor="controller-passcode" className="block text-xs font-medium text-slate-300 mb-1.5">
              {needsSetup ? 'Buat PIN Angka (6–12 digit)' : 'PIN Pribadi'}
            </label>
            <div className="relative">
              <KeyRound className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                id="controller-passcode"
                type="password"
                inputMode="numeric"
                value={passcode}
                onChange={(e) => setPasscode(e.target.value)}
                placeholder="Minimal 6 digit angka"
                required
                className="w-full pl-10 pr-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-sm text-white placeholder:text-slate-500 focus:outline-none focus:border-cyan-400/60"
              />
            </div>
          </div>

          {needsSetup && (
            <div>
              <label htmlFor="controller-passcode-confirm" className="block text-xs font-medium text-slate-300 mb-1.5">
                Konfirmasi PIN
              </label>
              <div className="relative">
                <Lock className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
                <input
                  id="controller-passcode-confirm"
                  type="password"
                  inputMode="numeric"
                  value={confirmPasscode}
                  onChange={(e) => setConfirmPasscode(e.target.value)}
                  placeholder="Masukkan ulang PIN"
                  required
                  className="w-full pl-10 pr-3.5 py-2.5 rounded-xl bg-slate-950/60 border border-white/12 text-sm text-white placeholder:text-slate-500 focus:outline-none focus:border-cyan-400/60"
                />
              </div>
            </div>
          )}

          {error && (
            <div role="alert" className="px-3.5 py-2.5 rounded-xl bg-red-500/10 border border-red-400/30 text-xs text-red-200">
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="w-full py-2.5 px-4 rounded-xl bg-gradient-to-r from-blue-600 via-cyan-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-sm font-medium text-white flex items-center justify-center gap-2 transition-all disabled:opacity-50 cursor-pointer"
          >
            <span>{submitting ? 'Memverifikasi...' : needsSetup ? 'Simpan PIN & Masuk' : 'Buka Konsol'}</span>
            <ArrowRight className="w-4 h-4" />
          </button>
        </form>

        <div className="mt-6 pt-5 border-t border-white/10 flex items-center justify-between gap-4">
          <span className="text-xs text-slate-400">Menghubungkan HP target?</span>
          <button
            type="button"
            onClick={onSwitchToAgent}
            className="inline-flex items-center gap-1.5 text-xs font-medium text-cyan-300 hover:text-cyan-200 transition-colors cursor-pointer whitespace-nowrap"
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>Buka Mode Agen</span>
          </button>
        </div>
      </div>
    </div>
  );
};
