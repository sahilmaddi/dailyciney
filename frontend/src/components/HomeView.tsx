import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import type { AgendaDay, Entry, GlobalStats, LanguageOption, MovieSummary, ReleaseBucket, SyncState } from '../types';
import { ReviewCard } from './social/ReviewCard';
import { go } from '../router';
import { addDays, dayParts } from '../utils';
import { PosterRow, type RowItem } from './PosterRow';
import { StreamingRow } from './streaming/Streaming';
import { hollywoodFallback, useRegion } from '../region';

export interface BrowsePreset {
  bucket?: ReleaseBucket | '';
  language?: string;
  sort?: string;
}

interface HomeViewProps {
  /** Country the page is about ('' = worldwide). */
  region?: string;
  regionName?: string;
  stats: GlobalStats | null;
  todayIso: string;
  syncState: SyncState | null;
  savedIds: number[];
  refreshToken: number;
  onToggleSave: (id: number) => void;
  onSelect: (id: number) => void;
  onBrowse: (preset: BrowsePreset) => void;
  onOpenCalendar: () => void;
}

function flattenAgenda(days: AgendaDay[]): RowItem[] {
  const seen = new Set<number>();
  const items: RowItem[] = [];
  for (const day of days) {
    for (const entry of day.movies) {
      if (seen.has(entry.movie.id)) continue;
      seen.add(entry.movie.id);
      items.push({ movie: entry.movie, date: day.date });
    }
  }
  return items;
}

/** Films opening between two dates; with a country, only those with a date there (not US-dated stand-ins). */
function countMovies(days: AgendaDay[], from: string, to: string, country?: string): number {
  const ids = new Set<number>();
  for (const d of days) {
    if (d.date < from || d.date > to) continue;
    for (const e of d.movies) {
      if (!country || e.countries.some((c) => c.countryCode === country)) ids.add(e.movie.id);
    }
  }
  return ids.size;
}

const toItems = (movies: MovieSummary[]): RowItem[] => movies.map((movie) => ({ movie }));

