import React, { createContext, useContext, useEffect, useState } from 'react';

export type WebBackgroundStyle =
  | 'KACA_BENING'
  | 'KRISTAL_GELAP'
  | 'EMBUN_PERAK'
  | 'OBSIDIAN_MURNI';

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
  glassTransparency: 0.72,
  blurIntensity: 32,
  borderOpacity: 0.30,
  glowIntensity: 0.65,
  animationSpeed: 1.0,
  reducedAnimation: false,
  glassRadius: 26,
  backgroundStyle: 'KACA_BENING',
  dynamicLightEffects: true,
  monitoringRetentionCap: 60,
  autoRefreshEnabled: true,
  autoRefreshIntervalSec: 20,
};

const STORAGE_KEY = 'nexus_liquid_glass_config_v2';

const BACKGROUND_VARS: Record<WebBackgroundStyle, { bg: string; glow1: string; glow2: string; glow3: string }> = {
  KACA_BENING: {
    bg: '#07080B',
    glow1: 'rgba(255, 255, 255, 0.13)',
    glow2: 'rgba(228, 228, 231, 0.10)',
    glow3: 'rgba(212, 212, 216, 0.08)',
  },
  KRISTAL_GELAP: {
    bg: '#040507',
    glow1: 'rgba(255, 255, 255, 0.10)',
    glow2: 'rgba(244, 244, 245, 0.07)',
    glow3: 'rgba(161, 161, 170, 0.06)',
  },
  EMBUN_PERAK: {
    bg: '#0B0C10',
    glow1: 'rgba(255, 255, 255, 0.16)',
    glow2: 'rgba(228, 228, 231, 0.12)',
    glow3: 'rgba(244, 244, 245, 0.09)',
  },
  OBSIDIAN_MURNI: {
    bg: '#060608',
    glow1: 'rgba(244, 244, 245, 0.11)',
    glow2: 'rgba(212, 212, 216, 0.08)',
    glow3: 'rgba(161, 161, 170, 0.07)',
  },
};

function loadConfig(): NexusGlassWebConfig {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_GLASS_CONFIG;
    const parsed = JSON.parse(raw) as Partial<NexusGlassWebConfig>;
    const validStyle =
      parsed.backgroundStyle && parsed.backgroundStyle in BACKGROUND_VARS
        ? parsed.backgroundStyle
        : 'KACA_BENING';
    return { ...DEFAULT_GLASS_CONFIG, ...parsed, backgroundStyle: validStyle };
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
    const topAlpha = Math.max(0.08, Math.min(0.24, 0.24 - config.glassTransparency * 0.14));
    const midAlpha = Math.max(0.03, Math.min(0.12, 0.11 - config.glassTransparency * 0.07));
    const botAlpha = Math.max(0.015, Math.min(0.07, 0.06 - config.glassTransparency * 0.04));
    const bgSpec = BACKGROUND_VARS[config.backgroundStyle] || BACKGROUND_VARS.KACA_BENING;

    root.style.setProperty('--nexus-glass-top', `rgba(255, 255, 255, ${topAlpha.toFixed(3)})`);
    root.style.setProperty('--nexus-glass-mid', `rgba(255, 255, 255, ${midAlpha.toFixed(3)})`);
    root.style.setProperty('--nexus-glass-bottom', `rgba(255, 255, 255, ${botAlpha.toFixed(3)})`);
    root.style.setProperty('--nexus-blur', `${config.blurIntensity}px`);
    root.style.setProperty('--nexus-border-alpha', `${config.borderOpacity}`);
    root.style.setProperty('--nexus-glow-opacity', `${config.glowIntensity}`);
    root.style.setProperty('--nexus-radius', `${config.glassRadius}px`);
    root.style.setProperty('--nexus-anim-ms', config.reducedAnimation ? '0ms' : `${Math.round(220 / config.animationSpeed)}ms`);
    root.style.setProperty('--nexus-spec-alpha', config.dynamicLightEffects ? `${(0.32 + config.glowIntensity * 0.34).toFixed(3)}` : '0.22');
    root.style.setProperty('--nexus-caustic-alpha', config.dynamicLightEffects ? `${(0.12 + config.glowIntensity * 0.18).toFixed(3)}` : '0.08');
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
