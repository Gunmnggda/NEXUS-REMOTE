import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  Download,
  FolderCode,
  LayoutDashboard,
  LogOut,
  Menu,
  Palette,
  Shield,
  Users,
  Wifi,
  WifiOff,
  X,
} from 'lucide-react';
import { GlassThemeProvider, getThemeLabel, useGlassTheme } from './context/GlassThemeContext';
import { AuthGate } from './components/AuthGate';
import { AdminOverviewView } from './components/AdminOverviewView';
import { AdminUsersView } from './components/AdminUsersView';
import { AdminAnalyticsView } from './components/AdminAnalyticsView';
import { ProjectBlueprintView } from './components/ProjectBlueprintView';
import { ThemeBackdrop } from './components/ThemeBackdrop';
import { ThemeSettingsView } from './components/ThemeSettingsView';
import {
  LiquidGlassMobileDock,
  LiquidGlassSidebarNav,
} from './components/LiquidGlassLensNav';
import type {
  ActiveSessionInfo,
  AuditLogEntry,
  BackendUpdateStatus,
  DeviceTelemetry,
  UserAccountInfo,
} from './types/nexus';
import {
  canShareWispbyteFile,
  fetchVerifiedWispbyteZip,
  prepareServerWispbyteCache,
  shareWispbyteZip,
  type ReadyWispbyteZip,
} from './utils/wispbyteDownload';

type ActiveTab = 'overview' | 'users' | 'analytics' | 'theme' | 'blueprint';

