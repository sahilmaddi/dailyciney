import { useCallback, useEffect, useRef, useState } from 'react';
import { Bookmark, Loader2, Search } from 'lucide-react';
import { api } from '../api';
import type { AgendaDay, AgendaEntry, GlobalStats } from '../types';
import { addDays, dayParts, daysBetween, relativeDayName, releaseTypeLabel } from '../utils';
import { PosterImage } from './PosterImage';
import { RatingBadge } from './RatingBadge';
import { hollywoodFallback, regionLabel, useRegion } from '../region';

interface AgendaViewProps {
  /** Country the calendar starts filtered to ('' = worldwide). */
  region?: string;
  stats: GlobalStats | null;
  todayIso: string;
  savedIds: number[];
  refreshToken: number;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
}

const DAYS_BEFORE = 14;
const DAYS_AFTER = 60;
const EXTEND_BY = 30;
const COLLAPSE_AFTER = 12;

function mergeDays(a: AgendaDay[], b: AgendaDay[]): AgendaDay[] {
  const map = new Map<string, AgendaDay>();
  for (const d of [...a, ...b]) {
    const existing = map.get(d.date);
    if (!existing || existing.movies.length < d.movies.length) map.set(d.date, d);
  }
  return [...map.values()].sort((x, y) => x.date.localeCompare(y.date));
}

