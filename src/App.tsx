import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  FolderCode,
  LayoutDashboard,
  Lock,
  LogOut,
  Menu,
  Plus,
  Settings,
  Shield,
  Sliders,
  Smartphone,
  Wifi,
  WifiOff,
  X,
} from 'lucide-react';
import { AuthGate } from './components/AuthGate';
import { LiveAgentClient } from './components/LiveAgentClient';
import { DashboardView } from './components/DashboardView';
import { AddDeviceView } from './components/AddDeviceView';
import { AppManagerView } from './components/AppManagerView';
import { RemoteControlView } from './components/RemoteControlView';
import { SecuritySettingsView } from './components/SecuritySettingsView';
import { ProjectBlueprintView } from './components/ProjectBlueprintView';
import type {
  ActiveSessionInfo,
  AuditLogEntry,
  DeviceTelemetry,
  PairingSession,
} from './types/nexus';

type ActiveTab =
  | 'dashboard'
  | 'add-device'
  | 'app-locker'
  | 'remote-control'
  | 'settings'
  | 'blueprint';

export default function App() {
  const initialParams = new URLSearchParams(window.location.search);
  const [mode, setMode] = useState<'controller' | 'agent'>(
    initialParams.get('mode') === 'agent' ? 'agent' : 'controller'
  );
  const initialAgentPin = initialParams.get('pin') || '';

  const [authLoading, setAuthLoading] = useState(true);
  const [needsSetup, setNeedsSetup] = useState(false);
  const [envConfigured, setEnvConfigured] = useState(false);
  // Bearer token kept strictly in React memory (never persisted in localStorage/sessionStorage)
  const [token, setToken] = useState<string | null>(null);

  const [activeTab, setActiveTab] = useState<ActiveTab>('dashboard');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [devices, setDevices] = useState<DeviceTelemetry[]>([]);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string | null>(null);
  const [activePairing, setActivePairing] = useState<PairingSession | null>(null);
  const [pendingPairings, setPendingPairings] = useState<PairingSession[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [sessions, setSessions] = useState<ActiveSessionInfo[]>([]);
  const [wsOnline, setWsOnline] = useState(false);

  const wsRef = useRef<WebSocket | null>(null);

  const checkAuthStatus = useCallback(async () => {
    try {
      const res = await fetch('/api/auth/status');
      const data = await res.json();
      setNeedsSetup(Boolean(data.needsSetup));
      setEnvConfigured(Boolean(data.envConfigured));
    } catch {
      // ignore initial check error
    } finally {
      setAuthLoading(false);
    }
  }, []);

  useEffect(() => {
    checkAuthStatus();
  }, [checkAuthStatus]);

  const fetchAllData = useCallback(async (authToken: string) => {
    const headers = { Authorization: `Bearer ${authToken}` };
    try {
      const [devRes, pairRes, logRes, sessRes] = await Promise.all([
        fetch('/api/devices', { headers }),
        fetch('/api/pairing/pending', { headers }),
        fetch('/api/audit-logs', { headers }),
        fetch('/api/sessions', { headers }),
      ]);
      if (devRes.status === 401) {
        setToken(null);
        return;
      }
      const [devData, pairData, logData, sessData] = await Promise.all([
        devRes.json(),
        pairRes.json(),
        logRes.json(),
        sessRes.json(),
      ]);
      if (Array.isArray(devData.devices)) {
        setDevices(devData.devices);
        setSelectedDeviceId((prev) =>
          prev && devData.devices.some((d: DeviceTelemetry) => d.id === prev)
            ? prev
            : devData.devices[0]?.id || null
        );
      }
      if (Array.isArray(pairData.pairings)) {
        setPendingPairings(
          pairData.pairings.filter((p: PairingSession) => p.status === 'pending_approval')
        );
      }
      if (Array.isArray(logData.logs)) setAuditLogs(logData.logs);
      if (Array.isArray(sessData.sessions)) setSessions(sessData.sessions);
    } catch {
      // ignore fetch error
    }
  }, []);

  useEffect(() => {
    if (!token || mode !== 'controller') return;
    fetchAllData(token);

    let cancelled = false;
    let reconnectTimer: number | null = null;

    const connectControllerWs = () => {
      if (cancelled) return;
      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const ws = new WebSocket(`${proto}//${window.location.host}/ws?role=controller&token=${encodeURIComponent(token)}`);
      wsRef.current = ws;

      ws.onopen = () => {
        setWsOnline(true);
      };

      ws.onmessage = (evt) => {
        try {
          const msg = JSON.parse(evt.data);
          if (msg.type === 'init' && Array.isArray(msg.devices)) {
            setDevices(msg.devices);
            setSelectedDeviceId((prev) =>
              prev && msg.devices.some((d: DeviceTelemetry) => d.id === prev)
                ? prev
                : msg.devices[0]?.id || null
            );
          } else if (msg.type === 'device:paired' && msg.device) {
            setDevices((prev) => {
              if (prev.some((d) => d.id === msg.device.id)) return prev;
              return [msg.device, ...prev];
            });
            setSelectedDeviceId(msg.device.id);
          } else if (msg.type === 'device:updated' && msg.device) {
            setDevices((prev) =>
              prev.map((d) => (d.id === msg.device.id ? msg.device : d))
            );
          } else if (msg.type === 'device:revoked') {
            setDevices((prev) => prev.filter((d) => d.id !== msg.deviceId));
          } else if (msg.type === 'devices:all_offline') {
            setDevices((prev) => prev.map((d) => ({ ...d, online: false })));
          } else if (msg.type === 'pairing:pending_approval' && msg.pairing) {
            setPendingPairings((prev) => {
              if (prev.some((p) => p.id === msg.pairing.id)) return prev;
              return [msg.pairing, ...prev];
            });
          } else if (msg.type === 'audit:new' && msg.entry) {
            setAuditLogs((prev) => [msg.entry, ...prev].slice(0, 300));
          }
        } catch {
          // ignore malformed frames
        }
      };

      ws.onclose = () => {
        setWsOnline(false);
        if (!cancelled) {
          reconnectTimer = window.setTimeout(connectControllerWs, 2500);
        }
      };
    };

    connectControllerWs();

    const pingTimer = window.setInterval(() => {
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(JSON.stringify({ type: 'ping' }));
      }
    }, 15000);

    return () => {
      cancelled = true;
      window.clearInterval(pingTimer);
      if (reconnectTimer) window.clearTimeout(reconnectTimer);
      wsRef.current?.close();
    };
  }, [token, mode, fetchAllData]);

  const handleLogout = async () => {
    if (token) {
      await fetch('/api/auth/logout', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      }).catch(() => {});
    }
    wsRef.current?.close();
    setToken(null);
    setWsOnline(false);
    checkAuthStatus();
  };

  if (mode === 'agent') {
    return (
      <LiveAgentClient
        initialPin={initialAgentPin}
        onExitAgentMode={() => setMode('controller')}
      />
    );
  }

  if (authLoading) {
    return (
      <div className="min-h-screen nexus-canvas flex items-center justify-center text-xs text-slate-400">
        Initializing NEXUS REMOTE...
      </div>
    );
  }

  if (!token) {
    return (
      <AuthGate
        needsSetup={needsSetup}
        envConfigured={envConfigured}
        onAuthenticated={(newToken) => {
          setNeedsSetup(false);
          setToken(newToken);
        }}
        onSwitchToAgent={() => setMode('agent')}
      />
    );
  }

  const selectedDevice = devices.find((d) => d.id === selectedDeviceId) || devices[0] || null;

  const navItems: Array<{
    id: ActiveTab;
    label: string;
    icon: React.ReactNode;
    badge?: number;
  }> = [
    { id: 'dashboard', label: 'Dashboard', icon: <LayoutDashboard className="w-4 h-4" /> },
    {
      id: 'add-device',
      label: 'Device Manager',
      icon: <Plus className="w-4 h-4" />,
      badge: pendingPairings.length > 0 ? pendingPairings.length : undefined,
    },
    { id: 'app-locker', label: 'App Locker', icon: <Lock className="w-4 h-4" /> },
    { id: 'remote-control', label: 'Remote Control', icon: <Sliders className="w-4 h-4" /> },
    { id: 'settings', label: 'Settings', icon: <Settings className="w-4 h-4" /> },
    { id: 'blueprint', label: 'Android & Backend', icon: <FolderCode className="w-4 h-4" /> },
  ];

  const sectionTitles: Record<ActiveTab, string> = {
    dashboard: 'Controller Dashboard',
    'add-device': 'Device Manager & Pairing',
    'app-locker': 'Remote App Locker',
    'remote-control': 'Remote Device Control',
    settings: 'Settings & Security Logs',
    blueprint: 'Full Project Source & APK Build',
  };

  return (
    <div className="min-h-screen nexus-canvas flex text-slate-100">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex lg:w-64 lg:flex-col lg:fixed lg:inset-y-0 border-r border-white/10 bg-slate-950/45 backdrop-blur-2xl z-30">
        <div className="px-6 py-5 border-b border-white/10 flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-blue-500/35 via-cyan-500/25 to-violet-500/35 border border-white/15 flex items-center justify-center shrink-0">
            <Shield className="w-4 h-4 text-cyan-300" />
          </div>
          <span className="font-display text-base font-semibold tracking-tight text-white whitespace-nowrap">
            NEXUS REMOTE
          </span>
        </div>

        <nav className="flex-1 px-3 py-5 space-y-1">
          {navItems.map((item) => {
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveTab(item.id)}
                className={`w-full px-3.5 py-2.5 rounded-xl text-xs font-medium flex items-center justify-between gap-2 transition-colors cursor-pointer ${
                  active
                    ? 'bg-gradient-to-r from-blue-600/35 to-cyan-600/25 text-white border border-cyan-400/30'
                    : 'text-slate-300 hover:text-white hover:bg-white/[0.04] border border-transparent'
                }`}
              >
                <span className="flex items-center gap-2.5 whitespace-nowrap">
                  {item.icon}
                  <span>{item.label}</span>
                </span>
                {item.badge !== undefined && (
                  <span className="font-mono text-[11px] text-cyan-300 tabular-nums">
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        <div className="p-4 border-t border-white/10 space-y-2.5">
          <button
            type="button"
            onClick={() => setMode('agent')}
            className="w-full px-3.5 py-2 rounded-xl glass-interactive text-xs font-medium text-cyan-200 flex items-center justify-center gap-2 cursor-pointer"
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>Switch to Agent Mode</span>
          </button>

          <button
            type="button"
            onClick={handleLogout}
            className="w-full px-3.5 py-2 rounded-xl text-xs text-slate-400 hover:text-white hover:bg-white/5 flex items-center justify-center gap-2 cursor-pointer"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span>Lock Console</span>
          </button>
        </div>
      </aside>

      {/* Mobile Navigation Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 lg:hidden flex">
          <div
            className="fixed inset-0 bg-black/60 backdrop-blur-sm"
            onClick={() => setMobileMenuOpen(false)}
          />
          <div className="relative w-64 max-w-[80vw] bg-slate-950/95 border-r border-white/12 p-4 flex flex-col z-10">
            <div className="flex items-center justify-between pb-4 border-b border-white/10">
              <span className="font-display text-sm font-semibold text-white">NEXUS REMOTE</span>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                className="p-1.5 rounded-lg text-slate-400 hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <nav className="flex-1 py-4 space-y-1">
              {navItems.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setActiveTab(item.id);
                    setMobileMenuOpen(false);
                  }}
                  className={`w-full px-3 py-2.5 rounded-xl text-xs font-medium flex items-center gap-2.5 cursor-pointer ${
                    activeTab === item.id
                      ? 'bg-cyan-500/20 text-white'
                      : 'text-slate-300 hover:text-white'
                  }`}
                >
                  {item.icon}
                  <span>{item.label}</span>
                </button>
              ))}
            </nav>
            <button
              type="button"
              onClick={handleLogout}
              className="px-3 py-2 rounded-xl text-xs text-slate-300 hover:text-white flex items-center gap-2 cursor-pointer"
            >
              <LogOut className="w-3.5 h-3.5" />
              <span>Lock Console</span>
            </button>
          </div>
        </div>
      )}

      {/* Main Content Area */}
      <div className="flex-1 lg:pl-64 flex flex-col min-w-0">
        <header className="sticky top-0 z-20 px-4 sm:px-8 py-3.5 border-b border-white/10 bg-slate-950/45 backdrop-blur-xl flex items-center justify-between gap-4">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              className="lg:hidden p-2 rounded-lg glass-interactive text-slate-300 cursor-pointer"
              aria-label="Open navigation"
            >
              <Menu className="w-4 h-4" />
            </button>
            <h1 className="text-sm sm:text-base font-semibold text-white truncate">
              {sectionTitles[activeTab]}
            </h1>
          </div>

          <div className="flex items-center gap-3 shrink-0">
            {devices.length > 0 && (
              <select
                value={selectedDevice?.id || ''}
                onChange={(e) => setSelectedDeviceId(e.target.value)}
                aria-label="Select target device"
                className="px-3 py-1.5 rounded-xl bg-slate-900/80 border border-white/12 text-xs text-white focus:outline-none focus:border-cyan-400/60 max-w-[180px]"
              >
                {devices.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name} ({d.online ? 'Online' : 'Offline'})
                  </option>
                ))}
              </select>
            )}

            <div className="hidden sm:flex items-center gap-1.5 text-xs whitespace-nowrap">
              {wsOnline ? (
                <>
                  <Wifi className="w-3.5 h-3.5 text-emerald-400" />
                  <span className="text-emerald-300">Relay Connected</span>
                </>
              ) : (
                <>
                  <WifiOff className="w-3.5 h-3.5 text-amber-400" />
                  <span className="text-amber-200">Reconnecting</span>
                </>
              )}
            </div>
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-8 max-w-7xl w-full mx-auto">
          {activeTab === 'dashboard' && (
            <DashboardView
              devices={devices}
              selectedDeviceId={selectedDevice?.id || null}
              onSelectDevice={setSelectedDeviceId}
              onNavigate={setActiveTab}
              recentLogs={auditLogs}
            />
          )}
          {activeTab === 'add-device' && (
            <AddDeviceView
              token={token}
              activePairing={activePairing}
              pendingPairings={pendingPairings}
              onPairingCreated={setActivePairing}
              onPairingHandled={(pairingId) => {
                setPendingPairings((prev) => prev.filter((p) => p.id !== pairingId));
                if (activePairing?.id === pairingId) setActivePairing(null);
                fetchAllData(token);
              }}
            />
          )}
          {activeTab === 'app-locker' && (
            <AppManagerView
              token={token}
              device={selectedDevice}
              auditLogs={auditLogs}
              onDeviceUpdated={(updated) =>
                setDevices((prev) => prev.map((d) => (d.id === updated.id ? updated : d)))
              }
            />
          )}
          {activeTab === 'remote-control' && (
            <RemoteControlView
              token={token}
              device={selectedDevice}
              onDeviceUpdated={(updated) =>
                setDevices((prev) => prev.map((d) => (d.id === updated.id ? updated : d)))
              }
            />
          )}
          {activeTab === 'settings' && (
            <SecuritySettingsView
              token={token}
              devices={devices}
              selectedDevice={selectedDevice}
              sessions={sessions}
              auditLogs={auditLogs}
              onRefreshAll={() => fetchAllData(token)}
              onDeviceUpdated={(updated) =>
                setDevices((prev) => prev.map((d) => (d.id === updated.id ? updated : d)))
              }
            />
          )}
          {activeTab === 'blueprint' && <ProjectBlueprintView token={token} />}
        </main>
      </div>
    </div>
  );
}
