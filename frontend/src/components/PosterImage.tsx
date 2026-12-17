import { ImageOff } from 'lucide-react';
import { useMemo, useState } from 'react';
import type { MovieSummary } from '../types';
import { posterCandidates } from '../utils';

interface PosterImageProps {
  movie: Pick<MovieSummary, 'id' | 'title' | 'originalTitle' | 'posterUrl' | 'originalLanguageName' | 'originalLanguage'>;
  /** Text sizes for the drawn fallback poster */
  size?: 'sm' | 'md' | 'lg';
  className?: string;
  eager?: boolean;
}

// Fallback posters: deep two-tone washes that sit well next to real posters on the dark background.
const WASHES = [
  ['#1d4a4f', '#0a1c1f'],
  ['#5a3018', '#1a120d'],
  ['#21384f', '#0c1620'],
  ['#4d2a24', '#170f0e'],
  ['#2f4a2a', '#0f1a10'],
  ['#4f4120', '#181409'],
];

/**
 * Poster with a loading shimmer, a fade-in once loaded, automatic fallback through alternative image URLs,
 * and a drawn title poster when no image is available.
 */
export function PosterImage({ movie, size = 'md', className = '', eager = false }: PosterImageProps) {
  const candidates = useMemo(() => posterCandidates(movie.posterUrl), [movie.posterUrl]);
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState(false);
  // Reset during render (not in an effect) when the poster changes; an effect would run after a cached
  // image has already fired its load event and leave the poster invisible.
  const [trackedUrl, setTrackedUrl] = useState(movie.posterUrl);
  if (trackedUrl !== movie.posterUrl) {
    setTrackedUrl(movie.posterUrl);
    setAttempt(0);
    setLoaded(false);
  }

  const src = candidates[attempt];
  const [from, to] = WASHES[Math.abs(movie.id) % WASHES.length];
  const titleSize = size === 'sm' ? 'text-sm' : size === 'lg' ? 'text-4xl' : 'text-2xl';

  return (
    <div className={`relative overflow-hidden bg-zinc-900 ${className}`}>
      {src ? (
        <>
          {!loaded && <div className="poster-loading absolute inset-0" aria-hidden="true" />}
          <img
            key={src}
            ref={(el) => {
              // Cached images can finish before React listens for "load".
              if (el && el.complete && el.naturalWidth > 0 && !loaded) setLoaded(true);
            }}
            src={src}
            alt={`${movie.title} poster`}
            loading={eager ? 'eager' : 'lazy'}
            decoding="async"
            referrerPolicy="no-referrer"
            onLoad={() => setLoaded(true)}
            onError={() => {
              setLoaded(false);
              setAttempt((a) => a + 1);
            }}
            className={`h-full w-full object-cover transition-opacity duration-300 ${
              loaded ? 'opacity-100' : 'opacity-0'
            }`}
          />
        </>
      ) : (
        <div
          role="img"
          aria-label={`No poster available for ${movie.title}`}
          title="No poster available"
          className={`flex h-full w-full flex-col ${size === 'sm' ? 'items-center justify-center' : 'justify-end p-3'}`}
          style={{ background: `linear-gradient(160deg, ${from} 0%, ${to} 85%)` }}
        >
          {size === 'sm' ? (
            <ImageOff className="h-5 w-5 text-zinc-200/80" aria-hidden="true" />
          ) : (
            <div aria-hidden="true">
              <p className={`font-display font-bold leading-[0.95] text-zinc-50 ${titleSize} line-clamp-4 break-words`}>
                {movie.title}
              </p>
              {movie.originalTitle && movie.originalTitle !== movie.title && (
                <p className="mt-1 text-xs text-zinc-300/80 line-clamp-2">{movie.originalTitle}</p>
              )}
              <p className="mt-2 text-[11px] text-zinc-400">{movie.originalLanguageName || movie.originalLanguage}</p>
              <p
                className={`mt-2 inline-flex items-center gap-1.5 rounded-full bg-black/30 px-2 py-1 font-medium text-zinc-100 ${
                  size === 'lg' ? 'text-sm' : 'text-[11px]'
                }`}
              >
                <ImageOff className={size === 'lg' ? 'h-4 w-4' : 'h-3.5 w-3.5'} aria-hidden="true" />
                No poster available
              </p>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