export function HomeView({
  region = '',
  regionName = 'Worldwide',
  stats,
  todayIso,
  syncState,
  savedIds,
  refreshToken,
  onToggleSave,
  onSelect,
  onBrowse,
  onOpenCalendar,
}: HomeViewProps) {
  const [week, setWeek] = useState<AgendaDay[]>([]);
  const [today, setToday] = useState<MovieSummary[]>([]);
  const [nowShowing, setNowShowing] = useState<MovieSummary[]>([]);
  const [comingSoon, setComingSoon] = useState<MovieSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [language, setLanguage] = useState('');
  const [industryDays, setIndustryDays] = useState<AgendaDay[]>([]);
  const [industryLoading, setIndustryLoading] = useState(false);
  const [popularReviews, setPopularReviews] = useState<Entry[]>([]);

  useEffect(() => {
    // Most-liked reviews from the last week; fall back to the newest ones on a quiet week.
    api
      .popularReviews(7, 6)
      .then((r) => (r.content.length > 0 ? r : api.recentReviews(0, 6)))
      .then((r) => setPopularReviews(r.content))
      .catch(() => setPopularReviews([]));
  }, [refreshToken]);

  const weekStart = addDays(todayIso, -6);
  const weekEnd = addDays(todayIso, 7);

  const country = region || undefined;
  const { withHollywood } = useRegion();
  const fallback = hollywoodFallback(country, withHollywood);
  const fallbackKey = fallback?.join(',') ?? '';
  useEffect(() => {
    let active = true;
    setLoading(true);
    Promise.all([
      api.getAgenda({ start: weekStart, end: weekEnd, country, fallback }),
      api.listMovies({ bucket: 'RELEASING_TODAY', sort: 'popularity', size: 30, country, fallback }),
      api.listMovies({ bucket: 'IN_THEATRES', sort: 'date_desc', hasPoster: true, size: 24, country, fallback }),
      api.listMovies({ bucket: 'UPCOMING', sort: 'date_asc', hasPoster: true, size: 24, country, fallback }),
    ])
      .then(([w, t, n, c]) => {
        if (!active) return;
        setWeek(w);
        setToday(t.content);
        setNowShowing(n.content);
        setComingSoon(c.content);
      })
      .catch(() => {
        // the App shell shows connection errors
      })
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
    // fallback is derived from country + fallbackKey
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [weekStart, weekEnd, refreshToken, country, fallbackKey]);

  // Industries (original languages), biggest first; in a region, the languages released there.
  const [regionLanguages, setRegionLanguages] = useState<LanguageOption[] | null>(null);
  useEffect(() => {
    if (!region) {
      setRegionLanguages(null);
      return;
    }
    let active = true;
    api
      .languagesFor(region)
      .then((l) => active && setRegionLanguages(l))
      .catch(() => active && setRegionLanguages(null));
    return () => {
      active = false;
    };
  }, [region, refreshToken]);
  const regionalIndustries = region ? regionLanguages : null;
  const english = stats?.languages.find((l) => l.code === 'en');
  // With Hollywood included, English films belong in the region's industries too.
  const industries =
    regionalIndustries && fallback && english && !regionalIndustries.some((l) => l.code === 'en')
      ? [...regionalIndustries, english]
      : regionalIndustries ?? stats?.languages ?? [];
  const activeLanguage = language || industries[0]?.code || '';
  const activeIndustry = industries.find((l) => l.code === activeLanguage);

  useEffect(() => {
    if (!activeLanguage) return;
    let active = true;
    setIndustryLoading(true);
    api
      .getAgenda({ start: addDays(todayIso, -21), end: addDays(todayIso, 90), language: activeLanguage, country, fallback })
      .then((days) => active && setIndustryDays(days))
      .catch(() => active && setIndustryDays([]))
      .finally(() => active && setIndustryLoading(false));
    return () => {
      active = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeLanguage, todayIso, refreshToken, country, fallbackKey]);

  const weekItems = useMemo(() => flattenAgenda(week), [week]);
  const openedThisWeek = useMemo(() => countMovies(week, weekStart, todayIso, country), [week, weekStart, todayIso, country]);
  const openingSoon = useMemo(
    () => countMovies(week, addDays(todayIso, 1), weekEnd),
    [week, todayIso, weekEnd]
  );
  const industryItems = useMemo(() => {
    // Posters first so the row reads well; dates stay visible under each poster.
    const items = flattenAgenda(industryDays);
    return [...items.filter((i) => i.movie.posterUrl), ...items.filter((i) => !i.movie.posterUrl)];
  }, [industryDays]);

  const p = dayParts(todayIso);
  const syncing = syncState?.status === 'RUNNING';
  const nothingYet = !loading && (stats?.totalMovies ?? 0) === 0;

  return (
    <div className="space-y-12">
      {/* Hero: today's date set like a marquee, with the week in one sentence */}
      <section className="pt-2">
        <div className="flex flex-wrap items-end justify-between gap-x-10 gap-y-4">
          <div>
            <p className="text-sm text-zinc-400">{p.weekdayLong}</p>
            <h1 className="font-display text-[64px] leading-[0.85] font-extrabold text-zinc-50 sm:text-[88px]">
              {p.day} {p.monthLong}
            </h1>
          </div>
          <div className="max-w-md pb-2">
            {nothingYet ? (
              <p className="text-base text-zinc-300">
                {syncing
                  ? 'Fetching this week’s releases from around the world. Films appear here as they arrive.'
                  : 'No films yet. Open Data sources and run a sync to load this week’s releases.'}
              </p>
            ) : (
              <p className="text-base leading-relaxed text-zinc-300">
                <strong className="font-semibold text-zinc-50">{openedThisWeek} films</strong> opened
                {region ? ` in ${regionName}` : ''} in the last seven days, and{' '}
                <strong className="font-semibold text-amber-300">{openingSoon} more</strong> open in the week ahead.
              </p>
            )}
            <button
              type="button"
              onClick={onOpenCalendar}
              className="mt-3 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
            >
              Open the release calendar
            </button>
          </div>
        </div>
      </section>

      <PosterRow
        large
        title={region ? `This week in cinemas in ${regionName}` : 'This week in cinemas'}
        subtitle="Released in the last 7 days or opening in the next 7."
        items={weekItems}
        loading={loading}
        todayIso={todayIso}
        savedIds={savedIds}
        onToggleSave={onToggleSave}
        onSelect={onSelect}
        onSeeAll={onOpenCalendar}
        seeAllLabel="Day by day"
        emptyText={region ? `No releases in ${regionName} in this two-week window yet. Try Worldwide at the top.` : 'No releases in this two-week window yet.'}
      />

      <StreamingRow />

      {today.length > 0 && (
        <PosterRow
          title="Opening today"
          items={toItems(today)}
          todayIso={todayIso}
          savedIds={savedIds}
          onToggleSave={onToggleSave}
          onSelect={onSelect}
          onSeeAll={() => onBrowse({ bucket: 'RELEASING_TODAY' })}
        />
      )}

      <PosterRow
        title="Now showing"
        subtitle={stats ? `${stats.inTheatres} films released in the last 75 days, newest first.` : undefined}
        items={toItems(nowShowing)}
        loading={loading}
        todayIso={todayIso}
        savedIds={savedIds}
        onToggleSave={onToggleSave}
        onSelect={onSelect}
        onSeeAll={() => onBrowse({ bucket: 'IN_THEATRES', sort: 'date_desc' })}
        emptyText="No films in cinemas right now."
      />

      <PosterRow
        title="Coming soon"
        subtitle={stats ? `${stats.upcoming} films with a release date ahead, soonest first.` : undefined}
        items={toItems(comingSoon)}
        loading={loading}
        todayIso={todayIso}
        savedIds={savedIds}
        onToggleSave={onToggleSave}
        onSelect={onSelect}
        onSeeAll={() => onBrowse({ bucket: 'UPCOMING', sort: 'date_asc' })}
        emptyText="No upcoming releases yet."
      />

      {industries.length > 0 && (
        <PosterRow
          title={activeIndustry ? `${activeIndustry.name} cinema` : 'By film industry'}
          subtitle="Recent and upcoming releases, three weeks back to three months ahead."
          below={
            <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Film industry">
              {industries.map((l) => {
                const selected = l.code === activeLanguage;
                return (
                  <button
                    key={l.code}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    onClick={() => setLanguage(l.code)}
                    className={`rounded-full px-3 py-1 text-[13px] transition ${
                      selected
                        ? 'bg-zinc-100 font-medium text-zinc-950'
                        : 'bg-zinc-900 text-zinc-300 hover:bg-zinc-800 hover:text-white'
                    }`}
                  >
                    {l.name} <span className={selected ? 'text-zinc-600' : 'text-zinc-500'}>{l.count}</span>
                  </button>
                );
              })}
            </div>
          }
          items={industryItems}
          loading={industryLoading}
          todayIso={todayIso}
          savedIds={savedIds}
          onToggleSave={onToggleSave}
          onSelect={onSelect}
          onSeeAll={() => onBrowse({ language: activeLanguage, sort: 'date_desc' })}
          seeAllLabel={activeIndustry ? `All ${activeIndustry.name} films` : 'See all'}
          emptyText="No releases from three weeks ago to three months ahead."
        />
      )}

      {popularReviews.length > 0 && (
        <section aria-label="Popular reviews">
          <div className="mb-1 flex flex-wrap items-end justify-between gap-2">
            <div>
              <h2 className="font-display text-[28px] leading-none font-bold text-zinc-50 sm:text-[32px]">Popular reviews</h2>
              <p className="mt-1.5 text-sm text-zinc-400">What members are saying this week.</p>
            </div>
            <button type="button" onClick={() => go('activity')} className="rounded-full px-3 py-1.5 text-sm font-medium text-amber-300 hover:bg-amber-400/10">
              All activity
            </button>
          </div>
          <div className="grid gap-x-10 divide-y divide-zinc-800 lg:grid-cols-2 lg:divide-y-0">
            {popularReviews.map((r) => (
              <div key={r.id} className="lg:border-b lg:border-zinc-800">
                <ReviewCard entry={r} showFilm />
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
