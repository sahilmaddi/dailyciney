import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Loader2, RotateCcw, Search } from 'lucide-react';
import { api, type MovieQueryParams } from '../api';
import type { GlobalStats, MovieSummary, ReleaseBucket } from '../types';
import { formatReleaseDate } from '../utils';
import type { BrowsePreset } from './HomeView';
import { MovieCard } from './MovieCard';
import { WatchlistCalendar } from './WatchlistCalendar';
import { useAuth } from '../auth';

interface BrowseViewProps {
  /** Country Browse starts filtered to ('' = worldwide); the watchlist ignores it. */
  region?: string;
  mode: 'browse' | 'watchlist';
  preset?: BrowsePreset;
  stats: GlobalStats | null;
  todayIso: string;
  savedIds: number[];
  refreshToken: number;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
  onGoHome: () => void;
}

/** Page size used for every backend request (the API caps pages at 100). */
const CHUNK_SIZE = 100;
/** How many more posters "Load more" reveals. */
const STEP = 30;

const CONTINENTS = ['Asia', 'Europe', 'North America', 'South America', 'Africa', 'Oceania'];

function mergeUnique(existing: MovieSummary[], incoming: MovieSummary[]): MovieSummary[] {
  const seen = new Set(existing.map((m) => m.id));
  const merged = [...existing];
  for (const m of incoming) {
    if (!seen.has(m.id)) {
      seen.add(m.id);
      merged.push(m);
    }
  }
  return merged;
}

