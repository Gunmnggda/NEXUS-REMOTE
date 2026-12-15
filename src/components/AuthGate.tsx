import React, { useState } from 'react';
import { ArrowRight, KeyRound, Lock, ShieldCheck } from 'lucide-react';

interface AuthGateProps {
  onAuthenticated: (token: string) => void;
}

export const AuthGate: React.FC<AuthGateProps> = ({ onAuthenticated }) => {
  const [pin, setPin] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    const cleanPin = pin.replace(/\D/g, '').trim();
    if (cleanPin.length !== 6) {
      setError('Masukkan tepat 6 digit PIN verifikasi Admin.');
      return;
    }

    setSubmitting(true);
    try {
      const res = await fetch('/api/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          passcode: cleanPin,
          clientType: 'web',
          label: 'Admin Web',
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || 'PIN verifikasi salah.');
        return;
      }
      onAuthenticated(data.token);
    } catch {
      setError('Tidak dapat terhubung ke server backend.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen nexus-canvas flex items-center justify-center p-4 sm:p-6 relative overflow-hidden">
      <div className="pointer-events-none fixed inset-0 overflow-hidden z-0" aria-hidden="true">
        <div className="nexus-orb absolute top-1/4 left-1/4 w-[380px] h-[380px] rounded-full bg-cyan-400/26 blur-[110px]" />
        <div className="nexus-orb-slow bottom-1/4 right-1/4 absolute w-[360px] h-[360px] rounded-full bg-sky-500/24 blur-[120px]" />
      </div>

      <div className="w-full max-w-md glass-panel rounded-[28px] p-5 sm:p-8 relative z-10">
        <div className="flex items-center gap-3.5 mb-6">
          <div className="w-12 h-12 rounded-2xl bg-gradient-to-br from-cyan-400/35 via-blue-500/25 to-indigo-500/35 border border-white/25 shadow-[inset_0_1px_0_rgba(255,255,255,0.45)] flex items-center justify-center shrink-0">
            <Lock className="w-5 h-5 text-cyan-200" />
          </div>
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-white">NEXUS REMOTE</h1>
            <p className="text-xs text-slate-300/85">Verifikasi Akses Admin Backend</p>
          </div>
        </div>

        <p className="text-sm text-slate-200/90 leading-relaxed mb-6">
          Halaman ini dikhususkan untuk pemilik dan admin sistem. Masukkan PIN verifikasi 6 digit untuk membuka konsol pengelolaan.
        </p>

        <form onSubmit={handleSubmit} className="space-y-4" autoComplete="off">
          <div>
            <label htmlFor="admin-pin-verify" className="block text-xs font-medium text-slate-200 mb-2">
              PIN Verifikasi 6 Digit
            </label>
            <div className="relative">
              <KeyRound className="w-4 h-4 text-cyan-300/80 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                id="admin-pin-verify"
                type="password"
                inputMode="numeric"
                pattern="\d{6}"
                maxLength={6}
                autoFocus
                autoComplete="one-time-code"
                value={pin}
                onChange={(e) => {
                  setError(null);
                  setPin(e.target.value.replace(/\D/g, '').slice(0, 6));
                }}
                placeholder="••••••"
                required
                className="w-full pl-10 pr-4 py-3 rounded-2xl glass-input text-base font-mono tracking-[0.45em] text-center text-white placeholder:text-slate-500 placeholder:tracking-[0.45em] tabular-nums"
              />
            </div>
            <div className="mt-2.5 flex items-center justify-between text-[11px] text-slate-300/85 tabular-nums">
              <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                <ShieldCheck className="w-3.5 h-3.5 text-cyan-300" />
                <span>Proteksi akses admin aktif</span>
              </span>
              <span>{pin.length}/6 digit</span>
            </div>
          </div>

          {error && (
            <div role="alert" className="px-3.5 py-2.5 rounded-2xl bg-rose-500/15 border border-rose-300/35 text-xs text-rose-100">
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting || pin.length !== 6}
            className="w-full py-3 px-4 rounded-full bg-gradient-to-r from-cyan-500/90 via-blue-500/90 to-indigo-500/90 hover:from-cyan-400 hover:to-indigo-400 border border-white/30 shadow-[0_12px_28px_-10px_rgba(34,211,238,0.5),inset_0_1px_0_rgba(255,255,255,0.45)] text-sm font-medium text-white flex items-center justify-center gap-2 transition-all disabled:opacity-50 cursor-pointer whitespace-nowrap"
          >
            <span>{submitting ? 'Memverifikasi PIN...' : 'Verifikasi & Masuk Admin'}</span>
            <ArrowRight className="w-4 h-4" />
          </button>
        </form>
      </div>
    </div>
  );
};
