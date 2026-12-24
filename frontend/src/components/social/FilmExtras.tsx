import { useEffect, useState } from 'react';
import { CalendarPlus, ExternalLink, History, Play, Ticket, Tv, Undo2 } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { regionLabel, useRegion } from '../../region';
import { go, memberPath } from '../../router';
import { BookFilm } from '../tickets/TicketsPage';
import { openHref, shortServiceName } from '../streaming/parts';
import type { FilmChange, MovieDetail, StreamingPlatform, Trailer } from '../../types';
import { addDays, daysBetween, fullDayLabel, timeAgo } from '../../utils';

const STAND_INS = ['US', 'GB'];

/**
 * The opening date to show someone in `region`: the date there; for a Hollywood or British film without one, its
 * US/UK date (as the calendar does); otherwise its first date anywhere. Same rules as the backend.
 */
export function localRelease(movie: MovieDetail, region: string): { date: string; country: string | null; local: boolean } | null {
  const dated = movie.countryReleases.filter((cr) => cr.releaseDate);
  const earliest = (list: typeof dated) => list.reduce<(typeof dated)[number] | null>((a, b) => (!a || b.releaseDate < a.releaseDate ? b : a), null);
  if (region) {
    const here = earliest(dated.filter((cr) => cr.countryCode === region));
    if (here) return { date: here.releaseDate, country: region, local: true };
    const madeThere = (movie.originCountries ?? '').split(/[,;\s]+/).some((c) => STAND_INS.includes(c.toUpperCase()));
    if (madeThere) {
      const standIn = earliest(dated.filter((cr) => STAND_INS.includes(cr.countryCode)));
      if (standIn) return { date: standIn.releaseDate, country: standIn.countryCode, local: false };
    }
  }
  const first = earliest(dated);
  if (first) return { date: first.releaseDate, country: first.countryCode, local: !region };
  return movie.primaryReleaseDate ? { date: movie.primaryReleaseDate, country: null, local: !region } : null;
}

const pill =
  'inline-flex items-center gap-1.5 rounded-full bg-zinc-800/90 px-3 py-1.5 text-xs font-medium text-zinc-100 ring-1 ring-zinc-700 hover:bg-zinc-700 focus-visible:outline-2 focus-visible:outline-amber-400';

