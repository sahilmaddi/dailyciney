import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { ChevronDown, Plus, RefreshCw } from 'lucide-react';
import { api } from './api';
import { AuthProvider, useAuth } from './auth';
import { AddMovieModal } from './components/AddMovieModal';
import { NotificationsBell } from './components/NotificationsBell';
import { AgendaView } from './components/AgendaView';
import { BrowseView } from './components/BrowseView';
import { DataSourcesModal } from './components/DataSourcesModal';
import { HomeView, type BrowsePreset } from './components/HomeView';
import { ActivityPage } from './components/social/ActivityPage';
import { Avatar } from './components/social/Avatar';
import { FilmPage } from './components/social/FilmPage';
import { ListPage } from './components/social/ListPage';
import { ListsPage } from './components/social/ListsPage';
import { MembersPage } from './components/social/MembersPage';
import { ProfilePage } from './components/social/ProfilePage';
import { ReviewPage } from './components/social/ReviewPage';
import { SettingsPage } from './components/social/SettingsPage';
import { StreamingPage } from './components/streaming/Streaming';
import { TicketsPage } from './components/tickets/TicketsPage';
import { RegionPicker, RegionProvider, useRegion } from './region';
import { filmPath, go, memberPath, useRoute } from './router';
import type { GlobalStats, SyncState } from './types';

const NAV: { id: string; label: string }[] = [
  { id: 'home', label: 'Home' },
  { id: 'calendar', label: 'Calendar' },
  { id: 'browse', label: 'Browse' },
  { id: 'streaming', label: 'Streaming' },
  { id: 'tickets', label: 'Tickets' },
  { id: 'lists', label: 'Lists' },
  { id: 'activity', label: 'Activity' },
  { id: 'watchlist', label: 'Watchlist' },
];

