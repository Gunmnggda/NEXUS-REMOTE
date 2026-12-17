import React from 'react';
import { useGlassTheme } from '../context/GlassThemeContext';
import animeWallpaperUrl from '../assets/images/theme_anime_dark_glass_1797520795222.jpg';
import cobaltLiquidWallpaperUrl from '../assets/images/theme_cobalt_liquid_glass_1797520794735.jpg';
import conanMangaUrl from '../assets/images/nexus_theme_conan_manga.jpg';
import conanGlassUrl from '../assets/images/nexus_theme_conan_glass.jpg';
import crimsonLadyUrl from '../assets/images/nexus_theme_crimson_lady.jpg';
import saitamaSuitUrl from '../assets/images/nexus_theme_saitama_suit.jpg';
import saitamaMangaUrl from '../assets/images/nexus_theme_saitama_manga.jpg';

export const ThemeBackdrop: React.FC = () => {
  const { config } = useGlassTheme();
  const style = config.backgroundStyle;
  const isAnime = style === 'KACA_GELAP_ANIME';
  const isCobalt = style === 'KACA_CAIR_BENING';
  const isConan = style === 'DETEKTIF_CONAN_KOMIK';
  const isSaitama = style === 'SAITAMA_KOMIK';
  const isCrimson = style === 'PUTRI_PITA_MERAH';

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

      {isConan && (
        <>
          <img
            src={conanMangaUrl}
            alt=""
            className="absolute inset-0 w-full h-full object-cover object-center opacity-25 select-none"
          />
          <img
            src={conanGlassUrl}
            alt=""
            className="absolute inset-x-0 top-0 w-full h-full object-cover object-top opacity-85 mix-blend-lighten select-none"
          />
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(12,8,5,0.12) 0%, rgba(12,8,5,0.44) 36%, rgba(8,6,4,0.84) 70%, rgba(7,5,4,0.95) 100%)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[440px] h-[440px] rounded-full bg-amber-400/18 blur-[125px]" />
          <div className="nexus-orb-slow absolute top-1/3 -right-20 w-[420px] h-[420px] rounded-full bg-red-500/14 blur-[130px]" />
        </>
      )}

      {isSaitama && (
        <>
          <img
            src={saitamaMangaUrl}
            alt=""
            className="absolute inset-0 w-full h-full object-cover object-center opacity-25 select-none"
          />
          <img
            src={saitamaSuitUrl}
            alt=""
            className="absolute inset-x-0 top-0 w-full h-full object-cover object-top opacity-85 select-none"
          />
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(6,6,8,0.14) 0%, rgba(6,6,8,0.42) 36%, rgba(5,5,7,0.84) 70%, rgba(5,5,7,0.95) 100%)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[440px] h-[440px] rounded-full bg-yellow-400/16 blur-[125px]" />
          <div className="nexus-orb-slow absolute top-1/3 -right-20 w-[420px] h-[420px] rounded-full bg-red-500/14 blur-[130px]" />
        </>
      )}

      {isCrimson && (
        <>
          <img
            src={crimsonLadyUrl}
            alt=""
            className="absolute inset-x-0 top-0 w-full h-full object-cover object-top opacity-92 select-none"
          />
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(8,1,4,0.10) 0%, rgba(16,2,8,0.40) 36%, rgba(10,2,5,0.84) 72%, rgba(5,1,3,0.95) 100%)',
            }}
          />
          <div className="nexus-orb absolute -top-24 -left-16 w-[440px] h-[440px] rounded-full bg-rose-500/20 blur-[125px]" />
          <div className="nexus-orb-slow absolute top-1/3 -right-20 w-[420px] h-[420px] rounded-full bg-red-600/16 blur-[130px]" />
        </>
      )}

      {style === 'KACA_BENING' && (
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
