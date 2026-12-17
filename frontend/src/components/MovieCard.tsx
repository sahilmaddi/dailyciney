import { Bookmark, Eye, Heart } from 'lucide-react';
import { useAuth } from '../auth';
import type { MovieSummary } from '../types';
import { countryLabel, releaseLabel } from '../utils';
import { PosterImage } from './PosterImage';
import { RatingBadge } from './RatingBadge';
import { StarsText } from './social/Stars';

interface MovieCardProps {
  movie: MovieSummary;
  todayIso: string;
  isSaved: boolean;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
  /** Overrides the date shown under the poster (e.g. the day it opens in a given country) */
  dateOverride?: string;
  className?: string;
}

/** A poster with the title and opening date underneath, like a cinema lobby card. */
export function MovieCard({
  movie,
  todayIso,
  isSaved,
  onToggleSave,
  onSelect,
  dateOverride,
  className = '',
}: MovieCardProps) {
  const { me, library } = useAuth();
  const myRating = me ? library.ratings[movie.id] : undefined;
  const watched = me ? library.watched.includes(movie.id) : false;
  const liked = me ? library.liked.includes(movie.id) : false;
  const date = dateOverride ?? movie.primaryReleaseDate;
  const postponed = movie.releaseStatus === 'POSTPONED';
  const label = postponed ? 'Postponed' : releaseLabel(date, todayIso);
  const opensToday = label === 'Opens today';
  const countries = movie.sampleCountries;

  return (
    <article className={`group relative flex flex-col ${className}`}>
      <button
        type="button"
        onClick={() => onSelect(movie.id)}
        className="relative block w-full overflow-hidden rounded-lg text-left ring-1 ring-white/5 transition hover:ring-amber-400/60 focus-visible:ring-2 focus-visible:ring-amber-400 focus-visible:outline-none"
        aria-label={`${movie.title}, ${label}. Open details`}
      >
        <PosterImage movie={movie} className="aspect-[2/3] w-full" />
        <RatingBadge imdb={movie.imdbRating} rt={movie.rtScore} className="absolute top-2 right-2" />
        {opensToday && (
          <span className="absolute bottom-2 left-2 rounded-md bg-amber-400 px-2 py-0.5 text-[11px] font-semibold text-zinc-950 shadow">
            Opens today
          </span>
        )}
        {(watched || myRating) && (
          <span className="absolute right-0 bottom-0 left-0 flex items-center gap-1.5 bg-gradient-to-t from-black/85 to-transparent px-2 pt-5 pb-1.5 text-xs">
            {watched && <Eye className="h-3.5 w-3.5 text-emerald-300" aria-label="You watched this" />}
            <StarsText rating={myRating} />
            {liked && <Heart className="h-3 w-3 fill-rose-400 text-rose-400" aria-label="You liked this" />}
          </span>
        )}
      </button>

      <button
        type="button"
        onClick={() => onToggleSave(movie.id)}
        aria-label={isSaved ? `Remove ${movie.title} from watchlist` : `Save ${movie.title} to watchlist`}
        aria-pressed={isSaved}
        className={`absolute top-2 left-2 flex h-8 w-8 items-center justify-center rounded-full backdrop-blur-md transition focus-visible:opacity-100 ${
          isSaved
            ? 'bg-amber-400 text-zinc-950 opacity-100'
            : 'bg-zinc-950/70 text-zinc-100 opacity-0 group-hover:opacity-100 hover:bg-zinc-950/90 [@media(hover:none)]:opacity-100'
        }`}
      >
        <Bookmark className={`h-4 w-4 ${isSaved ? 'fill-zinc-950' : ''}`} />
      </button>

      <div className="mt-2.5 min-w-0 px-0.5">
        <h3 className="text-[15px] leading-snug font-semibold text-zinc-50 line-clamp-2">
          <button
            type="button"
            onClick={() => onSelect(movie.id)}
            className="text-left hover:text-amber-300 focus-visible:outline-none"
            tabIndex={-1}
          >
            {movie.title}
          </button>
        </h3>
        <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-zinc-400">
          <span className={opensToday ? 'font-medium text-amber-300' : postponed ? 'font-medium text-rose-300' : ''}>{label}</span>
          <span className="text-zinc-500">{movie.originalLanguageName}</span>
          {/* Country names rather than flag emoji: Windows browsers show flags as plain letters. */}
          {countries.length > 0 && (
            <span className="text-zinc-500" title={movie.sampleCountries.map((c) => c.countryName).join(', ')}>
              {countryLabel(movie)}
            </span>
          )}
        </div>
      </div>
    </article>
  );
}
