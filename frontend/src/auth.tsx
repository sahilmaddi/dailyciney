import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { CircleAlert, CircleCheck, X } from 'lucide-react';
import { api } from './api';
import type { FilmAction, Library, Me, OAuthProviderId, OAuthProviderInfo } from './types';

const GUEST_WATCHLIST_KEY = 'dailyciney.watchlist';
const EMPTY_LIBRARY: Library = { watchlist: [], watched: [], liked: [], ratings: {} };

interface AuthState {
  me: Me | null;
  ready: boolean;
  library: Library;
  /** Watchlist ids: the account's when signed in, otherwise this browser's. */
  watchlist: number[];
  toggleWatchlist: (movieId: number) => void;
  /** Applies a film action (rate/like/watched/watchlist) and keeps the library in sync. Prompts sign-in for guests. */
  act: (movieId: number, action: FilmAction) => Promise<boolean>;
  refreshLibrary: () => Promise<void>;
  setMe: (me: Me | null) => void;
  signOut: () => Promise<void>;
  /** Returns true when signed in; otherwise opens the sign-in dialog with a reason. */
  requireAuth: (reason?: string) => boolean;
  openAuth: (mode: 'signin' | 'signup', reason?: string) => void;
  /** Sign-in providers the server knows about (enabled ones have keys configured). */
  providers: OAuthProviderInfo[];
  /** Leaves the page to sign in (or, when signed in, connect) with Google/Facebook/GitHub/Discord. */
  continueWith: (provider: OAuthProviderId) => void;
}

const PROVIDER_LABELS: Record<string, string> = { google: 'Google', facebook: 'Facebook', github: 'GitHub', discord: 'Discord' };

/** Turns the ?auth=... the server adds after a Google/Facebook/GitHub/Discord round trip into a message. */
function readAuthResult(): { tone: 'ok' | 'error'; text: string } | null {
  const params = new URLSearchParams(window.location.search);
  const status = params.get('auth');
  if (!status) return null;
  const label = PROVIDER_LABELS[params.get('provider') ?? ''] ?? 'That provider';
  // Drop the query so a refresh doesn't show the message again.
  window.history.replaceState(null, '', window.location.pathname + window.location.hash);
  switch (status) {
    case 'signed-in':
      return { tone: 'ok', text: `Signed in with ${label}.` };
    case 'welcome':
      return { tone: 'ok', text: `Welcome to DailyCiney! Your account is ready. Check your username and add a few favourite films.` };
    case 'linked':
      return { tone: 'ok', text: `${label} is connected. You can use it to sign in from now on.` };
  }
  const reasons: Record<string, string> = {
    cancelled: `${label} sign-in was cancelled.`,
    expired: 'That sign-in took too long or was finished in another browser. Please try again.',
    unreachable: `Couldn't reach ${label}. Check your internet connection and try again.`,
    disabled: `${label} sign-in isn't set up on this server yet.`,
    signin: `Sign in first, then connect ${label} from Settings.`,
    taken: `That ${label} account is already connected to a different DailyCiney member.`,
    duplicate: `You already have a ${label} account connected. Disconnect it in Settings first.`,
    busy: 'Lots of people are signing in right now. Try again in a minute.',
  };
  return { tone: 'error', text: reasons[params.get('reason') ?? ''] ?? `${label} sign-in didn't go through. Please try again.` };
}

const AuthContext = createContext<AuthState | null>(null);

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

function readGuestWatchlist(): number[] {
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem(GUEST_WATCHLIST_KEY) ?? '[]');
    return Array.isArray(parsed) ? parsed.filter((v): v is number => typeof v === 'number') : [];
  } catch {
    return [];
  }
}

function writeGuestWatchlist(ids: number[]) {
  try {
    localStorage.setItem(GUEST_WATCHLIST_KEY, JSON.stringify(ids));
  } catch {
    // storage unavailable: guest watchlist won't persist
  }
}

