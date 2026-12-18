import { useCallback, useEffect, useRef, useState } from 'react';
import { Bell, CalendarClock, CalendarX, Film, Tv } from 'lucide-react';
import { api } from '../api';
import { useAuth } from '../auth';
import { filmPath, go } from '../router';
import type { AppNotification, AppNotifications } from '../types';
import { timeAgo } from '../utils';

const POLL_MS = 2 * 60 * 1000;
// In a background tab, check far less often: each check wakes the database, and the free one sleeps when left alone.
const HIDDEN_POLL_MS = 30 * 60 * 1000;
const DESKTOP_KEY = 'dailyciney.alerts.desktop';
const LAST_SHOWN_KEY = 'dailyciney.alerts.lastShown';

function read(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function write(key: string, value: string) {
  try {
    localStorage.setItem(key, value);
  } catch {
    // private mode: desktop alerts just won't be remembered
  }
}

const desktopSupported = typeof window !== 'undefined' && 'Notification' in window;

/** Bell in the header with the member's watchlist alerts. Checks for new ones every couple of minutes. */
export function NotificationsBell() {
  const { me } = useAuth();
  const [unread, setUnread] = useState(0);
  const [open, setOpen] = useState(false);
  const [data, setData] = useState<AppNotifications | null>(null);
  const [desktop, setDesktop] = useState(() => read(DESKTOP_KEY) === '1');
  const ref = useRef<HTMLDivElement>(null);

  // Shows alerts newer than the last one shown as desktop notifications (when the member turned that on).
  const showOnDesktop = useCallback(async () => {
    if (!desktopSupported || read(DESKTOP_KEY) !== '1' || Notification.permission !== 'granted') return;
    const latest = await api.notifications(5);
    const lastShown = Number(read(LAST_SHOWN_KEY) ?? '0');
    const fresh = latest.items.filter((n) => !n.read && n.id > lastShown).reverse();
    for (const n of fresh) {
      const shown = new Notification('DailyCiney', { body: n.message, tag: `dailyciney-${n.id}` });
      shown.onclick = () => {
        window.focus();
        if (n.movieId) go(filmPath(n.movieId));
      };
    }
    if (latest.items.length) write(LAST_SHOWN_KEY, String(Math.max(lastShown, ...latest.items.map((n) => n.id))));
  }, []);

  const poll = useCallback(() => {
    api
      .unreadNotifications()
      .then((r) => {
        setUnread((before) => {
          if (r.unread > before) showOnDesktop().catch(() => undefined);
          return r.unread;
        });
      })
      .catch(() => undefined);
  }, [showOnDesktop]);

  useEffect(() => {
    if (!me) return;
    let last = 0;
    const check = () => {
      last = Date.now();
      poll();
    };
    check();
    const timer = window.setInterval(() => {
      if (Date.now() - last >= (document.hidden ? HIDDEN_POLL_MS : POLL_MS)) check();
    }, 30 * 1000);
    const onFocus = () => check();
    const onVisible = () => {
      if (!document.hidden && Date.now() - last >= POLL_MS) check();
    };
    window.addEventListener('focus', onFocus);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener('focus', onFocus);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [me, poll]);

  useEffect(() => {
    if (!open) return;
    api.notifications(30).then((d) => {
      setData(d);
      setUnread(d.unread);
    }).catch(() => setData({ unread, items: [] }));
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
  }, [open]); // eslint-disable-line react-hooks/exhaustive-deps

  if (!me) return null;

  const openItem = (n: AppNotification) => {
    setOpen(false);
    if (!n.read) {
      api.markNotificationsRead(n.id).then((r) => setUnread(r.unread)).catch(() => undefined);
    }
    if (n.movieId) go(filmPath(n.movieId));
  };

  const markAll = () => {
    api
      .markNotificationsRead()
      .then((r) => {
        setUnread(r.unread);
        setData((d) => (d ? { unread: 0, items: d.items.map((n) => ({ ...n, read: true })) } : d));
      })
      .catch(() => undefined);
  };

  const toggleDesktop = async () => {
    if (desktop) {
      write(DESKTOP_KEY, '0');
      setDesktop(false);
      return;
    }
    const permission = Notification.permission === 'default' ? await Notification.requestPermission() : Notification.permission;
    if (permission === 'granted') {
      write(DESKTOP_KEY, '1');
      // Don't replay old alerts: only ones that arrive from now on.
      const latest = data?.items[0]?.id ?? 0;
      write(LAST_SHOWN_KEY, String(Math.max(Number(read(LAST_SHOWN_KEY) ?? '0'), latest)));
      setDesktop(true);
    } else {
      setDesktop(false);
    }
  };

  const blocked = desktopSupported && Notification.permission === 'denied';

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-haspopup="dialog"
        aria-expanded={open}
        aria-label={unread ? `Alerts, ${unread} new` : 'Alerts'}
        className="relative inline-flex h-9 w-9 items-center justify-center rounded-full text-zinc-300 hover:bg-zinc-900 hover:text-white"
      >
        <Bell className="h-[18px] w-[18px]" />
        {unread > 0 && (
          <span className="absolute top-1 right-1 min-w-[16px] rounded-full bg-amber-400 px-1 text-center text-[10px] leading-4 font-bold text-zinc-950 tabular">
            {unread > 9 ? '9+' : unread}
          </span>
        )}
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="Alerts"
          className="fixed inset-x-3 top-[60px] z-40 overflow-hidden rounded-2xl bg-zinc-900 shadow-2xl ring-1 ring-zinc-700 sm:absolute sm:inset-x-auto sm:top-full sm:right-0 sm:mt-2 sm:w-[380px]"
        >
          <div className="flex items-center justify-between border-b border-zinc-800 px-4 py-3">
            <h2 className="text-sm font-semibold text-zinc-100">Alerts</h2>
            {unread > 0 && (
              <button type="button" onClick={markAll} className="text-xs text-amber-300 hover:underline">
                Mark all as read
              </button>
            )}
          </div>

          <div className="max-h-[60vh] overflow-y-auto">
            {!data && <p className="px-4 py-6 text-sm text-zinc-500">Loading…</p>}
            {data && data.items.length === 0 && (
              <p className="px-4 py-6 text-sm text-zinc-400">
                Nothing yet. Films on your watchlist will show up here the day before they open, if they're postponed or
                moved, and when they arrive on streaming.
              </p>
            )}
            {data && data.items.length > 0 && (
              <ul className="divide-y divide-zinc-800/80">
                {data.items.map((n) => (
                  <li key={n.id}>
                    <button
                      type="button"
                      onClick={() => openItem(n)}
                      className={`flex w-full gap-3 px-4 py-3 text-left hover:bg-zinc-800/70 ${n.read ? '' : 'bg-amber-400/[0.06]'}`}
                    >
                      <span
                        className={`mt-0.5 inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-full ${
                          n.type === 'POSTPONED' ? 'bg-rose-500/15 text-rose-200' : 'bg-zinc-800 text-zinc-300'
                        }`}
                        aria-hidden="true"
                      >
                        <TypeIcon type={n.type} />
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className={`block text-sm ${n.read ? 'text-zinc-300' : 'font-medium text-zinc-50'}`}>{n.message}</span>
                        <span className="mt-0.5 block text-xs text-zinc-500">{timeAgo(n.createdAt)}</span>
                      </span>
                      {!n.read && <span className="mt-2 h-2 w-2 shrink-0 rounded-full bg-amber-400" aria-label="New" />}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          {desktopSupported && (
            <div className="border-t border-zinc-800 px-4 py-3">
              <label className="flex items-start gap-2.5 text-xs text-zinc-400">
                <input
                  type="checkbox"
                  checked={desktop && Notification.permission === 'granted'}
                  disabled={blocked}
                  onChange={() => toggleDesktop()}
                  className="mt-0.5 accent-amber-400"
                />
                <span>
                  Also show new alerts as desktop notifications while DailyCiney is open
                  {blocked && '. Your browser has blocked notifications for this site; allow them in its site settings first.'}
                </span>
              </label>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function TypeIcon({ type }: { type: string }) {
  if (type === 'POSTPONED') return <CalendarX className="h-4 w-4" />;
  if (type === 'MOVED' || type === 'BACK_ON') return <CalendarClock className="h-4 w-4" />;
  if (type === 'NOW_STREAMING') return <Tv className="h-4 w-4" />;
  return <Film className="h-4 w-4" />;
}
