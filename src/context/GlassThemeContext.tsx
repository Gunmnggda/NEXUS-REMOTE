import React, { createContext, useContext, useEffect, useState } from 'react';

export type WebBackgroundStyle =
  | 'AURORA_BIRU'
  | 'KACA_HITAM'
  | 'SIAN_ELEKTRIK'
  | 'UNGU_KOSMIK';

export interface NexusGlassWebConfig {
  glassTransparency: number; // 0.35..0.92
  blurIntensity: number; // 0..36 px
  borderOpacity: number; // 0.08..0.60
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
  glassTransparency: 0.68,
  blurIntensity: 20,
  borderOpacity: 0.22,
  glowIntensity: 0.55,
  animationSpeed: 1.0,
  reducedAnimation: false,
  glassRadius: 20,
  backgroundStyle: 'AURORA_BIRU',
  dynamicLightEffects: true,
  monitoringRetentionCap: 60,
  autoRefreshEnabled: true,
  autoRefreshIntervalSec: 20,
};

const STORAGE_KEY = 'nexus_liquid_glass_config_v1';

const BACKGROUND_VARS: Record<WebBackgroundStyle, { bg: string; glow1: string; glow2: string; glow3: string }> = {
  AURORA_BIRU: {
    bg: '#060B18',
    glow1: 'rgba(37, 99, 235, 0.22)',
    glow2: 'rgba(6, 182, 212, 0.16)',
    glow3: 'rgba(124, 58, 237, 0.14)',
  },
  KACA_HITAM: {
    bg: '#030509',
    glow1: 'rgba(96, 165, 250, 0.12)',
    glow2: 'rgba(52, 211, 153, 0.10)',
    glow3: 'rgba(148, 163, 184, 0.08)',
  },
  SIAN_ELEKTRIK: {
    bg: '#030B14',
    glow1: 'rgba(34, 211, 238, 0.24)',
    glow2: 'rgba(59, 130, 246, 0.18)',
    glow3: 'rgba(14, 165, 233, 0.14)',
  },
  UNGU_KOSMIK: {
    bg: '#070514',
    glow1: 'rgba(167, 139, 250, 0.24)',
    glow2: 'rgba(34, 211, 238, 0.15)',
    glow3: 'rgba(192, 132, 252, 0.16)',
  },
};

function loadConfig(): NexusGlassWebConfig {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_GLASS_CONFIG;
    return { ...DEFAULT_GLASS_CONFIG, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_GLASS_CONFIG;
  }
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
    const topAlpha = Math.max(0.28, Math.min(0.88, 0.90 - config.glassTransparency * 0.48));
    const botAlpha = Math.max(0.20, Math.min(0.76, topAlpha * 0.78));
    const bgSpec = BACKGROUND_VARS[config.backgroundStyle] || BACKGROUND_VARS.AURORA_BIRU;

    root.style.setProperty('--nexus-glass-top', `rgba(15, 23, 42, ${topAlpha.toFixed(2)})`);
    root.style.setProperty('--nexus-glass-bottom', `rgba(7, 11, 24, ${botAlpha.toFixed(2)})`);
    root.style.setProperty('--nexus-blur', `${config.blurIntensity}px`);
    root.style.setProperty('--nexus-border-alpha', `${config.borderOpacity}`);
    root.style.setProperty('--nexus-glow-opacity', `${config.glowIntensity}`);
    root.style.setProperty('--nexus-radius', `${config.glassRadius}px`);
    root.style.setProperty('--nexus-anim-ms', config.reducedAnimation ? '0ms' : `${Math.round(200 / config.animationSpeed)}ms`);
    root.style.setProperty('--nexus-spec-alpha', config.dynamicLightEffects ? `${(0.05 + config.glowIntensity * 0.1).toFixed(3)}` : '0');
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