function applyToLibrary(lib: Library, movieId: number, action: FilmAction): Library {
  const set = (ids: number[], on: boolean | undefined) =>
    on === undefined ? ids : on ? (ids.includes(movieId) ? ids : [...ids, movieId]) : ids.filter((i) => i !== movieId);
  const ratings = { ...lib.ratings };
  let watched = set(lib.watched, action.watched);
  let liked = set(lib.liked, action.liked);
  let watchlist = set(lib.watchlist, action.watchlisted);
  if (action.watched === false) {
    delete ratings[movieId];
    liked = liked.filter((i) => i !== movieId);
  }
  if (action.rating !== undefined) {
    if (action.rating === 0) delete ratings[movieId];
    else {
      ratings[movieId] = action.rating;
      watched = set(watched, true);
    }
  }
  if (action.liked) watched = set(watched, true);
  if (watched.includes(movieId) && action.watchlisted !== true) watchlist = watchlist.filter((i) => i !== movieId);
  return { watched, liked, watchlist, ratings };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMeState] = useState<Me | null>(null);
  const [ready, setReady] = useState(false);
  const [library, setLibrary] = useState<Library>(EMPTY_LIBRARY);
  const [guestWatchlist, setGuestWatchlist] = useState<number[]>(readGuestWatchlist);
  const [dialog, setDialog] = useState<{ mode: 'signin' | 'signup'; reason?: string } | null>(null);
  const [providers, setProviders] = useState<OAuthProviderInfo[]>([]);
  const [notice, setNotice] = useState(readAuthResult);

  const refreshLibrary = useCallback(async () => {
    try {
      setLibrary(await api.library());
    } catch {
      setLibrary(EMPTY_LIBRARY);
    }
  }, []);

  // After signing in, move this browser's guest watchlist into the account once.
  const setMe = useCallback(
    (next: Me | null) => {
      setMeState(next);
      if (!next) {
        setLibrary(EMPTY_LIBRARY);
        return;
      }
      const guest = readGuestWatchlist();
      if (guest.length > 0) {
        api
          .importWatchlist(guest)
          .then((lib) => {
            setLibrary(lib);
            writeGuestWatchlist([]);
            setGuestWatchlist([]);
          })
          .catch(() => refreshLibrary());
      } else {
        refreshLibrary();
      }
    },
    [refreshLibrary]
  );

  useEffect(() => {
    api
      .me()
      .then((m) => setMe(m ?? null))
      .catch(() => setMe(null))
      .finally(() => setReady(true));
    api.providers().then(setProviders).catch(() => setProviders([]));
  }, [setMe]);

  useEffect(() => {
    if (!notice) return;
    const t = window.setTimeout(() => setNotice(null), notice.tone === 'ok' ? 6000 : 12000);
    return () => window.clearTimeout(t);
  }, [notice]);

  const continueWith = useCallback(
    (provider: OAuthProviderId) => {
      window.location.assign(api.oauthUrl(provider, me ? 'link' : 'login', window.location.hash || '#home'));
    },
    [me]
  );

  const openAuth = useCallback((mode: 'signin' | 'signup', reason?: string) => setDialog({ mode, reason }), []);

  const requireAuth = useCallback(
    (reason?: string) => {
      if (me) return true;
      setDialog({ mode: 'signin', reason });
      return false;
    },
    [me]
  );

  const act = useCallback(
    async (movieId: number, action: FilmAction) => {
      if (!me) {
        setDialog({ mode: 'signin', reason: 'Sign in to rate, like and log films.' });
        return false;
      }
      const before = library;
      setLibrary((lib) => applyToLibrary(lib, movieId, action)); // optimistic
      try {
        await api.updateFilm(movieId, action);
        return true;
      } catch {
        setLibrary(before);
        return false;
      }
    },
    [me, library]
  );

  const toggleWatchlist = useCallback(
    (movieId: number) => {
      if (me) {
        act(movieId, { watchlisted: !library.watchlist.includes(movieId) });
        return;
      }
      setGuestWatchlist((prev) => {
        const next = prev.includes(movieId) ? prev.filter((i) => i !== movieId) : [...prev, movieId];
        writeGuestWatchlist(next);
        return next;
      });
    },
    [me, library.watchlist, act]
  );

  const signOut = useCallback(async () => {
    await api.signOut().catch(() => undefined);
    setMe(null);
  }, [setMe]);

  const value = useMemo<AuthState>(
    () => ({
      me,
      ready,
      library,
      watchlist: me ? library.watchlist : guestWatchlist,
      toggleWatchlist,
      act,
      refreshLibrary,
      setMe,
      signOut,
      requireAuth,
      openAuth,
      providers,
      continueWith,
    }),
    [me, ready, library, guestWatchlist, toggleWatchlist, act, refreshLibrary, setMe, signOut, requireAuth, openAuth, providers, continueWith]
  );

  return (
    <AuthContext.Provider value={value}>
      {children}
      {notice && (
        <div
          role="status"
          className={`fixed bottom-4 left-1/2 z-[70] flex w-[min(92vw,30rem)] -translate-x-1/2 items-start gap-3 rounded-xl px-4 py-3 text-sm shadow-2xl ring-1 ${
            notice.tone === 'ok' ? 'bg-zinc-800 text-zinc-100 ring-emerald-400/30' : 'bg-zinc-800 text-zinc-100 ring-rose-400/40'
          }`}
        >
          {notice.tone === 'ok' ? (
            <CircleCheck className="mt-0.5 h-4 w-4 shrink-0 text-emerald-300" />
          ) : (
            <CircleAlert className="mt-0.5 h-4 w-4 shrink-0 text-rose-300" />
          )}
          <p className="flex-1">{notice.text}</p>
          <button type="button" onClick={() => setNotice(null)} aria-label="Dismiss" className="-m-1 rounded-full p-1 text-zinc-400 hover:text-white">
            <X className="h-4 w-4" />
          </button>
        </div>
      )}
      {dialog && (
        <AuthDialog
          initialMode={dialog.mode}
          reason={dialog.reason}
          providers={providers}
          onContinueWith={continueWith}
          onClose={() => setDialog(null)}
          onSignedIn={(m) => {
            setMe(m);
            setDialog(null);
          }}
        />
      )}
    </AuthContext.Provider>
  );
}

