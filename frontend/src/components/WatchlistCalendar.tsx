import { useEffect, useRef, useState } from 'react';
import { CalendarPlus, Check, Copy, Download } from 'lucide-react';
import { api } from '../api';
import { useAuth } from '../auth';
import type { CalendarLink } from '../types';

/** "Add to calendar" for the watchlist: a file to import once, or a link that keeps a calendar up to date. */
export function WatchlistCalendar() {
  const { me, requireAuth } = useAuth();
  const [open, setOpen] = useState(false);
  const [link, setLink] = useState<CalendarLink | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open || !me) return;
    api.calendarLink().then(setLink).catch((e) => setError(e instanceof Error ? e.message : 'Could not make a link.'));
    const onDown = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false);
    document.addEventListener('mousedown', onDown);
    window.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onDown);
      window.removeEventListener('keydown', onKey);
    };
  }, [open, me]);

  const copy = async () => {
    if (!link) return;
    try {
      await navigator.clipboard.writeText(link.feedUrl);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setError('Copying was blocked; select the link and copy it yourself.');
    }
  };

  const reset = () => {
    api.calendarLink(true).then((l) => {
      setLink(l);
      setCopied(false);
    }).catch(() => setError('Could not make a new link.'));
  };

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => requireAuth('Sign in to put your watchlist in a calendar.') && setOpen((o) => !o)}
        aria-expanded={open}
        aria-haspopup="dialog"
        className="inline-flex items-center gap-2 rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100 hover:bg-zinc-700"
      >
        <CalendarPlus className="h-4 w-4 text-amber-300" aria-hidden="true" />
        Add to calendar
      </button>
      {open && me && (
        <div role="dialog" aria-label="Add your watchlist to a calendar" className="fixed inset-x-3 top-[120px] z-30 max-h-[calc(100vh-140px)] space-y-4 overflow-y-auto rounded-2xl bg-zinc-900 p-4 shadow-2xl ring-1 ring-zinc-700 sm:absolute sm:inset-x-auto sm:top-full sm:right-0 sm:mt-2 sm:max-h-none sm:w-[420px] sm:overflow-visible">
          <p className="text-sm text-zinc-300">
            Every film on your watchlist goes in as an all-day event on the day it opens in your region.
          </p>

          <div>
            <a
              href="/api/me/calendar.ics"
              download="dailyciney-watchlist.ics"
              className="inline-flex items-center gap-2 rounded-full bg-zinc-100 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-white"
            >
              <Download className="h-4 w-4" aria-hidden="true" />
              Download calendar file
            </a>
            <p className="mt-1.5 text-xs text-zinc-400">
              Import it in Google Calendar (Settings, then Import &amp; export), or open it with Outlook or Apple Calendar.
              It's a snapshot, so download it again after your watchlist changes.
            </p>
          </div>

          <div className="border-t border-zinc-800 pt-4">
            <h3 className="text-sm font-semibold text-zinc-100">Or subscribe, so it stays up to date</h3>
            {link ? (
              <>
                <div className="mt-2 flex gap-2">
                  <input
                    readOnly
                    value={link.feedUrl}
                    onFocus={(e) => e.currentTarget.select()}
                    aria-label="Calendar link"
                    className="min-w-0 flex-1 rounded-lg border border-zinc-700 bg-zinc-950 px-2.5 py-1.5 text-xs text-zinc-200"
                  />
                  <button type="button" onClick={copy} className="inline-flex items-center gap-1.5 rounded-lg bg-zinc-800 px-3 text-xs text-zinc-100 hover:bg-zinc-700">
                    {copied ? <Check className="h-3.5 w-3.5 text-emerald-300" /> : <Copy className="h-3.5 w-3.5" />}
                    {copied ? 'Copied' : 'Copy'}
                  </button>
                </div>
                {link.reachableFromInternet ? (
                  <p className="mt-1.5 text-xs text-zinc-400">
                    In Google Calendar choose Other calendars, then From URL, and paste the link.{' '}
                    <a
                      className="text-amber-300 hover:underline"
                      href={`https://calendar.google.com/calendar/u/0/r?cid=${encodeURIComponent(link.feedUrl)}`}
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      Open Google Calendar
                    </a>
                  </p>
                ) : (
                  <p className="mt-1.5 text-xs text-zinc-400">
                    Google Calendar can't use this link yet: DailyCiney runs at {link.publicUrl}, which only this computer can
                    reach. A calendar app on this computer can subscribe to it; for Google Calendar, download the file
                    instead.
                  </p>
                )}
                <p className="mt-1.5 text-xs text-zinc-500">
                  Anyone with the link can see your watchlist's dates.{' '}
                  <button type="button" onClick={reset} className="text-zinc-300 underline-offset-2 hover:underline">
                    Make a new link
                  </button>{' '}
                  (the old one stops working).
                </p>
              </>
            ) : (
              <p className="mt-2 text-xs text-zinc-500">{error ?? 'Making your link…'}</p>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
