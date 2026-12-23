import { useEffect, useMemo, useState } from 'react';
import { ExternalLink, Ticket } from 'lucide-react';
import { api } from '../../api';
import type { TicketEvent, TicketShow, Tickets } from '../../types';

const IST = { timeZone: 'Asia/Kolkata' } as const;
const dayKey = new Intl.DateTimeFormat('en-CA', { ...IST, year: 'numeric', month: '2-digit', day: '2-digit' });
const dayName = new Intl.DateTimeFormat('en-IN', { ...IST, weekday: 'short', day: 'numeric', month: 'short' });
const clock = new Intl.DateTimeFormat('en-IN', { ...IST, hour: 'numeric', minute: '2-digit' });
export const rupees = (n: number) => `₹${n.toLocaleString('en-IN')}`;
export const showTime = (iso: string) => `${dayName.format(new Date(iso))}, ${clock.format(new Date(iso))}`;

const chip = (on: boolean) =>
  `shrink-0 rounded-full px-3.5 py-1.5 text-sm ${on ? 'bg-zinc-100 font-medium text-zinc-950' : 'bg-zinc-900 text-zinc-300 hover:bg-zinc-800'}`;

/** What's on sale at the ticket site. Picking seats and paying happen there. */
export function TicketsPage() {
  const [data, setData] = useState<Tickets | null>(null);
  const [failed, setFailed] = useState(false);
  const [tries, setTries] = useState(0);
  const [category, setCategory] = useState('');
  const [city, setCity] = useState('');

  useEffect(() => {
    let active = true;
    let timer: number | undefined;
    api
      .tickets()
      .then((t) => {
        if (!active) return;
        setFailed(false);
        setData(t);
        // The ticket site sleeps when nobody uses it and takes up to a minute to wake.
        if (t.status === 'WAITING' && tries < 15) timer = window.setTimeout(() => setTries((n) => n + 1), 5000);
      })
      .catch(() => active && setFailed(true));
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [tries]);

  const events = useMemo(() => data?.events ?? [], [data]);
  const categories = useMemo(() => [...new Set(events.map((e) => e.category))].sort(), [events]);
  const cities = useMemo(() => [...new Set(events.flatMap((e) => e.shows.map((s) => s.city)))].sort(), [events]);
  const shown = events
    .filter((e) => !category || e.category === category)
    .map((e) => ({ ...e, shows: e.shows.filter((s) => !city || s.city === city) }))
    .filter((e) => e.shows.length > 0);
  const gaveUp = failed || (data?.status === 'WAITING' && tries >= 15);
  const waiting = !gaveUp && (data === null || data.status === 'WAITING');

  return (
    <div className="pt-2">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Tickets</h1>
          <p className="mt-1 max-w-[60ch] text-sm text-zinc-400">
            Pick a time to see the view from every seat in 3D. You choose seats and pay on Kursi, our ticket site.
          </p>
        </div>
        {data?.myTicketsUrl && (
          <a href={data.myTicketsUrl} className="inline-flex items-center gap-1.5 rounded-full bg-zinc-900 px-4 py-2 text-sm text-zinc-200 hover:bg-zinc-800">
            <Ticket className="h-4 w-4" aria-hidden="true" /> My tickets
          </a>
        )}
      </div>

      {data?.status === 'OK' && (data.demoPayments || events.some((e) => e.sample)) && (
        <p className="mt-4 rounded-lg bg-amber-950 px-4 py-2.5 text-sm text-amber-200">
          This is a preview.{events.some((e) => e.sample) && ' Shows marked Sample are invented.'}
          {data.demoPayments && ' No money is taken.'}
        </p>
      )}

      {events.length > 0 && (
        <div className="mt-4 flex flex-wrap items-center gap-2">
          <div className="flex max-w-full gap-1 overflow-x-auto" role="group" aria-label="Kind of event">
            {['', ...categories].map((c) => (
              <button key={c} type="button" aria-pressed={category === c} onClick={() => setCategory(c)} className={chip(category === c)}>
                {c || 'All'}
              </button>
            ))}
          </div>
          {cities.length > 1 && (
            <select
              value={city}
              onChange={(e) => setCity(e.target.value)}
              aria-label="City"
              className="rounded-full bg-zinc-900 px-3.5 py-1.5 text-sm text-zinc-200"
            >
              <option value="">All cities</option>
              {cities.map((c) => (
                <option key={c}>{c}</option>
              ))}
            </select>
          )}
        </div>
      )}

      {waiting && (
        <>
          {data && (
            <p role="status" className="mt-6 text-sm text-zinc-400">
              The ticket site is waking up. This can take a minute.
            </p>
          )}
          <div className="mt-6 grid gap-6 md:grid-cols-2 xl:grid-cols-3">
            {Array.from({ length: 6 }).map((_, i) => (
              <div key={i} className="poster-loading h-72 rounded-xl" />
            ))}
          </div>
        </>
      )}
      {gaveUp && (
        <div className="mt-8 rounded-xl border border-dashed border-zinc-800 px-6 py-14 text-center">
          <h2 className="font-display text-3xl font-bold text-zinc-100">The ticket site isn’t answering</h2>
          <button
            type="button"
            onClick={() => {
              setData(null);
              setFailed(false);
              setTries((n) => (n >= 15 ? 0 : n + 1));
            }}
            className="mt-4 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
          >
            Try again
          </button>
        </div>
      )}
      {!waiting && !gaveUp && shown.length === 0 && (
        <p className="mt-8 rounded-xl border border-dashed border-zinc-800 px-6 py-14 text-center text-zinc-400">
          {events.length ? 'No shows match. Try another city or kind of event.' : 'Nothing is on sale right now.'}
        </p>
      )}

      {!waiting && !gaveUp && (
        <div className="mt-6 grid items-start gap-6 md:grid-cols-2 xl:grid-cols-3">
          {shown.map((e) => (
            <EventCard key={e.id + city} event={e} />
          ))}
        </div>
      )}
    </div>
  );
}

function EventCard({ event }: { event: TicketEvent }) {
  const days = useMemo(() => {
    const byDay = new Map<string, TicketShow[]>();
    for (const s of event.shows) {
      const k = dayKey.format(new Date(s.startsAt));
      byDay.set(k, [...(byDay.get(k) ?? []), s]);
    }
    return [...byDay];
  }, [event.shows]);
  const [picked, setPicked] = useState('');
  const [day, today] = days.find(([k]) => k === picked) ?? days[0];
  const venues = [...new Set(today.map((s) => `${s.venue}, ${s.city}`))];
  const facts = [event.category, event.language, event.certificate].filter(Boolean).join(' · ');

  return (
    <article className="overflow-hidden rounded-xl bg-zinc-900 ring-1 ring-zinc-800">
      <div className="relative aspect-[2/1] bg-zinc-800">
        {event.posterUrl && (
          <img
            src={event.posterUrl}
            alt=""
            loading="lazy"
            className="h-full w-full object-cover"
            onError={(e) => {
              e.currentTarget.style.display = 'none';
            }}
          />
        )}
        {event.sample && <span className="absolute top-2 left-2 rounded bg-zinc-950/85 px-2 py-0.5 text-xs font-medium text-amber-200">Sample</span>}
      </div>
      <div className="p-4">
        <h2 className="font-display text-2xl leading-tight font-bold text-zinc-50">{event.title}</h2>
        <p className="mt-0.5 text-sm text-zinc-400">{facts}</p>
        <div className="mt-3 flex gap-1.5 overflow-x-auto pb-1" role="group" aria-label={`Dates for ${event.title}`}>
          {days.map(([k, l]) => (
            <button
              key={k}
              type="button"
              aria-pressed={k === day}
              onClick={() => setPicked(k)}
              className={`shrink-0 rounded-md px-2.5 py-1.5 text-xs ${k === day ? 'bg-zinc-100 font-semibold text-zinc-950' : 'bg-zinc-800 text-zinc-300 hover:bg-zinc-700'}`}
            >
              {dayName.format(new Date(l[0].startsAt))}
            </button>
          ))}
        </div>
        {venues.map((v) => (
          <div key={v} className="mt-3">
            <h3 className="text-sm font-medium text-zinc-200">{v}</h3>
            <div className="mt-1.5 flex flex-wrap gap-2">
              {today
                .filter((s) => `${s.venue}, ${s.city}` === v)
                .map((s) => (
                  <a
                    key={s.bookUrl}
                    href={s.bookUrl}
                    aria-label={`Book ${event.title}, ${showTime(s.startsAt)}, from ${rupees(s.fromPrice)}`}
                    className="rounded-lg px-3 py-1.5 text-center text-sm font-semibold text-amber-300 ring-1 ring-amber-400/50 hover:bg-amber-400 hover:text-zinc-950"
                  >
                    {clock.format(new Date(s.startsAt))}
                    <span className="block text-xs font-normal opacity-80">from {rupees(s.fromPrice)}</span>
                  </a>
                ))}
            </div>
          </div>
        ))}
      </div>
    </article>
  );
}

const plain = (s: string) => s.normalize('NFKD').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');

/** The film's next shows on the ticket site: same TMDB film, or the same title when either has no TMDB number. */
export function BookFilm({ title, tmdbId, className }: { title: string; tmdbId?: number | null; className: string }) {
  const [shows, setShows] = useState<TicketShow[]>([]);
  useEffect(() => {
    let active = true;
    setShows([]);
    api
      .tickets(true)
      .then((t) => {
        const hit = t.events.find(
          (e) => e.category === 'Movies' && !e.sample && (tmdbId && e.tmdbId ? e.tmdbId === tmdbId : plain(e.title) === plain(title)),
        );
        if (active) setShows(hit?.shows ?? []);
      })
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [title, tmdbId]);
  if (shows.length === 0) return null;
  return (
    <a className={className} href={shows[0].bookUrl}>
      Pick seats in 3D: {showTime(shows[0].startsAt)}
      <ExternalLink className="h-3 w-3" aria-hidden="true" />
    </a>
  );
}
