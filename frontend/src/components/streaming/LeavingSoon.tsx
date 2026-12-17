import { useEffect, useMemo, useState } from 'react';
import { ArrowUpRight, KeyRound } from 'lucide-react';
import { api } from '../../api';
import { filmPath, go } from '../../router';
import type { LeavingItem, LeavingSoon } from '../../types';
import { timeAgo } from '../../utils';
import { Notice, Poster, RatingBadge, ServiceLogo, leavingLabel, shortServiceName } from './parts';

interface LeavingProps {
  region: string;
  regionName: string;
  /** TMDB ids of the member's subscriptions. */
  selected: number[];
  onOpenDataSources: () => void;
}

/** "Leaving soon": good films and series about to leave the region's streaming services. */
export function LeavingSoonTab({ region, regionName, selected, onOpenDataSources }: LeavingProps) {
  const [data, setData] = useState<LeavingSoon | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [goodOnly, setGoodOnly] = useState(true);
  const [mineOnly, setMineOnly] = useState(false);
  const [service, setService] = useState<string>('');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    api
      .streamingLeaving(region)
      .then((d) => active && setData(d))
      .catch((e) => active && setError(e instanceof Error ? e.message : 'Could not load what is leaving'))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [region]);

  const mineIds = useMemo(() => new Set(selected), [selected]);
  // A channel on a service (e.g. MUBI on Prime Video) is a separate subscription, so it isn't counted as yours.
  const isMine = (i: LeavingItem) => i.access !== 'addon' && i.providerId != null && mineIds.has(i.providerId);

  const shown = useMemo(() => {
    const all = data?.items ?? [];
    return all.filter(
      (i) => (!goodOnly || i.goodWatch) && (!mineOnly || (i.access !== 'addon' && i.providerId != null && mineIds.has(i.providerId))) && (!service || i.serviceId === service)
    );
  }, [data, goodOnly, mineOnly, service, mineIds]);

  const hiddenCount = (data?.items.length ?? 0) - shown.length;

  if (loading && !data) return <p className="text-sm text-zinc-500">Checking what's leaving…</p>;
  if (error) return <Notice>{error}</Notice>;
  if (!data) return null;

  if (data.status === 'NEEDS_KEY' || data.status === 'BAD_KEY') {
    return (
      <Notice
        action={
          <button type="button" onClick={onOpenDataSources} className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300">
            <KeyRound className="h-4 w-4" aria-hidden="true" />
            {data.status === 'BAD_KEY' ? 'Check the key' : 'Add a Streaming Availability key'}
          </button>
        }
      >
        {data.status === 'BAD_KEY' ? (
          <p className="font-medium text-zinc-100">{data.message ?? "Streaming Availability didn't accept the key."}</p>
        ) : (
          <>
            <p className="font-medium text-zinc-100">Leaving dates come from the Streaming Availability API, which needs a key.</p>
            <p className="mt-0.5 text-zinc-400">
              Its free plan on RapidAPI is enough: DailyCiney checks once every 12 hours and saves the answer. The same key makes
              every service link open the title itself.
            </p>
          </>
        )}
      </Notice>
    );
  }
  if (data.status !== 'OK') {
    return <Notice>{data.message ?? 'Streaming Availability is unavailable right now. Try again later.'}</Notice>;
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center gap-2">
        <Toggle on={goodOnly} onClick={() => setGoodOnly((v) => !v)}>
          Good watches only
        </Toggle>
        {selected.length > 0 && (
          <Toggle on={mineOnly} onClick={() => setMineOnly((v) => !v)}>
            My subscriptions
          </Toggle>
        )}
        {data.services.length > 1 && (
          <>
            <span className="mx-1 h-5 w-px bg-zinc-800" aria-hidden="true" />
            <Toggle on={service === ''} onClick={() => setService('')}>
              Every service
            </Toggle>
            {data.services.map((s) => (
              <Toggle key={s.id} on={service === s.id} onClick={() => setService(service === s.id ? '' : s.id)}>
                <ServiceLogo name={s.name} logoUrl={s.logoUrl} size="h-5 w-5" />
                {s.name}
              </Toggle>
            ))}
          </>
        )}
      </div>

      <p className="text-sm text-zinc-400">
        {shown.length === 0
          ? `Nothing${goodOnly ? ' rated highly' : ''} is announced as leaving ${mineOnly ? 'your subscriptions' : `streaming services in ${regionName}`} in the next ${data.days} days.`
          : `${shown.length} ${shown.length === 1 ? 'title' : 'titles'} leaving in the next ${data.days} days${goodOnly ? ', rated IMDb 7+ or Rotten Tomatoes 75%+' : ''}.`}
        {goodOnly && hiddenCount > 0 && (
          <>
            {' '}
            <button type="button" onClick={() => setGoodOnly(false)} className="text-amber-300 hover:underline">
              Show all {data.items.length}
            </button>
          </>
        )}
      </p>
      {data.stale && data.message && (
        <p className="text-xs text-zinc-500">
          Showing the list saved {data.updatedAt ? timeAgo(data.updatedAt) : 'earlier'}, because: {data.message}.
        </p>
      )}

      {shown.length > 0 && (
        <ul className="grid grid-cols-2 gap-x-4 gap-y-7 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6">
          {shown.map((item) => (
            <li key={`${item.kind}:${item.tmdbId ?? item.title}:${item.serviceId}:${item.addonName ?? ''}`}>
              <LeavingCard item={item} yours={isMine(item)} />
            </li>
          ))}
        </ul>
      )}

      <p className="max-w-[80ch] pt-4 text-xs text-zinc-500">
        Leaving dates from the Streaming Availability API (Movie of the Night), checked every 12 hours
        {data.updatedAt ? `, last checked ${timeAgo(data.updatedAt)}` : ''}. Services sometimes renew a title at the last minute. On
        posters: IMDb rating | Rotten Tomatoes score.
      </p>
    </div>
  );
}