/** Release calendar as a list: one block per day, every film that opens that day underneath. */
export function AgendaView({ region = '', stats, todayIso, savedIds, refreshToken, onToggleSave, onSelect }: AgendaViewProps) {
  const [language, setLanguage] = useState('');
  const [country, setCountry] = useState(region);
  const [searchInput, setSearchInput] = useState('');
  const [q, setQ] = useState('');
  const [range, setRange] = useState({ start: addDays(todayIso, -DAYS_BEFORE), end: addDays(todayIso, DAYS_AFTER) });
  const [days, setDays] = useState<AgendaDay[]>([]);
  const [loading, setLoading] = useState(true);
  const [extending, setExtending] = useState<'earlier' | 'later' | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const scrolledToToday = useRef(false);

  useEffect(() => {
    const t = setTimeout(() => setQ(searchInput.trim()), 250);
    return () => clearTimeout(t);
  }, [searchInput]);

  const { withHollywood, setWithHollywood } = useRegion();
  const fallback = hollywoodFallback(country || undefined, withHollywood);
  const filters = { language: language || undefined, country: country || undefined, fallback, q: q || undefined };
  const filterKey = `${language}|${country}|${q}|${fallback?.join(',') ?? ''}`;

  // Reload the whole visible range when filters change or a sync brings new data.
  const rangeRef = useRef(range);
  rangeRef.current = range;
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    api
      .getAgenda({ start: rangeRef.current.start, end: rangeRef.current.end, ...filters })
      .then((d) => active && setDays(d))
      .catch((err: Error) => active && setError(err.message))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [filterKey, refreshToken]);

  // Bring today's block into view the first time the list renders.
  useEffect(() => {
    if (loading || scrolledToToday.current || days.length === 0) return;
    scrolledToToday.current = true;
    document.getElementById(`day-${todayIso}`)?.scrollIntoView({ block: 'start' });
  }, [loading, days.length, todayIso]);

  const extend = useCallback(
    async (direction: 'earlier' | 'later') => {
      const next =
        direction === 'earlier'
          ? { start: addDays(range.start, -EXTEND_BY), end: addDays(range.start, -1) }
          : { start: addDays(range.end, 1), end: addDays(range.end, EXTEND_BY) };
      setExtending(direction);
      try {
        const more = await api.getAgenda({ ...next, ...filters });
        setDays((prev) => mergeDays(prev, more));
        setRange((r) => ({
          start: direction === 'earlier' ? next.start : r.start,
          end: direction === 'later' ? next.end : r.end,
        }));
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Could not load more days.');
      } finally {
        setExtending(null);
      }
    },
    [range, filterKey]
  );

  function jumpToToday() {
    document.getElementById(`day-${todayIso}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  const totalFilms = days.reduce((sum, d) => sum + d.movies.length, 0);
  const hasFilters = Boolean(language || country || q);

  return (
    <div>
      <div className="border-b border-zinc-800/80 pt-2 pb-4">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Release calendar</h1>
            <p className="mt-1 text-sm text-zinc-400">
              {loading
                ? 'Loading releases...'
                : `${totalFilms} releases between ${dayParts(range.start).day} ${dayParts(range.start).month} and ${
                    dayParts(range.end).day
                  } ${dayParts(range.end).month} ${dayParts(range.end).year}`}
            </p>
          </div>
          <button
            type="button"
            onClick={jumpToToday}
            className="rounded-full bg-amber-400 px-4 py-1.5 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
          >
            Jump to today
          </button>
        </div>

        <div className="mt-3 grid gap-2 sm:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)_minmax(0,1fr)]">
          <label className="relative">
            <span className="sr-only">Search films</span>
            <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-zinc-500" />
            <input
              type="search"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Search titles, directors, cast"
              className="w-full rounded-lg border border-zinc-800 bg-zinc-900 py-2 pr-3 pl-9 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
            />
          </label>
          <select
            aria-label="Film industry"
            value={language}
            onChange={(e) => setLanguage(e.target.value)}
            className="rounded-lg border border-zinc-800 bg-zinc-900 px-3 py-2 text-sm text-zinc-100 focus:border-amber-400 focus:outline-none"
          >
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
            onChange={(e) => setCountry(e.target.value)}
            className="rounded-lg border border-zinc-800 bg-zinc-900 px-3 py-2 text-sm text-zinc-100 focus:border-amber-400 focus:outline-none"
          >
            <option value="">All countries</option>
            {stats?.topCountries.map((c) => (
              <option key={c.code} value={c.code}>
                {c.name} ({c.count})
              </option>
            ))}
          </select>
        </div>
        {country && country !== 'US' && (
          <div className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1">
            <button
              type="button"
              role="switch"
              aria-checked={withHollywood}
              onClick={() => setWithHollywood(!withHollywood)}
              className="inline-flex items-center gap-2.5 rounded-full py-1 text-sm text-zinc-200 focus-visible:outline-2 focus-visible:outline-amber-400"
            >
              <span
                className={`relative h-5 w-9 shrink-0 rounded-full transition-colors ${withHollywood ? 'bg-amber-400' : 'bg-zinc-700'}`}
              >
                <span
                  className={`absolute top-0.5 h-4 w-4 rounded-full bg-zinc-950 transition-[left] ${withHollywood ? 'left-[18px]' : 'left-0.5'}`}
                />
              </span>
              Include Hollywood and British films
            </button>
            {withHollywood && (
              <span className="text-xs text-zinc-500">
                Films without a {regionLabel(country)} date are shown on their US or UK opening day.
              </span>
            )}
          </div>
        )}
      </div>

      {error && (
        <p className="mt-4 rounded-lg border border-rose-500/40 bg-rose-500/10 px-4 py-3 text-sm text-rose-200">{error}</p>
      )}

      <div className="pt-4">
        <button
          type="button"
          disabled={extending !== null || loading}
          onClick={() => extend('earlier')}
          className="mb-2 inline-flex items-center gap-2 rounded-full px-3 py-1.5 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100 disabled:opacity-50"
        >
          {extending === 'earlier' && <Loader2 className="h-4 w-4 animate-spin" />}
          Show earlier releases
        </button>

        {loading && days.length === 0 ? (
          <div className="space-y-6 py-4">
            {Array.from({ length: 4 }).map((_, i) => (
              <div key={i} className="flex gap-6">
                <div className="poster-loading h-16 w-16 rounded-lg" />
                <div className="flex-1 space-y-3">
                  <div className="poster-loading h-16 rounded-lg" />
                  <div className="poster-loading h-16 rounded-lg" />
                </div>
              </div>
            ))}
          </div>
        ) : (
          <ol className={`divide-y divide-zinc-800/70 transition-opacity ${loading ? 'opacity-60' : ''}`}>
            {days.map((day) => (
              <DayBlock
                key={day.date}
                day={day}
                localCountry={fallback ? country : undefined}
                todayIso={todayIso}
                savedIds={savedIds}
                expanded={Boolean(expanded[day.date])}
                onExpand={() => setExpanded((e) => ({ ...e, [day.date]: true }))}
                onToggleSave={onToggleSave}
                onSelect={onSelect}
                hasFilters={hasFilters}
              />
            ))}
          </ol>
        )}

        <button
          type="button"
          disabled={extending !== null || loading}
          onClick={() => extend('later')}
          className="mt-2 inline-flex items-center gap-2 rounded-full px-3 py-1.5 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100 disabled:opacity-50"
        >
          {extending === 'later' && <Loader2 className="h-4 w-4 animate-spin" />}
          Show later releases
        </button>
      </div>
    </div>
  );
}

interface DayBlockProps {
  day: AgendaDay;
  /** The country being shown, so films listed on another country's date can say so. */
  localCountry?: string;
  todayIso: string;
  savedIds: number[];
  expanded: boolean;
  hasFilters: boolean;
  onExpand: () => void;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
}

function DayBlock({ day, localCountry, todayIso, savedIds, expanded, hasFilters, onExpand, onToggleSave, onSelect }: DayBlockProps) {
  const p = dayParts(day.date);
  const relative = relativeDayName(day.date, todayIso);
  const isToday = day.date === todayIso;
  const isPast = daysBetween(todayIso, day.date) < 0;
  const visible = expanded ? day.movies : day.movies.slice(0, COLLAPSE_AFTER);
  const hidden = day.movies.length - visible.length;

  return (
    <li
      id={`day-${day.date}`}
      className="grid scroll-mt-[calc(var(--header-h)+8px)] grid-cols-[64px_minmax(0,1fr)] gap-4 py-5 sm:grid-cols-[96px_minmax(0,1fr)] sm:gap-6"
    >
      {/* Date column: stays visible while scrolling through a long day */}
      <div className="sticky top-[calc(var(--header-h)+16px)] self-start">
        <p className={`text-xs font-medium ${isToday ? 'text-amber-300' : 'text-zinc-400'}`}>
          {relative ? `${relative}, ${p.weekday}` : p.weekday}
        </p>
        <p
          className={`font-display text-[44px] leading-[0.9] font-extrabold sm:text-[56px] ${
            isToday ? 'text-amber-400' : isPast ? 'text-zinc-500' : 'text-zinc-100'
          }`}
        >
          {p.day}
        </p>
        <p className="text-xs text-zinc-400">
          {p.month}
          {p.year !== Number(todayIso.slice(0, 4)) ? ` ${p.year}` : ''}
        </p>
      </div>

      <div className="min-w-0">
        {day.movies.length === 0 ? (
          <p className="pt-3 text-sm text-zinc-500">
            {hasFilters ? 'No matching films open today.' : 'No films open today.'}
          </p>
        ) : (
          <>
            <p className="mb-2 pt-1 text-sm text-zinc-400">
              {day.movies.length} {day.movies.length === 1 ? 'film opens' : 'films open'}
              {isPast ? ' (released)' : ''}
            </p>
            <ul className="grid grid-cols-[minmax(0,1fr)] gap-x-6 gap-y-1 xl:grid-cols-2">
              {visible.map((entry) => (
                <AgendaRow
                  key={entry.movie.id}
                  entry={entry}
                  localCountry={localCountry}
                  isSaved={savedIds.includes(entry.movie.id)}
                  onToggleSave={onToggleSave}
                  onSelect={onSelect}
                />
              ))}
            </ul>
            {hidden > 0 && (
              <button
                type="button"
                onClick={onExpand}
                className="mt-2 rounded-full px-3 py-1.5 text-sm font-medium text-amber-300 hover:bg-amber-400/10"
              >
                Show {hidden} more from this day
              </button>
            )}
          </>
        )}
      </div>
    </li>
  );
}

interface AgendaRowProps {
  entry: AgendaEntry;
  localCountry?: string;
  isSaved: boolean;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
}

function AgendaRow({ entry, localCountry, isSaved, onToggleSave, onSelect }: AgendaRowProps) {
  const { movie, countries } = entry;
  const elsewhere = !!localCountry && !countries.some((c) => c.countryCode === localCountry);
  const countryNames = [...new Set(countries.map((c) => c.countryName))];
  const types = [...new Set(countries.map((c) => c.releaseType).filter((t) => t !== 'THEATRICAL'))];

  return (
    <li className="group flex items-center gap-3 rounded-lg p-1.5 -mx-1.5 hover:bg-zinc-900/80">
      <button
        type="button"
        onClick={() => onSelect(movie.id)}
        className="flex min-w-0 flex-1 items-center gap-3 text-left focus-visible:outline-none"
      >
        <PosterImage movie={movie} size="sm" className="h-[72px] w-12 shrink-0 rounded-md ring-1 ring-white/5" />
        <span className="min-w-0">
          <span className="flex items-center gap-2">
            <span className="truncate text-[15px] font-semibold text-zinc-50 group-hover:text-amber-300">{movie.title}</span>
            <RatingBadge imdb={movie.imdbRating} rt={movie.rtScore} size="sm" />
          </span>
          <span className="mt-0.5 flex flex-wrap gap-x-2 text-[13px] text-zinc-400">
            <span>{movie.originalLanguageName}</span>
            <span className="text-zinc-500">
              {elsewhere ? `${countryNames.join(', ')} date` : countryNames.join(', ')}
            </span>
            {elsewhere && <span className="text-zinc-500">No {regionLabel(localCountry)} date yet</span>}
            {types.length > 0 && <span className="text-sky-300/90">{types.map(releaseTypeLabel).join(', ')}</span>}
          </span>
          {movie.director && <span className="mt-0.5 block truncate text-xs text-zinc-500">Directed by {movie.director}</span>}
        </span>
      </button>
      <button
        type="button"
        onClick={() => onToggleSave(movie.id)}
        aria-pressed={isSaved}
        aria-label={isSaved ? `Remove ${movie.title} from watchlist` : `Save ${movie.title} to watchlist`}
        className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full transition ${
          isSaved ? 'text-amber-400' : 'text-zinc-500 hover:bg-zinc-800 hover:text-zinc-100'
        }`}
      >
        <Bookmark className={`h-4 w-4 ${isSaved ? 'fill-amber-400' : ''}`} />
      </button>
    </li>
  );
}
