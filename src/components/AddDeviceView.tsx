import React, { useState } from 'react';
import { Check, Copy, ExternalLink, QrCode, RefreshCw, ShieldCheck, Smartphone, X } from 'lucide-react';
import type { PairingSession } from '../types/nexus';
import { LiveAgentClient } from './LiveAgentClient';

interface AddDeviceViewProps {
  token: string;
  activePairing: PairingSession | null;
  pendingPairings: PairingSession[];
  onPairingCreated: (pairing: PairingSession) => void;
  onPairingHandled: (pairingId: string) => void;
}

export const AddDeviceView: React.FC<AddDeviceViewProps> = ({
  token,
  activePairing,
  pendingPairings,
  onPairingCreated,
  onPairingHandled,
}) => {
  const [generating, setGenerating] = useState(false);
  const [copiedPin, setCopiedPin] = useState(false);
  const [showInlineAgent, setShowInlineAgent] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleGeneratePairing = async () => {
    setGenerating(true);
    setError(null);
    try {
      const res = await fetch('/api/pairing/create', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || 'Failed to generate pairing code');
        return;
      }
      onPairingCreated(data.pairing);
    } catch {
      setError('Unable to contact backend server.');
    } finally {
      setGenerating(false);
    }
  };

  const handleApprove = async (pairingId: string) => {
    setError(null);
    try {
      const res = await fetch('/api/pairing/approve', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ pairingId }),
      });
      if (res.ok) {
        onPairingHandled(pairingId);
      } else {
        const data = await res.json();
        setError(data.error || 'Failed to approve pairing');
      }
    } catch {
      setError('Network error during approval.');
    }
  };

  const handleReject = async (pairingId: string) => {
    try {
      await fetch('/api/pairing/reject', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ pairingId }),
      });
      onPairingHandled(pairingId);
    } catch {
      // ignore
    }
  };

  const copyPin = () => {
    if (!activePairing) return;
    navigator.clipboard.writeText(activePairing.pin);
    setCopiedPin(true);
    setTimeout(() => setCopiedPin(false), 1800);
  };

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Left: QR Code & Pairing PIN Generator */}
        <div className="lg:col-span-7 glass-panel rounded-2xl p-6 space-y-6">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              <h2 className="text-lg font-semibold text-white">Pair New Target Device</h2>
              <p className="text-xs text-slate-400 mt-1">
                Scan the QR code or enter the 6-digit PIN in NEXUS AGENT (Android APK or Live Web Agent).
              </p>
            </div>
            <button
              type="button"
              onClick={handleGeneratePairing}
              disabled={generating}
              className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 hover:from-blue-500 hover:to-cyan-500 text-xs font-medium text-white inline-flex items-center gap-2 cursor-pointer whitespace-nowrap shrink-0 disabled:opacity-50"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${generating ? 'animate-spin' : ''}`} />
              <span>{activePairing ? 'Regenerate Code' : 'Generate Pairing Code'}</span>
            </button>
          </div>

          {error && (
            <div className="px-3.5 py-2.5 rounded-xl bg-red-500/10 border border-red-400/30 text-xs text-red-200">
              {error}
            </div>
          )}

          {activePairing ? (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-6 items-center pt-2">
              <div className="p-4 rounded-2xl bg-slate-950/60 border border-white/10 flex flex-col items-center justify-center">
                <img
                  src={activePairing.qrDataUrl}
                  alt="NEXUS REMOTE Pairing QR Code"
                  referrerPolicy="no-referrer"
                  className="w-48 h-48 rounded-xl"
                />
                <span className="text-[11px] text-slate-400 mt-2.5">
                  Expires {new Date(activePairing.expiresAt).toLocaleTimeString()}
                </span>
              </div>

              <div className="space-y-4">
                <div>
                  <div className="text-xs text-slate-400">6-Digit Pairing PIN</div>
                  <div className="flex items-center gap-3 mt-1.5">
                    <span className="text-3xl font-mono font-semibold tracking-widest text-cyan-200 tabular-nums">
                      {activePairing.pin}
                    </span>
                    <button
                      type="button"
                      onClick={copyPin}
                      className="p-2 rounded-lg glass-interactive text-slate-300 hover:text-white cursor-pointer"
                      aria-label="Copy pairing PIN"
                    >
                      {copiedPin ? <Check className="w-4 h-4 text-emerald-300" /> : <Copy className="w-4 h-4" />}
                    </button>
                  </div>
                </div>

                <div className="space-y-2 text-xs text-slate-300 leading-relaxed">
                  <div>1. Open NEXUS AGENT on the target Android phone or test client.</div>
                  <div>2. Scan the QR code or enter PIN <span className="font-mono text-white">{activePairing.pin}</span>.</div>
                  <div>3. Confirm the incoming approval request on the right panel.</div>
                </div>

                <div className="flex flex-wrap items-center gap-2.5 pt-2">
                  <button
                    type="button"
                    onClick={() => setShowInlineAgent((v) => !v)}
                    className="px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-cyan-200 inline-flex items-center gap-1.5 cursor-pointer"
                  >
                    <Smartphone className="w-3.5 h-3.5" />
                    <span>{showInlineAgent ? 'Hide Live Agent Panel' : 'Test with Live Agent Here'}</span>
                  </button>
                  <a
                    href={`?mode=agent&pin=${activePairing.pin}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-1.5"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    <span>Open Agent Tab</span>
                  </a>
                </div>
              </div>
            </div>
          ) : (
            <div className="py-12 text-center space-y-3 border border-dashed border-white/12 rounded-2xl">
              <QrCode className="w-10 h-10 text-slate-400 mx-auto" />
              <div className="text-sm font-medium text-white">No Active Pairing Session</div>
              <p className="text-xs text-slate-400 max-w-sm mx-auto">
                Click Generate Pairing Code to issue a single-use cryptographic QR payload and 6-digit PIN.
              </p>
            </div>
          )}
        </div>

        {/* Right: Incoming Pairing Approval Queue */}
        <div className="lg:col-span-5 glass-panel rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-cyan-300" />
            <h3 className="text-sm font-semibold text-white">Pairing Approval Queue</h3>
          </div>

          {pendingPairings.length === 0 ? (
            <div className="py-10 text-center text-xs text-slate-400">
              Waiting for a target device to submit a pairing PIN or QR scan.
            </div>
          ) : (
            <div className="space-y-3">
              {pendingPairings.map((item) => (
                <div
                  key={item.id}
                  className="glass-surface rounded-xl p-4 space-y-3 border border-cyan-400/25"
                >
                  <div className="flex items-start justify-between gap-3">
                    <div>
                      <div className="text-sm font-semibold text-white">
                        {item.deviceName || 'Android Target'}
                      </div>
                      <div className="text-xs text-slate-400 mt-0.5">
                        {item.model} · Android {item.androidVersion} ·{' '}
                        {item.connectionType === 'wifi-local' ? 'Wi-Fi Local' : 'Internet'}
                      </div>
                    </div>
                    <span className="font-mono text-xs text-cyan-300 tabular-nums">
                      PIN {item.pin}
                    </span>
                  </div>

                  <div className="flex items-center gap-2 pt-1">
                    <button
                      type="button"
                      onClick={() => handleApprove(item.id)}
                      className="flex-1 py-2 px-3 rounded-xl bg-emerald-600/90 hover:bg-emerald-500 text-xs font-medium text-white inline-flex items-center justify-center gap-1.5 cursor-pointer"
                    >
                      <Check className="w-3.5 h-3.5" />
                      <span>Approve Pairing</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => handleReject(item.id)}
                      className="py-2 px-3 rounded-xl glass-interactive text-xs font-medium text-rose-200 inline-flex items-center justify-center gap-1 cursor-pointer"
                    >
                      <X className="w-3.5 h-3.5" />
                      <span>Reject</span>
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Optional Embedded Live WebSocket Agent Sandbox for instant real 2-client testing */}
      {showInlineAgent && (
        <div className="glass-panel rounded-2xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-semibold text-white">Live Target Agent Session</h3>
              <p className="text-xs text-slate-400">
                Real WebSocket client connected to port 3000. Pair using the PIN above and test remote lock/unlock & hardware controls immediately.
              </p>
            </div>
            <button
              type="button"
              onClick={() => setShowInlineAgent(false)}
              className="px-3 py-1.5 rounded-lg glass-interactive text-xs text-slate-300 cursor-pointer"
            >
              Close Panel
            </button>
          </div>
          <LiveAgentClient initialPin={activePairing?.pin || ''} compact />
        </div>
      )}
    </div>
  );
};