function Toggle({ on, onClick, children }: { on: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={on}
      onClick={onClick}
      className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-sm transition ${
        on ? 'bg-zinc-100 font-medium text-zinc-950' : 'bg-zinc-900 text-zinc-300 ring-1 ring-zinc-800 hover:bg-zinc-800'
      }`}
    >
      {children}
    </button>
  );
}

function LeavingCard({ item, yours }: { item: LeavingItem; yours: boolean }) {
  const label = leavingLabel(item.leavesOn);
  const via = item.addonName ? `${item.addonName} on ${item.serviceName}` : item.serviceName;
  const meta = [item.year, item.kind === 'tv' ? 'Series' : 'Film', item.genres[0]].filter(Boolean).join(' · ');
  const poster = (
    <>
      <Poster title={item.title} posterUrl={item.posterUrl} className="aspect-[2/3] w-full transition duration-300 group-hover:scale-[1.02]" />
      <RatingBadge imdb={item.imdbRating} rt={item.rtScore} className="absolute top-2 right-2" />
      <span className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/95 via-black/80 to-transparent px-2 pt-7 pb-2 text-[12px] leading-snug font-semibold text-amber-300 sm:px-2.5 sm:text-[13px]">
        {label}
      </span>
    </>
  );
  const posterCls = 'group relative block overflow-hidden rounded-lg ring-1 ring-white/5 transition hover:ring-amber-400/60';
  return (
    <article className="flex h-full flex-col">
      {item.link ? (
        <a href={item.link} target="_blank" rel="noopener noreferrer" className={posterCls} aria-label={`${item.title}, ${label}. Watch on ${via}`}>
          {poster}
        </a>
      ) : (
        <div className={posterCls}>{poster}</div>
      )}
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
      <p className="mt-2 flex items-center gap-1.5 text-xs text-zinc-300">
        <ServiceLogo name={item.serviceName} logoUrl={item.serviceLogoUrl} size="h-5 w-5" />
        <span className="min-w-0 truncate">{via}</span>
        {yours && <span className="shrink-0 rounded-full bg-amber-400/15 px-1.5 py-px text-[10.5px] font-medium text-amber-200">Yours</span>}
      </p>
      {item.link && (
        <a
          href={item.link}
          target="_blank"
          rel="noopener noreferrer"
          className={`mt-2 inline-flex max-w-full w-fit items-center gap-1 rounded-full px-3 py-1 text-xs font-semibold whitespace-nowrap ${
            yours ? 'bg-amber-400 text-zinc-950 hover:bg-amber-300' : 'bg-zinc-800 text-zinc-100 hover:bg-zinc-700'
          }`}
        >
          <span className="truncate">Watch on {shortServiceName(item.serviceName)}</span>
          <ArrowUpRight className="h-3 w-3 shrink-0" aria-hidden="true" />
        </a>
      )}
    </article>
  );
}
