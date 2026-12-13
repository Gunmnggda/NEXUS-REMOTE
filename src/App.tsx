import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  Download,
  FolderCode,
  LayoutDashboard,
  LogOut,
  Menu,
  Shield,
  Users,
  Wifi,
  WifiOff,
  X,
} from 'lucide-react';
import { GlassThemeProvider } from './context/GlassThemeContext';
import { AuthGate } from './components/AuthGate';
import { AdminOverviewView } from './components/AdminOverviewView';
import { AdminUsersView } from './components/AdminUsersView';
import { AdminAnalyticsView } from './components/AdminAnalyticsView';
import { ProjectBlueprintView } from './components/ProjectBlueprintView';
import type {
  ActiveSessionInfo,
  AuditLogEntry,
  BackendUpdateStatus,
  DeviceTelemetry,
  UserAccountInfo,
} from './types/nexus';

type ActiveTab = 'overview' | 'users' | 'analytics' | 'blueprint';

function AppShell() {
  const [authLoading, setAuthLoading] = useState(true);
  // Bearer token kept strictly in React memory (never persisted in localStorage/sessionStorage)
  const [token, setToken] = useState<string | null>(null);

  const [activeTab, setActiveTab] = useState<ActiveTab>('overview');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [devices, setDevices] = useState<DeviceTelemetry[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [sessions, setSessions] = useState<ActiveSessionInfo[]>([]);
  const [users, setUsers] = useState<UserAccountInfo[]>([]);
  const [backendUpdate, setBackendUpdate] = useState<BackendUpdateStatus | null>(null);
  const [downloadingWispbyte, setDownloadingWispbyte] = useState(false);
  const [wsOnline, setWsOnline] = useState(false);

  const wsRef = useRef<WebSocket | null>(null);

  const checkAuthStatus = useCallback(async () => {
    try {
      await fetch('/api/auth/status');
    } catch {
      // ignore initial check error
    } finally {
      setAuthLoading(false);
    }
  }, []);

  useEffect(() => {
    checkAuthStatus();
  }, [checkAuthStatus]);

  const fetchBackendUpdateStatus = useCallback(async (authToken: string, force = false) => {
    try {
      const res = await fetch(`/api/admin/backend-update-status${force ? '?refresh=1' : ''}`, {
        headers: { Authorization: `Bearer ${authToken}` },
      });
      if (!res.ok) return;
      const data = (await res.json()) as BackendUpdateStatus;
      setBackendUpdate(data);
    } catch {
      // ignore update status error
    }
  }, []);

  const fetchAllData = useCallback(async (authToken: string) => {
    const headers = { Authorization: `Bearer ${authToken}` };
    try {
      const [devRes, logRes, sessRes, usersRes, updateRes] = await Promise.all([
        fetch('/api/devices', { headers }),
        fetch('/api/audit-logs', { headers }),
        fetch('/api/sessions', { headers }),
        fetch('/api/users', { headers }),
        fetch('/api/admin/backend-update-status', { headers }),
      ]);
      if (devRes.status === 401) {
        setToken(null);
        return;
      }
      const [devData, logData, sessData, usersData, updateData] = await Promise.all([
        devRes.json(),
        logRes.json(),
        sessRes.json(),
        usersRes.json(),
        updateRes.ok ? updateRes.json() : Promise.resolve(null),
      ]);
      if (Array.isArray(devData.devices)) setDevices(devData.devices);
      if (Array.isArray(logData.logs)) setAuditLogs(logData.logs);
      if (Array.isArray(sessData.sessions)) setSessions(sessData.sessions);
      if (Array.isArray(usersData.users)) setUsers(usersData.users);
      if (updateData && typeof updateData.needsUpdate === 'boolean') {
        setBackendUpdate(updateData as BackendUpdateStatus);
      }
    } catch {
      // ignore fetch error
    }
  }, []);

  useEffect(() => {
    if (!token) return;
    fetchAllData(token);

    let cancelled = false;
    let reconnectTimer: number | null = null;

    const connectControllerWs = () => {
      if (cancelled) return;
      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const ws = new WebSocket(
        `${proto}//${window.location.host}/ws?role=controller&token=${encodeURIComponent(token)}`
      );
      wsRef.current = ws;

      ws.onopen = () => {
        setWsOnline(true);
      };

      ws.onmessage = (evt) => {
        try {
          const msg = JSON.parse(evt.data);
          if (msg.type === 'init' && Array.isArray(msg.devices)) {
            setDevices(msg.devices);
          } else if (msg.type === 'device:paired' && msg.device) {
            setDevices((prev) => {
              if (prev.some((d) => d.id === msg.device.id)) return prev;
              return [msg.device, ...prev];
            });
            fetchAllData(token);
          } else if (msg.type === 'device:updated' && msg.device) {
            setDevices((prev) => prev.map((d) => (d.id === msg.device.id ? msg.device : d)));
          } else if (msg.type === 'device:revoked') {
            setDevices((prev) => prev.filter((d) => d.id !== msg.deviceId));
            fetchAllData(token);
          } else if (msg.type === 'devices:all_offline') {
            setDevices((prev) => prev.map((d) => ({ ...d, online: false })));
          } else if (msg.type === 'users:updated') {
            fetchAllData(token);
          } else if (msg.type === 'backend:update_status') {
            fetchBackendUpdateStatus(token);
          } else if (msg.type === 'audit:new' && msg.entry) {
            setAuditLogs((prev) => [msg.entry, ...prev].slice(0, 300));
            if (
              msg.entry.action === 'CONTROLLER_LOGIN' ||
              msg.entry.action === 'USER_REGISTERED'
            ) {
              fetchAllData(token);
            }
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
  }, [token, fetchAllData]);

  const handleLogout = async () => {
    if (token) {
      await fetch('/api/auth/logout', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      }).catch(() => {});
    }
    wsRef.current?.close();
    setToken(null);
    setUsers([]);
    setDevices([]);
    setSessions([]);
    setAuditLogs([]);
    setBackendUpdate(null);
    setWsOnline(false);
    checkAuthStatus();
  };

  const handleAckBackendUpdate = async () => {
    if (!token) return;
    const res = await fetch('/api/admin/backend-update-ack', {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
    });
    if (res.ok) {
      const data = await res.json();
      if (data.status) setBackendUpdate(data.status as BackendUpdateStatus);
    }
  };

  const handleQuickDownloadWispbyte = async () => {
    if (!token || downloadingWispbyte) return;
    setDownloadingWispbyte(true);
    try {
      const res = await fetch('/api/project/download-wispbyte-zip', {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (res.status === 409) {
        await fetchBackendUpdateStatus(token);
        return;
      }
      if (!res.ok) return;
      const disposition = res.headers.get('Content-Disposition') || '';
      const nameMatch = /filename="([^"]+)"/i.exec(disposition);
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = nameMatch?.[1] || 'nexus-wispbyte-deploy.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      await fetchBackendUpdateStatus(token);
    } finally {
      setDownloadingWispbyte(false);
    }
  };

  if (authLoading) {
    return (
      <div className="min-h-screen nexus-canvas flex items-center justify-center text-xs text-slate-400">
        Memuat verifikasi keamanan...
      </div>
    );
  }

  if (!token) {
    return (
      <AuthGate
        onAuthenticated={(newToken) => {
          setToken(newToken);
        }}
      />
    );
  }

  const navItems: Array<{
    id: ActiveTab;
    label: string;
    shortLabel: string;
    icon: React.ReactNode;
    badge?: number;
  }> = [
    {
      id: 'overview',
      label: 'Ikhtisar & Grafik',
      shortLabel: 'Ikhtisar',
      icon: <LayoutDashboard className="w-4 h-4" />,
    },
    {
      id: 'users',
      label: 'Pengguna & Akun',
      shortLabel: 'Pengguna',
      icon: <Users className="w-4 h-4" />,
      badge: users.length,
    },
    {
      id: 'analytics',
      label: 'Statistik & Audit',
      shortLabel: 'Statistik',
      icon: <BarChart3 className="w-4 h-4" />,
    },
    {
      id: 'blueprint',
      label: 'Deploy Wispbyte & Kode',
      shortLabel: 'Deploy',
      icon: <FolderCode className="w-4 h-4" />,
      badge: backendUpdate?.needsUpdate ? 1 : undefined,
    },
  ];

  const sectionTitles: Record<ActiveTab, string> = {
    overview: 'Admin Backend · Ikhtisar & Grafik Penggunaan',
    users: 'Admin Backend · Kelola Akun Pengguna',
    analytics: 'Admin Backend · Statistik, Sesi & Audit',
    blueprint: 'Admin Backend · Kode Sumber & Deploy Wispbyte',
  };

  return (
    <div className="min-h-screen nexus-canvas flex text-slate-100">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex lg:w-64 lg:flex-col lg:fixed lg:inset-y-0 border-r border-white/10 bg-slate-950/45 backdrop-blur-2xl z-30">
        <div className="px-6 py-5 border-b border-white/10 flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-blue-500/35 via-cyan-500/25 to-violet-500/35 border border-white/15 flex items-center justify-center shrink-0">
            <Shield className="w-4 h-4 text-cyan-300" />
          </div>
          <div className="min-w-0">
            <div className="font-display text-sm font-semibold tracking-tight text-white whitespace-nowrap">
              NEXUS ADMIN
            </div>
            <div className="text-[11px] text-slate-400">Backend Console</div>
          </div>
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

        <div className="p-4 border-t border-white/10">
          <button
            type="button"
            onClick={handleLogout}
            className="w-full px-3.5 py-2.5 rounded-xl glass-interactive text-xs text-slate-200 hover:text-white flex items-center justify-center gap-2 cursor-pointer"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span>Kunci Konsol Admin</span>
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
              <span className="font-display text-sm font-semibold text-white">NEXUS ADMIN</span>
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
              <span>Kunci Konsol Admin</span>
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
              aria-label="Buka menu navigasi"
            >
              <Menu className="w-4 h-4" />
            </button>
            <h1 className="text-sm sm:text-base font-semibold text-white truncate">
              {sectionTitles[activeTab]}
            </h1>
          </div>

          <div className="flex items-center gap-3 shrink-0 text-xs whitespace-nowrap">
            {wsOnline ? (
              <span className="inline-flex items-center gap-1.5 text-emerald-300">
                <Wifi className="w-3.5 h-3.5" />
                <span>Server Aktif</span>
              </span>
            ) : (
              <span className="inline-flex items-center gap-1.5 text-amber-200">
                <WifiOff className="w-3.5 h-3.5" />
                <span>Menyambungkan</span>
              </span>
            )}
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-8 pb-24 lg:pb-8 max-w-7xl w-full mx-auto space-y-6">
          {backendUpdate?.needsUpdate && activeTab !== 'blueprint' && (
            <div className="glass-panel rounded-2xl p-4 sm:p-5 border border-amber-400/40 bg-amber-950/25 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="flex items-start gap-3 min-w-0">
                <div className="w-9 h-9 rounded-xl bg-amber-500/20 border border-amber-400/40 flex items-center justify-center shrink-0 mt-0.5">
                  <AlertTriangle className="w-4 h-4 text-amber-300" />
                </div>
                <div className="space-y-1 min-w-0">
                  <div className="text-sm font-semibold text-white">
                    Pembaruan File Backend Website Tersedia
                  </div>
                  <p className="text-xs text-amber-100/90 leading-relaxed">
                    {backendUpdate.message}
                    {backendUpdate.wispbyteArtifactsToReplace.length > 0 && (
                      <>
                        {' '}
                        Perbarui file:{' '}
                        <span className="font-mono font-semibold text-white">
                          {backendUpdate.wispbyteArtifactsToReplace.join(', ')}
                        </span>
                      </>
                    )}
                  </p>
                  {backendUpdate.changedFiles.length > 0 && (
                    <div className="text-[11px] font-mono text-amber-200/80 truncate">
                      Diubah ({backendUpdate.changedFiles.length} file): {backendUpdate.changedFiles.slice(0, 5).join(', ')}
                      {backendUpdate.changedFiles.length > 5 ? ` +${backendUpdate.changedFiles.length - 5} lainnya` : ''}
                    </div>
                  )}
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={handleQuickDownloadWispbyte}
                  disabled={downloadingWispbyte}
                  className="px-3.5 py-2 rounded-xl bg-gradient-to-r from-emerald-600 to-teal-600 hover:from-emerald-500 hover:to-teal-500 text-xs font-medium text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>
                    {downloadingWispbyte
                      ? 'Membuat ZIP...'
                      : backendUpdate.lastExportedAt
                        ? 'Unduh ZIP Update (Hanya Berubah)'
                        : 'Unduh ZIP Wispbyte'}
                  </span>
                </button>
                <button
                  type="button"
                  onClick={() => setActiveTab('blueprint')}
                  className="px-3.5 py-2 rounded-xl glass-interactive text-xs text-amber-100 hover:text-white cursor-pointer whitespace-nowrap"
                >
                  Lihat File Berubah
                </button>
              </div>
            </div>
          )}

          <div key={activeTab} className="nexus-panel-enter">
            {activeTab === 'overview' && (
              <AdminOverviewView
                users={users}
                devices={devices}
                sessions={sessions}
                auditLogs={auditLogs}
                onNavigate={setActiveTab}
              />
            )}
            {activeTab === 'users' && (
              <AdminUsersView
                token={token}
                users={users}
                onRefreshAll={() => fetchAllData(token)}
              />
            )}
            {activeTab === 'analytics' && (
              <AdminAnalyticsView
                token={token}
                devices={devices}
                sessions={sessions}
                auditLogs={auditLogs}
                onRefreshAll={() => fetchAllData(token)}
              />
            )}
            {activeTab === 'blueprint' && (
              <ProjectBlueprintView
                token={token}
                backendUpdate={backendUpdate}
                onRefreshBackendUpdate={(force) => fetchBackendUpdateStatus(token, force)}
                onAcknowledgeBackendUpdate={handleAckBackendUpdate}
                onAfterWispbyteDownload={() => fetchBackendUpdateStatus(token)}
              />
            )}
          </div>
        </main>
      </div>

      {/* Mobile Floating Liquid Glass Bottom Dock */}
      <nav
        aria-label="Navigasi cepat bawah"
        className="lg:hidden fixed bottom-3 inset-x-3 z-30 glass-dock rounded-full px-2 py-1.5 flex items-center justify-around"
      >
        {navItems.map((item) => {
          const active = activeTab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setActiveTab(item.id)}
              className={`relative flex flex-col items-center justify-center px-3 py-1.5 rounded-full text-[10px] font-medium transition-all cursor-pointer ${
                active
                  ? 'bg-gradient-to-r from-cyan-500/30 to-blue-600/30 text-white border border-cyan-400/40'
                  : 'text-slate-300 hover:text-white'
              }`}
            >
              {item.icon}
              <span className="mt-0.5">{item.shortLabel}</span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}

export default function App() {
  return (
    <GlassThemeProvider>
      <AppShell />
    </GlassThemeProvider>
  );
}
