import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Heart, MessageSquareText, Plus, RotateCcw } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { filmPath, go, memberPath } from '../../router';
import type { ActivityItem, Entry, ListSummary, Profile, UserFilm, UserRef } from '../../types';
import { posterMovie, releaseYear } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { ActivityLine } from './ActivityLine';
import { Avatar } from './Avatar';
import { RatingChart } from './FilmPage';
import { ListCard } from './ListCard';
import { ListEditor } from './ListEditor';
import { ReviewCard } from './ReviewCard';
import { StarsText } from './Stars';

const TABS = [
  { id: '', label: 'Profile' },
  { id: 'diary', label: 'Diary' },
  { id: 'reviews', label: 'Reviews' },
  { id: 'films', label: 'Films' },
  { id: 'watchlist', label: 'Watchlist' },
  { id: 'likes', label: 'Likes' },
  { id: 'lists', label: 'Lists' },
  { id: 'network', label: 'Network' },
];

export function ProfilePage({ username, tab = '' }: { username: string; tab?: string }) {
  const { me, requireAuth } = useAuth();
  const [profile, setProfile] = useState<Profile | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setError(null);
    api.profile(username).then(setProfile).catch((e: Error) => setError(e.message));
  }, [username, me?.id]);

  async function toggleFollow() {
    if (!profile || !requireAuth('Sign in to follow members.')) return;
    setProfile(await api.follow(profile.user.username, !profile.followedByMe));
  }

  if (error) return <p className="py-20 text-center text-zinc-300">{error}</p>;
  if (!profile) return <div className="poster-loading mt-6 h-48 rounded-xl" />;

  const s = profile.stats;
  const ratingCount = profile.ratingHistogram.reduce((a, b) => a + b, 0);
  const ratingAvg =
    ratingCount === 0 ? null : profile.ratingHistogram.reduce((sum, n, i) => sum + n * (i + 1), 0) / ratingCount / 2;

  return (
    <div className="pt-2">
      <header className="flex flex-wrap items-center gap-x-8 gap-y-5 border-b border-zinc-800 pb-6">
        <div className="flex min-w-0 flex-1 items-center gap-5">
          <Avatar user={profile.user} size={88} />
          <div className="min-w-0">
            <h1 className="font-display text-[44px] leading-none font-extrabold text-zinc-50">{profile.user.displayName}</h1>
            <p className="mt-1 text-sm text-zinc-400">
              @{profile.user.username}
              {profile.followsMe && <span className="ml-2 rounded bg-zinc-800 px-1.5 py-0.5 text-xs text-zinc-300">Follows you</span>}
            </p>
            {profile.bio && <p className="mt-2 max-w-[60ch] text-sm leading-relaxed whitespace-pre-line text-zinc-300">{profile.bio}</p>}
            <div className="mt-3">
              {profile.isMe ? (
                <button type="button" onClick={() => go('settings')} className="rounded-full bg-zinc-800 px-4 py-1.5 text-sm text-zinc-100 hover:bg-zinc-700">
                  Edit profile
                </button>
              ) : (
                <button
                  type="button"
                  onClick={toggleFollow}
                  aria-pressed={profile.followedByMe}
                  className={`rounded-full px-4 py-1.5 text-sm font-semibold ${
                    profile.followedByMe ? 'bg-zinc-800 text-zinc-200 hover:bg-zinc-700' : 'bg-amber-400 text-zinc-950 hover:bg-amber-300'
                  }`}
                >
                  {profile.followedByMe ? 'Following' : 'Follow'}
                </button>
              )}
            </div>
          </div>
        </div>
        <dl className="flex gap-6 sm:gap-8">
          <Stat value={s.filmsWatched} label="Films" onClick={() => go(memberPath(username, 'films'))} />
          <Stat value={s.filmsThisYear} label="This year" onClick={() => go(memberPath(username, 'diary'))} />
          <Stat value={s.lists} label="Lists" onClick={() => go(memberPath(username, 'lists'))} />
          <Stat value={s.following} label="Following" onClick={() => go(memberPath(username, 'network'))} />
          <Stat value={s.followers} label="Followers" onClick={() => go(memberPath(username, 'network'))} />
        </dl>
      </header>

      <nav aria-label="Profile sections" className="mt-4 flex gap-1 overflow-x-auto pb-1">
        {TABS.map((t) => (
          <button
            key={t.id || 'profile'}
            type="button"
            onClick={() => go(memberPath(username, t.id || undefined))}
            aria-current={tab === t.id ? 'page' : undefined}
            className={`shrink-0 rounded-full px-3.5 py-1.5 text-sm ${
              tab === t.id ? 'bg-zinc-100 font-medium text-zinc-950' : 'text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100'
            }`}
          >
            {t.label}
          </button>
        ))}
      </nav>

      <div className="mt-6">
        {tab === '' && <Overview profile={profile} ratingCount={ratingCount} ratingAvg={ratingAvg} />}
        {tab === 'diary' && <Diary username={username} />}
        {tab === 'reviews' && <Reviews username={username} />}
        {tab === 'films' && <FilmGrid username={username} filter="watched" empty="No films marked as watched yet." />}
        {tab === 'watchlist' && <FilmGrid username={username} filter="watchlist" empty="The watchlist is empty." />}
        {tab === 'likes' && <FilmGrid username={username} filter="liked" empty="No liked films yet." />}
        {tab === 'lists' && <Lists username={username} isMe={profile.isMe} />}
        {tab === 'network' && <Network username={username} />}
      </div>
    </div>
  );
}

