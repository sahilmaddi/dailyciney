import { useState } from 'react';
import { Heart, MessageCircle, RotateCcw } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { filmPath, go, memberPath } from '../../router';
import type { Entry } from '../../types';
import { dayParts, posterMovie, releaseYear, timeAgo } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { Avatar } from './Avatar';
import { StarsText } from './Stars';

/** A review with its author, rating, spoiler guard, and like / comment counts. */
export function ReviewCard({
  entry,
  showFilm = false,
  showPoster = true,
  clamp = true,
  onChange,
}: {
  entry: Entry;
  showFilm?: boolean;
  /** With showFilm, also show the small poster (off when the page shows a big one) */
  showPoster?: boolean;
  clamp?: boolean;
  onChange?: (e: Entry) => void;
}) {
  const { requireAuth } = useAuth();
  const [current, setCurrent] = useState(entry);
  const [revealed, setRevealed] = useState(false);
  const [busy, setBusy] = useState(false);
  const e = current;

  async function toggleLike() {
    if (!requireAuth('Sign in to like reviews.') || e.mine || busy) return;
    setBusy(true);
    const optimistic = { ...e, likedByMe: !e.likedByMe, likeCount: e.likeCount + (e.likedByMe ? -1 : 1) };
    setCurrent(optimistic);
    try {
      const updated = await api.likeEntry(e.id, !e.likedByMe);
      setCurrent(updated);
      onChange?.(updated);
    } catch {
      setCurrent(e);
    } finally {
      setBusy(false);
    }
  }

  const watched = e.watchedOn ? dayParts(e.watchedOn) : null;
  const hidden = e.containsSpoilers && !revealed && !e.mine;

  return (
    <article className="flex gap-4 py-5">
      {showFilm && showPoster && (
        <button type="button" onClick={() => go(filmPath(e.movie.id))} className="shrink-0" aria-label={`Open ${e.movie.title}`}>
          <PosterImage movie={posterMovie(e.movie)} size="sm" className="h-[105px] w-[70px] rounded-md ring-1 ring-white/10" />
        </button>
      )}
      <div className="min-w-0 flex-1">
        {showFilm && (
          <h3 className="mb-1">
            <button type="button" onClick={() => go(filmPath(e.movie.id))} className="text-left font-display text-2xl leading-none font-bold text-zinc-50 hover:text-amber-300">
              {e.movie.title}
            </button>
            <span className="ml-2 text-sm text-zinc-500">{releaseYear(e.movie.releaseDate)}</span>
            <RatingBadge imdb={e.movie.imdbRating} rt={e.movie.rtScore} size="sm" className="ml-2 align-[3px]" />
          </h3>
        )}
        <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-sm">
          <button type="button" onClick={() => go(memberPath(e.user.username))} className="inline-flex items-center gap-2 text-zinc-300 hover:text-white">
            <Avatar user={e.user} size={24} />
            <span>
              Review by <span className="font-semibold text-zinc-100">{e.user.displayName}</span>
            </span>
          </button>
          <StarsText rating={e.rating} />
          {e.liked && <Heart className="h-3.5 w-3.5 fill-rose-400 text-rose-400" aria-label="Liked the film" />}
          {e.rewatch && <RotateCcw className="h-3.5 w-3.5 text-zinc-400" aria-label="Rewatch" />}
          {watched && (
            <span className="text-xs text-zinc-500">
              Watched {watched.day} {watched.month} {watched.year}
            </span>
          )}
        </div>

        <div className="mt-2">
          {hidden ? (
            <p className="text-sm text-zinc-400">
              This review may contain spoilers.{' '}
              <button type="button" onClick={() => setRevealed(true)} className="font-medium text-amber-300 hover:underline">
                Read it anyway
              </button>
            </p>
          ) : (
            <p className={`max-w-[70ch] text-[15px] leading-relaxed whitespace-pre-line text-zinc-200 ${clamp ? 'line-clamp-6' : ''}`}>
              {e.reviewText}
            </p>
          )}
        </div>

        {e.tags.length > 0 && (
          <div className="mt-2 flex flex-wrap gap-1.5">
            {e.tags.map((t) => (
              <span key={t} className="rounded bg-zinc-800 px-1.5 py-0.5 text-[11px] text-zinc-300">
                {t}
              </span>
            ))}
          </div>
        )}

        <div className="mt-3 flex items-center gap-4 text-sm text-zinc-400">
          <button
            type="button"
            onClick={toggleLike}
            disabled={e.mine}
            aria-pressed={e.likedByMe}
            title={e.mine ? 'Your review' : e.likedByMe ? 'Unlike review' : 'Like review'}
            className={`inline-flex items-center gap-1.5 rounded-full px-2 py-1 -ml-2 transition ${
              e.likedByMe ? 'text-rose-300' : 'hover:bg-zinc-800 hover:text-zinc-100'
            } disabled:cursor-default disabled:hover:bg-transparent`}
          >
            <Heart className={`h-4 w-4 ${e.likedByMe ? 'fill-rose-400 text-rose-400' : ''}`} />
            <span className="tabular">{e.likeCount > 0 ? `${e.likeCount} ${e.likeCount === 1 ? 'like' : 'likes'}` : 'Like'}</span>
          </button>
          <button
            type="button"
            onClick={() => go(`review/${e.id}`)}
            className="inline-flex items-center gap-1.5 rounded-full px-2 py-1 hover:bg-zinc-800 hover:text-zinc-100"
          >
            <MessageCircle className="h-4 w-4" />
            <span className="tabular">
              {e.commentCount > 0 ? `${e.commentCount} ${e.commentCount === 1 ? 'comment' : 'comments'}` : 'Comment'}
            </span>
          </button>
          <span className="text-xs text-zinc-500">{timeAgo(e.createdAt)}</span>
        </div>
      </div>
    </article>
  );
}
