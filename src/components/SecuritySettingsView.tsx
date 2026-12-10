import React, { useState } from 'react';
import { KeyRound, PowerOff, ShieldAlert, ShieldCheck, Trash2, Wifi } from 'lucide-react';
import type { ActiveSessionInfo, AuditLogEntry, DeviceTelemetry } from '../types/nexus';

interface SecuritySettingsViewProps {
  token: string;
  devices: DeviceTelemetry[];
  selectedDevice: DeviceTelemetry | null;
  sessions: ActiveSessionInfo[];
  auditLogs: AuditLogEntry[];
  onRefreshAll: () => void;
  onDeviceUpdated: (device: DeviceTelemetry) => void;
}

export const SecuritySettingsView: React.FC<SecuritySettingsViewProps> = ({
  token,
  devices,
  selectedDevice,
  sessions,
  auditLogs,
  onRefreshAll,
  onDeviceUpdated,
}) => {
  const [newPin, setNewPin] = useState('');
  const [pinMsg, setPinMsg] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);
  const [savingPin, setSavingPin] = useState(false);
  const [disconnecting, setDisconnecting] = useState(false);

  const handleUpdateEmergencyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedDevice) return;
    setPinMsg(null);
    if (!/^\d{6,8}$/.test(newPin.trim())) {
      setPinMsg({ type: 'err', text: 'Owner Emergency PIN must be 6 to 8 numeric digits.' });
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
        setPinMsg({ type: 'err', text: data.error || 'Failed to update PIN' });
        return;
      }
      onDeviceUpdated(data.device);
      setNewPin('');
      setPinMsg({ type: 'ok', text: 'Emergency PIN hashed with scrypt and synced to Agent.' });
    } catch {
      setPinMsg({ type: 'err', text: 'Network error saving PIN.' });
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

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Owner Emergency PIN Config */}
        <div className="lg:col-span-6 glass-panel rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-3">
            <KeyRound className="w-5 h-5 text-cyan-300" />
            <div>
              <h3 className="text-sm font-semibold text-white">Owner Emergency PIN</h3>
              <p className="text-xs text-slate-400">
                Allows the target phone owner to unlock locked apps offline (rate-limited to 5 attempts). Never grants controller access.
              </p>
            </div>
          </div>

          {selectedDevice ? (
            <form onSubmit={handleUpdateEmergencyPin} className="space-y-3 pt-1">
              <div className="text-xs text-slate-300">
                Target device: <span className="font-medium text-white">{selectedDevice.name}</span> ·{' '}
                {selectedDevice.emergencyPinConfigured ? 'PIN Configured' : 'PIN Not Configured'}
              </div>
              <div className="flex flex-col sm:flex-row gap-2.5">
                <input
                  type="password"
                  inputMode="numeric"
                  maxLength={8}
                  value={newPin}
                  onChange={(e) => setNewPin(e.target.value.replace(/\D/g, ''))}
                  placeholder="Enter new 6-8 digit PIN"
                  className="flex-1 px-3.5 py-2 rounded-xl bg-slate-950/60 border border-white/12 text-xs font-mono text-white focus:outline-none focus:border-cyan-400/60"
                />
                <button
                  type="submit"
                  disabled={savingPin}
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 text-xs font-medium text-white cursor-pointer disabled:opacity-50 whitespace-nowrap"
                >
                  {savingPin ? 'Saving...' : 'Save & Sync PIN'}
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
            <div className="text-xs text-slate-400">Select a paired device to manage its Emergency PIN.</div>
          )}
        </div>

        {/* Emergency Disconnect & Device Revocation */}
        <div className="lg:col-span-6 glass-panel rounded-2xl p-6 space-y-4">
          <div className="flex items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <ShieldAlert className="w-5 h-5 text-rose-300" />
              <div>
                <h3 className="text-sm font-semibold text-white">Emergency Disconnect & Revocation</h3>
                <p className="text-xs text-slate-400">
                  Immediately close active WebSocket links or permanently revoke device tokens.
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
              <span>Emergency Disconnect</span>
            </button>
          </div>

          {devices.length === 0 ? (
            <div className="text-xs text-slate-400 pt-2">No active paired devices to revoke.</div>
          ) : (
            <div className="divide-y divide-white/8">
              {devices.map((d) => (
                <div key={d.id} className="py-2.5 flex items-center justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <div className="text-white font-medium truncate">{d.name}</div>
                    <div className="text-slate-400 truncate">
                      {d.model} · {d.online ? 'Online' : 'Offline'}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleRevokeDevice(d.id)}
                    className="px-3 py-1.5 rounded-lg glass-interactive text-xs text-rose-200 hover:text-white inline-flex items-center gap-1 cursor-pointer shrink-0"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Revoke</span>
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Session Management */}
      <div className="glass-panel rounded-2xl p-6 space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Wifi className="w-4 h-4 text-cyan-300" />
            <h3 className="text-sm font-semibold text-white">Session Management</h3>
          </div>
          <button
            type="button"
            onClick={onRefreshAll}
            className="text-xs text-cyan-300 hover:text-cyan-200 cursor-pointer"
          >
            Refresh
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs tabular-nums">
            <thead>
              <tr className="border-b border-white/10 text-slate-400">
                <th className="py-2.5 pr-4 font-medium">Role</th>
                <th className="py-2.5 pr-4 font-medium">Identity</th>
                <th className="py-2.5 pr-4 font-medium">Last Active</th>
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
                      <span className="text-rose-300">Revoked</span>
                    ) : s.activeWs ? (
                      <span className="text-emerald-300">Connected (WS)</span>
                    ) : (
                      <span className="text-slate-400">Idle</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Security Audit Logs */}
      <div className="glass-panel rounded-2xl p-6 space-y-4">
        <div className="flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 text-cyan-300" />
          <h3 className="text-sm font-semibold text-white">Security Audit Logs</h3>
        </div>

        {auditLogs.length === 0 ? (
          <div className="text-xs text-slate-400">No audit events recorded yet.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs tabular-nums">
              <thead>
                <tr className="border-b border-white/10 text-slate-400">
                  <th className="py-2.5 pr-4 font-medium">Timestamp</th>
                  <th className="py-2.5 pr-4 font-medium">Actor</th>
                  <th className="py-2.5 pr-4 font-medium">Action</th>
                  <th className="py-2.5 pr-4 font-medium">Details</th>
                  <th className="py-2.5 font-medium text-right">Result</th>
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
                            : log.status === 'blocked'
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
