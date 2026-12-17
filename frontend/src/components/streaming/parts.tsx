import { useEffect, useId, useMemo, useRef, useState, type ReactNode } from 'react';
import { ImageOff, Tv } from 'lucide-react';
import { api } from '../../api';
import type { TitleKind, TitleRatings } from '../../types';

/** The address that sends the browser to a title on a streaming service (straight to it when DailyCiney can). */
export function openHref(kind: TitleKind, tmdbId: number, providerId: number, region: string, title: string): string {
  const qs = new URLSearchParams({ kind, id: String(tmdbId), provider: String(providerId), region, title });
  return `/api/streaming/open?${qs.toString()}`;
}

/** "Leaving on 24-12 this year" (or "next year" when the date is in January after a December look). */
export function leavingLabel(iso: string, now = new Date()): string {
  const [y, m, d] = iso.split('-');
  const year = Number(y);
  const when = year === now.getFullYear() ? 'this year' : year === now.getFullYear() + 1 ? 'next year' : `in ${y}`;
  return `Leaving on ${d}-${m} ${when}`;
}

export const ratingRef = (kind: TitleKind, tmdbId: number) => `${kind}:${tmdbId}`;

/** A service's everyday name for buttons: "Amazon Prime Video" -> "Prime Video", "Netflix Standard with Ads" -> "Netflix". */
export function shortServiceName(name: string): string {
  return name
    .replace(/^Amazon\s+(?=Prime Video)/i, '')
    .replace(/\s+(Standard|Basic)?\s*with Ads$/i, '')
    .trim();
}

/**
 * IMDb and Rotten Tomatoes ratings for titles, fetched in the background (40 at a time). While IMDb's ratings file
 * is still loading on the server, it asks again a few times.
 */
export function useTitleRatings(refs: string[]): Record<string, TitleRatings> {
  const [found, setFound] = useState<Record<string, TitleRatings>>({});
  const asked = useRef(new Set<string>());
  const mounted = useRef(true);
  const timers = useRef(new Set<ReturnType<typeof setTimeout>>());
  const key = useMemo(() => [...new Set(refs)].sort().join(','), [refs]);

  useEffect(() => {
    mounted.current = true;
    const pending = timers.current;
    return () => {
      mounted.current = false;
      pending.forEach(clearTimeout);
    };
  }, []);

  useEffect(() => {
    const wanted = key ? key.split(',').filter((r) => !asked.current.has(r)) : [];
    if (wanted.length === 0) return;
    wanted.forEach((r) => asked.current.add(r));

    const fetchChunk = async (chunk: string[], attempt: number) => {
      try {
        const res = await api.streamingRatings(chunk);
        if (!mounted.current) return;
        setFound((cur) => {
          const next = { ...cur };
          for (const item of res.items) next[item.ref] = item;
          // Titles with no ratings at all (no IMDb id): settled, so their badge can say N/A.
          if (!res.pending) for (const ref of chunk) if (!next[ref]) next[ref] = { ref, imdbId: '', imdb: null, rt: null };
          return next;
        });
        if (res.pending && attempt < 5) {
          const t = setTimeout(() => {
            timers.current.delete(t);
            fetchChunk(chunk, attempt + 1);
          }, 6000);
          timers.current.add(t);
        }
      } catch {
        chunk.forEach((r) => asked.current.delete(r));
      }
    };
    for (let i = 0; i < wanted.length; i += 40) fetchChunk(wanted.slice(i, i + 40), 0);
  }, [key]);

  return found;
}

export { RatingBadge } from '../RatingBadge';

/** A poster, or a plain "No poster available" panel when there's none or it fails to load. */
export function Poster({ title, posterUrl, className }: { title: string; posterUrl?: string | null; className: string }) {
  const [failed, setFailed] = useState(false);
  if (!posterUrl || failed) {
    return (
      <div
        role="img"
        aria-label={`No poster available for ${title}`}
        className={`flex flex-col items-center justify-center gap-1 bg-gradient-to-br from-zinc-800 to-zinc-900 px-2 text-center text-[11px] text-zinc-400 ${className}`}
      >
        <ImageOff className="h-5 w-5" aria-hidden="true" />
        No poster available
      </div>
    );
  }
  return (
    <img
      src={posterUrl}
      alt={`${title} poster`}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setFailed(true)}
      className={`bg-zinc-800 object-cover ${className}`}
    />
  );
}

/** A streaming service's logo, or a TV icon when there's none. */
export function ServiceLogo({ name, logoUrl, size = 'h-7 w-7' }: { name: string; logoUrl?: string | null; size?: string }) {
  const [failed, setFailed] = useState(false);
  if (!logoUrl || failed) {
    return (
      <span className={`flex items-center justify-center rounded-md bg-zinc-800 text-zinc-300 ${size}`} title={name}>
        <Tv className="h-3.5 w-3.5" aria-hidden="true" />
      </span>
    );
  }
  return (
    <img
      src={logoUrl}
      alt=""
      title={name}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setFailed(true)}
      className={`rounded-md bg-zinc-800 object-contain ${size}`}
    />
  );
}

export function Notice({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-zinc-900/70 px-4 py-3 text-sm text-zinc-300 ring-1 ring-zinc-800">
      <div className="min-w-0 flex-1">{children}</div>
      {action}
    </div>
  );
}

/** Small select used by the catalogue filters. */
export function FilterSelect<T extends string>({
  label,
  value,
  onChange,
  options,
}: {
  label: string;
  value: T;
  onChange: (v: T) => void;
  options: { value: T; label: string }[];
}) {
  const id = useId();
  return (
    <div className="inline-flex items-center gap-2 text-sm text-zinc-400">
      <label htmlFor={id}>{label}</label>
      <select
        id={id}
        value={value}
        onChange={(e) => onChange(e.target.value as T)}
        className="max-w-[14rem] rounded-full border border-zinc-800 bg-zinc-900 py-1.5 pr-8 pl-3 text-sm text-zinc-100 focus:border-amber-400 focus:outline-none"
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </div>
  );
}