function Stat({ value, label, onClick }: { value: number; label: string; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} className="text-center">
      <dd className="font-display text-3xl leading-none font-bold text-zinc-50 tabular">{value}</dd>
      <dt className="mt-1 text-xs text-zinc-400">{label}</dt>
    </button>
  );
}

function SectionTitle({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return (
    <div className="mb-3 flex items-end justify-between gap-3 border-b border-zinc-800 pb-2">
      <h2 className="font-display text-2xl font-bold text-zinc-100">{children}</h2>
      {action}
    </div>
  );
}

function Overview({ profile, ratingCount, ratingAvg }: { profile: Profile; ratingCount: number; ratingAvg: number | null }) {
  const [activity, setActivity] = useState<ActivityItem[]>([]);
  const [reviews, setReviews] = useState<Entry[]>([]);
  const username = profile.user.username;

  useEffect(() => {
    api.memberActivity(username, 0, 12).then((r) => setActivity(r.content)).catch(() => undefined);
    api.memberReviews(username, 0, 3).then((r) => setReviews(r.content)).catch(() => undefined);
  }, [username]);

  return (
    <div className="grid gap-10 lg:grid-cols-[minmax(0,1fr)_320px]">
      <div className="min-w-0 space-y-10">
        <section>
          <SectionTitle>Favourite films</SectionTitle>
          {profile.favorites.length === 0 ? (
            <p className="text-sm text-zinc-500">
              {profile.isMe ? (
                <>
                  Pick up to four in{' '}
                  <button type="button" onClick={() => go('settings')} className="text-amber-300 hover:underline">
                    settings
                  </button>
                  .
                </>
              ) : (
                'No favourites picked yet.'
              )}
            </p>
          ) : (
            <div className="grid max-w-2xl grid-cols-4 gap-3">
              {profile.favorites.map((m) => (
                <button key={m.id} type="button" onClick={() => go(filmPath(m.id))} className="group relative" aria-label={m.title}>
                  <PosterImage movie={posterMovie(m)} className="aspect-[2/3] w-full rounded-lg ring-1 ring-white/10 group-hover:ring-amber-400/60" />
                  <RatingBadge imdb={m.imdbRating} rt={m.rtScore} size="sm" className="absolute top-1.5 right-1.5" />
                </button>
              ))}
            </div>
          )}
        </section>

        <section>
          <SectionTitle
            action={
              reviews.length > 0 && (
                <button type="button" onClick={() => go(memberPath(username, 'reviews'))} className="text-sm text-amber-300 hover:underline">
                  All reviews
                </button>
              )
            }
          >
            Recent reviews
          </SectionTitle>
          {reviews.length === 0 ? (
            <p className="text-sm text-zinc-500">No reviews yet.</p>
          ) : (
            <div className="divide-y divide-zinc-800">
              {reviews.map((r) => (
                <ReviewCard key={r.id} entry={r} showFilm />
              ))}
            </div>
          )}
        </section>
      </div>

      <aside className="space-y-10">
        <RatingChart stats={{ ratingCount, averageRating: ratingAvg, histogram: profile.ratingHistogram }} />
        <section>
          <SectionTitle>Recent activity</SectionTitle>
          {activity.length === 0 ? (
            <p className="text-sm text-zinc-500">Nothing yet.</p>
          ) : (
            <ul className="divide-y divide-zinc-800">
              {activity.map((a) => (
                <ActivityLine key={a.id} item={a} showActor={false} />
              ))}
            </ul>
          )}
        </section>
      </aside>
    </div>
  );
}

function Diary({ username }: { username: string }) {
  const [entries, setEntries] = useState<Entry[] | null>(null);
  const [page, setPage] = useState(0);
  const [last, setLast] = useState(true);

  useEffect(() => {
    api.diary(username, 0).then((r) => {
      setEntries(r.content);
      setLast(r.last);
      setPage(0);
    });
  }, [username]);

  const months = useMemo(() => {
    const groups: { key: string; label: string; items: Entry[] }[] = [];
    for (const e of entries ?? []) {
      const key = e.watchedOn!.slice(0, 7);
      let g = groups.find((x) => x.key === key);
      if (!g) {
        const d = new Date(`${key}-01T00:00:00Z`);
        g = { key, label: d.toLocaleDateString('en-GB', { month: 'long', year: 'numeric', timeZone: 'UTC' }), items: [] };
        groups.push(g);
      }
      g.items.push(e);
    }
    return groups;
  }, [entries]);

  if (entries === null) return <div className="poster-loading h-40 rounded-xl" />;
  if (entries.length === 0) return <p className="text-sm text-zinc-500">No diary entries yet. Log a film from its page with "Review or log".</p>;

  return (
    <div className="max-w-3xl space-y-8">
      {months.map((m) => (
        <section key={m.key}>
          <h2 className="mb-2 font-display text-2xl font-bold text-zinc-100">{m.label}</h2>
          <ul className="divide-y divide-zinc-800 rounded-xl bg-zinc-900/50 ring-1 ring-zinc-800">
            {m.items.map((e) => (
              <li key={e.id} className="flex items-center gap-4 px-4 py-2.5">
                <span className="w-8 text-center font-display text-2xl font-bold text-zinc-300 tabular">{Number(e.watchedOn!.slice(8, 10))}</span>
                <button type="button" onClick={() => go(filmPath(e.movie.id))} className="shrink-0" aria-label={`Open ${e.movie.title}`}>
                  <PosterImage movie={posterMovie(e.movie)} size="sm" className="h-[54px] w-9 rounded ring-1 ring-white/10" />
                </button>
                <button type="button" onClick={() => go(filmPath(e.movie.id))} className="min-w-0 flex-1 text-left">
                  <span className="block truncate font-semibold text-zinc-100 hover:text-amber-300">{e.movie.title}</span>
                  <span className="flex items-center gap-2 text-xs text-zinc-500">
                    {releaseYear(e.movie.releaseDate)}
                    <RatingBadge imdb={e.movie.imdbRating} rt={e.movie.rtScore} size="sm" />
                  </span>
                </button>
                <StarsText rating={e.rating} />
                <span className="flex w-16 shrink-0 items-center justify-end gap-2 text-zinc-400">
                  {e.liked && <Heart className="h-4 w-4 fill-rose-400 text-rose-400" aria-label="Liked" />}
                  {e.rewatch && <RotateCcw className="h-4 w-4" aria-label="Rewatch" />}
                  {e.reviewText && (
                    <button type="button" onClick={() => go(`review/${e.id}`)} aria-label="Read review" className="hover:text-zinc-100">
                      <MessageSquareText className="h-4 w-4" />
                    </button>
                  )}
                </span>
              </li>
            ))}
          </ul>
        </section>
      ))}
      {!last && (
        <button
          type="button"
          onClick={() =>
            api.diary(username, page + 1).then((r) => {
              setEntries((prev) => [...(prev ?? []), ...r.content]);
              setPage(page + 1);
              setLast(r.last);
            })
          }
          className="rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100 hover:bg-zinc-700"
        >
          Earlier entries
        </button>
      )}
    </div>
  );
}

function Reviews({ username }: { username: string }) {
  const [entries, setEntries] = useState<Entry[] | null>(null);
  useEffect(() => {
    api.memberReviews(username, 0, 50).then((r) => setEntries(r.content)).catch(() => setEntries([]));
  }, [username]);
  if (entries === null) return <div className="poster-loading h-40 rounded-xl" />;
  if (entries.length === 0) return <p className="text-sm text-zinc-500">No reviews yet.</p>;
  return (
    <div className="max-w-3xl divide-y divide-zinc-800">
      {entries.map((e) => (
        <ReviewCard key={e.id} entry={e} showFilm />
      ))}
    </div>
  );
}

function FilmGrid({ username, filter, empty }: { username: string; filter: 'watched' | 'liked' | 'watchlist'; empty: string }) {
  const [films, setFilms] = useState<UserFilm[] | null>(null);
  useEffect(() => {
    setFilms(null);
    api.memberFilms(username, filter, 0, 100).then((r) => setFilms(r.content)).catch(() => setFilms([]));
  }, [username, filter]);
  if (films === null) return <div className="poster-loading h-40 rounded-xl" />;
  if (films.length === 0) return <p className="text-sm text-zinc-500">{empty}</p>;
  return (
    <ul className="grid grid-cols-3 gap-x-4 gap-y-6 sm:grid-cols-4 md:grid-cols-6 lg:grid-cols-8">
      {films.map((f) => (
        <li key={f.movie.id}>
          <button type="button" onClick={() => go(filmPath(f.movie.id))} className="group relative block w-full text-left" aria-label={f.movie.title}>
            <PosterImage movie={posterMovie(f.movie)} className="aspect-[2/3] w-full rounded-lg ring-1 ring-white/5 group-hover:ring-amber-400/60" />
            <RatingBadge imdb={f.movie.imdbRating} rt={f.movie.rtScore} size="sm" className="absolute top-1.5 right-1.5" />
          </button>
          <p className="mt-1.5 flex items-center gap-1.5 text-xs">
            <StarsText rating={f.rating} />
            {f.liked && <Heart className="h-3 w-3 fill-rose-400 text-rose-400" aria-label="Liked" />}
          </p>
        </li>
      ))}
    </ul>
  );
}

function Lists({ username, isMe }: { username: string; isMe: boolean }) {
  const [lists, setLists] = useState<ListSummary[] | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => {
    api.memberLists(username).then(setLists).catch(() => setLists([]));
  }, [username]);
  return (
    <div>
      {isMe && (
        <button type="button" onClick={() => setCreating(true)} className="mb-5 inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300">
          <Plus className="h-4 w-4" /> New list
        </button>
      )}
      {lists === null ? (
        <div className="poster-loading h-40 rounded-xl" />
      ) : lists.length === 0 ? (
        <p className="text-sm text-zinc-500">No lists yet.</p>
      ) : (
        <div className="grid gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {lists.map((l) => (
            <ListCard key={l.id} list={l} />
          ))}
        </div>
      )}
      {creating && (
        <ListEditor
          onClose={() => setCreating(false)}
          onSaved={(saved) => {
            setCreating(false);
            go(`list/${saved.id}`);
          }}
        />
      )}
    </div>
  );
}

