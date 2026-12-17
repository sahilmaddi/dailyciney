import { useRef, type ReactNode } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import type { MovieSummary } from '../types';
import { MovieCard } from './MovieCard';

export interface RowItem {
  movie: MovieSummary;
  /** Date to show under the poster, if different from the film's first release date */
  date?: string;
}

interface PosterRowProps {
  title: string;
  subtitle?: ReactNode;
  items: RowItem[];
  loading?: boolean;
  todayIso: string;
  savedIds: number[];
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
  onSeeAll?: () => void;
  seeAllLabel?: string;
  emptyText?: string;
  /** Larger posters for the lead row */
  large?: boolean;
  headerExtra?: ReactNode;
  /** Full-width content between the header and the posters (e.g. filter chips) */
  below?: ReactNode;
}

/** A titled, horizontally scrolling row of posters. */
export function PosterRow({
  title,
  subtitle,
  items,
  loading,
  todayIso,
  savedIds,
  onToggleSave,
  onSelect,
  onSeeAll,
  seeAllLabel = 'See all',
  emptyText = 'Nothing here yet.',
  large = false,
  headerExtra,
  below,
}: PosterRowProps) {
  const railRef = useRef<HTMLDivElement>(null);
  const width = large ? 'w-[176px] sm:w-[200px]' : 'w-[140px] sm:w-[158px]';

  function scrollBy(dir: 1 | -1) {
    const rail = railRef.current;
    if (rail) rail.scrollBy({ left: dir * rail.clientWidth * 0.85, behavior: 'smooth' });
  }

  return (
    <section aria-label={title}>
      <div className="mb-3 flex flex-wrap items-end justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <h2 className="font-display text-[28px] leading-none font-bold text-zinc-50 sm:text-[32px]">{title}</h2>
          {subtitle && <p className="mt-1.5 text-sm text-zinc-400">{subtitle}</p>}
        </div>
        <div className="flex items-center gap-2">
          {headerExtra}
          {onSeeAll && (
            <button
              type="button"
              onClick={onSeeAll}
              className="rounded-full px-3 py-1.5 text-sm font-medium text-amber-300 hover:bg-amber-400/10"
            >
              {seeAllLabel}
            </button>
          )}
          {items.length > 4 && (
            <div className="hidden gap-1 sm:flex">
              <button
                type="button"
                aria-label={`Scroll ${title} left`}
                onClick={() => scrollBy(-1)}
                className="flex h-8 w-8 items-center justify-center rounded-full bg-zinc-900 text-zinc-300 hover:bg-zinc-800 hover:text-white"
              >
                <ChevronLeft className="h-4 w-4" />
              </button>
              <button
                type="button"
                aria-label={`Scroll ${title} right`}
                onClick={() => scrollBy(1)}
                className="flex h-8 w-8 items-center justify-center rounded-full bg-zinc-900 text-zinc-300 hover:bg-zinc-800 hover:text-white"
              >
                <ChevronRight className="h-4 w-4" />
              </button>
            </div>
          )}
        </div>
      </div>

      {below && <div className="mb-4">{below}</div>}

      {loading && items.length === 0 ? (
        <div className="flex gap-4 overflow-hidden">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className={`${width} shrink-0`}>
              <div className="poster-loading aspect-[2/3] rounded-lg" />
              <div className="poster-loading mt-2.5 h-4 w-3/4 rounded" />
            </div>
          ))}
        </div>
      ) : items.length === 0 ? (
        <p className="rounded-lg border border-dashed border-zinc-800 px-4 py-6 text-sm text-zinc-400">{emptyText}</p>
      ) : (
        <div
          ref={railRef}
          className="rail -mx-4 flex scroll-px-4 gap-4 overflow-x-auto px-4 pb-3 sm:-mx-6 sm:scroll-px-6 sm:px-6"
        >
          {items.map(({ movie, date }) => (
            <MovieCard
              key={`${movie.id}-${date ?? ''}`}
              movie={movie}
              todayIso={todayIso}
              dateOverride={date}
              isSaved={savedIds.includes(movie.id)}
              onToggleSave={onToggleSave}
              onSelect={onSelect}
              className={`${width} shrink-0`}
            />
          ))}
        </div>
      )}
    </section>
  );
}
