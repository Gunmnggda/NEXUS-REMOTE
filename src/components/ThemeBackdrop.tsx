import React from 'react';
import { useGlassTheme } from '../context/GlassThemeContext';
import animeWallpaperUrl from '../assets/images/theme_anime_dark_glass_1797520795222.jpg';
import cobaltLiquidWallpaperUrl from '../assets/images/theme_cobalt_liquid_glass_1797520794735.jpg';

export const ThemeBackdrop: React.FC = () => {
  const { config } = useGlassTheme();
  const isAnime = config.backgroundStyle === 'KACA_GELAP_ANIME';
  const isCobalt = config.backgroundStyle === 'KACA_CAIR_BENING';

  return (
    <div className="pointer-events-none fixed inset-0 overflow-hidden z-0" aria-hidden="true">
      {isAnime && (
        <>
          <img
            src={animeWallpaperUrl}
            alt=""
            className="absolute inset-x-0 top-0 w-full h-full object-cover object-top opacity-95 select-none"
          />
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(4,4,6,0.12) 0%, rgba(4,4,6,0.38) 38%, rgba(5,5,7,0.82) 72%, rgba(4,4,6,0.95) 100%)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[420px] h-[420px] rounded-full bg-white/10 blur-[120px]" />
          <div className="nexus-orb-slow absolute top-1/3 -right-24 w-[420px] h-[420px] rounded-full bg-zinc-200/8 blur-[130px]" />
        </>
      )}

      {isCobalt && (
        <>
          <img
            src={cobaltLiquidWallpaperUrl}
            alt=""
            className="absolute inset-0 w-full h-full object-cover object-center opacity-95 select-none"
          />
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(2,7,24,0.32) 0%, rgba(4,14,46,0.28) 45%, rgba(2,7,24,0.68) 100%)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[460px] h-[460px] rounded-full bg-blue-500/22 blur-[125px]" />
          <div className="nexus-orb-slow absolute top-1/4 -right-20 w-[440px] h-[440px] rounded-full bg-sky-400/16 blur-[130px]" />
          <div className="nexus-orb absolute -bottom-24 left-1/3 w-[400px] h-[400px] rounded-full bg-blue-600/18 blur-[120px]" />
        </>
      )}

      {!isAnime && !isCobalt && (
        <>
          {/* Pure Obsidian Crystal Diagonal Silver Light Beam (zero blue/purple/rainbow) */}
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(135deg, #020203 0%, #060709 42%, #0B0C0F 56%, #020203 100%)',
            }}
          />
          <div
            className="absolute -inset-x-1/4 top-[14%] h-[260px] -rotate-[24deg] opacity-60"
            style={{
              background:
                'linear-gradient(180deg, transparent 0%, rgba(255,255,255,0.06) 44%, rgba(255,255,255,0.12) 50%, rgba(255,255,255,0.04) 56%, transparent 100%)',
              filter: 'blur(26px)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[440px] h-[440px] rounded-full bg-white/10 blur-[125px]" />
          <div className="nexus-orb-slow absolute top-1/3 -right-20 w-[440px] h-[440px] rounded-full bg-zinc-200/8 blur-[130px]" />
        </>
      )}
    </div>
  );
};
