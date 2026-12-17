import React, { useMemo, useState } from 'react';
import {
  Activity,
  ArrowUpRight,
  BarChart3,
  ChevronRight,
  Crown,
  Palette,
  ShieldCheck,
  Smartphone,
  Users,
} from 'lucide-react';
import { getThemeLabel, useGlassTheme } from '../context/GlassThemeContext';
import type { ActiveSessionInfo, AuditLogEntry, DeviceTelemetry, UserAccountInfo } from '../types/nexus';
import saitamaChibiUrl from '../assets/images/nexus_theme_saitama_chibi.jpg';

type AdminTab = 'overview' | 'users' | 'analytics' | 'theme' | 'blueprint';

interface AdminOverviewViewProps {
  users: UserAccountInfo[];
  devices: DeviceTelemetry[];
  sessions: ActiveSessionInfo[];
  auditLogs: AuditLogEntry[];
  onNavigate: (tab: AdminTab) => void;
}

function formatShortDay(date: Date): string {
  return date.toLocaleDateString('id-ID', { weekday: 'short', day: 'numeric' });
}

export const AdminOverviewView: React.FC<AdminOverviewViewProps> = ({
  users,
  devices,
  sessions,
  auditLogs,
  onNavigate,
}) => {
  const { config } = useGlassTheme();
  const [hoveredDayIdx, setHoveredDayIdx] = useState<number | null>(null);
  const isAnime = config.backgroundStyle === 'KACA_GELAP_ANIME';
  const isCobalt = config.backgroundStyle === 'KACA_CAIR_BENING';
  const isConan = config.backgroundStyle === 'DETEKTIF_CONAN_KOMIK';
  const isSaitama = config.backgroundStyle === 'SAITAMA_KOMIK';
  const isCrimson = config.backgroundStyle === 'PUTRI_PITA_MERAH';
  const hasHeroShowcase = isAnime || isConan || isSaitama || isCrimson;
  const transparencyPct = Math.round(config.glassTransparency * 100);

  const onlineUsersCount = useMemo(
    () => users.filter((u) => u.onlineNow || (u.activeSessions ?? 0) > 0).length,
    [users]
  );
  const apkRegisteredCount = useMemo(
    () => users.filter((u) => u.registeredVia === 'apk').length,
    [users]
  );
  const onlineDevicesCount = useMemo(
    () => devices.filter((d) => d.online).length,
    [devices]
  );
  const activeWsSessions = useMemo(
    () => sessions.filter((s) => !s.revoked && s.activeWs).length,
    [sessions]
  );

  // Build 7-day usage chart buckets from auditLogs
  const dailySeries = useMemo(() => {
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const days: Array<{
      key: string;
      label: string;
      authCount: number;
      commandCount: number;
      deniedCount: number;
      total: number;
    }> = [];

    for (let i = 6; i >= 0; i--) {
      const d = new Date(today);
      d.setDate(today.getDate() - i);
      const key = d.toISOString().slice(0, 10);
      days.push({
        key,
        label: formatShortDay(d),
        authCount: 0,
        commandCount: 0,
        deniedCount: 0,
        total: 0,
      });
    }

    const byKey = new Map(days.map((item) => [item.key, item]));
    for (const log of auditLogs) {
      const dayKey = new Date(log.timestamp).toISOString().slice(0, 10);
      const bucket = byKey.get(dayKey);
      if (!bucket) continue;
      bucket.total += 1;
      if (log.status === 'denied' || log.status === 'failed' || log.status === 'blocked') {
        bucket.deniedCount += 1;
      } else if (
        log.action === 'CONTROLLER_LOGIN' ||
        log.action === 'USER_REGISTERED' ||
        log.action === 'PAIRING_APPROVED'
      ) {
        bucket.authCount += 1;
      } else {
        bucket.commandCount += 1;
      }
    }
    return days;
  }, [auditLogs]);

  const maxDailyTotal = useMemo(
    () => Math.max(4, ...dailySeries.map((d) => d.total)),
    [dailySeries]
  );

  // Top users by activity & owned devices
  const topUsers = useMemo(() => {
    return [...users]
      .sort((a, b) => {
        const scoreA = (a.activityCount ?? 0) + (a.deviceCount ?? 0) * 5;
        const scoreB = (b.activityCount ?? 0) + (b.deviceCount ?? 0) * 5;
        return scoreB - scoreA;
      })
      .slice(0, 6);
  }, [users]);

  const maxUserActivity = useMemo(
    () => Math.max(1, ...topUsers.map((u) => u.activityCount ?? 0)),
    [topUsers]
  );

  // Role distribution
  const roleStats = useMemo(() => {
    const member = users.filter((u) => u.role === 'member').length;
    const operator = users.filter((u) => u.role === 'operator').length;
    const admin = users.filter((u) => u.role === 'admin').length;
    const total = Math.max(1, users.length);
    return {
      member,
      operator,
      admin,
      memberPct: Math.round((member / total) * 100),
      operatorPct: Math.round((operator / total) * 100),
      adminPct: Math.round((admin / total) * 100),
    };
  }, [users]);

  // SVG path coordinates for smooth trend line overlay
  const chartWidth = 640;
  const chartHeight = 200;
  const padX = 28;
  const padY = 20;
  const usableW = chartWidth - padX * 2;
  const usableH = chartHeight - padY * 2;

  const linePoints = dailySeries.map((d, idx) => {
    const x = padX + (dailySeries.length > 1 ? (idx / (dailySeries.length - 1)) * usableW : usableW / 2);
    const y = padY + usableH - (d.total / maxDailyTotal) * usableH;
    return { x, y, ...d };
  });

  const linePath = linePoints
    .map((p, idx) => `${idx === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`)
    .join(' ');
  const areaPath =
    linePoints.length > 0
      ? `${linePath} L ${linePoints[linePoints.length - 1].x.toFixed(1)} ${(padY + usableH).toFixed(1)} L ${linePoints[0].x.toFixed(1)} ${(padY + usableH).toFixed(1)} Z`
      : '';

  return (
    <div className="space-y-6">
      {/* Open Hero Showcase Window for Character Themes so focal artwork remains visible */}
      {hasHeroShowcase && (
        <div className="relative h-28 sm:h-36 flex items-end justify-end px-4 pb-2 select-none pointer-events-none">
          {isSaitama ? (
            <div className="flex items-end gap-3">
              <div className="text-right">
                <div className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-yellow-400 text-zinc-950 text-[10px] font-black tracking-wider uppercase shadow">
                  ONE PUNCH!
                </div>
                <div className="font-display text-lg sm:text-2xl font-black italic tracking-wider text-white drop-shadow-[0_2px_10px_rgba(0,0,0,0.9)] mt-1">
                  NEXUS ADMIN
                </div>
              </div>
              <img
                src={saitamaChibiUrl}
                alt="Saitama Chibi"
                className="w-14 h-14 sm:w-16 sm:h-16 rounded-full object-cover object-top border-2 border-yellow-400 shadow-[0_0_20px_rgba(250,204,21,0.55)]"
              />
            </div>
          ) : isConan ? (
            <div className="text-right">
              <div className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-amber-400 text-zinc-950 text-[10px] font-black tracking-wider uppercase shadow">
                CASE #1412 · CONAN
              </div>
              <div className="font-display text-lg sm:text-2xl font-black italic tracking-wider text-amber-200 drop-shadow-[0_2px_10px_rgba(0,0,0,0.9)] mt-1">
                TRUTH PREVAILS
              </div>
            </div>
          ) : isCrimson ? (
            <div className="text-right">
              <div className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-rose-600/90 border border-rose-200/75 text-white text-[10px] font-black tracking-wider uppercase shadow">
                CRIMSON SILK
              </div>
              <div className="font-display text-lg sm:text-2xl font-black italic tracking-wider text-white drop-shadow-[0_2px_10px_rgba(0,0,0,0.9)] mt-1">
                NEXUS ADMIN
              </div>
            </div>
          ) : (
            <div className="text-right">
              <div className="inline-flex items-center gap-1 text-white/95 drop-shadow">
                <Crown className="w-5 h-5" />
              </div>
              <div className="font-display text-lg sm:text-2xl font-black italic tracking-wider text-white drop-shadow-[0_2px_10px_rgba(0,0,0,0.85)]">
                NEXUS ADMIN
              </div>
            </div>
          )}
        </div>
      )}

      {/* Header Banner */}
      <section className="glass-panel p-5 sm:p-6 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-5">
          <div className="space-y-1.5 max-w-2xl">
            <div className="flex items-center gap-2 text-xs font-medium text-zinc-300">
              {isAnime ? (
                <span className="font-mono font-bold tracking-widest text-white">///</span>
              ) : isSaitama ? (
                <span className="font-mono font-bold tracking-widest text-yellow-400">///</span>
              ) : (
                <span
                  className={`w-1 h-3.5 rounded-full ${
                    isCobalt
                      ? 'bg-blue-400'
                      : isConan
                        ? 'bg-amber-400'
                        : isCrimson
                          ? 'bg-rose-500'
                          : 'bg-white'
                  }`}
                />
              )}
              <span>Pusat Backend & Analitik Pengguna</span>
            </div>
            <h2 className="text-xl sm:text-2xl font-semibold tracking-tight text-white">
              Statistik Penggunaan & Pengelolaan Akun NEXUS
            </h2>
            <p className="text-xs sm:text-sm text-zinc-300/90 leading-relaxed">
              Pantau pengguna yang mendaftar dari aplikasi Android, grafik aktivitas harian, sesi aktif, dan status perangkat terhubung secara real-time.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2.5 shrink-0">
            <button
              type="button"
              onClick={() => onNavigate('users')}
              className="px-4 py-2.5 rounded-full nexus-cta-primary text-xs font-semibold inline-flex items-center gap-2 cursor-pointer whitespace-nowrap"
            >
              <Users className="w-4 h-4" />
              <span>Kelola Pengguna</span>
            </button>
            <button
              type="button"
              onClick={() => onNavigate('analytics')}
              className="px-4 py-2.5 rounded-full glass-interactive text-xs font-medium text-zinc-100 inline-flex items-center gap-2 cursor-pointer whitespace-nowrap"
            >
              <BarChart3 className="w-4 h-4 text-white" />
              <span>Statistik & Audit</span>
            </button>
          </div>
        </div>

        {/* Quick Theme Strip matching Controller APK */}
        <button
          type="button"
          onClick={() => onNavigate('theme')}
          className="w-full px-4 py-2.5 rounded-2xl glass-interactive flex items-center justify-between gap-3 text-xs cursor-pointer"
        >
          <span className="inline-flex items-center gap-2 text-zinc-100 font-medium tabular-nums">
            <Palette className="w-4 h-4 text-white shrink-0" />
            <span>
              Tema: <strong className="text-white">{getThemeLabel(config.backgroundStyle)}</strong> - {transparencyPct}%
            </span>
          </span>
          <span className="inline-flex items-center gap-1 text-white font-semibold whitespace-nowrap shrink-0">
            <span>Ubah Tema</span>
            <ChevronRight className="w-3.5 h-3.5" />
          </span>
        </button>
      </section>

      {/* Primary KPIs */}
      <section className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 tabular-nums">
        <div className="glass-panel p-5">
          <div className="flex items-center justify-between text-xs text-zinc-300/85">
            <span>Total Pengguna</span>
            <Users className="w-4 h-4 text-white/90" />
          </div>
          <div className="text-2xl font-semibold text-white mt-2">{users.length}</div>
          <div className="text-xs text-zinc-400 mt-1">
            {apkRegisteredCount} daftar mandiri · {users.length - apkRegisteredCount} via admin
          </div>
        </div>

        <div className="glass-panel p-5">
          <div className="flex items-center justify-between text-xs text-zinc-300/85">
            <span>Sesi Aktif Sekarang</span>
            <Activity className="w-4 h-4 text-emerald-300" />
          </div>
          <div className="text-2xl font-semibold text-white mt-2">{activeWsSessions}</div>
          <div className="text-xs text-zinc-400 mt-1">
            {onlineUsersCount} pengguna sedang aktif
          </div>
        </div>

        <div className="glass-panel p-5">
          <div className="flex items-center justify-between text-xs text-zinc-300/85">
            <span>Perangkat Terhubung</span>
            <Smartphone className="w-4 h-4 text-white/90" />
          </div>
          <div className="text-2xl font-semibold text-white mt-2">{devices.length}</div>
          <div className="text-xs text-zinc-400 mt-1">
            {onlineDevicesCount} online · {devices.length - onlineDevicesCount} offline
          </div>
        </div>

        <div className="glass-panel p-5">
          <div className="flex items-center justify-between text-xs text-zinc-300/85">
            <span>Log Aktivitas Server</span>
            <ShieldCheck className="w-4 h-4 text-white/90" />
          </div>
          <div className="text-2xl font-semibold text-white mt-2">{auditLogs.length}</div>
          <div className="text-xs text-zinc-400 mt-1">
            {auditLogs.filter((l) => l.status === 'denied' || l.status === 'failed').length} percobaan ditolak
          </div>
        </div>
      </section>

      {/* Usage Trend Chart + User Breakdown */}
      <section className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-stretch">
        {/* 7-Day Activity Area + Bar Chart */}
        <div className="lg:col-span-8 glass-panel p-5 sm:p-6 flex flex-col justify-between space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-semibold text-white">Grafik Aktivitas Penggunaan (7 Hari Terakhir)</h3>
              <p className="text-xs text-zinc-300/80">
                Total aktivitas login, pendaftaran akun, dan perintah aplikasi per hari
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-4 text-[11px] text-zinc-200">
              <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                <span className="w-3 h-1.5 rounded-full bg-white" />
                Total Aktivitas
              </span>
              <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                <span className="w-3 h-1.5 rounded-full bg-emerald-400" />
                Login & Daftar
              </span>
              <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                <span className="w-3 h-1.5 rounded-full bg-rose-400" />
                Ditolak
              </span>
            </div>
          </div>

          <div className="relative w-full overflow-hidden">
            <svg viewBox={`0 0 ${chartWidth} ${chartHeight}`} className="w-full h-52 select-none">
              <defs>
                <linearGradient id="nexusAreaGrad" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.28" />
                  <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0.02" />
                </linearGradient>
              </defs>

              {[0, 0.25, 0.5, 0.75, 1].map((ratio, idx) => {
                const y = padY + usableH * (1 - ratio);
                return (
                  <g key={idx}>
                    <line
                      x1={padX}
                      y1={y}
                      x2={chartWidth - padX}
                      y2={y}
                      stroke="rgba(255,255,255,0.12)"
                      strokeDasharray="3 4"
                    />
                    <text
                      x={6}
                      y={y + 3}
                      fill="#A1A1AA"
                      fontSize="10"
                      fontFamily="monospace"
                    >
                      {Math.round(maxDailyTotal * ratio)}
                    </text>
                  </g>
                );
              })}

              {areaPath && <path d={areaPath} fill="url(#nexusAreaGrad)" />}
              {linePath && (
                <path
                  d={linePath}
                  fill="none"
                  stroke="#FFFFFF"
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              )}

              {linePoints.map((pt, idx) => {
                const barW = 14;
                const authH = (pt.authCount / maxDailyTotal) * usableH;
                const deniedH = (pt.deniedCount / maxDailyTotal) * usableH;
                const baseLine = padY + usableH;
                const active = hoveredDayIdx === idx;
                return (
                  <g
                    key={pt.key}
                    onMouseEnter={() => setHoveredDayIdx(idx)}
                    onMouseLeave={() => setHoveredDayIdx(null)}
                    className="cursor-pointer"
                  >
                    <rect
                      x={pt.x - 24}
                      y={padY}
                      width={48}
                      height={usableH}
                      fill={active ? 'rgba(255,255,255,0.08)' : 'transparent'}
                      rx={10}
                    />
                    {authH > 0 && (
                      <rect
                        x={pt.x - barW / 2 - 4}
                        y={baseLine - authH}
                        width={7}
                        height={authH}
                        rx={3.5}
                        fill="#34D399"
                        opacity={0.85}
                      />
                    )}
                    {deniedH > 0 && (
                      <rect
                        x={pt.x + 3}
                        y={baseLine - deniedH}
                        width={7}
                        height={deniedH}
                        rx={3.5}
                        fill="#FB7185"
                        opacity={0.9}
                      />
                    )}
                    <circle
                      cx={pt.x}
                      cy={pt.y}
                      r={active ? 5.5 : 4}
                      fill={active ? '#FFFFFF' : '#E4E4E7'}
                      stroke="#09090B"
                      strokeWidth="2"
                    />
                    <text
                      x={pt.x}
                      y={chartHeight - 3}
                      textAnchor="middle"
                      fill={active ? '#FFFFFF' : '#A1A1AA'}
                      fontSize="10"
                    >
                      {pt.label}
                    </text>
                  </g>
                );
              })}
            </svg>

            {hoveredDayIdx !== null && dailySeries[hoveredDayIdx] && (
              <div className="mt-2 px-4 py-2.5 rounded-2xl bg-black/55 backdrop-blur-xl border border-white/25 shadow-[inset_0_1px_0_rgba(255,255,255,0.25)] text-xs flex flex-wrap items-center justify-between gap-3 tabular-nums">
                <span className="font-medium text-white">{dailySeries[hoveredDayIdx].label}</span>
                <div className="flex flex-wrap items-center gap-4 text-zinc-200">
                  <span>Total: <strong className="text-white">{dailySeries[hoveredDayIdx].total}</strong></span>
                  <span>Login/Daftar: <strong className="text-emerald-300">{dailySeries[hoveredDayIdx].authCount}</strong></span>
                  <span>Perintah: <strong className="text-zinc-100">{dailySeries[hoveredDayIdx].commandCount}</strong></span>
                  <span>Ditolak: <strong className="text-rose-300">{dailySeries[hoveredDayIdx].deniedCount}</strong></span>
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Role & Top User Activity (Single-level Depth — No Card-in-Card) */}
        <div className="lg:col-span-4 glass-panel p-5 sm:p-6 flex flex-col justify-between space-y-5">
          <div className="space-y-3.5">
            <h3 className="text-sm font-semibold text-white">Komposisi Peran Akun</h3>
            <div className="h-3 rounded-full overflow-hidden bg-white/8 border border-white/15 flex">
              <div
                style={{ width: `${roleStats.memberPct}%` }}
                className="bg-white/90 transition-all"
                title={`Mandiri: ${roleStats.member}`}
              />
              <div
                style={{ width: `${roleStats.operatorPct}%` }}
                className="bg-zinc-400 transition-all"
                title={`Operator: ${roleStats.operator}`}
              />
              <div
                style={{ width: `${roleStats.adminPct}%` }}
                className="bg-zinc-600 transition-all"
                title={`Admin: ${roleStats.admin}`}
              />
            </div>
            <div className="grid grid-cols-3 divide-x divide-white/15 pt-1 text-xs tabular-nums">
              <div className="pr-3">
                <div className="text-zinc-300/80">Mandiri</div>
                <div className="text-lg font-semibold text-white mt-0.5">{roleStats.member}</div>
              </div>
              <div className="px-3">
                <div className="text-zinc-300/80">Operator</div>
                <div className="text-lg font-semibold text-zinc-200 mt-0.5">{roleStats.operator}</div>
              </div>
              <div className="pl-3">
                <div className="text-zinc-300/80">Admin</div>
                <div className="text-lg font-semibold text-zinc-300 mt-0.5">{roleStats.admin}</div>
              </div>
            </div>
          </div>

          <div className="space-y-3 pt-4 border-t border-white/12">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-white">Pengguna Paling Aktif</h3>
              <button
                type="button"
                onClick={() => onNavigate('users')}
                className="text-xs text-zinc-200 hover:text-white inline-flex items-center gap-1 cursor-pointer whitespace-nowrap"
              >
                <span>Semua</span>
                <ArrowUpRight className="w-3.5 h-3.5" />
              </button>
            </div>

            {topUsers.length === 0 ? (
              <div className="text-xs text-zinc-400 py-4">
                Belum ada akun pengguna yang terdaftar.
              </div>
            ) : (
              <div className="space-y-2.5">
                {topUsers.map((u) => {
                  const act = u.activityCount ?? 0;
                  const pct = Math.max(8, Math.round((act / maxUserActivity) * 100));
                  return (
                    <div key={u.id} className="space-y-1 text-xs tabular-nums">
                      <div className="flex items-center justify-between">
                        <span className="text-zinc-100 font-medium truncate pr-2">{u.name}</span>
                        <span className="text-zinc-400 shrink-0">
                          {act} aksi · {u.deviceCount ?? 0} HP
                        </span>
                      </div>
                      <div className="h-1.5 rounded-full bg-white/10 overflow-hidden">
                        <div
                          style={{ width: `${pct}%` }}
                          className="h-full rounded-full bg-gradient-to-r from-white/85 to-zinc-300/75"
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>
      </section>

      {/* Recent Users Table */}
      <section className="glass-panel p-5 sm:p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-white">Aktivitas Masuk & Identitas Pengguna Terbaru</h3>
            <p className="text-xs text-zinc-400">
              Setiap pengguna yang masuk atau membuat akun di aplikasi Android tercatat di sini
            </p>
          </div>
          <button
            type="button"
            onClick={() => onNavigate('users')}
            className="text-xs text-zinc-200 hover:text-white cursor-pointer whitespace-nowrap"
          >
            Buka Manajemen Pengguna
          </button>
        </div>

        {users.length === 0 ? (
          <div className="text-xs text-zinc-400 py-3">Belum ada pengguna APK yang terdaftar.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs tabular-nums">
              <thead>
                <tr className="border-b border-white/12 text-zinc-300/80">
                  <th className="py-2.5 pr-4 font-medium">Nama Pengguna</th>
                  <th className="py-2.5 pr-4 font-medium">Peran</th>
                  <th className="py-2.5 pr-4 font-medium">Asal Akun</th>
                  <th className="py-2.5 pr-4 font-medium">Perangkat</th>
                  <th className="py-2.5 pr-4 font-medium">Login Terakhir</th>
                  <th className="py-2.5 font-medium text-right">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/8">
                {[...users]
                  .sort((a, b) => Date.parse(b.lastLoginAt || b.createdAt) - Date.parse(a.lastLoginAt || a.createdAt))
                  .slice(0, 8)
                  .map((u) => (
                    <tr key={u.id} className="hover:bg-white/[0.04]">
                      <td className="py-2.5 pr-4 font-medium text-white">{u.name}</td>
                      <td className="py-2.5 pr-4 font-mono uppercase text-zinc-200">{u.role}</td>
                      <td className="py-2.5 pr-4 text-zinc-300">
                        {u.registeredVia === 'apk' ? 'Daftar dari APK' : 'Dibuat Admin'}
                      </td>
                      <td className="py-2.5 pr-4 text-zinc-300">{u.deviceCount ?? 0} HP</td>
                      <td className="py-2.5 pr-4 text-zinc-400 font-mono whitespace-nowrap">
                        {u.lastLoginAt ? new Date(u.lastLoginAt).toLocaleString('id-ID') : 'Belum masuk'}
                      </td>
                      <td className="py-2.5 text-right whitespace-nowrap">
                        {u.onlineNow ? (
                          <span className="text-emerald-300 font-medium">Online</span>
                        ) : (u.activeSessions ?? 0) > 0 ? (
                          <span className="text-zinc-200">Sesi Siaga</span>
                        ) : (
                          <span className="text-zinc-400">Offline</span>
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