function localTodayIso(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

export function App() {
  return (
    <AuthProvider>
      <RegionProvider>
        <Shell />
      </RegionProvider>
    </AuthProvider>
  );
}

function Shell() {
  const route = useRoute();
  const auth = useAuth();
  const { region, regionName } = useRegion();
  const [browsePreset, setBrowsePreset] = useState<{ key: number; preset: BrowsePreset }>({ key: 0, preset: {} });
  const [stats, setStats] = useState<GlobalStats | null>(null);
  const [backendError, setBackendError] = useState<string | null>(null);
  const [syncState, setSyncState] = useState<SyncState | null>(null);
  const [refreshToken, setRefreshToken] = useState(0);
  const [dataModalOpen, setDataModalOpen] = useState(false);
  const [addModalOpen, setAddModalOpen] = useState(false);

  const [ticketsOn, setTicketsOn] = useState(false);
  const nav = ticketsOn ? NAV : NAV.filter((n) => n.id !== 'tickets');

  useEffect(() => {
    api.ticketsConfig().then((c) => setTicketsOn(c.enabled)).catch(() => setTicketsOn(false));
  }, []);

  const todayIso = useMemo(() => stats?.today ?? localTodayIso(), [stats?.today]);

  const loadStats = useCallback(async () => {
    try {
      setStats(await api.getStats());
      setBackendError(null);
    } catch (err) {
      setBackendError(err instanceof Error ? err.message : 'Cannot reach the DailyCiney backend.');
    }
  }, []);

  const loadSyncStatus = useCallback(async () => {
    try {
      const st = await api.getSyncStatus();
      setSyncState(st);
      return st;
    } catch {
      return null;
    }
  }, []);

  useEffect(() => {
    loadStats();
    loadSyncStatus();
  }, [loadStats, loadSyncStatus]);

  // While a sync runs, poll its progress and let views refresh quietly with the new films.
  useEffect(() => {
    if (syncState?.status !== 'RUNNING') return;
    const interval = setInterval(() => {
      loadSyncStatus();
      loadStats();
      setRefreshToken((t) => t + 1);
    }, 4000);
    return () => clearInterval(interval);
  }, [syncState?.status, loadSyncStatus, loadStats]);

  const prevStatus = useRef<string | undefined>(undefined);
  useEffect(() => {
    const prev = prevStatus.current;
    prevStatus.current = syncState?.status;
    if (prev === 'RUNNING' && syncState?.status !== 'RUNNING') {
      loadStats();
      setRefreshToken((t) => t + 1);
    }
  }, [syncState?.status, loadStats]);

  const openBrowse = useCallback((preset: BrowsePreset) => {
    setBrowsePreset((p) => ({ key: p.key + 1, preset }));
    go('browse');
  }, []);

  const openFilm = useCallback((id: number) => go(filmPath(id)), []);

  const running = syncState?.status === 'RUNNING';
  const progress =
    running && syncState && syncState.totalPages > 0
      ? `${Math.min(syncState.pagesFetched, syncState.totalPages)}/${syncState.totalPages}`
      : null;

  const viewProps = {
    region,
    stats,
    todayIso,
    savedIds: auth.watchlist,
    refreshToken,
    onToggleSave: auth.toggleWatchlist,
    onSelect: openFilm,
  };

  const numericParam = Number(route.param);
  let content: ReactNode;
  switch (route.view) {
    case 'calendar':
      content = <AgendaView key={`calendar-${region}`} {...viewProps} />;
      break;
    case 'browse':
      content = (
        <BrowseView key={`${browsePreset.key}-${region}`} mode="browse" preset={browsePreset.preset} {...viewProps} onGoHome={() => go('home')} />
      );
      break;
    case 'watchlist':
      content = <BrowseView mode="watchlist" {...viewProps} onGoHome={() => go('home')} />;
      break;
    case 'film':
      content = Number.isFinite(numericParam) ? <FilmPage key={numericParam} movieId={numericParam} todayIso={todayIso} /> : null;
      break;
    case 'review':
      content = Number.isFinite(numericParam) ? <ReviewPage key={numericParam} entryId={numericParam} todayIso={todayIso} /> : null;
      break;
    case 'list':
      content = Number.isFinite(numericParam) ? <ListPage key={numericParam} listId={numericParam} /> : null;
      break;
    case 'lists':
      content = <ListsPage />;
      break;
    case 'activity':
      content = <ActivityPage />;
      break;
    case 'members':
      content = <MembersPage />;
      break;
    case 'member':
      content = route.param ? <ProfilePage key={route.param} username={route.param} tab={route.sub ?? ''} /> : null;
      break;
    case 'settings':
      content = <SettingsPage />;
      break;
    case 'streaming':
      content = <StreamingPage tab={route.param} onOpenDataSources={() => setDataModalOpen(true)} />;
      break;
    case 'tickets':
      content = <TicketsPage />;
      break;
    default:
      content = (
        <HomeView
          {...viewProps}
          regionName={regionName}
          syncState={syncState}
          onBrowse={openBrowse}
          onOpenCalendar={() => go('calendar')}
        />
      );
  }

  const activeNav = NAV.some((n) => n.id === route.view) ? route.view : route.view === 'list' ? 'lists' : '';

  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100 [--header-h:104px] lg:[--header-h:64px]">
      <a
        href="#main"
        onClick={(e) => {
          e.preventDefault();
          document.getElementById('main')?.focus();
        }}
        className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded focus:bg-amber-400 focus:px-3 focus:py-1.5 focus:text-zinc-950"
      >
        Skip to content
      </a>

      <header className="sticky top-0 z-30 border-b border-zinc-800/70 bg-zinc-950/90 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-[1400px] items-center gap-4 px-4 sm:px-6 lg:gap-3 xl:gap-5 2xl:gap-8">
          <button type="button" onClick={() => go('home')} className="font-display text-[28px] leading-none font-extrabold tracking-wide text-zinc-50">
            DailyCiney
          </button>

          <nav aria-label="Main" className="hidden items-center lg:flex 2xl:gap-0.5">
            {nav.map((v) => (
              <NavButton key={v.id} active={activeNav === v.id} onClick={() => go(v.id)}>
                {v.label}
                {v.id === 'watchlist' && auth.watchlist.length > 0 && (
                  <span className="ml-1.5 rounded-full bg-amber-400 px-1.5 text-[11px] font-semibold text-zinc-950 tabular">{auth.watchlist.length}</span>
                )}
              </NavButton>
            ))}
          </nav>

          <div className="ml-auto flex items-center gap-1.5">
            <RegionPicker countries={stats?.topCountries ?? []} className="hidden shrink-0 sm:inline-flex" />
            <button
              type="button"
              onClick={() => setDataModalOpen(true)}
              className={`inline-flex shrink-0 items-center gap-2 rounded-full px-2.5 py-1.5 text-sm whitespace-nowrap transition ${
                running ? 'bg-amber-400/10 text-amber-200' : 'text-zinc-400 hover:bg-zinc-900 hover:text-white'
              }`}
              title={syncState?.message ?? 'Data sources'}
              aria-label={running ? `Updating films ${progress ?? ''}` : 'Data sources'}
            >
              <RefreshCw className={`h-4 w-4 ${running ? 'animate-spin text-amber-300' : ''}`} />
              {running && <span className="hidden xl:inline">Updating {progress}</span>}
            </button>
            <button
              type="button"
              onClick={() => auth.requireAuth("Sign in to add a film. Additions show your name in the film's history.") && setAddModalOpen(true)}
              title="Add a missing film"
              aria-label="Add a missing film"
              className="inline-flex shrink-0 items-center gap-1.5 rounded-full px-2.5 py-1.5 text-sm whitespace-nowrap text-zinc-400 hover:bg-zinc-900 hover:text-white"
            >
              <Plus className="h-4 w-4" />
              <span className="hidden 2xl:inline">Add a film</span>
            </button>
            <NotificationsBell />
            <AccountMenu />
          </div>
        </div>

        <nav aria-label="Main" className="flex items-center gap-1 overflow-x-auto px-3 pb-2 lg:hidden">
          <RegionPicker countries={stats?.topCountries ?? []} className="inline-flex shrink-0 sm:hidden" />
          {nav.map((v) => (
            <NavButton key={v.id} active={activeNav === v.id} onClick={() => go(v.id)}>
              {v.label}
              {v.id === 'watchlist' && auth.watchlist.length > 0 && <span className="ml-1 tabular">({auth.watchlist.length})</span>}
            </NavButton>
          ))}
        </nav>
      </header>

      <main id="main" tabIndex={-1} className="mx-auto max-w-[1400px] px-4 pt-6 pb-20 outline-none sm:px-6">
        {backendError && (
          <div className="mb-8 rounded-xl border border-rose-500/40 bg-rose-500/10 p-5 text-sm text-rose-100">
            <p className="font-semibold">The Java backend isn’t answering.</p>
            <p className="mt-1 text-rose-200/80">{backendError}</p>
            <button
              type="button"
              onClick={() => {
                loadStats();
                loadSyncStatus();
                setRefreshToken((t) => t + 1);
              }}
              className="mt-3 rounded-full bg-rose-500/20 px-4 py-1.5 font-medium hover:bg-rose-500/30"
            >
              Try again
            </button>
          </div>
        )}
        {content}
      </main>

      <footer className="border-t border-zinc-800/70 px-4 py-6 text-center text-xs text-zinc-500">
        <button type="button" onClick={() => go('members')} className="hover:text-zinc-300">
          Members
        </button>
        <span className="mx-3" />
        <button type="button" onClick={() => setDataModalOpen(true)} className="hover:text-zinc-300">
          Data sources
        </button>
        <span className="mx-3" />
        <a href="/privacy.html" className="hover:text-zinc-300">
          Privacy
        </a>
        <p className="mx-auto mt-3 max-w-xl">
          Film data and images from{' '}
          <a
            href="https://www.themoviedb.org"
            target="_blank"
            rel="noopener noreferrer"
            className="underline underline-offset-2 hover:text-zinc-300"
          >
            TMDB
          </a>
          . This product uses the TMDB API but is not endorsed or certified by TMDB.
        </p>
        {syncState?.message && <p className="mt-2">{syncState.message}</p>}
      </footer>

      <DataSourcesModal
        open={dataModalOpen}
        syncState={syncState}
        onClose={() => setDataModalOpen(false)}
        onSyncTriggered={() => {
          loadSyncStatus();
          setTimeout(() => {
            loadSyncStatus();
            loadStats();
          }, 1200);
        }}
      />

      <AddMovieModal
        open={addModalOpen}
        defaultDate={todayIso}
        onClose={() => setAddModalOpen(false)}
        onCreated={() => {
          loadStats();
          setRefreshToken((t) => t + 1);
        }}
      />
    </div>
  );
}