/** Where to stream the film or, if it isn't streaming, ticket links while it's in cinemas (or opening within a week); and "Add to Google Calendar" before it opens. */
export function FilmLinks({ movie, todayIso }: { movie: MovieDetail; todayIso: string }) {
  const { region, detected } = useRegion();
  const where = region || detected;
  const [services, setServices] = useState<StreamingPlatform[]>([]);
  useEffect(() => {
    let active = true;
    setServices([]);
    if (movie.tmdbId && where) {
      api
        .onStreaming(where, [movie.tmdbId])
        .then((r) => active && setServices(r.items[0]?.platforms ?? []))
        .catch(() => undefined);
    }
    return () => {
      active = false;
    };
  }, [movie.tmdbId, where]);
  // One button per service: "Netflix" and "Netflix Standard with Ads" are the same place.
  const watch = services.filter((p, i) => services.findIndex((q) => shortServiceName(q.name) === shortServiceName(p.name)) === i).slice(0, 4);
  if (movie.releaseStatus === 'POSTPONED') return null;
  const local = localRelease(movie, where);
  const watchLinks = movie.tmdbId && watch.length > 0 && (
    <>
      <span className="inline-flex items-center gap-1.5 text-xs text-zinc-400">
        <Tv className="h-3.5 w-3.5" aria-hidden="true" />
        Streaming now
      </span>
      {watch.map((p) => (
        <a
          key={p.id}
          href={openHref('movie', movie.tmdbId!, p.id, where, movie.title)}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-3 py-1.5 text-xs font-semibold text-zinc-950 hover:bg-amber-300"
        >
          Watch on {shortServiceName(p.name)}
          <ExternalLink className="h-3 w-3" aria-hidden="true" />
        </a>
      ))}
    </>
  );
  if (watchLinks) return <div className="mt-4 flex flex-wrap items-center gap-2">{watchLinks}</div>;
  if (!local) return null;
  const sinceOpening = daysBetween(local.date, todayIso);
  const inCinemas = sinceOpening >= -7 && sinceOpening <= 45;
  const upcoming = local.date >= todayIso;
  if (!inCinemas && !upcoming) return null;

  const year = movie.primaryReleaseDate ? movie.primaryReleaseDate.slice(0, 4) : '';
  const showtimes = `https://www.google.com/search?q=${encodeURIComponent(`${movie.title} ${year} showtimes`)}`;
  const placeName = local.country ? regionLabel(local.country) : '';
  const calendarTitle = `${movie.title} opens${placeName ? ` in ${placeName}` : ''}`;
  const details = [
    movie.director ? `Directed by ${movie.director}` : null,
    movie.originalLanguageName,
    !local.local && region ? `No ${regionLabel(region)} date yet; this is its ${placeName} opening day.` : null,
    `${window.location.origin}/#film/${movie.id}`,
  ]
    .filter(Boolean)
    .join('\n');
  const day = local.date.replaceAll('-', '');
  const nextDay = addDays(local.date, 1).replaceAll('-', '');
  const googleCalendar =
    'https://calendar.google.com/calendar/render?action=TEMPLATE' +
    `&text=${encodeURIComponent(calendarTitle)}&dates=${day}/${nextDay}&details=${encodeURIComponent(details)}`;

  return (
    <div className="mt-4 flex flex-wrap items-center gap-2">
      {inCinemas && (
        <>
          <span className="inline-flex items-center gap-1.5 text-xs text-zinc-400">
            <Ticket className="h-3.5 w-3.5" aria-hidden="true" />
            Tickets
          </span>
          {where === 'IN' && (
            <BookFilm
              title={movie.title}
              tmdbId={movie.tmdbId}
              className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-3 py-1.5 text-xs font-semibold text-zinc-950 hover:bg-amber-300"
            />
          )}
          <a className={pill} href={showtimes} target="_blank" rel="noopener noreferrer">
            Showtimes near you
            <ExternalLink className="h-3 w-3 text-zinc-400" aria-hidden="true" />
          </a>
          {where === 'IN' && (
            <>
              <a className={pill} href="https://in.bookmyshow.com/" target="_blank" rel="noopener noreferrer">
                BookMyShow
                <ExternalLink className="h-3 w-3 text-zinc-400" aria-hidden="true" />
              </a>
              <a className={pill} href="https://www.district.in/movies/" target="_blank" rel="noopener noreferrer">
                District
                <ExternalLink className="h-3 w-3 text-zinc-400" aria-hidden="true" />
              </a>
            </>
          )}
        </>
      )}
      {upcoming && (
        <a
          className={pill}
          href={googleCalendar}
          target="_blank"
          rel="noopener noreferrer"
          title={`Adds ${fullDayLabel(local.date)} to your Google Calendar`}
        >
          <CalendarPlus className="h-3.5 w-3.5 text-amber-300" aria-hidden="true" />
          Add to Google Calendar
        </a>
      )}
    </div>
  );
}

/** The film's trailer (from TMDB) as a click-to-play player, or a YouTube search when there's none. */
export function TrailerSection({ movieId, title }: { movieId: number; title: string }) {
  const [trailer, setTrailer] = useState<Trailer | null>(null);
  const [playing, setPlaying] = useState(false);

  useEffect(() => {
    let active = true;
    setTrailer(null);
    setPlaying(false);
    api
      .trailer(movieId)
      .then((t) => active && setTrailer(t))
      .catch(() => active && setTrailer(null));
    return () => {
      active = false;
    };
  }, [movieId]);

  if (!trailer) return null;

  if (!trailer.youtubeKey) {
    return (
      <section className="mt-7 max-w-2xl">
        <h2 className="font-display text-2xl font-bold text-zinc-100">Trailer</h2>
        <p className="mt-2 text-sm text-zinc-400">
          <a className="inline-flex items-center gap-1.5 text-amber-300 hover:underline" href={trailer.searchUrl} target="_blank" rel="noopener noreferrer">
            Find the trailer on YouTube
            <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
          </a>
          {!trailer.tmdbConfigured && <span className="text-zinc-500"> To play trailers here, add a TMDB key in Data sources.</span>}
        </p>
      </section>
    );
  }

  const key = trailer.youtubeKey;
  return (
    <section className="mt-7 max-w-2xl">
      <h2 className="font-display text-2xl font-bold text-zinc-100">Trailer</h2>
      <div className="mt-3 aspect-video overflow-hidden rounded-xl bg-black ring-1 ring-zinc-800">
        {playing ? (
          <iframe
            className="h-full w-full"
            src={`https://www.youtube-nocookie.com/embed/${encodeURIComponent(key)}?autoplay=1&rel=0`}
            title={`${title} trailer`}
            allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
            allowFullScreen
          />
        ) : (
          <button
            type="button"
            onClick={() => setPlaying(true)}
            className="group relative block h-full w-full"
            aria-label={`Play the ${title} trailer`}
          >
            <img
              src={`https://i.ytimg.com/vi/${encodeURIComponent(key)}/hqdefault.jpg`}
              alt=""
              className="h-full w-full object-cover opacity-80 transition group-hover:opacity-100"
              loading="lazy"
            />
            <span className="absolute inset-0 flex items-center justify-center">
              <span className="flex h-16 w-16 items-center justify-center rounded-full bg-zinc-950/80 ring-1 ring-white/30 transition group-hover:bg-amber-400 group-hover:text-zinc-950">
                <Play className="ml-1 h-7 w-7 fill-current" aria-hidden="true" />
              </span>
            </span>
          </button>
        )}
      </div>
      {trailer.name && <p className="mt-2 text-xs text-zinc-500">{trailer.name}, from YouTube</p>}
    </section>
  );
}

