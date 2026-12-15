import React, { useRef, useState } from 'react';

export interface LiquidLensNavItem {
  id: string;
  label: string;
  shortLabel: string;
  icon: React.ReactNode;
  badge?: number;
}

interface LiquidGlassMobileDockProps {
  items: LiquidLensNavItem[];
  activeId: string;
  onSelect: (id: string) => void;
}

/**
 * Floating iOS 26 Chromatic Liquid Glass Dock with continuous horizontal
 * magnifying-lens sliding & touch/pointer scrubbing + prismatic rim refraction.
 */
export const LiquidGlassMobileDock: React.FC<LiquidGlassMobileDockProps> = ({
  items,
  activeId,
  onSelect,
}) => {
  const trackRef = useRef<HTMLDivElement | null>(null);
  const [draggingIndex, setDraggingIndex] = useState<number | null>(null);
  const [isDragging, setIsDragging] = useState(false);

  const activeIdx = Math.max(
    0,
    items.findIndex((it) => it.id === activeId)
  );
  const floatIdx = draggingIndex ?? activeIdx;
  const count = Math.max(1, items.length);

  const indexFromClientX = (clientX: number): number => {
    const el = trackRef.current;
    if (!el || count <= 1) return 0;
    const rect = el.getBoundingClientRect();
    const rel = Math.max(0, Math.min(rect.width - 1, clientX - rect.left));
    const slotW = rect.width / count;
    const raw = (rel - slotW * 0.5) / slotW;
    return Math.max(0, Math.min(count - 1, raw));
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    e.currentTarget.setPointerCapture(e.pointerId);
    setIsDragging(true);
    setDraggingIndex(indexFromClientX(e.clientX));
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!isDragging) return;
    setDraggingIndex(indexFromClientX(e.clientX));
  };

  const finishScrub = (clientX?: number) => {
    if (!isDragging) return;
    const finalFloat = clientX !== undefined ? indexFromClientX(clientX) : floatIdx;
    const snapped = Math.max(0, Math.min(count - 1, Math.round(finalFloat)));
    setIsDragging(false);
    setDraggingIndex(null);
    const chosen = items[snapped];
    if (chosen && chosen.id !== activeId) {
      onSelect(chosen.id);
    }
  };

  const leftPct = (floatIdx / count) * 100;
  const slotWidthPct = 100 / count;

  return (
    <nav
      aria-label="Navigasi cepat bawah"
      className="lg:hidden fixed bottom-3 inset-x-3 z-30 glass-dock rounded-full p-1.5 select-none touch-none"
    >
      <div
        ref={trackRef}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={(e) => finishScrub(e.clientX)}
        onPointerCancel={() => finishScrub()}
        className="relative grid w-full"
        style={{ gridTemplateColumns: `repeat(${count}, minmax(0, 1fr))` }}
      >
        {/* Sliding Chromatic Magnifying Liquid Glass Lens Bubble */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute top-0 bottom-0 z-10 liquid-lens-bubble rounded-full"
          style={{
            width: `${slotWidthPct}%`,
            transform: `translate3d(${floatIdx * 100}%, 0, 0) scale(${
              isDragging ? 1.11 : 1.03
            }, ${isDragging ? 1.13 : 1.04})`,
            left: 0,
            transition: isDragging
              ? 'transform 45ms linear'
              : 'transform 380ms cubic-bezier(0.22, 1.28, 0.36, 1)',
            willChange: 'transform',
          }}
        />

        {items.map((item, idx) => {
          const dist = Math.abs(floatIdx - idx);
          const proximity = Math.max(0, 1 - dist);
          const scale = 0.96 + proximity * 0.14;
          const isHighlighted = proximity > 0.5;

          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelect(item.id)}
              style={{
                transform: `scale(${scale.toFixed(3)})`,
                left: undefined,
                transition: isDragging
                  ? 'transform 60ms linear, color 80ms linear'
                  : 'transform 340ms cubic-bezier(0.22, 1.28, 0.36, 1), color 220ms ease',
              }}
              className={`relative z-20 flex flex-col items-center justify-center px-2 py-1.5 rounded-full text-[10px] font-medium cursor-pointer whitespace-nowrap ${
                isHighlighted ? 'text-white font-semibold' : 'text-zinc-200/80 hover:text-white'
              }`}
              data-lens-left={leftPct}
            >
              <span className="relative">
                {item.icon}
                {item.badge !== undefined && item.badge > 0 && (
                  <span className="absolute -top-1.5 -right-2.5 min-w-[16px] h-4 px-1 rounded-full bg-emerald-500 text-zinc-950 text-[9px] font-bold flex items-center justify-center tabular-nums">
                    {item.badge > 99 ? '99+' : item.badge}
                  </span>
                )}
              </span>
              <span className="mt-0.5 truncate max-w-full">{item.shortLabel}</span>
            </button>
          );
        })}
      </div>
    </nav>
  );
};

interface LiquidGlassSidebarNavProps {
  items: LiquidLensNavItem[];
  activeId: string;
  onSelect: (id: string) => void;
}

/**
 * Desktop Vertical Navigation with gliding iOS 26 Chromatic Liquid Glass Lens Capsule.
 */
export const LiquidGlassSidebarNav: React.FC<LiquidGlassSidebarNavProps> = ({
  items,
  activeId,
  onSelect,
}) => {
  const activeIdx = Math.max(
    0,
    items.findIndex((it) => it.id === activeId)
  );
  const [hoveredIdx, setHoveredIdx] = useState<number | null>(null);
  const targetIdx = hoveredIdx ?? activeIdx;

  return (
    <nav className="flex-1 px-3 py-4 relative">
      <div className="relative flex flex-col gap-1.5">
        {/* Continuous Sliding Chromatic Liquid Glass Lens Capsule */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute left-0 right-0 h-[42px] rounded-2xl liquid-lens-bubble z-0"
          style={{
            transform: `translate3d(0, ${targetIdx * 48}px, 0) scale(${
              hoveredIdx !== null && hoveredIdx !== activeIdx ? 1.02 : 1.0
            })`,
            transition: 'transform 360ms cubic-bezier(0.22, 1.24, 0.36, 1)',
            willChange: 'transform',
          }}
        />

        {items.map((item, idx) => {
          const active = activeId === item.id;
          const highlighted = targetIdx === idx;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelect(item.id)}
              onMouseEnter={() => setHoveredIdx(idx)}
              onMouseLeave={() => setHoveredIdx(null)}
              style={{
                transform: `scale(${highlighted ? 1.025 : 1})`,
                transition: 'transform 260ms cubic-bezier(0.22, 1.24, 0.36, 1), color 180ms ease',
              }}
              className={`relative z-10 h-[42px] w-full px-3.5 rounded-2xl text-xs font-medium flex items-center justify-between gap-2 cursor-pointer whitespace-nowrap shrink-0 ${
                active || highlighted ? 'text-white font-semibold' : 'text-zinc-300 hover:text-white'
              }`}
            >
              <span className="flex items-center gap-2.5 whitespace-nowrap">
                {item.icon}
                <span>{item.label}</span>
              </span>
              {item.badge !== undefined && (
                <span className="font-mono text-[11px] text-white tabular-nums px-2 py-0.5 rounded-full bg-white/15 border border-white/28">
                  {item.badge}
                </span>
              )}
            </button>
          );
        })}
      </div>
    </nav>
  );
};
