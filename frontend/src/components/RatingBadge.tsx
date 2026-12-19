interface RatingBadgeProps {
  /** IMDb rating out of 10. */
  imdb?: number | null;
  /** Rotten Tomatoes score in percent. */
  rt?: number | null;
  /** sm for small posters and list rows. */
  size?: 'sm' | 'md';
  /** True while the ratings are still being looked up: nothing is shown yet. */
  pending?: boolean;
  className?: string;
}

/**
 * "7.8 | 92%": the IMDb rating, then the Rotten Tomatoes score. Sits in the top right corner of posters, or next to a
 * title where the poster is too small. A rating that doesn't exist (yet) shows as "N/A". Hovering over it says which
 * number is which; on touch screens, which can't hover, the badge reads "IMDb 7.8 | RT 92%" instead.
 */
export function RatingBadge({ imdb, rt, size = 'md', pending = false, className = '' }: RatingBadgeProps) {
  if (pending) return null;
  const imdbText = imdb != null ? `${imdb.toFixed(1)} out of 10` : 'not available';
  const rtText = rt != null ? `${rt}%${rt >= 60 ? ' (fresh)' : ' (rotten)'}` : 'not available';
  // The hover note is placed against the badge, so the badge needs a position (absolute ones already have it).
  const position = /\babsolute\b/.test(className) ? '' : 'relative';
  const sizing = size === 'sm' ? 'gap-0.5 px-1 py-[2px] text-[10.5px]' : 'gap-1 px-1.5 py-[3px] text-[11.5px]';
  return (
    <span
      role="img"
      aria-label={`IMDb rating ${imdbText}, Rotten Tomatoes ${rtText}`}
      className={`rating-badge z-10 inline-flex shrink-0 cursor-help ${position} ${className}`}
    >
      <span
        className={`inline-flex items-center rounded-md bg-black/80 leading-none font-semibold whitespace-nowrap tabular-nums shadow-md ring-1 ring-white/10 backdrop-blur-sm ${sizing}`}
      >
        {/* Touch screens can't hover, so there the badge names its numbers itself (see .rating-tag in index.css). */}
        <span className="rating-tag font-bold text-[#f5c518]" aria-hidden="true">
          IMDb
        </span>
        <span className={imdb != null ? 'text-[#f5c518]' : 'text-white/60'}>{imdb != null ? imdb.toFixed(1) : 'N/A'}</span>
        <span className="text-white/40" aria-hidden="true">
          |
        </span>
        <span className="rating-tag font-bold text-[#ff6a4d]" aria-hidden="true">
          RT
        </span>
        <span className={rt != null ? (rt >= 60 ? 'text-[#ff6a4d]' : 'text-[#9fd356]') : 'text-white/60'}>{rt != null ? `${rt}%` : 'N/A'}</span>
      </span>
      {/* Which number is which, on hover. */}
      <span
        aria-hidden="true"
        className="rating-note pointer-events-none absolute top-full right-0 z-30 mt-1.5 hidden min-w-max rounded-lg bg-zinc-950/95 px-2.5 py-2 text-left text-[11.5px] leading-snug font-normal text-zinc-100 shadow-xl ring-1 ring-white/15"
      >
        <span className="flex items-baseline justify-between gap-4">
          <span className="font-semibold text-[#f5c518]">IMDb</span>
          <span>{imdb != null ? `${imdb.toFixed(1)} / 10` : 'No rating yet'}</span>
        </span>
        <span className="mt-0.5 flex items-baseline justify-between gap-4">
          <span className="font-semibold text-[#ff6a4d]">Rotten Tomatoes</span>
          <span>{rt != null ? `${rt}%` : 'No score yet'}</span>
        </span>
      </span>
    </span>
  );
}