function Network({ username }: { username: string }) {
  const [following, setFollowing] = useState<UserRef[]>([]);
  const [followers, setFollowers] = useState<UserRef[]>([]);
  useEffect(() => {
    api.following(username).then(setFollowing).catch(() => undefined);
    api.followers(username).then(setFollowers).catch(() => undefined);
  }, [username]);
  const column = (title: string, people: UserRef[]) => (
    <section>
      <SectionTitle>
        {title} <span className="font-sans text-base font-normal text-zinc-500">{people.length}</span>
      </SectionTitle>
      {people.length === 0 ? (
        <p className="text-sm text-zinc-500">Nobody yet.</p>
      ) : (
        <ul className="space-y-2">
          {people.map((p) => (
            <li key={p.id}>
              <button type="button" onClick={() => go(memberPath(p.username))} className="flex items-center gap-3 rounded-lg px-2 py-1.5 -mx-2 hover:bg-zinc-900">
                <Avatar user={p} size={32} />
                <span className="text-sm">
                  <span className="font-semibold text-zinc-100">{p.displayName}</span>
                  <span className="ml-2 text-zinc-500">@{p.username}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
  return (
    <div className="grid max-w-3xl gap-10 sm:grid-cols-2">
      {column('Following', following)}
      {column('Followers', followers)}
    </div>
  );
}
