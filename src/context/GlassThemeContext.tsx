import React, { createContext, useContext, useEffect, useState } from 'react';

export type WebBackgroundStyle =
  | 'KACA_GELAP_ANIME'
  | 'KACA_BENING'
  | 'KACA_CAIR_BENING'
  | 'DETEKTIF_CONAN_KOMIK'
  | 'SAITAMA_KOMIK'
  | 'PUTRI_PITA_MERAH';

export interface WebThemeOption {
  id: WebBackgroundStyle;
  label: string;
  subtitle: string;
  badge: string;
}

export const WEB_THEME_OPTIONS: WebThemeOption[] = [
  {
    id: 'KACA_GELAP_ANIME',
    label: 'Kaca Gelap Anime',
    subtitle: 'Latar anime hitam-putih berasap, jendela seni atas terbuka, aksen garis miring /// & tombol putih kristal',
    badge: 'Anime Dark',
  },
  {
    id: 'KACA_BENING',
    label: 'Kaca Bening',
    subtitle: 'Obsidian murni dengan pantulan kristal perak diagonal tanpa semburat warna lain & kaca bening netral',
    badge: 'Pure Crystal',
  },
  {
    id: 'KACA_CAIR_BENING',
    label: 'Kaca Cair Bening',
    subtitle: 'Pita kaca cair biru kobalt-safir berkilau, tetesan air optik & pendar neon biru elektrik',
    badge: 'Cobalt Liquid',
  },
  {
    id: 'DETEKTIF_CONAN_KOMIK',
    label: 'Detektif Conan Komik',
    subtitle: 'Kolase panel komik Conan + kaca pembesar emas, pola titik halftone komik & kilau dasi kupu-kupu merah',
    badge: 'Comic Case',
  },
  {
    id: 'SAITAMA_KOMIK',
    label: 'Saitama Komik',
    subtitle: 'Gabungan 3 gaya Saitama (Manga Epik, Jas Klimis & Chibi Telur), efek garis aksi /// kuning pahlawan',
    badge: 'One Punch',
  },
  {
    id: 'PUTRI_PITA_MERAH',
    label: 'Putri Pita Merah',
    subtitle: 'Siluet elegan pita sutra merah di atas obsidian hitam beludru dengan bingkai kaca cair rubi-mutiara',
    badge: 'Crimson Silk',
  },
];

export interface NexusGlassWebConfig {
  glassTransparency: number; // 0.15..0.95
  blurIntensity: number; // 0..36 px
  borderOpacity: number; // 0.08..0.68
  glowIntensity: number; // 0..1
  animationSpeed: number; // 0.4..2.0
  reducedAnimation: boolean;
  glassRadius: number; // 12..32 px
  backgroundStyle: WebBackgroundStyle;
  dynamicLightEffects: boolean;
  monitoringRetentionCap: number; // 15 | 30 | 60
  autoRefreshEnabled: boolean;
  autoRefreshIntervalSec: number; // 10 | 20 | 30
}

export const DEFAULT_GLASS_CONFIG: NexusGlassWebConfig = {
  glassTransparency: 0.85,
  blurIntensity: 30,
  borderOpacity: 0.40,
  glowIntensity: 0.65,
  animationSpeed: 1.0,
  reducedAnimation: false,
  glassRadius: 24,
  backgroundStyle: 'KACA_BENING',
  dynamicLightEffects: true,
  monitoringRetentionCap: 60,
  autoRefreshEnabled: true,
  autoRefreshIntervalSec: 20,
};

const STORAGE_KEY = 'nexus_liquid_glass_config_v3';
const LEGACY_STORAGE_KEYS = ['nexus_liquid_glass_config_v2', 'nexus_liquid_glass_config_v1'];

interface ThemePaletteVars {
  bg: string;
  glow1: string;
  glow2: string;
  glow3: string;
}

const BACKGROUND_VARS: Record<WebBackgroundStyle, ThemePaletteVars> = {
  KACA_GELAP_ANIME: {
    bg: '#050507',
    glow1: 'rgba(255, 255, 255, 0.13)',
    glow2: 'rgba(228, 228, 231, 0.09)',
    glow3: 'rgba(161, 161, 170, 0.07)',
  },
  KACA_BENING: {
    bg: '#020203',
    glow1: 'rgba(255, 255, 255, 0.11)',
    glow2: 'rgba(212, 212, 216, 0.08)',
    glow3: 'rgba(161, 161, 170, 0.06)',
  },
  KACA_CAIR_BENING: {
    bg: '#020718',
    glow1: 'rgba(59, 130, 246, 0.24)',
    glow2: 'rgba(56, 189, 248, 0.18)',
    glow3: 'rgba(29, 78, 216, 0.20)',
  },
  DETEKTIF_CONAN_KOMIK: {
    bg: '#070504',
    glow1: 'rgba(251, 191, 36, 0.22)',
    glow2: 'rgba(239, 68, 68, 0.16)',
    glow3: 'rgba(180, 120, 32, 0.15)',
  },
  SAITAMA_KOMIK: {
    bg: '#050507',
    glow1: 'rgba(250, 204, 21, 0.22)',
    glow2: 'rgba(239, 68, 68, 0.17)',
    glow3: 'rgba(255, 255, 255, 0.10)',
  },
  PUTRI_PITA_MERAH: {
    bg: '#050103',
    glow1: 'rgba(244, 63, 94, 0.24)',
    glow2: 'rgba(225, 29, 72, 0.18)',
    glow3: 'rgba(255, 255, 255, 0.08)',
  },
};