function AuthDialog({
  initialMode,
  reason,
  providers,
  onContinueWith,
  onClose,
  onSignedIn,
}: {
  initialMode: 'signin' | 'signup';
  reason?: string;
  providers: OAuthProviderInfo[];
  onContinueWith: (provider: OAuthProviderId) => void;
  onClose: () => void;
  onSignedIn: (me: Me) => void;
}) {
  const enabled = providers.filter((p) => p.enabled);
  // While developing, show the buttons that still need keys so it's clear where they go.
  const notSetUp = import.meta.env.DEV ? providers.filter((p) => !p.enabled) : [];
  const [mode, setMode] = useState(initialMode);
  const [username, setUsername] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const me =
        mode === 'signin'
          ? await api.signIn(username, password)
          : await api.signUp(username, displayName || username, password);
      onSignedIn(me);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong.');
    } finally {
      setBusy(false);
    }
  }

  const input =
    'w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2.5 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none';

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm" onClick={onClose}>
      <form
        role="dialog"
        aria-modal="true"
        aria-label={mode === 'signin' ? 'Sign in' : 'Create account'}
        onClick={(e) => e.stopPropagation()}
        onSubmit={submit}
        className="relative w-full max-w-sm rounded-2xl bg-zinc-900 p-6 shadow-2xl ring-1 ring-white/10"
      >
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="absolute top-3 right-3 flex h-8 w-8 items-center justify-center rounded-full text-zinc-400 hover:bg-zinc-800 hover:text-white"
        >
          <X className="h-4 w-4" />
        </button>
        <h2 className="font-display text-3xl font-extrabold text-zinc-50">
          {mode === 'signin' ? 'Welcome back' : 'Join DailyCiney'}
        </h2>
        <p className="mt-1 text-sm text-zinc-400">
          {reason ?? (mode === 'signin' ? 'Sign in to rate, review and keep a diary.' : 'Keep a film diary, rate, review and follow friends.')}
        </p>

        {(enabled.length > 0 || notSetUp.length > 0) && (
          <div className="mt-5">
            <div className="space-y-2">
              {enabled.map((p) => (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => onContinueWith(p.id)}
                  className="w-full rounded-full border border-zinc-600 py-2.5 text-sm font-medium text-zinc-100 transition hover:border-zinc-400 hover:bg-zinc-800"
                >
                  Continue with {p.label}
                </button>
              ))}
              {notSetUp.map((p) => (
                <button
                  key={p.id}
                  type="button"
                  disabled
                  title="Add this provider's client ID and secret to turn it on"
                  className="w-full cursor-not-allowed rounded-full border border-dashed border-zinc-700 py-2.5 text-sm text-zinc-500"
                >
                  Continue with {p.label}
                </button>
              ))}
            </div>
            {notSetUp.length > 0 && (
              <p className="mt-2 text-xs leading-relaxed text-zinc-500">
                Greyed-out buttons need their keys. Copy backend/config/application.example.yml to application.yml, fill it in and
                restart the backend. (Only shown while developing.)
              </p>
            )}
            <div className="mt-5 flex items-center gap-3 text-xs text-zinc-500" aria-hidden="true">
              <span className="h-px flex-1 bg-zinc-700" />
              or with a username
              <span className="h-px flex-1 bg-zinc-700" />
            </div>
          </div>
        )}

        <div className="mt-5 space-y-3">
          <label className="block">
            <span className="mb-1 block text-xs text-zinc-400">Username</span>
            <input
              autoFocus={enabled.length === 0}
              required
              autoComplete="username"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              placeholder={mode === 'signup' ? 'letters, numbers, _' : ''}
              className={input}
            />
          </label>
          {mode === 'signup' && (
            <label className="block">
              <span className="mb-1 block text-xs text-zinc-400">Name shown on your profile</span>
              <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} maxLength={40} className={input} />
            </label>
          )}
          <label className="block">
            <span className="mb-1 block text-xs text-zinc-400">Password</span>
            <input
              required
              type="password"
              autoComplete={mode === 'signin' ? 'current-password' : 'new-password'}
              minLength={mode === 'signup' ? 8 : undefined}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder={mode === 'signup' ? 'At least 8 characters' : ''}
              className={input}
            />
          </label>
        </div>

        {error && (
          <p className="mt-3 rounded-lg bg-rose-500/10 px-3 py-2 text-sm text-rose-200">
            {error}
            {mode === 'signin' && enabled.length > 0 && error.startsWith('Wrong') && (
              <span className="mt-1 block text-rose-200/80">Joined with {enabled.map((p) => p.label).join(' or ')}? Use that button instead.</span>
            )}
          </p>
        )}

        <button
          type="submit"
          disabled={busy}
          className="mt-5 w-full rounded-full bg-amber-400 py-2.5 text-sm font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-60"
        >
          {busy ? 'One moment...' : mode === 'signin' ? 'Sign in' : 'Create account'}
        </button>
        <p className="mt-4 text-center text-sm text-zinc-400">
          {mode === 'signin' ? 'New here? ' : 'Already have an account? '}
          <button
            type="button"
            onClick={() => {
              setMode(mode === 'signin' ? 'signup' : 'signin');
              setError(null);
            }}
            className="font-medium text-amber-300 hover:underline"
          >
            {mode === 'signin' ? 'Create an account' : 'Sign in'}
          </button>
        </p>
      </form>
    </div>
  );
}
