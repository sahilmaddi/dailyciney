import { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowUpRight, Bookmark, CalendarDays, KeyRound, RefreshCw, Sparkles, Tv } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { useRegion } from '../../region';
import { filmPath, go } from '../../router';
import type {
  ComingToStreaming,
  ComingToStreamingItem,
  StreamingPick,
  StreamingProvider,
  StreamingProviders,
  StreamingRecommendations,
} from '../../types';
import { fullDayLabel, relativeDayName } from '../../utils';
import { StreamingCatalogTab } from './Catalog';
import { LeavingSoonTab } from './LeavingSoon';
import { Notice, Poster as TitlePoster, RatingBadge, openHref, ratingRef, shortServiceName, useTitleRatings } from './parts';

const GUEST_KEY = 'dailyciney.streaming.providers';

function readGuestServices(): number[] {
  try {
    const v = JSON.parse(localStorage.getItem(GUEST_KEY) ?? '[]');
    return Array.isArray(v) ? v.filter((x) => Number.isInteger(x) && x > 0) : [];
  } catch {
    return [];
  }
}

/** Region and the member's streaming subscriptions (saved to the account, or this browser for guests). */
export function useSubscriptions(withProviders: boolean) {
  const { me } = useAuth();
  const { region, detected } = useRegion();
  // Streaming catalogues are per country, so "Worldwide" falls back to the visitor's own country.
  const streamRegion = region || detected || 'US';
  const [selected, setSelected] = useState<number[]>(() => (me ? me.streamingProviders ?? [] : readGuestServices()));
  const [providers, setProviders] = useState<StreamingProviders | null>(null);

  useEffect(() => {
    setSelected(me ? me.streamingProviders ?? [] : readGuestServices());
  }, [me?.id]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!withProviders) return;
    let active = true;
    api
      .streamingProviders(streamRegion)
      .then((p) => active && setProviders(p))
      .catch(() => active && setProviders(null));
    return () => {
      active = false;
    };
  }, [streamRegion, withProviders]);

  const toggle = useCallback(
    (id: number) => {
      setSelected((cur) => {
        const next = cur.includes(id) ? cur.filter((x) => x !== id) : [...cur, id];
        if (me) api.saveStreamingPrefs({ providers: next }).catch(() => undefined);
        else {
          try {
            localStorage.setItem(GUEST_KEY, JSON.stringify(next));
          } catch {
            // private mode
          }
        }
        return next;
      });
    },
    [me]
  );

  const clear = useCallback(() => {
    setSelected([]);
    if (me) api.saveStreamingPrefs({ providers: [] }).catch(() => undefined);
    else {
      try {
        localStorage.removeItem(GUEST_KEY);
      } catch {
        // private mode
      }
    }
  }, [me]);

  return { streamRegion, region, selected, toggle, clear, providers };
}

/** Picks for the member's subscriptions in a region. */
export function useStreamingPicks(streamRegion: string, selected: number[]) {
  const { me } = useAuth();
  const [recs, setRecs] = useState<StreamingRecommendations | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const selectedKey = selected.join(',');
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    api
      .streamingRecommendations(streamRegion, selected)
      .then((r) => active && setRecs(r))
      .catch((e) => active && setError(e instanceof Error ? e.message : 'Could not load streaming picks'))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
    // selectedKey stands in for the array
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [streamRegion, selectedKey, me?.id]);

  const refresh = useCallback(async () => {
    setRefreshing(true);
    try {
      setRecs(await api.streamingRecommendations(streamRegion, selected, true));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not refresh');
    } finally {
      setRefreshing(false);
    }
  }, [streamRegion, selected]);

  return { recs, loading, error, refresh, refreshing };
}

type PosterInfo = Pick<StreamingPick, 'title' | 'posterUrl' | 'providers'>;

function Poster({ pick, className }: { pick: PosterInfo; className: string }) {
  return <TitlePoster title={pick.title} posterUrl={pick.posterUrl} className={className} />;
}

function ServiceChips({ pick, limit = 3 }: { pick: PosterInfo; limit?: number }) {
  return (
    <ul className="flex flex-wrap gap-1.5" aria-label="Streaming on">
      {pick.providers.slice(0, limit).map((p) => (
        <li key={p.id}>
          <ServiceChip provider={p} />
        </li>
      ))}
    </ul>
  );
}

