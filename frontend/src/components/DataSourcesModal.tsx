import { useEffect, useState } from 'react';
import { CheckCircle2, Database, Globe, KeyRound, Lock, RefreshCw, ShieldCheck, Sparkles, Star, Tv, X } from 'lucide-react';
import { api } from '../api';
import { useAuth } from '../auth';
import type { AdminAccess, SettingsDto, SyncState } from '../types';

interface DataSourcesModalProps {
  open: boolean;
  syncState: SyncState | null;
  onClose: () => void;
  onSyncTriggered: () => void;
}

export function DataSourcesModal({
  open,
  syncState,
  onClose,
  onSyncTriggered,
}: DataSourcesModalProps) {
  const { me, openAuth } = useAuth();
  const [access, setAccess] = useState<AdminAccess | null>(null);
  const [newAdmin, setNewAdmin] = useState('');
  const [settings, setSettings] = useState<SettingsDto | null>(null);
  const [bearerToken, setBearerToken] = useState('');
  const [apiKey, setApiKey] = useState('');
  const [omdbKey, setOmdbKey] = useState('');
  const [anthropicKey, setAnthropicKey] = useState('');
  const [saKey, setSaKey] = useState('');
  const [maxPages, setMaxPages] = useState(25);
  const [autoDailySync, setAutoDailySync] = useState(true);
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Close with Escape
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  useEffect(() => {
    if (!open) return;
    setFeedback(null);
    setError(null);
    api
      .adminAccess()
      .then((a) => {
        setAccess(a);
        if (!a.canManage) return;
        return api.getSettings().then((s) => {
          setSettings(s);
          setMaxPages(s.maxPagesPerWindow);
          setAutoDailySync(s.autoDailySync);
        });
      })
      .catch((err: Error) => setError(err.message));
  }, [open, me?.id]);

  async function saveAdmins(usernames: string[], done: string): Promise<boolean> {
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setAccess(await api.setAdmins(usernames));
      setFeedback(done);
      return true;
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not change the admins');
      return false;
    } finally {
      setSaving(false);
    }
  }

  if (!open) return null;

  const isRunning = syncState?.status === 'RUNNING';
  const statusColor =
    syncState?.status === 'FAILED'
      ? 'text-rose-300'
      : syncState?.status === 'COMPLETED'
      ? 'text-emerald-300'
      : 'text-amber-300';
  const thisYear = new Date().getFullYear();

  async function handleSaveSettings(e: React.FormEvent) {
    e.preventDefault();
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      const addingKey = !!(bearerToken.trim() || apiKey.trim());
      const updated = await api.updateSettings({
        ...(bearerToken.trim() ? { tmdbBearerToken: bearerToken.trim() } : {}),
        ...(apiKey.trim() ? { tmdbApiKey: apiKey.trim() } : {}),
        autoDailySync,
        maxPagesPerWindow: maxPages,
      });
      setSettings(updated);
      setBearerToken('');
      setApiKey('');
      setFeedback(
        addingKey
          ? 'Saved. Looking up missing posters on TMDB now; progress shows at the top of this panel.'
          : 'Settings saved.'
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save settings');
    } finally {
      setSaving(false);
    }
  }

  async function handleDisconnectTmdb() {
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      const updated = await api.updateSettings({ tmdbBearerToken: '', tmdbApiKey: '' });
      setSettings(updated);
      setBearerToken('');
      setApiKey('');
      setFeedback('TMDB credentials removed.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to remove TMDB credentials');
    } finally {
      setSaving(false);
    }
  }

  async function handleRunTmdb() {
    setError(null);
    setFeedback(null);
    try {
      const res = await api.triggerTmdbSync();
      setFeedback(res.message);
      onSyncTriggered();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start TMDB sync');
    }
  }

  async function handleRunWikipedia() {
    setError(null);
    setFeedback(null);
    try {
      const res = await api.triggerWikipediaSync();
      setFeedback(res.message);
      onSyncTriggered();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start global live sync');
    }
  }

  async function handleSaveOmdb(e: React.FormEvent) {
    e.preventDefault();
    if (!omdbKey.trim()) return;
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      const updated = await api.updateSettings({ omdbApiKey: omdbKey.trim() });
      setSettings(updated);
      setOmdbKey('');
      setFeedback('OMDb key saved. Updating Rotten Tomatoes and Metacritic scores now.');
      onSyncTriggered();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the OMDb key');
    } finally {
      setSaving(false);
    }
  }

  async function handleRemoveOmdb() {
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setSettings(await api.updateSettings({ omdbApiKey: '' }));
      setFeedback('OMDb key removed.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove the OMDb key');
    } finally {
      setSaving(false);
    }
  }

  async function handleSaveAnthropic(e: React.FormEvent) {
    e.preventDefault();
    if (!anthropicKey.trim()) return;
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setSettings(await api.updateSettings({ anthropicApiKey: anthropicKey.trim() }));
      setAnthropicKey('');
      setFeedback('Anthropic key saved. Claude will pick your streaming recommendations.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the Anthropic key');
    } finally {
      setSaving(false);
    }
  }

  async function handleRemoveAnthropic() {
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setSettings(await api.updateSettings({ anthropicApiKey: '' }));
      setFeedback('Anthropic key removed. Streaming picks use the built-in recommender.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove the Anthropic key');
    } finally {
      setSaving(false);
    }
  }

  async function handleSaveStreamingAvailability(e: React.FormEvent) {
    e.preventDefault();
    if (!saKey.trim()) return;
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setSettings(await api.updateSettings({ streamingAvailabilityKey: saKey.trim() }));
      setSaKey('');
      setFeedback('Streaming Availability key saved. Service links now open titles directly, and Leaving soon fills in.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the Streaming Availability key');
    } finally {
      setSaving(false);
    }
  }

  async function handleRemoveStreamingAvailability() {
    setSaving(true);
    setError(null);
    setFeedback(null);
    try {
      setSettings(await api.updateSettings({ streamingAvailabilityKey: '' }));
      setFeedback('Streaming Availability key removed.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove the Streaming Availability key');
    } finally {
      setSaving(false);
    }
  }

  async function handleRefreshRatings() {
    setError(null);
    setFeedback(null);
    try {
      const res = await api.refreshRatings();
      setFeedback(res.message);
      onSyncTriggered();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start the ratings update');
    }
  }

  async function handleRunWikidata() {
    setError(null);
    setFeedback(null);
    try {
      const res = await api.triggerWikidataSync();
      setFeedback(res.message);
      onSyncTriggered();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start Wikidata sync');
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="relative max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-3xl border border-zinc-800 bg-zinc-950 p-6 shadow-2xl"
      >
        <div className="flex items-start justify-between gap-4 border-b border-zinc-800 pb-4">
          <div>
            <h2 className="font-display text-3xl font-extrabold text-white">Data sources</h2>
            <p className="mt-1 text-sm text-zinc-400">
              Where DailyCiney gets its films, and when it last updated them.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full border border-zinc-800 text-zinc-400 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Live Sync Status Banner */}
        {syncState && (
          <div className="mt-4 rounded-2xl border border-zinc-800 bg-zinc-900/70 p-4">
            <div className="flex items-center justify-between text-xs">
              <span className="inline-flex items-center gap-2 font-medium text-zinc-200">
                <RefreshCw
                  className={`h-3.5 w-3.5 text-amber-400 ${isRunning ? 'animate-spin' : ''}`}
                />
                Sync Status: <span className={`font-mono-code ${statusColor}`}>{syncState.status}</span>
                <span className="text-zinc-500">({syncState.provider})</span>
              </span>
              {syncState.moviesSynced > 0 && (
                <span className="font-mono-code text-zinc-400">
                  {syncState.moviesSynced} films · {syncState.countriesDiscovered} countries
                </span>
              )}
            </div>
            <p className="mt-1.5 text-xs text-zinc-400">{syncState.message}</p>
          </div>
        )}

        {feedback && (
          <div className="mt-3 flex items-center gap-2 rounded-xl border border-emerald-500/30 bg-emerald-500/10 px-3 py-2 text-xs text-emerald-300">
            <CheckCircle2 className="h-4 w-4 shrink-0" />
            <span>{feedback}</span>
          </div>
        )}
        {error && (
          <div className="mt-3 rounded-xl border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-300">
            {error}
          </div>
        )}

        {access && !access.canManage && (
          <div className="mt-5 flex items-start gap-3 rounded-2xl border border-zinc-800 bg-zinc-900/40 p-4">
            <Lock className="mt-0.5 h-5 w-5 shrink-0 text-amber-400" aria-hidden="true" />
            <div className="text-sm">
              <p className="font-semibold text-zinc-100">Only DailyCiney&apos;s owner can change data sources.</p>
              <p className="mt-1 text-zinc-400">
                API keys and syncs are set on the computer DailyCiney runs on, or by members the owner has made admins.
              </p>
              {!me && (
                <button
                  type="button"
                  onClick={() => openAuth('signin', 'Sign in with an admin account to change data sources.')}
                  className="mt-3 rounded-full bg-zinc-800 px-4 py-1.5 text-sm text-zinc-100 hover:bg-zinc-700"
                >
                  Sign in
                </button>
              )}
            </div>
          </div>
        )}

        {access?.canManage && (
          <>
        {/* Option 1: Live Global & Indian Theatrical Sync (Zero API Key, With Posters) */}
        <div className="mt-5 rounded-2xl border border-amber-400/30 bg-amber-400/5 p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-start gap-3">
              <Globe className="mt-0.5 h-5 w-5 text-amber-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">
                  Live Global &amp; Indian Theatrical Sync (With Posters · Free)
                </h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  Pulls real {thisYear}–{thisYear + 1} releases across Telugu, Hindi, Tamil, Malayalam, Kannada, Marathi, Bengali, Punjabi, US, UK, Japan, Korea, Europe, Africa &amp; Latin America, plus real movie posters.
                </p>
              </div>
            </div>
            <button
              type="button"
              disabled={isRunning}
              onClick={handleRunWikipedia}
              className="inline-flex items-center gap-2 rounded-xl bg-amber-400 px-3.5 py-2 text-xs font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${isRunning ? 'animate-spin' : ''}`} />
              Sync now
            </button>
          </div>
        </div>

        {/* Option 2: Zero-Key Wikidata Live Sync */}
        <div className="mt-3 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-start gap-3">
              <Globe className="mt-0.5 h-5 w-5 text-sky-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">
                  Wikidata SPARQL Supplement (Zero API Key)
                </h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  Queries Wikidata&apos;s open SPARQL knowledge graph for additional global film releases from 45 days ago to 90 days ahead.
                </p>
              </div>
            </div>
            <button
              type="button"
              disabled={isRunning}
              onClick={handleRunWikidata}
              className="inline-flex items-center gap-2 rounded-xl border border-sky-400/40 bg-sky-500/15 px-3.5 py-2 text-xs font-medium text-sky-200 hover:bg-sky-500/25 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${isRunning ? 'animate-spin' : ''}`} />
              Sync Wikidata
            </button>
          </div>
        </div>

        {/* Option 3: TMDB Full Global Multi-Page Sync */}
        <form
          onSubmit={handleSaveSettings}
          className="mt-4 space-y-4 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4"
        >
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-start gap-3">
              <Database className="mt-0.5 h-5 w-5 text-amber-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">
                  TMDB Full Global Theatrical Sync (Recommended for 100% Coverage)
                </h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  Fetches every page of worldwide theatrical releases (release types 2 &amp; 3) with zero country restriction, hydrating every country&apos;s theatrical release date.
                </p>
                <p className="mt-1.5 text-xs text-zinc-300">
                  A key also fills in posters that Wikipedia and IMDb don&apos;t have, especially for Japanese and Indian regional films.
                  Get one free at{' '}
                  <a
                    href="https://www.themoviedb.org/settings/api"
                    target="_blank"
                    rel="noreferrer"
                    className="text-amber-300 underline-offset-2 hover:underline"
                  >
                    themoviedb.org/settings/api
                  </a>
                  .
                </p>
              </div>
            </div>
            <span
              className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                settings?.hasTmdbCredentials
                  ? 'bg-emerald-500/15 text-emerald-300'
                  : 'bg-zinc-800 text-zinc-400'
              }`}
            >
              {settings?.hasTmdbCredentials ? 'Connected' : 'Not configured'}
            </span>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 flex items-center gap-1.5 text-xs font-medium text-zinc-300">
                <KeyRound className="h-3.5 w-3.5 text-amber-400" />
                TMDB Read Access Token (v4 Bearer)
              </label>
              <input
                type="password"
                value={bearerToken}
                onChange={(e) => setBearerToken(e.target.value)}
                placeholder={settings?.maskedTmdbBearerToken || 'eyJhbGciOi...'}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
              />
            </div>

            <div>
              <label className="mb-1 flex items-center gap-1.5 text-xs font-medium text-zinc-300">
                <KeyRound className="h-3.5 w-3.5 text-zinc-400" />
                Or TMDB API Key (v3)
              </label>
              <input
                type="password"
                value={apiKey}
                onChange={(e) => setApiKey(e.target.value)}
                placeholder={settings?.maskedTmdbApiKey || '32-char API key'}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
              />
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-medium text-zinc-300">
                Max Pages per Window (20 films/page, up to 200)
              </label>
              <input
                type="number"
                min={1}
                max={200}
                value={maxPages}
                onChange={(e) => setMaxPages(Number(e.target.value))}
                className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 focus:border-amber-400 focus:outline-none"
              />
            </div>

            <label className="flex cursor-pointer items-center gap-2.5 self-end rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-300">
              <input
                type="checkbox"
                checked={autoDailySync}
                onChange={(e) => setAutoDailySync(e.target.checked)}
                className="accent-amber-400"
              />
              Auto-sync daily at 06:00 (TMDB if connected, otherwise the free world feed)
            </label>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="submit"
                disabled={saving}
                className="rounded-xl border border-zinc-700 bg-zinc-800 px-4 py-2 text-xs font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
              >
                {saving ? 'Saving...' : 'Save Settings'}
              </button>
              {settings?.hasTmdbCredentials && (
                <button
                  type="button"
                  disabled={saving}
                  onClick={handleDisconnectTmdb}
                  className="rounded-xl px-3 py-2 text-xs text-zinc-400 hover:text-rose-300 disabled:opacity-50"
                >
                  Remove TMDB key
                </button>
              )}
            </div>

            <button
              type="button"
              disabled={isRunning || !settings?.hasTmdbCredentials}
              onClick={handleRunTmdb}
              className="inline-flex items-center gap-2 rounded-xl bg-amber-400 px-4 py-2 text-xs font-semibold text-zinc-950 hover:bg-amber-300 disabled:cursor-not-allowed disabled:opacity-40"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${isRunning ? 'animate-spin' : ''}`} />
              Run Full TMDB Global Sync
            </button>
          </div>
        </form>

        {/* Ratings from other sites */}
        <form onSubmit={handleSaveOmdb} className="mt-4 space-y-3 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-start gap-3">
              <Star className="mt-0.5 h-5 w-5 text-amber-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">Ratings from IMDb, Rotten Tomatoes and Metacritic</h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  IMDb ratings come from IMDb&apos;s free daily ratings file, and Wikidata adds Rotten Tomatoes and Metacritic
                  scores for well-known films. Both update after every sync. A free OMDb key adds Rotten Tomatoes and
                  Metacritic for newer films (up to 1,000 lookups a day). Get one at{' '}
                  <a href="https://www.omdbapi.com/apikey.aspx" target="_blank" rel="noreferrer" className="text-amber-300 underline-offset-2 hover:underline">
                    omdbapi.com/apikey.aspx
                  </a>
                  .
                </p>
              </div>
            </div>
            <span
              className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                settings?.hasOmdbKey ? 'bg-emerald-500/15 text-emerald-300' : 'bg-zinc-800 text-zinc-400'
              }`}
            >
              {settings?.hasOmdbKey ? 'OMDb connected' : 'No OMDb key'}
            </span>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <label className="sr-only" htmlFor="omdb-key">
              OMDb API key
            </label>
            <input
              id="omdb-key"
              type="password"
              value={omdbKey}
              onChange={(e) => setOmdbKey(e.target.value)}
              placeholder={settings?.maskedOmdbApiKey || 'OMDb API key'}
              className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
            />
            <button
              type="submit"
              disabled={saving || !omdbKey.trim()}
              className="shrink-0 rounded-xl bg-zinc-800 px-4 py-2 text-xs font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
            >
              Save key
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={handleRefreshRatings}
              disabled={isRunning}
              className="inline-flex items-center gap-1.5 rounded-xl bg-amber-400 px-4 py-2 text-xs font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Refresh ratings now
            </button>
            {settings?.hasOmdbKey && (
              <button type="button" onClick={handleRemoveOmdb} disabled={saving} className="text-xs text-zinc-400 hover:text-rose-300">
                Remove OMDb key
              </button>
            )}
          </div>
        </form>

        {/* Claude for streaming picks */}
        <form onSubmit={handleSaveAnthropic} className="mt-4 space-y-3 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-start gap-3">
              <Sparkles className="mt-0.5 h-5 w-5 text-amber-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">Streaming picks by Claude</h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  The Streaming page ranks what&apos;s on your services from your ratings. With an Anthropic API key, Claude
                  picks from the same list and explains each choice. Each refresh is one short request billed to your
                  Anthropic account; your film titles and ratings are sent with it. Get a key at{' '}
                  <a href="https://console.anthropic.com/settings/keys" target="_blank" rel="noreferrer" className="text-amber-300 underline-offset-2 hover:underline">
                    console.anthropic.com
                  </a>
                  .
                </p>
              </div>
            </div>
            <span
              className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                settings?.hasAnthropicKey ? 'bg-emerald-500/15 text-emerald-300' : 'bg-zinc-800 text-zinc-400'
              }`}
            >
              {settings?.hasAnthropicKey ? 'Claude connected' : 'Built-in picks'}
            </span>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <label className="sr-only" htmlFor="anthropic-key">
              Anthropic API key
            </label>
            <input
              id="anthropic-key"
              type="password"
              value={anthropicKey}
              onChange={(e) => setAnthropicKey(e.target.value)}
              placeholder={settings?.maskedAnthropicApiKey || 'sk-ant-...'}
              className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
            />
            <button
              type="submit"
              disabled={saving || !anthropicKey.trim()}
              className="shrink-0 rounded-xl bg-zinc-800 px-4 py-2 text-xs font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
            >
              Save key
            </button>
          </div>
          {settings?.hasAnthropicKey && (
            <button type="button" onClick={handleRemoveAnthropic} disabled={saving} className="text-xs text-zinc-400 hover:text-rose-300">
              Remove Anthropic key
            </button>
          )}
        </form>

        {/* Streaming Availability: direct links and "Leaving soon" */}
        <form onSubmit={handleSaveStreamingAvailability} className="mt-4 space-y-3 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-start gap-3">
              <Tv className="mt-0.5 h-5 w-5 text-amber-400" />
              <div>
                <h3 className="text-sm font-semibold text-zinc-100">Direct links and Leaving soon</h3>
                <p className="mt-0.5 text-xs text-zinc-400">
                  A Streaming Availability key (Movie of the Night) makes every service link on the Streaming page open the title
                  itself on Netflix, Prime Video, JioHotstar and the rest, and fills the Leaving soon list with the day each title
                  goes. The free plan is enough: DailyCiney saves every answer and keeps to 100 requests a day. Subscribe on{' '}
                  <a
                    href="https://rapidapi.com/movie-of-the-night-movie-of-the-night-default/api/streaming-availability"
                    target="_blank"
                    rel="noreferrer"
                    className="text-amber-300 underline-offset-2 hover:underline"
                  >
                    RapidAPI
                  </a>{' '}
                  and paste the X-RapidAPI-Key here.
                </p>
              </div>
            </div>
            <span
              className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                settings?.hasStreamingAvailabilityKey ? 'bg-emerald-500/15 text-emerald-300' : 'bg-zinc-800 text-zinc-400'
              }`}
            >
              {settings?.hasStreamingAvailabilityKey ? 'Connected' : 'Search links'}
            </span>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <label className="sr-only" htmlFor="sa-key">
              Streaming Availability key
            </label>
            <input
              id="sa-key"
              type="password"
              value={saKey}
              onChange={(e) => setSaKey(e.target.value)}
              placeholder={settings?.maskedStreamingAvailabilityKey || 'X-RapidAPI-Key'}
              className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
            />
            <button
              type="submit"
              disabled={saving || !saKey.trim()}
              className="shrink-0 rounded-xl bg-zinc-800 px-4 py-2 text-xs font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
            >
              Save key
            </button>
          </div>
          {settings?.hasStreamingAvailabilityKey && (
            <button type="button" onClick={handleRemoveStreamingAvailability} disabled={saving} className="text-xs text-zinc-400 hover:text-rose-300">
              Remove Streaming Availability key
            </button>
          )}
        </form>

        {/* Who can change Data sources */}
        <section className="mt-4 space-y-3 rounded-2xl border border-zinc-800/90 bg-zinc-900/40 p-4" aria-labelledby="admins-h">
          <div className="flex items-start gap-3">
            <ShieldCheck className="mt-0.5 h-5 w-5 text-amber-400" />
            <div>
              <h3 id="admins-h" className="text-sm font-semibold text-zinc-100">
                Who can change data sources
              </h3>
              <p className="mt-0.5 text-xs text-zinc-400">
                Anyone using DailyCiney on this computer, and these members from any device once they sign in. Everyone else
                can use DailyCiney but can&apos;t see or change keys or start syncs.
                {access.local ? ' You are on this computer.' : access.admin ? ' You are an admin.' : ''}
              </p>
            </div>
          </div>
          {access.admins.length > 0 ? (
            <ul className="flex flex-wrap gap-2">
              {access.admins.map((name) => (
                <li key={name} className="inline-flex items-center gap-1.5 rounded-full bg-zinc-800 py-1 pr-1.5 pl-3 text-xs text-zinc-100">
                  {name}
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => saveAdmins(access.admins.filter((n) => n !== name), `${name} is no longer an admin.`)}
                    aria-label={`Remove ${name} as admin`}
                    className="flex h-5 w-5 items-center justify-center rounded-full text-zinc-400 hover:bg-zinc-700 hover:text-white"
                  >
                    <X className="h-3 w-3" />
                  </button>
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-xs text-zinc-500">No admins yet: data sources can only be changed on this computer.</p>
          )}
          <form
            className="flex flex-col gap-2 sm:flex-row"
            onSubmit={(e) => {
              e.preventDefault();
              const name = newAdmin.trim();
              if (!name) return;
              saveAdmins([...access.admins, name], `${name} can now change data sources.`).then((ok) => ok && setNewAdmin(''));
            }}
          >
            <label className="sr-only" htmlFor="new-admin">
              Member username
            </label>
            <input
              id="new-admin"
              value={newAdmin}
              onChange={(e) => setNewAdmin(e.target.value)}
              placeholder={me && !access.admins.includes(me.username) ? me.username : 'Member username'}
              className="w-full rounded-xl border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
            />
            <button
              type="submit"
              disabled={saving || !newAdmin.trim()}
              className="shrink-0 rounded-xl bg-zinc-800 px-4 py-2 text-xs font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
            >
              Make admin
            </button>
          </form>
        </section>
          </>
        )}
      </div>
    </div>
  );
}
