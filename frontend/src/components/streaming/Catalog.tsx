import { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowUpRight, KeyRound, Loader2 } from 'lucide-react';
import { api } from '../../api';
import { filmPath, go } from '../../router';
import type { CatalogItem, StreamingCatalog, StreamingProvider, TitleKind } from '../../types';
import { FilterSelect, Notice, Poster, RatingBadge, ServiceLogo, openHref, ratingRef, shortServiceName, useTitleRatings } from './parts';

type Kind = 'all' | TitleKind;
type Sort = 'popular' | 'rating' | 'newest';

interface CatalogProps {
  region: string;
  regionName: string;
  /** TMDB ids of the member's subscriptions. */
  selected: number[];
  /** Streaming services in the region. */
  services: StreamingProvider[];
  onOpenDataSources: () => void;
}

/** "All on streaming": every film and series on the region's streaming services, as posters. */
export function StreamingCatalogTab({ region, regionName, selected, services, onOpenDataSources }: CatalogProps) {
  const [kind, setKind] = useState<Kind>('all');
  const [service, setService] = useState<string>(() => (selected.length > 0 ? 'mine' : 'all'));
  const [lang, setLang] = useState('');
  const [sort, setSort] = useState<Sort>('popular');
  const [data, setData] = useState<StreamingCatalog | null>(null);
  const [items, setItems] = useState<CatalogItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // "My subscriptions" only makes sense while there are some.
  useEffect(() => {
    if (service === 'mine' && selected.length === 0) setService('all');
  }, [selected.length, service]);

  const providerIds = useMemo(() => {
    if (service === 'mine') return selected;
    if (service === 'all') return [];
    return [Number(service)];
  }, [service, selected]);
  const providerKey = providerIds.join(',');

  const load = useCallback(
    (page: number) =>
      api.streamingCatalog({ region, kind, providers: providerIds, lang: lang || undefined, sort, page }),
    // providerKey stands in for the array
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [region, kind, providerKey, lang, sort]
  );

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    load(1)
      .then((d) => {
        if (!active) return;
        setData(d);
        setItems(d.items);
      })
      .catch((e) => active && setError(e instanceof Error ? e.message : 'Could not load what is streaming'))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [load]);

  const loadMore = async () => {
    if (!data || loadingMore) return;
    setLoadingMore(true);
    try {
      const next = await load(data.page + 1);
      setData(next);
      setItems((cur) => {
        const seen = new Set(cur.map((i) => `${i.kind}:${i.tmdbId}`));
        return [...cur, ...next.items.filter((i) => !seen.has(`${i.kind}:${i.tmdbId}`))];
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load more');
    } finally {
      setLoadingMore(false);
    }
  };

  const pendingRefs = useMemo(() => items.filter((i) => i.ratingsPending).map((i) => ratingRef(i.kind, i.tmdbId)), [items]);
  const ratings = useTitleRatings(pendingRefs);

  const serviceOptions = useMemo(
    () => [
      { value: 'all', label: `Every service in ${regionName}` },
      ...(selected.length > 0 ? [{ value: 'mine', label: 'My subscriptions' }] : []),
      ...services.map((s) => ({ value: String(s.id), label: s.name })),
    ],
    [services, selected.length, regionName]
  );
  const languageOptions = useMemo(
    () => [{ value: '', label: 'Any language' }, ...(data?.languages ?? []).map((l) => ({ value: l.code, label: l.name }))],
    [data?.languages]
  );

  const kindNoun = kind === 'movie' ? 'films' : kind === 'tv' ? 'series' : 'films and series';
  const scope =
    service === 'all' ? `on every streaming service in ${regionName}` : service === 'mine' ? 'on your subscriptions' : `on ${services.find((s) => String(s.id) === service)?.name ?? 'this service'}`;

  if (data?.status === 'NEEDS_TMDB_KEY') {
    return (
      <Notice
        action={
          <button type="button" onClick={onOpenDataSources} className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300">
            <KeyRound className="h-4 w-4" aria-hidden="true" />
            Add a TMDB key
          </button>
        }
      >
        <p className="font-medium text-zinc-100">What's on each streaming service comes from TMDB, so it needs a free TMDB key.</p>
        <p className="mt-0.5 text-zinc-400">Add it in Data sources and every film and series streaming in {regionName} shows up here.</p>
      </Notice>
    );
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center gap-x-5 gap-y-3">
        <div role="radiogroup" aria-label="Show" className="inline-flex rounded-full bg-zinc-900 p-1 ring-1 ring-zinc-800">
          {(
            [
              ['all', 'All'],
              ['movie', 'Films'],
              ['tv', 'Series'],
            ] as [Kind, string][]
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              role="radio"
              aria-checked={kind === value}
              onClick={() => setKind(value)}
              className={`rounded-full px-3.5 py-1 text-sm transition ${kind === value ? 'bg-zinc-100 font-medium text-zinc-950' : 'text-zinc-300 hover:text-white'}`}
            >
              {label}
            </button>
          ))}
        </div>
        <FilterSelect label="Service" value={service} onChange={setService} options={serviceOptions} />
        <FilterSelect label="Language" value={lang} onChange={setLang} options={languageOptions} />
        <FilterSelect<Sort>
          label="Sort"
          value={sort}
          onChange={setSort}
          options={[
            { value: 'popular', label: 'Popular now' },
            { value: 'rating', label: 'Highest rated' },
            { value: 'newest', label: 'Newest' },
          ]}
        />
      </div>

      {data?.status === 'OK' && (
        <p className="text-sm text-zinc-400">
          {data.totalResults.toLocaleString('en-IN')} {kindNoun} {scope}.
        </p>
      )}
      {data?.status === 'UNAVAILABLE' && <Notice>{data.message ?? 'Streaming data is unavailable right now.'}</Notice>}
      {error && <Notice>{error}</Notice>}
      {loading && items.length === 0 && <p className="text-sm text-zinc-500">Finding what's streaming…</p>}
      {data?.status === 'OK' && !loading && items.length === 0 && (
        <Notice>Nothing matches these filters. Try another language or service.</Notice>
      )}

      {items.length > 0 && (
        <ul className={`grid grid-cols-2 gap-x-4 gap-y-7 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 ${loading ? 'opacity-60' : ''}`}>
          {items.map((item) => {
            const r = ratings[ratingRef(item.kind, item.tmdbId)];
            return (
              <li key={`${item.kind}:${item.tmdbId}`}>
                <CatalogCard
                  item={item}
                  imdb={r?.imdb ?? item.imdbRating}
                  rt={r?.rt ?? item.rtScore}
                  pending={item.ratingsPending && !r}
                  region={region}
                  selected={selected}
                />
              </li>
            );
          })}
        </ul>
      )}

      {data && data.status === 'OK' && data.page < data.totalPages && items.length > 0 && (
        <div className="flex justify-center pt-2">
          <button
            type="button"
            onClick={loadMore}
            disabled={loadingMore}
            className="inline-flex items-center gap-2 rounded-full bg-zinc-800 px-5 py-2 text-sm text-zinc-100 hover:bg-zinc-700 disabled:opacity-60"
          >
            {loadingMore && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
            {loadingMore ? 'Loading…' : 'Show more'}
          </button>
        </div>
      )}

      <div className="max-w-[80ch] space-y-1 pt-4 text-xs text-zinc-500">
        <p>
          What's on each service comes from JustWatch, via TMDB. On posters: IMDb rating | Rotten Tomatoes score (IMDb from IMDb's own
          ratings, Rotten Tomatoes from Wikidata, or OMDb when you've added an OMDb key).
        </p>
        {data && !data.directLinks && (
          <p>
            Service links open the service's search or TMDB's where-to-watch page.{' '}
            <button type="button" onClick={onOpenDataSources} className="text-amber-300 hover:underline">
              Add a Streaming Availability key
            </button>{' '}
            to open each title straight on the service.
          </p>
        )}
      </div>
    </div>
  );
}

function CatalogCard({
  item,
  imdb,
  rt,
  pending,
  region,
  selected,
}: {
  item: CatalogItem;
  imdb?: number | null;
  rt?: number | null;
  /** Ratings still being looked up. */
  pending: boolean;
  region: string;
  selected: number[];
}) {
  const mine = item.platforms.filter((p) => selected.includes(p.id));
  const first = mine[0] ?? item.platforms[0];
  const href = first ? openHref(item.kind, item.tmdbId, first.id, region, item.title) : item.watchUrl;
  const meta = [item.year, item.kind === 'tv' ? 'Series' : 'Film', item.languageName].filter(Boolean).join(' · ');
  const shown = item.platforms.slice(0, 4);
  const extra = item.platforms.length - shown.length;

  return (
    <article className="flex h-full flex-col">
      <a
        href={href}
        target="_blank"
        rel="noopener noreferrer"
        className="group relative block overflow-hidden rounded-lg ring-1 ring-white/5 transition hover:ring-amber-400/60"
        aria-label={first ? `Watch ${item.title} on ${first.name}` : `Where to watch ${item.title}`}
      >
        <Poster title={item.title} posterUrl={item.posterUrl} className="aspect-[2/3] w-full transition duration-300 group-hover:scale-[1.02]" />
        <RatingBadge imdb={imdb} rt={rt} pending={pending} className="absolute top-2 right-2" />
      </a>
      <h3 className="mt-2.5 line-clamp-2 text-[15px] leading-snug font-semibold text-zinc-50">
        {item.filmId ? (
          <button type="button" onClick={() => go(filmPath(item.filmId!))} className="text-left hover:text-amber-300">
            {item.title}
          </button>
        ) : (
          item.title
        )}
      </h3>
      <p className="mt-0.5 text-xs text-zinc-400">{meta}</p>
      <ul className="mt-2 flex flex-wrap items-center gap-1.5" aria-label="Streaming on">
        {shown.map((p) => {
          const yours = selected.includes(p.id);
          return (
            <li key={p.id}>
              <a
                href={openHref(item.kind, item.tmdbId, p.id, region, item.title)}
                target="_blank"
                rel="noopener noreferrer"
                aria-label={`Open ${item.title} on ${p.name}${yours ? ' (your subscription)' : ''}`}
                className={`block rounded-md transition hover:opacity-80 ${yours ? 'ring-2 ring-amber-400 ring-offset-1 ring-offset-zinc-950' : ''}`}
              >
                <ServiceLogo name={p.name} logoUrl={p.logoUrl} />
              </a>
            </li>
          );
        })}
        {extra > 0 && (
          <li className="text-xs text-zinc-500" title={item.platforms.slice(4).map((p) => p.name).join(', ')}>
            +{extra}
          </li>
        )}
      </ul>
      {mine[0] && (
        <a
          href={openHref(item.kind, item.tmdbId, mine[0].id, region, item.title)}
          target="_blank"
          rel="noopener noreferrer"
          className="mt-2 inline-flex max-w-full w-fit items-center gap-1 rounded-full bg-amber-400 px-3 py-1 text-xs font-semibold whitespace-nowrap text-zinc-950 hover:bg-amber-300"
        >
          <span className="truncate">Watch on {shortServiceName(mine[0].name)}</span>
          <ArrowUpRight className="h-3 w-3 shrink-0" aria-hidden="true" />
        </a>
      )}
    </article>
  );
}