function AppShell() {
  const { config } = useGlassTheme();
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
  const [readyWispbyteZip, setReadyWispbyteZip] = useState<ReadyWispbyteZip | null>(null);
  const [wispbyteError, setWispbyteError] = useState<string | null>(null);
  const [wsOnline, setWsOnline] = useState(false);

  const wsRef = useRef<WebSocket | null>(null);
  const warmedCacheHashRef = useRef<string | null>(null);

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

  useEffect(() => {
    return () => {
      if (readyWispbyteZip?.blobUrl) {
        URL.revokeObjectURL(readyWispbyteZip.blobUrl);
      }
    };
  }, [readyWispbyteZip]);

  const fetchBackendUpdateStatus = useCallback(async (authToken: string, force = false) => {
    try {
      const res = await fetch(`/api/admin/backend-update-status${force ? '?refresh=1' : ''}`, {
        headers: { Authorization: `Bearer ${authToken}` },
      });
      if (!res.ok) return;
      const data = (await res.json()) as BackendUpdateStatus;
      setBackendUpdate(data);
      if (data.mode === 'workspace' && data.needsUpdate && warmedCacheHashRef.current !== data.currentHash) {
        warmedCacheHashRef.current = data.currentHash;
        void prepareServerWispbyteCache(authToken, false);
      }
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
        const parsedUpdate = updateData as BackendUpdateStatus;
        setBackendUpdate(parsedUpdate);
        if (
          parsedUpdate.mode === 'workspace' &&
          parsedUpdate.needsUpdate &&
          warmedCacheHashRef.current !== parsedUpdate.currentHash
        ) {
          warmedCacheHashRef.current = parsedUpdate.currentHash;
          void prepareServerWispbyteCache(authToken, false);
        }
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
            setDownloadingWispbyte(false);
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
  }, [token, fetchAllData, fetchBackendUpdateStatus]);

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
    setReadyWispbyteZip(null);
    setWispbyteError(null);
    warmedCacheHashRef.current = null;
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

  const handleQuickDownloadWispbyte = async (full = false) => {
    if (!token || downloadingWispbyte) return;
    setDownloadingWispbyte(true);
    setWispbyteError(null);
    try {
      const result = await fetchVerifiedWispbyteZip(token, full);
      if (!result.ok) {
        if (result.noChanges) {
          await fetchBackendUpdateStatus(token);
          return;
        }
        setWispbyteError(result.error);
        return;
      }
      setReadyWispbyteZip(result.zip);
      await fetchBackendUpdateStatus(token);
    } catch {
      setWispbyteError('Gagal terhubung ke server saat membuat ZIP Wispbyte. Coba lagi.');
    } finally {
      setDownloadingWispbyte(false);
    }
  };

  if (authLoading) {
    return (
      <div className="min-h-screen nexus-canvas flex items-center justify-center text-xs text-zinc-300">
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
      id: 'theme',
      label: 'Tema & Tampilan',
      shortLabel: 'Tema',
      icon: <Palette className="w-4 h-4" />,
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
    theme: 'Admin Backend · Pilihan Tema & Liquid Glass',
    blueprint: 'Admin Backend · Kode Sumber & Deploy Wispbyte',
  };

  return (
    <div className="min-h-screen w-full nexus-canvas flex flex-col text-zinc-100 relative overflow-x-hidden">
      <ThemeBackdrop />

      {/* Floating Detached Desktop Liquid Glass Sidebar */}
      <aside className="hidden lg:flex lg:w-64 lg:flex-col lg:fixed lg:inset-y-4 lg:left-4 glass-panel rounded-[28px] z-30">
        <div className="px-5 py-5 border-b border-white/15 flex items-center gap-3">
          <div className="w-10 h-10 rounded-2xl nexus-squircle-icon flex items-center justify-center shrink-0">
            <Shield className="w-4 h-4 text-white" />
          </div>
          <div className="min-w-0">
            <div className="font-display text-sm font-semibold tracking-tight text-white whitespace-nowrap">
              NEXUS ADMIN
            </div>
            <div className="text-[11px] text-zinc-300/80 whitespace-nowrap">Backend Console</div>
          </div>
        </div>

        <LiquidGlassSidebarNav
          items={navItems}
          activeId={activeTab}
          onSelect={(id) => setActiveTab(id as ActiveTab)}
        />

        <div className="p-3.5 border-t border-white/15">
          <button
            type="button"
            onClick={handleLogout}
            className="w-full px-3.5 py-2.5 rounded-2xl glass-interactive text-xs text-zinc-100 hover:text-white flex items-center justify-center gap-2 cursor-pointer whitespace-nowrap"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span>Kunci Konsol Admin</span>
          </button>
        </div>
      </aside>

      {/* Mobile Navigation Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 lg:hidden flex p-3">
          <div
            className="fixed inset-0 bg-black/65 backdrop-blur-md"
            onClick={() => setMobileMenuOpen(false)}
          />
          <div className="relative w-72 max-w-[85vw] glass-dock rounded-[28px] p-4 flex flex-col z-10">
            <div className="flex items-center justify-between pb-4 border-b border-white/15">
              <span className="font-display text-sm font-semibold text-white">NEXUS ADMIN</span>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                className="p-1.5 rounded-full glass-interactive text-zinc-200 hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <nav className="flex-1 py-4 space-y-1.5">
              {navItems.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setActiveTab(item.id);
                    setMobileMenuOpen(false);
                  }}
                  className={`w-full px-3.5 py-2.5 rounded-2xl text-xs font-medium flex items-center gap-2.5 cursor-pointer whitespace-nowrap ${
                    activeTab === item.id
                      ? 'glass-pill-active text-white'
                      : 'text-zinc-200 hover:text-white hover:bg-white/[0.08]'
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
              className="px-3.5 py-2.5 rounded-2xl glass-interactive text-xs text-zinc-100 hover:text-white flex items-center justify-center gap-2 cursor-pointer whitespace-nowrap"
            >
              <LogOut className="w-3.5 h-3.5" />
              <span>Kunci Konsol Admin</span>
            </button>
          </div>
        </div>
      )}

      {/* Main Content Area */}
      <div className="flex-1 w-full lg:pl-[280px] flex flex-col min-w-0 relative z-10">
        <header className="sticky top-3 z-20 mx-3 sm:mx-8 mt-3 px-3.5 sm:px-5 py-2.5 sm:py-3 glass-dock rounded-2xl flex items-center justify-between gap-2.5">
          <div className="flex items-center gap-2.5 min-w-0">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              className="lg:hidden p-2 rounded-xl glass-interactive text-white cursor-pointer shrink-0"
              aria-label="Buka menu navigasi"
            >
              <Menu className="w-4 h-4" />
            </button>
            <h1 className="text-xs sm:text-base font-semibold text-white truncate">
              {sectionTitles[activeTab]}
            </h1>
          </div>

          <div className="flex items-center gap-2 shrink-0 text-[11px] sm:text-xs whitespace-nowrap">
            <button
              type="button"
              onClick={() => setActiveTab('theme')}
              className="hidden sm:inline-flex items-center gap-1.5 px-3 py-1 rounded-full glass-interactive text-white cursor-pointer whitespace-nowrap"
              title="Ubah Tema & Transparansi Liquid Glass"
            >
              <Palette className="w-3.5 h-3.5 shrink-0" />
              <span>{getThemeLabel(config.backgroundStyle)}</span>
            </button>
            {wsOnline ? (
              <span className="inline-flex items-center gap-1.5 px-2.5 sm:px-3 py-1 rounded-full bg-white/12 border border-white/32 text-emerald-200 shadow-[inset_0_1px_0_rgba(255,255,255,0.35)]">
                <Wifi className="w-3.5 h-3.5 shrink-0" />
                <span>Server Aktif</span>
              </span>
            ) : (
              <span className="inline-flex items-center gap-1.5 px-2.5 sm:px-3 py-1 rounded-full bg-white/12 border border-white/32 text-amber-200 shadow-[inset_0_1px_0_rgba(255,255,255,0.35)]">
                <WifiOff className="w-3.5 h-3.5 shrink-0" />
                <span>Menyambungkan</span>
              </span>
            )}
          </div>
        </header>

        <main className="flex-1 w-full p-3 sm:p-8 pb-28 lg:pb-10 max-w-7xl mx-auto space-y-5 sm:space-y-6 min-w-0">
          {backendUpdate?.needsUpdate && activeTab !== 'blueprint' && (
            <div className="glass-panel rounded-3xl p-4 sm:p-5 border border-white/32 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="flex items-start gap-3 min-w-0">
                <div className="w-9 h-9 rounded-2xl bg-white/15 border border-white/35 shadow-[inset_0_1px_0_rgba(255,255,255,0.45)] flex items-center justify-center shrink-0 mt-0.5">
                  <AlertTriangle className="w-4 h-4 text-amber-200" />
                </div>
                <div className="space-y-1 min-w-0">
                  <div className="text-sm font-semibold text-white">
                    Pembaruan File Backend Website Tersedia
                  </div>
                  <p className="text-xs text-zinc-200 leading-relaxed break-words">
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
                    <div className="text-[11px] font-mono text-zinc-300 truncate">
                      Diubah ({backendUpdate.changedFiles.length} file): {backendUpdate.changedFiles.slice(0, 5).join(', ')}
                      {backendUpdate.changedFiles.length > 5 ? ` +${backendUpdate.changedFiles.length - 5} lainnya` : ''}
                    </div>
                  )}
                  {wispbyteError && (
                    <div className="text-xs text-rose-200 pt-1">{wispbyteError}</div>
                  )}
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2 shrink-0 max-w-full">
                {backendUpdate.mode !== 'wispbyte-runtime' ? (
                  <>
                    <button
                      type="button"
                      onClick={() => handleQuickDownloadWispbyte(true)}
                      disabled={downloadingWispbyte}
                      className="px-4 py-2 rounded-full glass-interactive text-xs font-medium text-zinc-100 hover:text-white inline-flex items-center justify-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
                    >
                      <Download className="w-3.5 h-3.5 shrink-0" />
                      <span>{downloadingWispbyte ? 'Menyiapkan ZIP...' : 'Download Lengkap'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => handleQuickDownloadWispbyte(false)}
                      disabled={downloadingWispbyte}
                      className="max-w-full px-4 py-2 rounded-full nexus-cta-primary text-xs font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-50"
                    >
                      <Download className="w-3.5 h-3.5 shrink-0" />
                      <span className="truncate">
                        {downloadingWispbyte ? 'Menyiapkan ZIP...' : 'Hanya Paket yang Diperbarui'}
                      </span>
                    </button>
                  </>
                ) : (
                  <button
                    type="button"
                    onClick={handleAckBackendUpdate}
                    className="max-w-full px-4 py-2 rounded-full nexus-cta-primary text-xs font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer"
                  >
                    <span>Tandai Sudah Diunggah</span>
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setActiveTab('blueprint')}
                  className="px-4 py-2 rounded-full glass-interactive text-xs text-white cursor-pointer whitespace-nowrap"
                >
                  Lihat Detail Deploy
                </button>
              </div>
            </div>
          )}

          {readyWispbyteZip && activeTab !== 'blueprint' && (
            <div className="glass-panel rounded-3xl px-4 py-3 border border-white/32 flex flex-wrap items-center justify-between gap-3">
              <div className="text-xs text-emerald-200 flex flex-wrap items-center gap-2">
                <span>
                  File ZIP asli siap ({readyWispbyteZip.sizeKb} KB):{' '}
                  <strong className="text-white font-mono">{readyWispbyteZip.filename}</strong>
                </span>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <a
                  href={readyWispbyteZip.blobUrl}
                  download={readyWispbyteZip.filename}
                  className="px-3.5 py-1.5 rounded-full bg-white/22 hover:bg-white/30 border border-white/45 text-xs font-medium text-white inline-flex items-center gap-1.5"
                >
                  <Download className="w-3.5 h-3.5 shrink-0" />
                  <span>Simpan ZIP</span>
                </a>
                {canShareWispbyteFile(readyWispbyteZip) && (
                  <button
                    type="button"
                    onClick={() => void shareWispbyteZip(readyWispbyteZip)}
                    className="px-3.5 py-1.5 rounded-full glass-interactive text-xs font-medium text-zinc-100 cursor-pointer"
                  >
                    Bagikan / Simpan
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setReadyWispbyteZip(null)}
                  className="p-1.5 rounded-full glass-interactive text-zinc-300 hover:text-white cursor-pointer"
                  aria-label="Tutup pemberitahuan unduhan"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          )}

          <div key={activeTab} className="nexus-panel-enter min-w-0">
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
            {activeTab === 'theme' && <ThemeSettingsView />}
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

      {/* Mobile Floating iOS 26 Chromatic Liquid Glass Lens Dock */}
      <LiquidGlassMobileDock
        items={navItems}
        activeId={activeTab}
        onSelect={(id) => setActiveTab(id as ActiveTab)}
      />
    </div>
  );
}

export default function App() {
  return (
    <GlassThemeProvider>
      <svg className="hidden" aria-hidden="true" width="0" height="0">
        <defs>
          <filter id="nexus-liquid-lens" x="-12%" y="-12%" width="124%" height="124%">
            <feTurbulence
              type="fractalNoise"
              baseFrequency="0.014 0.022"
              numOctaves="2"
              seed="7"
              result="noise"
            />
            <feDisplacementMap
              in="SourceGraphic"
              in2="noise"
              scale="6"
              xChannelSelector="R"
              yChannelSelector="G"
            />
          </filter>
        </defs>
      </svg>
      <AppShell />
    </GlassThemeProvider>
  );
}
