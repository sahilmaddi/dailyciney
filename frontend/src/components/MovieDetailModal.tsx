import { useEffect, useState, type ReactNode } from 'react';
import { Bookmark, X } from 'lucide-react';
import { api } from '../api';
import type { CountryRelease, MovieDetail } from '../types';
import { bucketMeta, dayParts, releaseLabel, releaseTypeLabel, sourceLabel } from '../utils';
import { PosterImage } from './PosterImage';

interface MovieDetailModalProps {
  movieId: number | null;
  todayIso: string;
  isSaved: boolean;
  onToggleSave: (id: number) => void;
  onClose: () => void;
}

export function MovieDetailModal({ movieId, todayIso, isSaved, onToggleSave, onClose }: MovieDetailModalProps) {
  const [movie, setMovie] = useState<MovieDetail | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Close with Escape
  useEffect(() => {
    if (movieId == null) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [movieId, onClose]);

  useEffect(() => {
    if (movieId == null) {
      setMovie(null);
      return;
    }
    let active = true;
    setLoading(true);
    setError(null);
    setMovie(null);
    api
      .getMovie(movieId)
      .then((data) => active && setMovie(data))
      .catch((err: Error) => active && setError(err.message))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [movieId]);

  if (movieId == null) return null;

  const status = movie ? bucketMeta(movie.releaseBucket) : null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 backdrop-blur-sm sm:items-center sm:p-6"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={movie?.title ?? 'Film details'}
        onClick={(e) => e.stopPropagation()}
        className="relative max-h-[92vh] w-full max-w-4xl overflow-y-auto rounded-t-2xl bg-zinc-900 shadow-2xl ring-1 ring-white/10 sm:rounded-2xl"
      >
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="absolute top-3 right-3 z-10 flex h-9 w-9 items-center justify-center rounded-full bg-zinc-950/70 text-zinc-200 backdrop-blur hover:bg-zinc-950 hover:text-white"
        >
          <X className="h-4 w-4" />
        </button>

        {loading && (
          <div className="grid gap-6 p-6 sm:grid-cols-[240px_1fr]">
            <div className="poster-loading aspect-[2/3] w-40 rounded-lg sm:w-full" />
            <div className="space-y-3 pt-2">
              <div className="poster-loading h-10 w-2/3 rounded" />
              <div className="poster-loading h-4 w-1/2 rounded" />
              <div className="poster-loading h-24 rounded" />
            </div>
          </div>
        )}

        {error && <p className="p-8 text-center text-sm text-rose-300">Couldn’t load this film: {error}</p>}

        {movie && !loading && (
          <div className="grid gap-6 p-5 sm:grid-cols-[240px_minmax(0,1fr)] sm:gap-8 sm:p-7">
            <div className="flex gap-4 sm:block">
              <PosterImage
                movie={movie}
                size="lg"
                eager
                className="aspect-[2/3] w-32 shrink-0 rounded-lg ring-1 ring-white/10 sm:w-full"
              />
              <button
                type="button"
                onClick={() => onToggleSave(movie.id)}
                aria-pressed={isSaved}
                className={`mt-auto inline-flex h-10 items-center justify-center gap-2 self-end rounded-full px-4 text-sm font-semibold transition sm:mt-4 sm:w-full ${
                  isSaved ? 'bg-amber-400 text-zinc-950 hover:bg-amber-300' : 'bg-zinc-800 text-zinc-100 hover:bg-zinc-700'
                }`}
              >
                <Bookmark className={`h-4 w-4 ${isSaved ? 'fill-zinc-950' : ''}`} />
                {isSaved ? 'In your watchlist' : 'Add to watchlist'}
              </button>
            </div>

            <div className="min-w-0">
              {status && (
                <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-medium ${status.badgeClass}`}>
                  <span className={`h-1.5 w-1.5 rounded-full ${status.dotClass}`} />
                  {status.label}
                </span>
              )}
              <h2 className="mt-3 pr-10 font-display text-[44px] leading-[0.95] font-extrabold text-zinc-50 sm:text-[56px]">
                {movie.title}
              </h2>
              {movie.originalTitle && movie.originalTitle !== movie.title && (
                <p className="mt-1 text-base text-zinc-300">{movie.originalTitle}</p>
              )}

              <dl className="mt-5 grid grid-cols-2 gap-x-6 gap-y-3 text-sm sm:grid-cols-3">
                <Fact label="Release">{releaseLabel(movie.primaryReleaseDate, todayIso)}</Fact>
                <Fact label="Language">{movie.originalLanguageName}</Fact>
                {movie.runtimeMinutes != null && movie.runtimeMinutes > 0 && (
                  <Fact label="Runtime">
                    {Math.floor(movie.runtimeMinutes / 60) > 0 && `${Math.floor(movie.runtimeMinutes / 60)}h `}
                    {movie.runtimeMinutes % 60}m
                  </Fact>
                )}
                {movie.genres && <Fact label="Genre">{movie.genres}</Fact>}
                {movie.voteAverage > 0 && (
                  <Fact label="Rating">
                    {movie.voteAverage.toFixed(1)}
                    <span className="text-zinc-500"> / 10 from {movie.voteCount.toLocaleString()}</span>
                  </Fact>
                )}
                {movie.director && <Fact label="Director">{movie.director}</Fact>}
              </dl>

              {movie.overview && <p className="mt-5 max-w-[68ch] text-[15px] leading-relaxed text-zinc-300">{movie.overview}</p>}

              {movie.castSummary && (
                <p className="mt-4 max-w-[68ch] text-sm text-zinc-400">
                  <span className="text-zinc-500">Cast </span>
                  {movie.castSummary}
                </p>
              )}

              <ReleaseList releases={movie.countryReleases} todayIso={todayIso} />

              <p className="mt-6 text-xs text-zinc-500">Source: {sourceLabel(movie.source)}</p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-xs text-zinc-500">{label}</dt>
      <dd className="mt-0.5 text-zinc-100">{children}</dd>
    </div>
  );
}

function ReleaseList({ releases, todayIso }: { releases: CountryRelease[]; todayIso: string }) {
  if (releases.length === 0) return null;
  return (
    <section className="mt-7">
      <h3 className="font-display text-2xl font-bold text-zinc-100">
        Where and when it opens
        <span className="ml-2 font-sans text-sm font-normal text-zinc-500">
          {releases.length} {releases.length === 1 ? 'release' : 'releases'}
        </span>
      </h3>
      <ul className="mt-3 divide-y divide-zinc-800 rounded-xl bg-zinc-950/50 ring-1 ring-zinc-800">
        {releases.map((cr) => {
          const p = dayParts(cr.releaseDate);
          const isToday = cr.releaseDate === todayIso;
          return (
            <li key={cr.id} className="flex items-center gap-4 px-4 py-3">
              <div className="w-12 shrink-0 text-center">
                <p className={`font-display text-2xl leading-none font-bold ${isToday ? 'text-amber-400' : 'text-zinc-100'}`}>
                  {p.day}
                </p>
                <p className="text-[11px] text-zinc-400">
                  {p.month} {p.year !== Number(todayIso.slice(0, 4)) ? p.year : ''}
                </p>
              </div>
              <div className="min-w-0 flex-1">
                <p className="font-medium text-zinc-100">
                  {cr.countryName}
                  <span className="ml-2 text-xs font-normal text-zinc-500">{cr.continent}</span>
                </p>
                {cr.note && <p className="truncate text-xs text-zinc-400">{cr.note}</p>}
              </div>
              <div className="flex shrink-0 items-center gap-2 text-xs">
                {cr.certification && (
                  <span className="rounded border border-zinc-700 px-1.5 py-0.5 text-zinc-300">{cr.certification}</span>
                )}
                <span className="hidden text-zinc-400 sm:inline">{releaseTypeLabel(cr.releaseType)}</span>
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