/** Who changed the film's details, with undo for members' changes. */
export function FilmHistory({ movieId, version, onChanged }: { movieId: number; version: string; onChanged: () => void }) {
  const { me, requireAuth } = useAuth();
  const [items, setItems] = useState<FilmChange[]>([]);
  const [busy, setBusy] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api
      .filmHistory(movieId)
      .then((h) => active && setItems(h))
      .catch(() => active && setItems([]));
    return () => {
      active = false;
    };
  }, [movieId, version, me?.id]);

  if (items.length === 0) return null;

  const undo = async (c: FilmChange) => {
    if (!requireAuth('Sign in to undo a change.')) return;
    setBusy(c.id);
    setError(null);
    try {
      const next = await api.undoChange(c.id);
      if (c.action === 'ADDED') {
        go('home');
        return;
      }
      setItems(next);
      onChanged();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not undo that.');
    } finally {
      setBusy(null);
    }
  };

  return (
    <section className="mt-12 max-w-3xl" aria-labelledby="history-h">
      <h2 id="history-h" className="flex items-center gap-2 font-display text-2xl font-bold text-zinc-100">
        <History className="h-5 w-5 text-zinc-500" aria-hidden="true" />
        History
      </h2>
      <p className="mt-1 text-sm text-zinc-500">Changes to this film's details, newest first. Members can undo a member's change.</p>
      <ol className="mt-3 divide-y divide-zinc-800 rounded-xl bg-zinc-900/60 ring-1 ring-zinc-800">
        {items.map((c) => (
          <li key={c.id} className="flex items-start gap-3 px-4 py-3">
            <div className="min-w-0 flex-1 text-sm">
              <p className={c.undoneAt ? 'text-zinc-500 line-through' : 'text-zinc-200'}>
                {c.actor === 'sync' ? (
                  <span className="font-medium text-zinc-300">Wikipedia sync</span>
                ) : (
                  <button type="button" onClick={() => go(memberPath(c.actor))} className="font-medium text-zinc-100 hover:underline">
                    @{c.actor}
                  </button>
                )}{' '}
                {c.detail ? c.detail.charAt(0).toLowerCase() + c.detail.slice(1) : ''}
              </p>
              <p className="mt-0.5 text-xs text-zinc-500">
                {timeAgo(c.createdAt)}
                {c.undoneAt && `, undone by @${c.undoneBy}`}
              </p>
            </div>
            {c.canUndo && (
              <button
                type="button"
                disabled={busy !== null}
                onClick={() => undo(c)}
                className="inline-flex shrink-0 items-center gap-1 rounded-full px-2.5 py-1 text-xs text-zinc-300 ring-1 ring-zinc-700 hover:bg-zinc-800 disabled:opacity-50"
              >
                <Undo2 className="h-3.5 w-3.5" aria-hidden="true" />
                {c.action === 'ADDED' ? 'Remove film' : 'Undo'}
              </button>
            )}
          </li>
        ))}
      </ol>
      {error && <p className="mt-2 text-sm text-rose-300">{error}</p>}
    </section>
  );
}