/** Poster grid with filters; also used for the watchlist. */
export function BrowseView({
  region = '',
  mode,
  preset,
  stats,
  todayIso,
  savedIds,
  refreshToken,
  onToggleSave,
  onSelect,
  onGoHome,
}: BrowseViewProps) {
  const { me } = useAuth();
  const watchlist = mode === 'watchlist';
  // Default to what's in cinemas now, newest first; the watchlist shows everything.
  const [bucket, setBucket] = useState<ReleaseBucket | ''>(
    preset?.bucket ?? (watchlist || preset?.language ? '' : 'IN_THEATRES')
  );
  const [date, setDate] = useState('');
  const [country, setCountry] = useState(mode === 'watchlist' ? '' : region);
  const [continent, setContinent] = useState('');
  const [language, setLanguage] = useState(preset?.language ?? '');
  const [searchInput, setSearchInput] = useState('');
  const [q, setQ] = useState('');
  const [sortBy, setSortBy] = useState(preset?.sort ?? (watchlist ? 'date_asc' : 'date_desc'));

  const [movies, setMovies] = useState<MovieSummary[]>([]);
  const [visibleCount, setVisibleCount] = useState(STEP);
  const [totalElements, setTotalElements] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const requestSeq = useRef(0);
  const pagesLoaded = useRef(0);

  useEffect(() => {
    const t = setTimeout(() => setQ(searchInput.trim()), 250);
    return () => clearTimeout(t);
  }, [searchInput]);

  const idsKey = watchlist ? savedIds.join(',') : '';
  const watchlistEmpty = watchlist && !idsKey;

  const query = useMemo<MovieQueryParams>(
    () => ({
      ids: idsKey ? idsKey.split(',').map(Number) : undefined,
      bucket: date ? '' : bucket,
      date: date || undefined,
      country: country || undefined,
      continent: continent || undefined,
      language: language || undefined,
      q: q || undefined,
      sort: sortBy,
    }),
    [idsKey, bucket, date, country, continent, language, q, sortBy]
  );

  const loadMovies = useCallback(
    async (silent = false) => {
      const seq = ++requestSeq.current;
      if (watchlistEmpty) {
        setMovies([]);
        setTotalElements(0);
        setLoading(false);
        pagesLoaded.current = 0;
        return;
      }
      if (!silent) {
        setLoading(true);
        setError(null);
        setVisibleCount(STEP);
      }
      try {
        const pagesToLoad = silent ? Math.max(1, pagesLoaded.current) : 1;
        let collected: MovieSummary[] = [];
        let total = 0;
        let loaded = 0;
        for (let page = 0; page < pagesToLoad; page++) {
          const res = await api.listMovies({ ...query, page, size: CHUNK_SIZE });
          if (seq !== requestSeq.current) return;
          collected = mergeUnique(collected, res.content);
          total = res.totalElements;
          loaded = page + 1;
          if (res.last) break;
        }
        pagesLoaded.current = loaded;
        setMovies(collected);
        setTotalElements(total);
        setError(null);
      } catch (err) {
        if (seq === requestSeq.current && !silent) {
          setError(err instanceof Error ? err.message : 'Could not load films.');
        }
      } finally {
        if (seq === requestSeq.current) setLoading(false);
      }
    },
    [query, watchlistEmpty]
  );

  useEffect(() => {
    loadMovies();
  }, [loadMovies]);

  // New data from a running sync: refresh quietly, keeping what is already on screen.
  const firstRefresh = useRef(true);
  useEffect(() => {
    if (firstRefresh.current) {
      firstRefresh.current = false;
      return;
    }
    loadMovies(true);
    // Only on refreshToken changes: filter changes already trigger a full reload above.
  }, [refreshToken]);

  async function fetchUntil(target: number): Promise<boolean> {
    const seq = requestSeq.current;
    setLoadingMore(true);
    try {
      let have = movies.length;
      let total = totalElements;
      let extra: MovieSummary[] = [];
      while (have < target && have < total) {
        const page = pagesLoaded.current;
        const res = await api.listMovies({ ...query, page, size: CHUNK_SIZE });
        if (seq !== requestSeq.current) return false;
        pagesLoaded.current = page + 1;
        extra = mergeUnique(extra, res.content);
        have += res.content.length;
        total = res.totalElements;
        if (res.last || res.content.length === 0) break;
      }
      setMovies((prev) => mergeUnique(prev, extra));
      setTotalElements(total);
      return true;
    } catch (err) {
      if (seq === requestSeq.current) setError(err instanceof Error ? err.message : 'Could not load more films.');
      return false;
    } finally {
      setLoadingMore(false);
    }
  }

  async function showMore() {
    const next = visibleCount + STEP;
    if (next > movies.length && movies.length < totalElements && !(await fetchUntil(next))) return;
    setVisibleCount(next);
  }

  async function showAll() {
    if (await fetchUntil(Number.MAX_SAFE_INTEGER)) setVisibleCount(Number.MAX_SAFE_INTEGER);
  }

  function resetFilters() {
    setDate('');
    setCountry('');
    setContinent('');
    setLanguage('');
    setSearchInput('');
    setQ('');
  }

  const displayed = movies.slice(0, visibleCount);
  const remaining = Math.max(0, totalElements - displayed.length);
  const hasFilters = Boolean(date || country || continent || language || q);

  const buckets: { id: ReleaseBucket | ''; label: string; count?: number }[] = [
    { id: '', label: 'All films', count: stats?.totalMovies },
    { id: 'RELEASING_TODAY', label: 'Opening today', count: stats?.releasingToday },
    { id: 'IN_THEATRES', label: 'Now showing', count: stats?.inTheatres },
    { id: 'UPCOMING', label: 'Coming soon', count: stats?.upcoming },
  ];

  const selectClass =
    'min-w-0 rounded-lg border border-zinc-800 bg-zinc-900 px-3 py-2 text-sm text-zinc-100 focus:border-amber-400 focus:outline-none';

  return (
    <div>
      <div className="pt-2 pb-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">
            {watchlist ? 'Watchlist' : 'Browse films'}
          </h1>
          {watchlist && <WatchlistCalendar />}
        </div>
        <p className="mt-1 text-sm text-zinc-400">
          {watchlist
            ? me
              ? 'Films you saved, soonest release first.'
              : 'Films you saved, soonest release first. Saved on this device; sign in to keep them on your account.'
            : 'Every film in the catalogue. Narrow it down by industry, country or date.'}
        </p>

        {!watchlist && (
          <div className="mt-4 flex flex-wrap gap-1.5" role="tablist" aria-label="Release window">
            {buckets.map((b) => {
              const active = bucket === b.id && !date;
              return (
                <button
                  key={b.id || 'all'}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => {
                    setBucket(b.id);
                    setDate('');
                    // Sensible order per window: upcoming soonest first, everything else newest first.
                    setSortBy(b.id === 'UPCOMING' ? 'date_asc' : b.id === 'RELEASING_TODAY' ? 'popularity' : 'date_desc');
                  }}
                  className={`rounded-full px-3.5 py-1.5 text-sm transition ${
                    active ? 'bg-zinc-100 font-medium text-zinc-950' : 'bg-zinc-900 text-zinc-300 hover:bg-zinc-800 hover:text-white'
                  }`}
                >
                  {b.label}
                  {b.count !== undefined && (
                    <span className={`ml-1.5 tabular ${active ? 'text-zinc-600' : 'text-zinc-500'}`}>{b.count}</span>
                  )}
                </button>
              );
            })}
          </div>
        )}

        <div className="mt-3 grid grid-cols-2 gap-2 md:grid-cols-3 xl:grid-cols-[minmax(0,2fr)_repeat(5,minmax(0,1fr))]">
          <label className="relative col-span-2 md:col-span-3 xl:col-span-1">
            <span className="sr-only">Search films</span>
            <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-zinc-500" />
            <input
              type="search"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Search titles, directors, cast, genres"
              className="w-full rounded-lg border border-zinc-800 bg-zinc-900 py-2 pr-3 pl-9 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
            />
          </label>
          <select aria-label="Film industry" value={language} onChange={(e) => setLanguage(e.target.value)} className={selectClass}>
            <option value="">All industries</option>
            {stats?.languages.map((l) => (
              <option key={l.code} value={l.code}>
                {l.name} ({l.count})
              </option>
            ))}
          </select>
          <select
            aria-label="Country"
            value={country}
            onChange={(e) => {
              setCountry(e.target.value);
              if (e.target.value) setContinent('');
            }}
            className={selectClass}
          >
            <option value="">All countries</option>
            {stats?.topCountries.map((c) => (
              <option key={c.code} value={c.code}>
                {c.name} ({c.count})
              </option>
            ))}
          </select>
          <select
            aria-label="Region"
            value={continent}
            onChange={(e) => {
              setContinent(e.target.value);
              if (e.target.value) setCountry('');
            }}
            className={selectClass}
          >
            <option value="">All regions</option>
            {[...CONTINENTS, ...(stats?.continents ?? []).map((c) => c.name).filter((n) => !CONTINENTS.includes(n))].map(
              (c) => {
                const count = stats?.continents.find((x) => x.name === c)?.count ?? 0;
                return (
                  <option key={c} value={c} disabled={count === 0}>
                    {c} ({count})
                  </option>
                );
              }
            )}
          </select>
          <input
            type="date"
            aria-label="Exact release date"
            value={date}
            onChange={(e) => setDate(e.target.value)}
            className={selectClass}
          />
          <select aria-label="Sort" value={sortBy} onChange={(e) => setSortBy(e.target.value)} className={selectClass}>
            <option value="popularity">Most popular</option>
            <option value="date_asc">Earliest release</option>
            <option value="date_desc">Latest release</option>
            <option value="rating">Top rated</option>
            <option value="title">Title A to Z</option>
          </select>
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-between gap-2 text-sm text-zinc-400">
          <span className="tabular">
            {loading
              ? 'Loading films...'
              : `${displayed.length} of ${totalElements} films${date ? ` opening on ${formatReleaseDate(date)}` : ''}`}
          </span>
          {hasFilters && (
            <button
              type="button"
              onClick={resetFilters}
              className="inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-sm text-zinc-300 hover:bg-zinc-900 hover:text-white"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Clear filters
            </button>
          )}
        </div>
      </div>

      {error && (
        <div className="mb-6 rounded-lg border border-rose-500/40 bg-rose-500/10 p-5 text-sm text-rose-200">
          <p>{error}</p>
          <button
            type="button"
            onClick={() => loadMovies()}
            className="mt-3 rounded-full bg-rose-500/20 px-4 py-1.5 font-medium text-rose-100 hover:bg-rose-500/30"
          >
            Try again
          </button>
        </div>
      )}

      {loading && !error && (
        <div className="grid grid-cols-2 gap-x-4 gap-y-7 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6">
          {Array.from({ length: 12 }).map((_, i) => (
            <div key={i}>
              <div className="poster-loading aspect-[2/3] rounded-lg" />
              <div className="poster-loading mt-2.5 h-4 w-3/4 rounded" />
            </div>
          ))}
        </div>
      )}

      {!loading && !error && displayed.length === 0 && (
        <div className="rounded-xl border border-dashed border-zinc-800 px-6 py-14 text-center">
          <h2 className="font-display text-3xl font-bold text-zinc-100">
            {watchlistEmpty ? 'Nothing saved yet' : 'No films match'}
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm text-zinc-400">
            {watchlistEmpty
              ? 'Tap the bookmark on any poster to keep track of films you want to see.'
              : 'Try another industry or country, or clear the filters.'}
          </p>
          <div className="mt-5 flex justify-center gap-2">
            {hasFilters && !watchlistEmpty && (
              <button
                type="button"
                onClick={resetFilters}
                className="rounded-full bg-zinc-800 px-4 py-2 text-sm font-medium text-zinc-100 hover:bg-zinc-700"
              >
                Clear filters
              </button>
            )}
            {watchlistEmpty && (
              <button
                type="button"
                onClick={onGoHome}
                className="rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
              >
                Find films to save
              </button>
            )}
          </div>
        </div>
      )}

      {!loading && !error && displayed.length > 0 && (
        <>
          <div className="grid grid-cols-2 gap-x-4 gap-y-7 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6">
            {displayed.map((movie) => (
              <MovieCard
                key={movie.id}
                movie={movie}
                todayIso={todayIso}
                dateOverride={date || undefined}
                isSaved={savedIds.includes(movie.id)}
                onToggleSave={onToggleSave}
                onSelect={onSelect}
              />
            ))}
          </div>

          {remaining > 0 && (
            <div className="flex justify-center gap-2 pt-10">
              <button
                type="button"
                disabled={loadingMore}
                onClick={showMore}
                className="inline-flex items-center gap-2 rounded-full bg-zinc-800 px-5 py-2.5 text-sm font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-60"
              >
                {loadingMore && <Loader2 className="h-4 w-4 animate-spin" />}
                Load more
              </button>
              <button
                type="button"
                disabled={loadingMore}
                onClick={showAll}
                className="rounded-full px-5 py-2.5 text-sm font-medium text-amber-300 hover:bg-amber-400/10 disabled:opacity-60"
              >
                Show all {totalElements}
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