function ServiceChip({ provider: p, href, yours = false }: { provider: StreamingProvider; href?: string; yours?: boolean }) {
  const body = (
    <>
      {p.logoUrl ? (
        <img src={p.logoUrl} alt="" className="h-5 w-5 rounded-full object-cover" loading="lazy" referrerPolicy="no-referrer" />
      ) : (
        <Tv className="ml-1.5 h-3.5 w-3.5 text-zinc-400" aria-hidden="true" />
      )}
      {p.name}
    </>
  );
  const cls = `inline-flex items-center gap-1.5 rounded-full py-0.5 pr-2.5 pl-0.5 text-xs ${
    yours ? 'bg-amber-400/15 text-amber-100 ring-1 ring-amber-400/60' : 'bg-zinc-800 text-zinc-200'
  }`;
  return href ? (
    <a href={href} target="_blank" rel="noopener noreferrer" className={`${cls} hover:bg-zinc-700`} aria-label={`Open on ${p.name}`}>
      {body}
    </a>
  ) : (
    <span className={cls}>{body}</span>
  );
}

function PickCard({
  pick,
  byClaude,
  region,
  selected,
  imdb,
  rt,
  ratingsPending,
}: {
  pick: StreamingPick;
  byClaude: boolean;
  region: string;
  selected: number[];
  imdb?: number | null;
  rt?: number | null;
  /** Ratings still being looked up. */
  ratingsPending: boolean;
}) {
  const meta = [pick.year, pick.languageName, pick.genres.slice(0, 2).join(', ')].filter(Boolean).join(' · ');
  const mine = pick.providers.find((p) => selected.includes(p.id));
  const posterHref = mine ? openHref('movie', pick.tmdbId, mine.id, region, pick.title) : pick.watchUrl;
  return (
    <article className="flex gap-4 rounded-2xl bg-zinc-900/60 p-3 ring-1 ring-zinc-800">
      <a href={posterHref} target="_blank" rel="noopener noreferrer" className="relative shrink-0" aria-label={mine ? `Watch ${pick.title} on ${mine.name}` : `Where to watch ${pick.title}`}>
        <Poster pick={pick} className="h-[150px] w-[100px] rounded-lg" />
        <RatingBadge imdb={imdb} rt={rt} pending={ratingsPending} size="sm" className="absolute top-1.5 right-1.5" />
      </a>
      <div className="flex min-w-0 flex-1 flex-col">
        <h3 className="font-display text-[22px] leading-tight font-bold text-zinc-50">{pick.title}</h3>
        {pick.originalTitle && <p className="truncate text-xs text-zinc-500">{pick.originalTitle}</p>}
        <p className="mt-0.5 text-xs text-zinc-400">{meta}</p>
        <p className="mt-2 flex gap-1.5 text-sm leading-snug text-zinc-200">
          {byClaude && <Sparkles className="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-300" aria-label="Claude's reason" />}
          <span>{pick.reason}</span>
        </p>
        {pick.onWatchlist && (
          <p className="mt-1 inline-flex items-center gap-1 text-xs text-amber-300">
            <Bookmark className="h-3 w-3" aria-hidden="true" /> On your watchlist
          </p>
        )}
        <div className="mt-auto flex flex-wrap items-center justify-between gap-2 pt-3">
          <ul className="flex flex-wrap gap-1.5" aria-label="Streaming on">
            {pick.providers.slice(0, 3).map((p) => (
              <li key={p.id}>
                <ServiceChip provider={p} href={openHref('movie', pick.tmdbId, p.id, region, pick.title)} yours={selected.includes(p.id)} />
              </li>
            ))}
          </ul>
          {mine ? (
            <a
              href={openHref('movie', pick.tmdbId, mine.id, region, pick.title)}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 rounded-full bg-amber-400 px-3 py-1 text-xs font-semibold whitespace-nowrap text-zinc-950 hover:bg-amber-300"
            >
              Watch on {shortServiceName(mine.name)} <ArrowUpRight className="h-3 w-3" aria-hidden="true" />
            </a>
          ) : (
            <a
              href={pick.watchUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 text-xs font-medium text-amber-300 hover:underline"
            >
              Where to watch <ArrowUpRight className="h-3 w-3" aria-hidden="true" />
            </a>
          )}
        </div>
      </div>
    </article>
  );
}

const TABS = [
  { id: 'for-you', path: 'streaming', label: 'For you' },
  { id: 'all', path: 'streaming/all', label: 'All on streaming' },
  { id: 'leaving', path: 'streaming/leaving', label: 'Leaving soon' },
] as const;

/** The "Streaming" page: For you, All on streaming and Leaving soon, with the member's subscriptions. */
export function StreamingPage({ tab, onOpenDataSources }: { tab?: string; onOpenDataSources: () => void }) {
  const sub = useSubscriptions(true);
  const [showAll, setShowAll] = useState(false);
  const current = tab === 'all' || tab === 'leaving' ? tab : 'for-you';
  const regionName = sub.providers?.regionName ?? sub.streamRegion;
  const services = sub.providers?.providers ?? [];
  const visibleServices = showAll ? services : services.slice(0, 14);

  const heading =
    current === 'all'
      ? {
          title: 'Everything streaming',
          text: `Every film and series on streaming services in ${regionName}. Pick a service, language or order to narrow it down.`,
        }
      : current === 'leaving'
        ? {
            title: 'Leaving soon',
            text: `Good watches about to leave streaming services in ${regionName}, and the day each one goes.`,
          }
        : { title: 'Stream tonight', text: null };

  return (
    <div className="space-y-6">
      <header>
        <h1 className="font-display text-[56px] leading-[0.9] font-extrabold text-zinc-50">{heading.title}</h1>
        {heading.text && <p className="mt-2 max-w-[62ch] text-zinc-400">{heading.text}</p>}
        {current === 'for-you' && <ForYouIntro regionName={regionName} worldwide={!sub.region} />}
      </header>

      <nav aria-label="Streaming lists" className="-mx-1 flex gap-1 overflow-x-auto border-b border-zinc-800 px-1">
        {TABS.map((t) => (
          <button
            key={t.id}
            type="button"
            onClick={() => go(t.path)}
            aria-current={current === t.id ? 'page' : undefined}
            className={`-mb-px shrink-0 border-b-2 px-3 pt-1 pb-2.5 text-[15px] transition ${
              current === t.id ? 'border-amber-400 font-semibold text-zinc-50' : 'border-transparent text-zinc-400 hover:text-zinc-100'
            }`}
          >
            {t.label}
          </button>
        ))}
      </nav>

      {services.length > 0 && (
        <section aria-labelledby="services-h">
          <div className="flex items-baseline justify-between gap-3">
            <h2 id="services-h" className="text-sm font-medium text-zinc-300">
              Your subscriptions{' '}
              <span className="font-normal text-zinc-500">
                {sub.selected.length === 0
                  ? `· pick the services you pay for in ${regionName} and their titles get a Watch button that opens them there`
                  : ''}
              </span>
            </h2>
            {sub.selected.length > 0 && (
              <button type="button" onClick={sub.clear} className="shrink-0 text-xs text-zinc-400 hover:text-white">
                Clear
              </button>
            )}
          </div>
          <div className="mt-2 flex flex-wrap gap-2">
            {visibleServices.map((p) => {
              const on = sub.selected.includes(p.id);
              return (
                <button
                  key={p.id}
                  type="button"
                  aria-pressed={on}
                  onClick={() => sub.toggle(p.id)}
                  className={`inline-flex items-center gap-2 rounded-full py-1 pr-3 pl-1 text-sm transition ${
                    on ? 'bg-amber-400 text-zinc-950' : 'bg-zinc-900 text-zinc-300 ring-1 ring-zinc-800 hover:bg-zinc-800'
                  }`}
                >
                  {p.logoUrl ? (
                    <img src={p.logoUrl} alt="" className="h-6 w-6 rounded-full object-cover" loading="lazy" referrerPolicy="no-referrer" />
                  ) : (
                    <Tv className="ml-1.5 h-4 w-4" aria-hidden="true" />
                  )}
                  {p.name}
                </button>
              );
            })}
            {services.length > 14 && (
              <button type="button" onClick={() => setShowAll((v) => !v)} className="rounded-full px-3 py-1 text-sm text-zinc-400 hover:text-white">
                {showAll ? 'Fewer' : `${services.length - 14} more`}
              </button>
            )}
          </div>
        </section>
      )}

      {current === 'all' && (
        <StreamingCatalogTab
          key={sub.streamRegion}
          region={sub.streamRegion}
          regionName={regionName}
          selected={sub.selected}
          services={services}
          onOpenDataSources={onOpenDataSources}
        />
      )}
      {current === 'leaving' && (
        <LeavingSoonTab region={sub.streamRegion} regionName={regionName} selected={sub.selected} onOpenDataSources={onOpenDataSources} />
      )}
      {current === 'for-you' && <ForYouTab region={sub.streamRegion} selected={sub.selected} onOpenDataSources={onOpenDataSources} />}
    </div>
  );
}

/** The line under "Stream tonight". */
function ForYouIntro({ regionName, worldwide }: { regionName: string; worldwide: boolean }) {
  const { me } = useAuth();
  return (
    <p className="mt-2 max-w-[62ch] text-zinc-400">
      Films on your streaming services in {regionName}
      {me ? ', picked from your ratings, likes and watchlist.' : ', best first.'}
      {worldwide && ' Streaming is different in every country, so this uses your own; pick a country at the top to change it.'}
    </p>
  );
}

/** "For you": picks for the member's subscriptions, and what's coming to streaming. */
function ForYouTab({ region, selected, onOpenDataSources }: { region: string; selected: number[]; onOpenDataSources: () => void }) {
  const { me, openAuth } = useAuth();
  const s = useStreamingPicks(region, selected);
  const regionName = s.recs?.regionName ?? region;
  const byClaude = s.recs?.source === 'CLAUDE';
  const refs = useMemo(() => (s.recs?.status === 'OK' ? s.recs.items.map((p) => ratingRef('movie', p.tmdbId)) : []), [s.recs]);
  const ratings = useTitleRatings(refs);

  return (
    <div className="space-y-6">
      {s.recs?.status === 'NEEDS_TMDB_KEY' && (
        <Notice
          action={
            <button type="button" onClick={onOpenDataSources} className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300">
              <KeyRound className="h-4 w-4" aria-hidden="true" />
              Add a TMDB key
            </button>
          }
        >
          <p className="font-medium text-zinc-100">What's streaming where comes from TMDB, so it needs a free TMDB key.</p>
          <p className="mt-0.5 text-zinc-400">Add it in Data sources and this page fills in for {regionName}.</p>
        </Notice>
      )}
      {s.recs?.status === 'UNAVAILABLE' && <Notice>{s.recs.aiNote ?? 'Streaming data is unavailable right now.'}</Notice>}
      {s.error && <Notice>{s.error}</Notice>}

      {s.recs?.status === 'OK' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            {byClaude ? (
              <p className="inline-flex items-center gap-1.5 rounded-full bg-amber-400/10 px-3 py-1 text-xs font-medium text-amber-200">
                <Sparkles className="h-3.5 w-3.5" aria-hidden="true" /> Picked by Claude from what's streaming for you
              </p>
            ) : (
              <span />
            )}
            <button
              type="button"
              onClick={s.refresh}
              disabled={s.refreshing}
              className="inline-flex items-center gap-1.5 rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
            >
              <RefreshCw className={`h-4 w-4 ${s.refreshing ? 'animate-spin' : ''}`} aria-hidden="true" />
              New picks
            </button>
          </div>
          {!byClaude && s.recs.aiNote && <Notice>{s.recs.aiNote}</Notice>}
          {!me && (
            <Notice
              action={
                <button type="button" onClick={() => openAuth('signin', 'Sign in to get picks based on your ratings.')} className="rounded-full bg-zinc-800 px-4 py-1.5 text-sm text-zinc-100 hover:bg-zinc-700">
                  Sign in
                </button>
              }
            >
              These are the most popular films streaming in {regionName}. Sign in and rate a few films for picks made for you.
            </Notice>
          )}
          {me && !s.recs.personalized && (
            <Notice
              action={
                <button type="button" onClick={() => go('browse')} className="rounded-full bg-zinc-800 px-4 py-1.5 text-sm text-zinc-100 hover:bg-zinc-700">
                  Rate some films
                </button>
              }
            >
              Rate or like a few films you've seen and these picks will follow your taste.
            </Notice>
          )}
          {me && s.recs.personalized && s.recs.basedOn.length > 0 && (
            <p className="text-sm text-zinc-400">
              Based on {s.recs.basedOn.slice(0, 3).join(', ')}
              {s.recs.basedOn.length > 3 ? ` and ${s.recs.basedOn.length - 3} more` : ''}.
            </p>
          )}
          {!s.recs.aiAvailable && (
            <p className="text-xs text-zinc-500">
              Add an Anthropic API key in{' '}
              <button type="button" onClick={onOpenDataSources} className="text-amber-300 hover:underline">
                Data sources
              </button>{' '}
              and Claude will pick these for you and explain each one.
            </p>
          )}
        </div>
      )}

      {s.loading && !s.recs && <p className="text-sm text-zinc-500">Finding what's streaming…</p>}

      {s.recs?.status === 'OK' && s.recs.items.length === 0 && (
        <Notice>Nothing matched on these services yet. Try adding another service, or clear your subscriptions.</Notice>
      )}

      {s.recs?.status === 'OK' && s.recs.items.length > 0 && (
        <ul className={`grid gap-3 md:grid-cols-2 xl:grid-cols-3 ${s.loading ? 'opacity-60' : ''}`}>
          {s.recs.items.map((p) => {
            const r = ratings[ratingRef('movie', p.tmdbId)];
            return (
              <li key={p.tmdbId} className="flex">
                <div className="flex-1">
                  <PickCard pick={p} byClaude={byClaude} region={region} selected={selected} imdb={r?.imdb} rt={r?.rt} ratingsPending={!r} />
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {s.recs?.status === 'OK' && <ComingToStreamingSection region={region} selected={selected} />}

      <p className="max-w-[80ch] pt-4 text-xs text-zinc-500">
        Streaming availability from JustWatch, via TMDB. Check the service before you settle in: catalogues change often. On posters:
        IMDb rating | Rotten Tomatoes score.
        {byClaude && ' Your film titles and ratings are sent to Claude to make these picks.'}
      </p>
    </div>
  );
}

/** Home page row: the first few picks, or nothing when streaming isn't set up. */
export function StreamingRow() {
  const sub = useSubscriptions(false);
  const s = useStreamingPicks(sub.streamRegion, sub.selected);
  const items = useMemo(() => (s.recs?.status === 'OK' ? s.recs.items.slice(0, 8) : []), [s.recs]);
  const refs = useMemo(() => items.map((p) => ratingRef('movie', p.tmdbId)), [items]);
  const ratings = useTitleRatings(refs);
  if (items.length === 0) return null;
  return (
    <section aria-labelledby="stream-row-h">
      <div className="flex items-end justify-between gap-4">
        <div>
          <h2 id="stream-row-h" className="font-display text-[34px] leading-none font-bold text-zinc-50">
            Stream tonight in {s.recs?.regionName}
          </h2>
          <p className="mt-1 text-sm text-zinc-400">
            {s.recs?.source === 'CLAUDE'
              ? 'Picked by Claude from your services.'
              : s.recs?.personalized
                ? 'On your services, picked from your ratings.'
                : 'Popular on streaming services right now.'}
          </p>
        </div>
        <button type="button" onClick={() => go('streaming')} className="shrink-0 text-sm font-medium text-amber-300 hover:underline">
          All picks
        </button>
      </div>
      <ul className="mt-4 flex snap-x gap-4 overflow-x-auto pb-2 [scrollbar-width:thin]">
        {items.map((p) => {
          const mine = p.providers.find((x) => sub.selected.includes(x.id));
          const r = ratings[ratingRef('movie', p.tmdbId)];
          return (
          <li key={p.tmdbId} className="w-[180px] shrink-0 snap-start">
            <a
              href={mine ? openHref('movie', p.tmdbId, mine.id, sub.streamRegion, p.title) : p.watchUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="group block"
            >
              <span className="relative block">
                <Poster pick={p} className="aspect-[2/3] w-full rounded-xl ring-1 ring-zinc-800 transition group-hover:ring-zinc-500" />
                <RatingBadge imdb={r?.imdb} rt={r?.rt} pending={!r} className="absolute top-2 right-2" />
              </span>
              <p className="mt-2 line-clamp-2 text-[15px] leading-tight font-semibold text-zinc-100">{p.title}</p>
            </a>
            <p className="mt-1 line-clamp-3 text-xs leading-snug text-zinc-400">{p.reason}</p>
            {p.providers[0] && <p className="mt-1 text-xs text-zinc-300">{p.providers.map((x) => x.name).slice(0, 2).join(', ')}</p>}
          </li>
          );
        })}
      </ul>
    </section>
  );
}

function localToday(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** What arrives on streaming in the region over the next two months (TMDB's digital release dates), by day. */
function ComingToStreamingSection({ region, selected }: { region: string; selected: number[] }) {
  const [data, setData] = useState<ComingToStreaming | null>(null);
  const selectedKey = selected.join(',');
  useEffect(() => {
    let active = true;
    api
      .comingToStreaming(region, selected)
      .then((d) => active && setData(d))
      .catch(() => active && setData(null));
    return () => {
      active = false;
    };
  }, [region, selectedKey]); // eslint-disable-line react-hooks/exhaustive-deps

  const days = useMemo(() => {
    const byDay = new Map<string, ComingToStreamingItem[]>();
    for (const item of data?.upcoming ?? []) byDay.set(item.date, [...(byDay.get(item.date) ?? []), item]);
    return [...byDay.entries()];
  }, [data]);

  if (!data || data.status !== 'OK') return null;
  const today = localToday();

  return (
    <section aria-labelledby="coming-h" className="border-t border-zinc-800 pt-8">
      <h2 id="coming-h" className="flex items-center gap-2.5 font-display text-[34px] leading-none font-bold text-zinc-50">
        <CalendarDays className="h-7 w-7 text-amber-300" aria-hidden="true" />
        Coming to streaming
      </h2>
      <p className="mt-2 max-w-[62ch] text-sm text-zinc-400">
        Films arriving on streaming in {data.regionName} over the next two months, by day.
        {selected.length > 0 && ' Ones on your services are marked.'}
      </p>

      {days.length === 0 && data.recent.length === 0 && (
        <p className="mt-4 text-sm text-zinc-500">TMDB has no streaming dates for {data.regionName} in the next two months yet.</p>
      )}

      {days.length > 0 && (
        <ol className="mt-5 space-y-6">
          {days.map(([date, items]) => (
            <li key={date}>
              <h3 className="text-sm font-semibold text-zinc-200">
                {relativeDayName(date, today) ? `${relativeDayName(date, today)}, ` : ''}
                {fullDayLabel(date)}
              </h3>
              <ul className="mt-2 grid gap-2.5 sm:grid-cols-2 xl:grid-cols-3">
                {items.map((item) => (
                  <li key={item.tmdbId}>
                    <ComingCard item={item} />
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ol>
      )}

      {data.recent.length > 0 && (
        <div className="mt-8">
          <h3 className="text-sm font-semibold text-zinc-200">Arrived in the last three weeks</h3>
          <ul className="mt-2 grid gap-2.5 sm:grid-cols-2 xl:grid-cols-3">
            {data.recent.map((item) => (
              <li key={item.tmdbId}>
                <ComingCard item={item} showDate />
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}

function ComingCard({ item, showDate = false }: { item: ComingToStreamingItem; showDate?: boolean }) {
  const body = (
    <>
      <Poster pick={item} className="h-24 w-16 shrink-0 rounded-md" />
      <span className="min-w-0 flex-1">
        <span className="block truncate text-sm font-semibold text-zinc-50">{item.title}</span>
        <span className="block text-xs text-zinc-400">
          {[item.year, item.languageName, showDate ? `since ${fullDayLabel(item.date)}` : null].filter(Boolean).join(', ')}
        </span>
        {item.onYourServices && (
          <span className="mt-1 inline-block rounded-full bg-amber-400/15 px-2 py-0.5 text-[11px] font-medium text-amber-200">
            On your services
          </span>
        )}
        <span className="mt-1.5 block">
          {item.providers.length > 0 ? (
            <ServiceChips pick={item} limit={2} />
          ) : (
            <span className="text-xs text-zinc-500">Service not announced yet</span>
          )}
        </span>
      </span>
    </>
  );
  const cls = 'flex h-full w-full gap-3 rounded-xl bg-zinc-900/70 p-2.5 text-left ring-1 ring-zinc-800 hover:bg-zinc-900 hover:ring-zinc-700';
  if (item.filmId) {
    return (
      <button type="button" onClick={() => go(filmPath(item.filmId!))} className={cls}>
        {body}
      </button>
    );
  }
  return item.watchUrl ? (
    <a href={item.watchUrl} target="_blank" rel="noopener noreferrer" className={cls}>
      {body}
    </a>
  ) : (
    <div className={cls}>{body}</div>
  );
}