function migrateBackgroundStyle(rawStyle: unknown): WebBackgroundStyle {
  if (
    rawStyle === 'KACA_GELAP_ANIME' ||
    rawStyle === 'KACA_BENING' ||
    rawStyle === 'KACA_CAIR_BENING' ||
    rawStyle === 'DETEKTIF_CONAN_KOMIK' ||
    rawStyle === 'SAITAMA_KOMIK' ||
    rawStyle === 'PUTRI_PITA_MERAH'
  ) {
    return rawStyle;
  }
  if (rawStyle === 'AURORA_BIRU' || rawStyle === 'SIAN_ELEKTRIK') {
    return 'KACA_CAIR_BENING';
  }
  return 'KACA_BENING';
}

function clamp(val: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, val));
}

function loadConfig(): NexusGlassWebConfig {
  try {
    let raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      for (const oldKey of LEGACY_STORAGE_KEYS) {
        const legacy = localStorage.getItem(oldKey);
        if (legacy) {
          raw = legacy;
          break;
        }
      }
    }
    if (!raw) return DEFAULT_GLASS_CONFIG;
    const parsed = JSON.parse(raw) as Partial<NexusGlassWebConfig> & { backgroundStyle?: unknown };
    return {
      ...DEFAULT_GLASS_CONFIG,
      ...parsed,
      glassTransparency: clamp(
        typeof parsed.glassTransparency === 'number' ? parsed.glassTransparency : DEFAULT_GLASS_CONFIG.glassTransparency,
        0.15,
        0.95
      ),
      blurIntensity: clamp(
        typeof parsed.blurIntensity === 'number' ? parsed.blurIntensity : DEFAULT_GLASS_CONFIG.blurIntensity,
        0,
        36
      ),
      borderOpacity: clamp(
        typeof parsed.borderOpacity === 'number' ? parsed.borderOpacity : DEFAULT_GLASS_CONFIG.borderOpacity,
        0.08,
        0.68
      ),
      glowIntensity: clamp(
        typeof parsed.glowIntensity === 'number' ? parsed.glowIntensity : DEFAULT_GLASS_CONFIG.glowIntensity,
        0,
        1
      ),
      glassRadius: clamp(
        typeof parsed.glassRadius === 'number' ? parsed.glassRadius : DEFAULT_GLASS_CONFIG.glassRadius,
        12,
        32
      ),
      backgroundStyle: migrateBackgroundStyle(parsed.backgroundStyle),
    };
  } catch {
    return DEFAULT_GLASS_CONFIG;
  }
}

export function getThemeLabel(style: WebBackgroundStyle): string {
  return WEB_THEME_OPTIONS.find((opt) => opt.id === style)?.label ?? 'Kaca Bening';
}

interface GlassThemeContextValue {
  config: NexusGlassWebConfig;
  updateConfig: (patch: Partial<NexusGlassWebConfig>) => void;
  resetConfig: () => void;
}

const GlassThemeContext = createContext<GlassThemeContextValue>({
  config: DEFAULT_GLASS_CONFIG,
  updateConfig: () => {},
  resetConfig: () => {},
});

