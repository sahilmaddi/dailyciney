import { useEffect, useState } from 'react';
import { X } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { go, memberPath } from '../../router';
import type { MovieRef, OAuthProviderId } from '../../types';
import { posterMovie } from '../../utils';
import { PosterImage } from '../PosterImage';
import { Avatar } from './Avatar';
import { FilmPicker } from './FilmPicker';

export function SettingsPage() {
  const { me, setMe, signOut, openAuth, providers, continueWith } = useAuth();
  const [username, setUsername] = useState(me?.username ?? '');
  const [displayName, setDisplayName] = useState(me?.displayName ?? '');
  const [bio, setBio] = useState(me?.bio ?? '');
  const [favorites, setFavorites] = useState<MovieRef[]>([]);
  const [saved, setSaved] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [passwordMsg, setPasswordMsg] = useState<string | null>(null);
  const [connectionMsg, setConnectionMsg] = useState<string | null>(null);
  const [deleteName, setDeleteName] = useState('');
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteMsg, setDeleteMsg] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    if (!me) return;
    setUsername(me.username);
    setDisplayName(me.displayName);
    setBio(me.bio ?? '');
    api.profile(me.username).then((p) => setFavorites(p.favorites)).catch(() => undefined);
  }, [me]);

  if (!me) {
    return (
      <div className="py-20 text-center">
        <p className="text-zinc-300">Sign in to edit your profile.</p>
        <button type="button" onClick={() => openAuth('signin')} className="mt-4 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950">
          Sign in
        </button>
      </div>
    );
  }

  async function saveProfile(e: React.FormEvent) {
    e.preventDefault();
    if (!me) return;
    setError(null);
    setSaved(null);
    try {
      const updated = await api.updateProfile({
        displayName,
        bio,
        favoriteMovieIds: favorites.map((f) => f.id),
        ...(username.trim().toLowerCase().replace(/^@/, '') !== me.username ? { username } : {}),
      });
      setMe(updated);
      setSaved('Profile saved.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save.');
    }
  }

  async function savePassword(e: React.FormEvent) {
    e.preventDefault();
    if (!me) return;
    setPasswordMsg(null);
    try {
      const hadPassword = me.hasPassword;
      await api.changePassword(hadPassword ? currentPassword : undefined, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      const fresh = await api.me();
      if (fresh) setMe(fresh);
      setPasswordMsg(
        hadPassword
          ? 'Password changed. Other browsers were signed out.'
          : `Password set. You can now also sign in with @${me.username} and this password.`
      );
    } catch (err) {
      setPasswordMsg(err instanceof Error ? err.message : 'Could not change the password.');
    }
  }

  async function disconnect(provider: OAuthProviderId, label: string) {
    setConnectionMsg(null);
    try {
      setMe(await api.disconnect(provider));
      setConnectionMsg(`${label} is disconnected.`);
    } catch (err) {
      setConnectionMsg(err instanceof Error ? err.message : 'Could not disconnect.');
    }
  }

  async function deleteAccount(e: React.FormEvent) {
    e.preventDefault();
    if (!me) return;
    setDeleteMsg(null);
    setDeleting(true);
    try {
      await api.deleteAccount(deleteName, me.hasPassword ? deletePassword : undefined);
      await signOut().catch(() => undefined);
      go('home');
    } catch (err) {
      setDeleteMsg(err instanceof Error ? err.message : 'Could not delete the account.');
    } finally {
      setDeleting(false);
    }
  }

  const field =
    'w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none';
  const signInMethods = me.connections.length + (me.hasPassword ? 1 : 0) + (me.phone ? 1 : 0);
  // Providers to list: every configured one, plus any already connected (even if its keys were removed since).
  const providerRows = providers.filter((p) => p.enabled || me.connections.some((c) => c.provider === p.id));

  return (
    <div className="mx-auto max-w-2xl pt-2">
      <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Settings</h1>
      <p className="mt-1 text-sm text-zinc-400">
        Signed in as @{me.username}.{' '}
        <button type="button" onClick={() => go(memberPath(me.username))} className="text-amber-300 hover:underline">
          View your profile
        </button>
      </p>

      <form onSubmit={saveProfile} className="mt-6 space-y-4">
        {me.avatarUrl && (
          <div className="flex items-center gap-4">
            <Avatar user={me} size={56} />
            <div className="text-sm">
              <p className="text-zinc-300">Photo from your connected account</p>
              <button
                type="button"
                onClick={async () => {
                  try {
                    setMe(await api.updateProfile({ removeAvatar: true }));
                  } catch (err) {
                    setError(err instanceof Error ? err.message : 'Could not remove the photo.');
                  }
                }}
                className="mt-0.5 text-amber-300 hover:underline"
              >
                Use my initial instead
              </button>
            </div>
          </div>
        )}
        <label className="block">
          <span className="mb-1 block text-xs text-zinc-400">Username</span>
          <div className="flex items-center rounded-lg border border-zinc-700 bg-zinc-950 focus-within:border-amber-400">
            <span className="pl-3 text-sm text-zinc-500">@</span>
            <input
              value={username}
              maxLength={20}
              autoComplete="username"
              onChange={(e) => setUsername(e.target.value)}
              className="w-full rounded-lg bg-transparent px-1 py-2 text-sm text-zinc-100 focus:outline-none"
            />
          </div>
          <span className="mt-1 block text-xs text-zinc-500">3 to 20 letters, numbers or underscores. Your profile address changes with it.</span>
        </label>
        <label className="block">
          <span className="mb-1 block text-xs text-zinc-400">Name</span>
          <input value={displayName} maxLength={40} onChange={(e) => setDisplayName(e.target.value)} className={field} />
        </label>
        <label className="block">
          <span className="mb-1 block text-xs text-zinc-400">Bio</span>
          <textarea value={bio} maxLength={500} rows={3} onChange={(e) => setBio(e.target.value)} placeholder="What do you love watching?" className={field} />
        </label>

        <div>
          <span className="mb-1 block text-xs text-zinc-400">Favourite films (up to four, in order)</span>
          <div className="grid grid-cols-4 gap-3">
            {Array.from({ length: 4 }).map((_, i) => {
              const f = favorites[i];
              return f ? (
                <div key={f.id} className="relative">
                  <PosterImage movie={posterMovie(f)} className="aspect-[2/3] w-full rounded-lg ring-1 ring-white/10" />
                  <button
                    type="button"
                    aria-label={`Remove ${f.title}`}
                    onClick={() => setFavorites((fs) => fs.filter((x) => x.id !== f.id))}
                    className="absolute top-1.5 right-1.5 flex h-7 w-7 items-center justify-center rounded-full bg-zinc-950/80 text-zinc-100 hover:bg-zinc-950"
                  >
                    <X className="h-4 w-4" />
                  </button>
                </div>
              ) : (
                <div key={i} className="flex aspect-[2/3] items-center justify-center rounded-lg border border-dashed border-zinc-700 text-xs text-zinc-500">
                  Empty
                </div>
              );
            })}
          </div>
          {favorites.length < 4 && (
            <div className="mt-3">
              <FilmPicker
                placeholder="Search for a favourite film"
                excludeIds={favorites.map((f) => f.id)}
                onPick={(m) => setFavorites((fs) => (fs.length < 4 ? [...fs, m] : fs))}
              />
            </div>
          )}
        </div>

        {error && <p className="rounded-lg bg-rose-500/10 px-3 py-2 text-sm text-rose-200">{error}</p>}
        {saved && <p className="text-sm text-emerald-300">{saved}</p>}
        <button type="submit" className="rounded-full bg-amber-400 px-5 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300">
          Save profile
        </button>
      </form>

      {(providerRows.length > 0 || me.phone) && (
        <section className="mt-10 border-t border-zinc-800 pt-6">
          <h2 className="font-display text-2xl font-bold text-zinc-100">Sign-in methods</h2>
          {providerRows.length > 0 && <p className="mt-1 text-sm text-zinc-400">Connect an account to sign in with one click.</p>}
          <ul className="mt-4 divide-y divide-zinc-800 rounded-xl ring-1 ring-zinc-800">
            {me.phone && (
              <li className="flex items-center justify-between gap-3 px-4 py-3">
                <div className="min-w-0">
                  <p className="text-sm font-medium text-zinc-100">Mobile number</p>
                  <p className="truncate text-xs text-zinc-400">
                    {me.phone.replace(/^\+91(\d{5})(\d{5})$/, '+91 $1 $2')} · sign in with a texted code
                  </p>
                </div>
              </li>
            )}
            {providerRows.map((p) => {
              const connection = me.connections.find((c) => c.provider === p.id);
              const lastMethod = !!connection && signInMethods <= 1;
              return (
                <li key={p.id} className="flex items-center justify-between gap-3 px-4 py-3">
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-zinc-100">{p.label}</p>
                    <p className="truncate text-xs text-zinc-400">
                      {connection ? `Connected${connection.accountName ? ` as ${connection.accountName}` : ''}` : 'Not connected'}
                    </p>
                  </div>
                  {connection ? (
                    <button
                      type="button"
                      disabled={lastMethod}
                      title={lastMethod ? 'Set a password or connect another account first' : undefined}
                      onClick={() => disconnect(p.id, p.label)}
                      className="shrink-0 rounded-full px-3 py-1.5 text-sm text-zinc-300 hover:bg-zinc-800 hover:text-white disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:bg-transparent"
                    >
                      Disconnect
                    </button>
                  ) : (
                    p.enabled && (
                      <button
                        type="button"
                        onClick={() => continueWith(p.id)}
                        className="shrink-0 rounded-full bg-zinc-800 px-4 py-1.5 text-sm font-medium text-zinc-100 hover:bg-zinc-700"
                      >
                        Connect
                      </button>
                    )
                  )}
                </li>
              );
            })}
          </ul>
          {connectionMsg && <p className="mt-3 text-sm text-zinc-300">{connectionMsg}</p>}
        </section>
      )}

      <form onSubmit={savePassword} className="mt-10 space-y-3 border-t border-zinc-800 pt-6">
        <h2 className="font-display text-2xl font-bold text-zinc-100">{me.hasPassword ? 'Password' : 'Set a password'}</h2>
        {!me.hasPassword && (
          <p className="text-sm text-zinc-400">
            You sign in with {[...(me.phone ? ['your mobile number'] : []), ...me.connections.map((c) => c.label)].join(' and ') || 'a connected account'}. Add a password to also sign in
            with @{me.username}.
          </p>
        )}
        {me.hasPassword && (
          <input type="password" autoComplete="current-password" required value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} placeholder="Current password" className={field} />
        )}
        <input type="password" autoComplete="new-password" required minLength={8} value={newPassword} onChange={(e) => setNewPassword(e.target.value)} placeholder="New password, at least 8 characters" className={field} />
        {passwordMsg && <p className="text-sm text-zinc-300">{passwordMsg}</p>}
        <button type="submit" className="rounded-full bg-zinc-800 px-5 py-2 text-sm font-medium text-zinc-100 hover:bg-zinc-700">
          {me.hasPassword ? 'Change password' : 'Set password'}
        </button>
      </form>

      <div className="mt-10 border-t border-zinc-800 pt-6">
        <button
          type="button"
          onClick={async () => {
            await signOut();
            go('home');
          }}
          className="rounded-full px-4 py-2 text-sm text-zinc-300 hover:bg-zinc-900 hover:text-white"
        >
          Sign out
        </button>
      </div>

      <form onSubmit={deleteAccount} className="mt-10 space-y-3 border-t border-zinc-800 pt-6">
        <h2 className="font-display text-2xl font-bold text-zinc-100">Delete account</h2>
        <p className="text-sm text-zinc-400">
          This deletes your profile, diary, ratings, reviews, comments, lists, likes, follows and connected sign-in accounts
          for good. It can't be undone.
        </p>
        <label className="block text-sm text-zinc-300">
          Type your username, <span className="font-medium text-zinc-100">{me.username}</span>, to confirm
          <input
            value={deleteName}
            onChange={(e) => setDeleteName(e.target.value)}
            autoComplete="off"
            spellCheck={false}
            className={`${field} mt-1`}
          />
        </label>
        {me.hasPassword && (
          <input type="password" autoComplete="current-password" value={deletePassword} onChange={(e) => setDeletePassword(e.target.value)} placeholder="Your password" className={field} />
        )}
        {deleteMsg && <p className="text-sm text-red-300">{deleteMsg}</p>}
        <button
          type="submit"
          disabled={deleting || deleteName.trim().replace(/^@/, '').toLowerCase() !== me.username.toLowerCase() || (me.hasPassword && !deletePassword)}
          className="rounded-full bg-red-600 px-5 py-2 text-sm font-semibold text-white hover:bg-red-500 disabled:cursor-not-allowed disabled:opacity-40"
        >
          {deleting ? 'Deleting…' : 'Delete my account'}
        </button>
      </form>
    </div>
  );
}
