import { useEffect, useState } from 'react';
import { Heart, X } from 'lucide-react';
import { api } from '../../api';
import type { Entry, LogPayload, MovieRef } from '../../types';
import { posterMovie, releaseYear } from '../../utils';
import { PosterImage } from '../PosterImage';
import { StarInput } from './Stars';

interface LogModalProps {
  movie: MovieRef;
  todayIso: string;
  /** Present when editing an existing diary entry / review */
  existing?: Entry | null;
  /** Rating and like the member already gave the film (pre-filled for a new log) */
  initialRating?: number | null;
  initialLiked?: boolean;
  watchedBefore?: boolean;
  onClose: () => void;
  onSaved: (entry: Entry) => void;
}

/** "Review or log": add a viewing to the diary with a date, rating, like and an optional review. */
export function LogModal({ movie, todayIso, existing, initialRating, initialLiked, watchedBefore, onClose, onSaved }: LogModalProps) {
  const [addToDiary, setAddToDiary] = useState(existing ? Boolean(existing.watchedOn) : true);
  const [watchedOn, setWatchedOn] = useState(existing?.watchedOn ?? todayIso);
  const [rewatch, setRewatch] = useState(existing?.rewatch ?? Boolean(watchedBefore));
  const [rating, setRating] = useState<number | null>(existing ? existing.rating : initialRating ?? null);
  const [liked, setLiked] = useState(existing ? existing.liked : Boolean(initialLiked));
  const [review, setReview] = useState(existing?.reviewText ?? '');
  const [spoilers, setSpoilers] = useState(existing?.containsSpoilers ?? false);
  const [tags, setTags] = useState((existing?.tags ?? []).join(', '));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && !busy && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [busy, onClose]);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (!addToDiary && !review.trim()) {
      setError('Add the date you watched it, or write a review.');
      return;
    }
    setBusy(true);
    setError(null);
    const payload: LogPayload = {
      watchedOn: addToDiary ? watchedOn : null,
      rating,
      liked,
      rewatch,
      review: review.trim() ? review : null,
      containsSpoilers: spoilers,
      tags: tags
        .split(',')
        .map((t) => t.trim())
        .filter(Boolean),
    };
    try {
      const saved = existing ? await api.updateEntry(existing.id, payload) : await api.logFilm(movie.id, payload);
      onSaved(saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save.');
      setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 backdrop-blur-sm sm:items-center sm:p-6" onClick={onClose}>
      <form
        role="dialog"
        aria-modal="true"
        aria-label={`Log ${movie.title}`}
        onClick={(e) => e.stopPropagation()}
        onSubmit={save}
        className="relative max-h-[92vh] w-full max-w-2xl overflow-y-auto rounded-t-2xl bg-zinc-900 p-5 shadow-2xl ring-1 ring-white/10 sm:rounded-2xl sm:p-7"
      >
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="absolute top-3 right-3 flex h-8 w-8 items-center justify-center rounded-full text-zinc-400 hover:bg-zinc-800 hover:text-white"
        >
          <X className="h-4 w-4" />
        </button>

        <div className="flex gap-5">
          <PosterImage
            movie={posterMovie(movie)}
            size="sm"
            className="hidden aspect-[2/3] w-28 shrink-0 rounded-lg ring-1 ring-white/10 sm:block"
          />
          <div className="min-w-0 flex-1">
            <p className="text-sm text-zinc-400">{existing ? 'Edit your entry' : 'I watched'}</p>
            <h2 className="pr-8 font-display text-4xl leading-none font-extrabold text-zinc-50">
              {movie.title} <span className="font-sans text-base font-normal text-zinc-500">{releaseYear(movie.releaseDate)}</span>
            </h2>

            <div className="mt-4 flex flex-wrap items-center gap-x-5 gap-y-2 text-sm text-zinc-300">
              <label className="inline-flex items-center gap-2">
                <input type="checkbox" checked={addToDiary} onChange={(e) => setAddToDiary(e.target.checked)} className="accent-amber-400" />
                Watched on
              </label>
              <input
                type="date"
                aria-label="Date watched"
                disabled={!addToDiary}
                value={watchedOn}
                max={todayIso}
                onChange={(e) => setWatchedOn(e.target.value)}
                className="rounded-lg border border-zinc-700 bg-zinc-950 px-2.5 py-1.5 text-sm text-zinc-100 disabled:opacity-40"
              />
              <label className="inline-flex items-center gap-2">
                <input type="checkbox" checked={rewatch} onChange={(e) => setRewatch(e.target.checked)} className="accent-amber-400" />
                I've watched this before
              </label>
            </div>

            <textarea
              value={review}
              onChange={(e) => setReview(e.target.value)}
              rows={6}
              maxLength={10000}
              placeholder="Add a review..."
              className="mt-4 w-full rounded-xl border border-zinc-700 bg-zinc-950 px-3.5 py-3 text-[15px] leading-relaxed text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
            />

            <div className="mt-3 grid gap-4 sm:grid-cols-[1fr_auto]">
              <label className="block">
                <span className="mb-1 block text-xs text-zinc-400">Tags, separated by commas</span>
                <input
                  value={tags}
                  onChange={(e) => setTags(e.target.value)}
                  placeholder="imax, with family, first day first show"
                  className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-600 focus:border-amber-400 focus:outline-none"
                />
              </label>
              <div>
                <span className="mb-1 block text-xs text-zinc-400">Rating</span>
                <div className="flex items-center gap-3">
                  <StarInput value={rating} onChange={setRating} size={30} />
                  <button
                    type="button"
                    onClick={() => setLiked(!liked)}
                    aria-pressed={liked}
                    aria-label={liked ? 'Unlike film' : 'Like film'}
                    className="rounded-full p-1.5 hover:bg-zinc-800"
                  >
                    <Heart className={`h-6 w-6 ${liked ? 'fill-rose-400 text-rose-400' : 'text-zinc-500'}`} />
                  </button>
                </div>
              </div>
            </div>

            <label className="mt-3 inline-flex items-center gap-2 text-sm text-zinc-300">
              <input
                type="checkbox"
                checked={spoilers}
                disabled={!review.trim()}
                onChange={(e) => setSpoilers(e.target.checked)}
                className="accent-amber-400"
              />
              Contains spoilers
            </label>

            {error && <p className="mt-3 rounded-lg bg-rose-500/10 px-3 py-2 text-sm text-rose-200">{error}</p>}

            <div className="mt-5 flex justify-end gap-2">
              <button type="button" onClick={onClose} className="rounded-full px-4 py-2 text-sm text-zinc-300 hover:bg-zinc-800">
                Cancel
              </button>
              <button
                type="submit"
                disabled={busy}
                className="rounded-full bg-amber-400 px-5 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-60"
              >
                {busy ? 'Saving...' : 'Save'}
              </button>
            </div>
          </div>
        </div>
      </form>
    </div>
  );
}