export const GlassThemeProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [config, setConfig] = useState<NexusGlassWebConfig>(() => loadConfig());

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(config));
    } catch {
      // ignore storage quota errors
    }

    const root = document.documentElement;
    root.setAttribute('data-nexus-theme', config.backgroundStyle);

    // 1.0 - transparency mirrors Android GlassSettingsStore opacity factor (0.05..0.85)
    const opacityFactor = clamp(1 - config.glassTransparency, 0.05, 0.85);
    const bgSpec = BACKGROUND_VARS[config.backgroundStyle];

    if (config.backgroundStyle === 'KACA_CAIR_BENING') {
      // Sapphire cobalt wet liquid glass matching photo 3
      const topA = clamp(0.11 + opacityFactor * 0.24, 0.11, 0.36);
      const midA = clamp(0.08 + opacityFactor * 0.26, 0.08, 0.34);
      const botA = clamp(0.16 + opacityFactor * 0.36, 0.16, 0.56);
      root.style.setProperty('--nexus-glass-top', `rgba(59, 130, 246, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(21, 56, 136, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(4, 14, 46, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(147, 197, 253, ${clamp(config.borderOpacity + 0.12, 0.2, 0.85).toFixed(3)})`);
    } else if (config.backgroundStyle === 'KACA_GELAP_ANIME') {
      // Smoked dark obsidian glass matching photo 1
      const topA = clamp(0.18 + opacityFactor * 0.42, 0.18, 0.68);
      const midA = clamp(0.28 + opacityFactor * 0.46, 0.28, 0.78);
      const botA = clamp(0.40 + opacityFactor * 0.48, 0.40, 0.88);
      root.style.setProperty('--nexus-glass-top', `rgba(28, 30, 36, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(12, 13, 17, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(5, 6, 8, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(244, 244, 245, ${clamp(config.borderOpacity + 0.16, 0.24, 0.88).toFixed(3)})`);
    } else if (config.backgroundStyle === 'DETEKTIF_CONAN_KOMIK') {
      // Smoked warm sepia-noir detective glass + brass/gold comic rim
      const topA = clamp(0.20 + opacityFactor * 0.42, 0.20, 0.70);
      const midA = clamp(0.30 + opacityFactor * 0.46, 0.30, 0.80);
      const botA = clamp(0.44 + opacityFactor * 0.46, 0.44, 0.90);
      root.style.setProperty('--nexus-glass-top', `rgba(38, 27, 18, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(18, 12, 8, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(7, 5, 4, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(251, 191, 36, ${clamp(config.borderOpacity + 0.14, 0.24, 0.86).toFixed(3)})`);
    } else if (config.backgroundStyle === 'SAITAMA_KOMIK') {
      // High-contrast charcoal manga ink glass + hero yellow rim
      const topA = clamp(0.19 + opacityFactor * 0.42, 0.19, 0.68);
      const midA = clamp(0.29 + opacityFactor * 0.46, 0.29, 0.78);
      const botA = clamp(0.42 + opacityFactor * 0.46, 0.42, 0.88);
      root.style.setProperty('--nexus-glass-top', `rgba(28, 28, 34, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(12, 12, 16, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(6, 6, 8, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(250, 204, 21, ${clamp(config.borderOpacity + 0.14, 0.24, 0.86).toFixed(3)})`);
    } else if (config.backgroundStyle === 'PUTRI_PITA_MERAH') {
      // Deep velvet ruby-obsidian liquid glass + crimson silk rim
      const topA = clamp(0.18 + opacityFactor * 0.40, 0.18, 0.66);
      const midA = clamp(0.28 + opacityFactor * 0.44, 0.28, 0.76);
      const botA = clamp(0.42 + opacityFactor * 0.46, 0.42, 0.88);
      root.style.setProperty('--nexus-glass-top', `rgba(56, 9, 23, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(24, 4, 11, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(9, 2, 5, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(244, 63, 94, ${clamp(config.borderOpacity + 0.16, 0.26, 0.88).toFixed(3)})`);
    } else {
      // Pure neutral clear crystal glass matching photo 2 (zero color tint)
      const topA = clamp(0.06 + opacityFactor * 0.14, 0.06, 0.22);
      const midA = clamp(0.03 + opacityFactor * 0.11, 0.03, 0.15);
      const botA = clamp(0.05 + opacityFactor * 0.28, 0.05, 0.36);
      root.style.setProperty('--nexus-glass-top', `rgba(255, 255, 255, ${topA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-mid', `rgba(255, 255, 255, ${midA.toFixed(3)})`);
      root.style.setProperty('--nexus-glass-bottom', `rgba(12, 13, 16, ${botA.toFixed(3)})`);
      root.style.setProperty('--nexus-border-color', `rgba(255, 255, 255, ${clamp(config.borderOpacity, 0.14, 0.76).toFixed(3)})`);
    }

    root.style.setProperty('--nexus-blur', `${config.blurIntensity}px`);
    root.style.setProperty('--nexus-border-alpha', `${config.borderOpacity}`);
    root.style.setProperty('--nexus-glow-opacity', `${config.glowIntensity}`);
    root.style.setProperty('--nexus-radius', `${config.glassRadius}px`);
    root.style.setProperty(
      '--nexus-anim-ms',
      config.reducedAnimation ? '0ms' : `${Math.round(220 / config.animationSpeed)}ms`
    );
    root.style.setProperty(
      '--nexus-spec-alpha',
      config.dynamicLightEffects ? `${(0.32 + config.glowIntensity * 0.36).toFixed(3)}` : '0.22'
    );
    root.style.setProperty(
      '--nexus-caustic-alpha',
      config.dynamicLightEffects ? `${(0.14 + config.glowIntensity * 0.20).toFixed(3)}` : '0.08'
    );
    root.style.setProperty('--nexus-bg-base', bgSpec.bg);
    root.style.setProperty('--nexus-glow-1', bgSpec.glow1);
    root.style.setProperty('--nexus-glow-2', bgSpec.glow2);
    root.style.setProperty('--nexus-glow-3', bgSpec.glow3);
  }, [config]);

  const updateConfig = (patch: Partial<NexusGlassWebConfig>) => {
    setConfig((prev) => ({ ...prev, ...patch }));
  };

  const resetConfig = () => setConfig(DEFAULT_GLASS_CONFIG);

  return (
    <GlassThemeContext.Provider value={{ config, updateConfig, resetConfig }}>
      {children}
    </GlassThemeContext.Provider>
  );
};

export function useGlassTheme() {
  return useContext(GlassThemeContext);
}