function AccountMenu() {
  const { me, ready, openAuth, signOut } = useAuth();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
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
  }, [open]);

  if (!ready) return <span className="h-8 w-8" />;

  if (!me) {
    return (
      <div className="flex items-center gap-1.5">
        <button type="button" onClick={() => openAuth('signin')} className="rounded-full px-3 py-1.5 text-sm whitespace-nowrap text-zinc-200 hover:bg-zinc-900">
          Sign in
        </button>
        <button type="button" onClick={() => openAuth('signup')} className="hidden rounded-full bg-zinc-100 px-3.5 py-1.5 text-sm font-semibold whitespace-nowrap text-zinc-950 hover:bg-white sm:inline-block lg:hidden xl:inline-block">
          Create account
        </button>
      </div>
    );
  }

  const item = (label: string, path: string) => (
    <button
      key={label}
      type="button"
      role="menuitem"
      onClick={() => {
        setOpen(false);
        go(path);
      }}
      className="block w-full rounded-md px-3 py-2 text-left text-sm text-zinc-200 hover:bg-zinc-800"
    >
      {label}
    </button>
  );

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-haspopup="menu"
        aria-expanded={open}
        className="inline-flex items-center gap-1.5 rounded-full py-1 pr-2 pl-1 hover:bg-zinc-900"
      >
        <Avatar user={me} size={30} />
        <span className="hidden max-w-[10rem] truncate text-sm text-zinc-200 sm:inline">{me.displayName}</span>
        <ChevronDown className="h-4 w-4 text-zinc-400" />
      </button>
      {open && (
        <div role="menu" className="absolute right-0 mt-2 w-52 rounded-xl bg-zinc-900 p-1.5 shadow-2xl ring-1 ring-white/10">
          {item('Profile', memberPath(me.username))}
          {item('Diary', memberPath(me.username, 'diary'))}
          {item('Reviews', memberPath(me.username, 'reviews'))}
          {item('Lists', memberPath(me.username, 'lists'))}
          {item('Watchlist', 'watchlist')}
          {item('Find members', 'members')}
          {item('Settings', 'settings')}
          <div className="my-1 border-t border-zinc-800" />
          <button
            type="button"
            role="menuitem"
            onClick={async () => {
              setOpen(false);
              await signOut();
            }}
            className="block w-full rounded-md px-3 py-2 text-left text-sm text-zinc-400 hover:bg-zinc-800 hover:text-zinc-100"
          >
            Sign out
          </button>
        </div>
      )}
    </div>
  );
}

function NavButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-current={active ? 'page' : undefined}
      className={`inline-flex shrink-0 items-center rounded-full px-3.5 py-1.5 text-sm transition lg:px-2 xl:px-2.5 2xl:px-3.5 ${
        active ? 'bg-zinc-800 font-medium text-zinc-50' : 'text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100'
      }`}
    >
      {children}
    </button>
  );
}

export default App;
