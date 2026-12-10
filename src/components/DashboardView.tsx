import React from 'react';
import {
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

interface DashboardViewProps {
  devices: DeviceTelemetry[];
  selectedDeviceId: string | null;
  onSelectDevice: (id: string) => void;
  onNavigate: (tab: 'dashboard' | 'add-device' | 'app-locker' | 'remote-control' | 'settings' | 'blueprint') => void;
  recentLogs: AuditLogEntry[];
}

export const DashboardView: React.FC<DashboardViewProps> = ({
  devices,
  selectedDeviceId,
  onSelectDevice,
  onNavigate,
  recentLogs,
}) => {
  const onlineCount = devices.filter((d) => d.online).length;
  const totalLockedApps = devices.reduce(
    (sum, d) => sum + d.apps.filter((a) => a.locked).length,
    0
  );

  return (
    <div className="space-y-8">
      {/* Hero Summary Row */}
      <section className="glass-panel rounded-2xl p-6 sm:p-7 flex flex-col lg:flex-row lg:items-center justify-between gap-6">
        <div className="space-y-2 max-w-2xl">
          <h2 className="text-2xl font-semibold tracking-tight text-white text-balance">
            Remote Device Control & App Locker Console
          </h2>
          <p className="text-sm text-slate-300 leading-relaxed">
            Manage paired Android devices over internet or local Wi-Fi, enforce AccessibilityService app locks, and monitor security audit events in real time.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={() => onNavigate('add-device')}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-blue-600 via-cyan-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-xs font-medium text-white inline-flex items-center gap-2 transition-all cursor-pointer whitespace-nowrap shrink-0"
          >
            <Plus className="w-4 h-4" />
            <span>Add Device</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('blueprint')}
            className="px-4 py-2.5 rounded-xl glass-interactive text-xs font-medium text-slate-200 inline-flex items-center gap-2 cursor-pointer whitespace-nowrap shrink-0"
          >
            <FolderCode className="w-4 h-4 text-cyan-300" />
            <span>Android & Backend Code</span>
          </button>
        </div>
      </section>

      {/* Metrics Row (Tabular Numerals, Unboxed Dividers) */}
      <section className="grid grid-cols-2 lg:grid-cols-4 gap-4 tabular-nums">
        <div className="glass-panel rounded-2xl p-5">
          <div className="text-xs text-slate-400">Paired Devices</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{devices.length}</div>
          <div className="text-xs text-slate-400 mt-1">
            {onlineCount} online · {devices.length - onlineCount} offline
          </div>
        </div>
        <div className="glass-panel rounded-2xl p-5">
          <div className="text-xs text-slate-400">Active App Locks</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{totalLockedApps}</div>
          <div className="text-xs text-slate-400 mt-1">Remote + Emergency PIN protected</div>
        </div>
        <div className="glass-panel rounded-2xl p-5">
          <div className="text-xs text-slate-400">Transport Protocol</div>
          <div className="text-2xl font-semibold text-white mt-1.5">WSS Relay</div>
          <div className="text-xs text-slate-400 mt-1">Internet & Local Wi-Fi</div>
        </div>
        <div className="glass-panel rounded-2xl p-5">
          <div className="text-xs text-slate-400">Security Events</div>
          <div className="text-2xl font-semibold text-white mt-1.5">{recentLogs.length}</div>
          <div className="text-xs text-slate-400 mt-1">Logged with actor & timestamp</div>
        </div>
      </section>

      {/* Quick Navigation Actions */}
      <section className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <button
          type="button"
          onClick={() => onNavigate('add-device')}
          className="glass-panel glass-interactive rounded-2xl p-5 text-left cursor-pointer"
        >
          <Plus className="w-5 h-5 text-cyan-300 mb-3" />
          <div className="text-sm font-semibold text-white">Add Device</div>
          <div className="text-xs text-slate-400 mt-1">Generate QR Code & 6-digit pairing PIN</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('app-locker')}
          className="glass-panel glass-interactive rounded-2xl p-5 text-left cursor-pointer"
        >
          <Lock className="w-5 h-5 text-blue-300 mb-3" />
          <div className="text-sm font-semibold text-white">App Locker</div>
          <div className="text-xs text-slate-400 mt-1">Lock, unlock & filter target applications</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('remote-control')}
          className="glass-panel glass-interactive rounded-2xl p-5 text-left cursor-pointer"
        >
          <Sliders className="w-5 h-5 text-violet-300 mb-3" />
          <div className="text-sm font-semibold text-white">Remote Control</div>
          <div className="text-xs text-slate-400 mt-1">Flashlight, volume, power & device info</div>
        </button>

        <button
          type="button"
          onClick={() => onNavigate('settings')}
          className="glass-panel glass-interactive rounded-2xl p-5 text-left cursor-pointer"
        >
          <Settings className="w-5 h-5 text-emerald-300 mb-3" />
          <div className="text-sm font-semibold text-white">Security & Settings</div>
          <div className="text-xs text-slate-400 mt-1">Emergency PIN, sessions & audit logs</div>
        </button>
      </section>

      {/* Connected Devices List */}
      <section className="space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-base font-semibold text-white">Connected Devices</h3>
          <button
            type="button"
            onClick={() => onNavigate('add-device')}
            className="text-xs font-medium text-cyan-300 hover:text-cyan-200 transition-colors cursor-pointer"
          >
            Pair New Device
          </button>
        </div>

        {devices.length === 0 ? (
          <div className="glass-panel rounded-2xl p-10 text-center space-y-3">
            <Smartphone className="w-9 h-9 text-slate-400 mx-auto" />
            <h4 className="text-sm font-semibold text-white">No Paired Devices Yet</h4>
            <p className="text-xs text-slate-400 max-w-md mx-auto leading-relaxed">
              Generate a QR Code and Pairing PIN in Add Device, then connect either an Android device running NEXUS AGENT or the built-in Live Agent client.
            </p>
            <div className="pt-2">
              <button
                type="button"
                onClick={() => onNavigate('add-device')}
                className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 text-xs font-medium text-white cursor-pointer"
              >
                Pair First Device
              </button>
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {devices.map((device) => {
              const isSelected = device.id === selectedDeviceId;
              const lockedCount = device.apps.filter((a) => a.locked).length;
              return (
                <div
                  key={device.id}
                  onClick={() => onSelectDevice(device.id)}
                  className={`glass-panel rounded-2xl p-5 cursor-pointer transition-all ${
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
                          {device.model} · Android {device.androidVersion}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-1.5 text-xs font-medium shrink-0">
                      {device.online ? (
                        <>
                          <Wifi className="w-3.5 h-3.5 text-emerald-400" />
                          <span className="text-emerald-300">Online</span>
                        </>
                      ) : (
                        <>
                          <WifiOff className="w-3.5 h-3.5 text-slate-400" />
                          <span className="text-slate-400">Offline</span>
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
                      <span>{lockedCount} apps locked</span>
                      <span aria-hidden="true" className="text-slate-600">·</span>
                      <span>{device.connectionType === 'wifi-local' ? 'Wi-Fi Local' : 'Internet'}</span>
                    </div>

                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onSelectDevice(device.id);
                          onNavigate('app-locker');
                        }}
                        className="px-3 py-1.5 rounded-lg glass-interactive text-xs font-medium text-white cursor-pointer"
                      >
                        Manage Apps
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
                        Control
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Recent Audit Activity */}
      {recentLogs.length > 0 && (
        <section className="glass-panel rounded-2xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-cyan-300" />
              <h3 className="text-sm font-semibold text-white">Recent Security & Command Activity</h3>
            </div>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="text-xs text-cyan-300 hover:text-cyan-200 cursor-pointer"
            >
              View Full Audit Log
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
                      : log.status === 'blocked'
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
