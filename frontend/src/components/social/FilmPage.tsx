import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { ArrowLeft, CalendarClock, CalendarX, Clock, Eye, Heart, ListPlus, PenLine } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { go, memberPath } from '../../router';
import type { Entry, FilmSocial, ListSummary, MovieDetail, MovieRef } from '../../types';
import { bucketMeta, dayParts, fullDayLabel, releaseLabel, releaseTypeLabel, releaseYear } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { AddToListModal } from './AddToListModal';
import { ExternalRatings } from './ExternalRatings';
import { FilmHistory, FilmLinks, TrailerSection, localRelease } from './FilmExtras';
import { regionLabel, useRegion } from '../../region';
import { Avatar } from './Avatar';
import { ListCard } from './ListCard';
import { LogModal } from './LogModal';
import { ReviewCard } from './ReviewCard';
import { StarInput, StarsText } from './Stars';

export function FilmPage({ movieId, todayIso }: { movieId: number; todayIso: string }) {
  const { region, detected } = useRegion();
  const { me, library, act, requireAuth, refreshLibrary } = useAuth();
  const [movie, setMovie] = useState<MovieDetail | null>(null);
  const [social, setSocial] = useState<FilmSocial | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reviewSort, setReviewSort] = useState<'popular' | 'recent'>('popular');
  const [reviews, setReviews] = useState<Entry[]>([]);
  const [reviewTotal, setReviewTotal] = useState(0);
  const [reviewPage, setReviewPage] = useState(0);
  const [lists, setLists] = useState<ListSummary[]>([]);
  const [logging, setLogging] = useState(false);
  const [addingToList, setAddingToList] = useState(false);
  const [showAllReleases, setShowAllReleases] = useState(false);
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState<string | null>(null);

  const loadSocial = useCallback(() => {
    api.filmSocial(movieId).then(setSocial).catch(() => undefined);
  }, [movieId]);

  useEffect(() => {
    setMovie(null);
    setError(null);
    api
      .getMovie(movieId)
      .then(setMovie)
      .catch((e: Error) => setError(e.message));
    api.movieLists(movieId).then(setLists).catch(() => setLists([]));
  }, [movieId]);

  useEffect(() => {
    loadSocial();
  }, [loadSocial, me?.id]);

  const loadReviews = useCallback(
    (page: number) => {
      api
        .movieReviews(movieId, reviewSort, page, 10)
        .then((res) => {
          setReviews((prev) => (page === 0 ? res.content : [...prev, ...res.content]));
          setReviewTotal(res.totalElements);
          setReviewPage(page);
        })
        .catch(() => undefined);
    },
    [movieId, reviewSort]
  );

  useEffect(() => {
    loadReviews(0);
  }, [loadReviews, me?.id]);

  if (error) {
    return (
      <div className="py-20 text-center">
        <p className="text-zinc-300">Couldn't load this film: {error}</p>
        <button type="button" onClick={() => history.back()} className="mt-4 rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100">
          Go back
        </button>
      </div>
    );
  }
  if (!movie) {
    return (
      <div className="grid gap-8 pt-4 md:grid-cols-[230px_1fr]">
        <div className="poster-loading aspect-[2/3] rounded-xl" />
        <div className="space-y-4">
          <div className="poster-loading h-14 w-2/3 rounded" />
          <div className="poster-loading h-5 w-1/3 rounded" />
          <div className="poster-loading h-28 rounded" />
        </div>
      </div>
    );
  }

  const ref: MovieRef = {
    id: movie.id,
    title: movie.title,
    originalTitle: movie.originalTitle,
    posterUrl: movie.posterUrl,
    releaseDate: movie.primaryReleaseDate,
    language: movie.originalLanguageName,
  };
  const myRating = me ? library.ratings[movie.id] ?? null : null;
  const watched = me ? library.watched.includes(movie.id) : false;
  const liked = me ? library.liked.includes(movie.id) : false;
  const watchlisted = me ? library.watchlist.includes(movie.id) : false;
  const status = bucketMeta(movie.releaseBucket);
  const postponed = movie.releaseStatus === 'POSTPONED';
  const movedFrom = movie.releaseStatus === 'RESCHEDULED' ? movie.previousReleaseDate : null;
  const stillToOpen = movie.countryReleases.some((cr) => cr.releaseDate >= todayIso);
  const local = localRelease(movie, region || detected);

  async function setPostponed(next: boolean) {
    if (!requireAuth(next ? 'Sign in to mark a film as postponed.' : 'Sign in to change this.')) return;
    setStatusBusy(true);
    setStatusError(null);
    try {
      setMovie(await api.setPostponed(movie!.id, next));
    } catch (e) {
      setStatusError(e instanceof Error ? e.message : 'Could not save that. Try again.');
    } finally {
      setStatusBusy(false);
    }
  }
  const releases = showAllReleases ? movie.countryReleases : movie.countryReleases.slice(0, 6);

  async function doAct(action: Parameters<typeof act>[1]) {
    if (await act(movie!.id, action)) loadSocial();
  }

  return (
    <div className="pt-2">
      <button
        type="button"
        onClick={() => history.back()}
        className="mb-4 inline-flex items-center gap-1.5 rounded-full px-2 py-1 -ml-2 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100"
      >
        <ArrowLeft className="h-4 w-4" /> Back
      </button>

      <div className="grid gap-8 md:grid-cols-[200px_minmax(0,1fr)] lg:grid-cols-[230px_minmax(0,1fr)_290px]">
        {/* Poster and counts */}
        <div className="flex gap-5 md:block">
          <div className="relative w-36 shrink-0 md:w-full">
            <PosterImage movie={movie} size="lg" eager className="aspect-[2/3] w-full rounded-xl ring-1 ring-white/10" />
            <RatingBadge
              imdb={movie.ratings?.imdbRating ?? movie.imdbRating}
              rt={movie.ratings?.rottenTomatoes ?? movie.rtScore}
              className="absolute top-2 right-2"
            />
          </div>
          {social && (
            <dl className="mt-4 grid grid-cols-1 gap-2 text-sm md:grid-cols-3 md:text-center">
              <Count icon={<Eye className="h-4 w-4 text-emerald-300" />} value={social.stats.watchedCount} label="watched" />
              <Count icon={<Heart className="h-4 w-4 text-rose-300" />} value={social.stats.likeCount} label="likes" />
              <Count icon={<ListPlus className="h-4 w-4 text-sky-300" />} value={social.stats.listCount} label="lists" />
            </dl>
          )}
        </div>

        {/* Main info (after the actions panel on phones, so rating is one tap away) */}
        <div className="order-3 min-w-0 md:order-none">
          {postponed ? (
            <span className="inline-flex items-center gap-1.5 rounded-full border border-rose-400/40 bg-rose-500/15 px-2.5 py-0.5 text-xs font-medium text-rose-200">
              <CalendarX className="h-3.5 w-3.5" />
              Postponed
            </span>
          ) : (
            <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-medium ${status.badgeClass}`}>
              <span className={`h-1.5 w-1.5 rounded-full ${status.dotClass}`} />
              {status.label}
            </span>
          )}
          <h1 className="mt-3 font-display text-[48px] leading-[0.92] font-extrabold text-zinc-50 sm:text-[64px]">
            {movie.title}
            <span className="ml-3 align-middle font-sans text-xl font-normal text-zinc-500">{releaseYear(movie.primaryReleaseDate)}</span>
          </h1>
          {movie.originalTitle && movie.originalTitle !== movie.title && <p className="mt-1 text-lg text-zinc-300">{movie.originalTitle}</p>}
          {movie.director && (
            <p className="mt-2 text-sm text-zinc-400">
              Directed by <span className="text-zinc-100">{movie.director}</span>
            </p>
          )}

          {postponed && (
            <div className="mt-5 max-w-2xl rounded-xl border border-rose-400/25 bg-rose-500/10 px-4 py-3.5">
              <p className="text-[15px] text-zinc-100">
                {movie.previousReleaseDate ? `It was due to open on ${fullDayLabel(movie.previousReleaseDate)}. ` : ''}
                No new date has been announced yet.
              </p>
              <p className="mt-1 text-xs text-zinc-400">
                {movie.releaseStatusBy === 'sync'
                  ? movie.releaseStatusNote
                  : movie.releaseStatusBy
                    ? `Marked postponed by @${movie.releaseStatusBy}${movie.releaseStatusAt ? ` on ${fullDayLabel(movie.releaseStatusAt.slice(0, 10))}` : ''}. It moves back to the calendar when the release lists show a new date.`
                    : null}
              </p>
              {me && (
                <button
                  type="button"
                  disabled={statusBusy}
                  onClick={() => setPostponed(false)}
                  className="mt-2.5 rounded-full px-3 py-1 text-xs font-medium text-rose-100 ring-1 ring-rose-300/30 hover:bg-rose-500/15 disabled:opacity-50"
                >
                  Not postponed after all
                </button>
              )}
              {statusError && <p className="mt-2 text-xs text-rose-300">{statusError}</p>}
            </div>
          )}
          {movedFrom && (
            <p className="mt-4 inline-flex items-center gap-1.5 text-sm text-zinc-400">
              <CalendarClock className="h-4 w-4 text-zinc-500" />
              Moved from {fullDayLabel(movedFrom)}
            </p>
          )}

          <ExternalRatings
            ratings={movie.ratings}
            member={social?.stats ?? null}
            released={!!movie.primaryReleaseDate && movie.primaryReleaseDate <= todayIso}
          />

          {movie.overview && <p className="mt-5 max-w-[68ch] text-[16px] leading-relaxed text-zinc-300">{movie.overview}</p>}

          <dl className="mt-6 grid max-w-2xl grid-cols-2 gap-x-6 gap-y-3 text-sm sm:grid-cols-3">
            <Fact label="Release">
              {postponed
                ? 'Postponed, date to be announced'
                : local
                  ? `${releaseLabel(local.date, todayIso)}${local.country && (region || !local.local) ? ` in ${regionLabel(local.country)}` : ''}`
                  : releaseLabel(movie.primaryReleaseDate, todayIso)}
            </Fact>
            <Fact label="Language">{movie.originalLanguageName}</Fact>
            {movie.runtimeMinutes != null && movie.runtimeMinutes > 0 && (
              <Fact label="Runtime">
                {Math.floor(movie.runtimeMinutes / 60) > 0 && `${Math.floor(movie.runtimeMinutes / 60)}h `}
                {movie.runtimeMinutes % 60}m
              </Fact>
            )}
            {movie.genres && <Fact label="Genre">{movie.genres}</Fact>}
          </dl>
          {stillToOpen && !postponed && (
            <p className="mt-3">
              <button
                type="button"
                disabled={statusBusy}
                onClick={() => setPostponed(true)}
                className="inline-flex items-center gap-1.5 rounded-full py-1 text-xs text-zinc-500 hover:text-rose-200 disabled:opacity-50"
              >
                <CalendarX className="h-3.5 w-3.5" />
                Release date dropped? Mark as postponed
              </button>
              {statusError && <span className="ml-2 text-xs text-rose-300">{statusError}</span>}
            </p>
          )}
          <FilmLinks movie={movie} todayIso={todayIso} />
          {movie.castSummary && (
            <p className="mt-4 max-w-[68ch] text-sm text-zinc-400">
              <span className="text-zinc-500">Cast </span>
              {movie.castSummary}
            </p>
          )}

          {movie.countryReleases.length > 0 && (
            <section className="mt-7 max-w-2xl">
              <h2 className="font-display text-2xl font-bold text-zinc-100">Where and when it opens</h2>
              <ul className="mt-3 divide-y divide-zinc-800 rounded-xl bg-zinc-900/60 ring-1 ring-zinc-800">
                {releases.map((cr) => {
                  const p = dayParts(cr.releaseDate);
                  return (
                    <li key={cr.id} className="flex items-center gap-4 px-4 py-2.5">
                      <span className="w-12 shrink-0 text-center">
                        <span className={`block font-display text-2xl leading-none font-bold ${postponed && cr.releaseDate === movie.previousReleaseDate ? 'text-zinc-500 line-through decoration-rose-300/70' : cr.releaseDate === todayIso ? 'text-amber-400' : 'text-zinc-100'}`}>
                          {p.day}
                        </span>
                        <span className="text-[11px] text-zinc-400">
                          {p.month} {p.year !== Number(todayIso.slice(0, 4)) ? p.year : ''}
                        </span>
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block text-sm font-medium text-zinc-100">{cr.countryName}</span>
                        {cr.note && <span className="block truncate text-xs text-zinc-400">{cr.note}</span>}
                      </span>
                      <span className="flex shrink-0 items-center gap-2 text-xs text-zinc-400">
                        {cr.certification && <span className="rounded border border-zinc-700 px-1.5 py-0.5 text-zinc-300">{cr.certification}</span>}
                        <span className="hidden sm:inline">
                          {postponed && cr.releaseDate === movie.previousReleaseDate ? 'Postponed' : releaseTypeLabel(cr.releaseType)}
                        </span>
                      </span>
                    </li>
                  );
                })}
              </ul>
              {movie.countryReleases.length > 6 && !showAllReleases && (
                <button type="button" onClick={() => setShowAllReleases(true)} className="mt-2 text-sm text-amber-300 hover:underline">
                  Show all {movie.countryReleases.length} release dates
                </button>
              )}
            </section>
          )}

          <TrailerSection movieId={movie.id} title={movie.title} />
        </div>

        {/* Your actions, ratings, friends */}
        <aside className="order-2 space-y-6 md:order-none md:col-span-2 lg:col-span-1">
          <div className="rounded-2xl bg-zinc-900 p-4 ring-1 ring-zinc-800 lg:sticky lg:top-[calc(var(--header-h)+16px)]">
            <div className="grid grid-cols-3 gap-2">
              <ActionToggle
                active={watched}
                onClick={() => doAct({ watched: !watched })}
                icon={<Eye className={`h-6 w-6 ${watched ? 'text-emerald-300' : ''}`} />}
                label={watched ? 'Watched' : 'Watch'}
              />
              <ActionToggle
                active={liked}
                onClick={() => doAct({ liked: !liked })}
                icon={<Heart className={`h-6 w-6 ${liked ? 'fill-rose-400 text-rose-400' : ''}`} />}
                label={liked ? 'Liked' : 'Like'}
              />
              <ActionToggle
                active={watchlisted}
                onClick={() => doAct({ watchlisted: !watchlisted })}
                icon={<Clock className={`h-6 w-6 ${watchlisted ? 'text-sky-300' : ''}`} />}
                label="Watchlist"
              />
            </div>

            <div className="mt-4 flex flex-col items-center border-t border-zinc-800 pt-4">
              <span className="text-xs text-zinc-400">{myRating ? 'Your rating' : 'Rate'}</span>
              <div className="mt-1">
                <StarInput
                  value={myRating}
                  size={34}
                  onChange={(r) => {
                    if (requireAuth('Sign in to rate films.')) doAct({ rating: r ?? 0 });
                  }}
                />
              </div>
            </div>

            <div className="mt-4 grid gap-2 border-t border-zinc-800 pt-4">
              <button
                type="button"
                onClick={() => requireAuth('Sign in to review or log films.') && setLogging(true)}
                className="inline-flex items-center justify-center gap-2 rounded-full bg-amber-400 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
              >
                <PenLine className="h-4 w-4" /> Review or log
              </button>
              <button
                type="button"
                onClick={() => requireAuth('Sign in to make lists.') && setAddingToList(true)}
                className="inline-flex items-center justify-center gap-2 rounded-full bg-zinc-800 py-2 text-sm font-medium text-zinc-100 hover:bg-zinc-700"
              >
                <ListPlus className="h-4 w-4" /> Add to lists
              </button>
              {social?.me && social.me.timesLogged > 0 && (
                <p className="text-center text-xs text-zinc-400">
                  In your diary {social.me.timesLogged} {social.me.timesLogged === 1 ? 'time' : 'times'}
                </p>
              )}
            </div>
          </div>

          {social && <RatingChart stats={social.stats} />}

          {social && social.friends.length > 0 && (
            <section>
              <h2 className="font-display text-2xl font-bold text-zinc-100">Friends</h2>
              <ul className="mt-2 flex flex-wrap gap-3">
                {social.friends.map((f) => (
                  <li key={f.user.id}>
                    <button type="button" onClick={() => go(memberPath(f.user.username))} className="flex flex-col items-center gap-1" title={f.user.displayName}>
                      <Avatar user={f.user} size={40} />
                      <StarsText rating={f.rating} className="text-xs" />
                      {!f.rating && <span className="text-[11px] text-zinc-500">watched</span>}
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </aside>
      </div>

      {/* Reviews */}
      <section className="mt-12 max-w-3xl">
        <div className="flex flex-wrap items-end justify-between gap-3 border-b border-zinc-800 pb-3">
          <h2 className="font-display text-3xl font-bold text-zinc-50">
            Reviews <span className="font-sans text-base font-normal text-zinc-500">{reviewTotal}</span>
          </h2>
          <div className="flex gap-1" role="tablist" aria-label="Sort reviews">
            {(['popular', 'recent'] as const).map((s) => (
              <button
                key={s}
                type="button"
                role="tab"
                aria-selected={reviewSort === s}
                onClick={() => setReviewSort(s)}
                className={`rounded-full px-3 py-1 text-sm ${reviewSort === s ? 'bg-zinc-100 font-medium text-zinc-950' : 'text-zinc-400 hover:bg-zinc-900'}`}
              >
                {s === 'popular' ? 'Popular' : 'Recent'}
              </button>
            ))}
          </div>
        </div>
        {reviews.length === 0 ? (
          <div className="py-8 text-sm text-zinc-400">
            No reviews yet.{' '}
            <button type="button" onClick={() => requireAuth('Sign in to write a review.') && setLogging(true)} className="font-medium text-amber-300 hover:underline">
              Write the first one
            </button>
          </div>
        ) : (
          <div className="divide-y divide-zinc-800">
            {reviews.map((r) => (
              <ReviewCard key={r.id} entry={r} />
            ))}
          </div>
        )}
        {reviews.length < reviewTotal && (
          <button type="button" onClick={() => loadReviews(reviewPage + 1)} className="mt-2 rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100 hover:bg-zinc-700">
            More reviews
          </button>
        )}
      </section>

      {lists.length > 0 && (
        <section className="mt-12">
          <h2 className="font-display text-3xl font-bold text-zinc-50">In lists</h2>
          <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {lists.map((l) => (
              <ListCard key={l.id} list={l} />
            ))}
          </div>
        </section>
      )}

      <FilmHistory
        movieId={movie.id}
        version={`${movie.releaseStatus ?? ''}|${movie.releaseStatusAt ?? ''}`}
        onChanged={() => api.getMovie(movie.id).then(setMovie).catch(() => undefined)}
      />

      {logging && (
        <LogModal
          movie={ref}
          todayIso={todayIso}
          initialRating={myRating}
          initialLiked={liked}
          watchedBefore={watched}
          onClose={() => setLogging(false)}
          onSaved={() => {
            setLogging(false);
            refreshLibrary();
            loadSocial();
            loadReviews(0);
          }}
        />
      )}
      {addingToList && (
        <AddToListModal
          movie={ref}
          onClose={() => {
            setAddingToList(false);
            api.movieLists(movieId).then(setLists).catch(() => undefined);
            loadSocial();
          }}
        />
      )}
    </div>
  );
}

function Count({ icon, value, label }: { icon: ReactNode; value: number; label: string }) {
  return (
    <div className="flex items-center gap-2 md:flex-col md:gap-0.5">
      {icon}
      <dd className="font-display text-xl leading-none font-bold text-zinc-100 tabular">{value}</dd>
      <dt className="text-xs text-zinc-500">{label}</dt>
    </div>
  );
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-xs text-zinc-500">{label}</dt>
      <dd className="mt-0.5 text-zinc-100">{children}</dd>
    </div>
  );
}

function ActionToggle({ active, onClick, icon, label }: { active: boolean; onClick: () => void; icon: ReactNode; label: string }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`flex flex-col items-center gap-1 rounded-xl py-2.5 text-xs transition ${
        active ? 'bg-zinc-800 text-zinc-100' : 'text-zinc-400 hover:bg-zinc-800 hover:text-zinc-100'
      }`}
    >
      {icon}
      {label}
    </button>
  );
}

/** Spread of member ratings in half-star steps, with the average. */
export function RatingChart({ stats }: { stats: { ratingCount: number; averageRating: number | null; histogram: number[] } }) {
  const max = Math.max(1, ...stats.histogram);
  return (
    <section>
      <div className="flex items-end justify-between">
        <h2 className="font-display text-2xl font-bold text-zinc-100">Member ratings</h2>
        <span className="text-xs text-zinc-500">
          {stats.ratingCount} {stats.ratingCount === 1 ? 'rating' : 'ratings'}
        </span>
      </div>
      <div className="mt-2 flex items-end gap-3">
        <span className="text-xs text-amber-400">★</span>
        <div className="flex h-16 flex-1 items-end gap-[3px]" aria-label="Rating distribution">
          {stats.histogram.map((n, i) => (
            <div
              key={i}
              title={`${(i + 1) / 2} stars: ${n}`}
              className={`flex-1 rounded-t-sm ${n > 0 ? 'bg-zinc-500' : 'bg-zinc-800'}`}
              style={{ height: `${Math.max(4, (n / max) * 100)}%` }}
            />
          ))}
        </div>
        <span className="text-xs whitespace-nowrap text-amber-400">★★★★★</span>
        <span className="w-12 text-right font-display text-3xl leading-none font-bold text-zinc-50 tabular">
          {stats.averageRating != null ? stats.averageRating.toFixed(1) : '–'}
        </span>
      </div>
    </section>
  );
}
