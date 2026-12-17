import { useEffect, useState } from 'react';
import { ArrowLeft, Trash2 } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { filmPath, go, memberPath } from '../../router';
import type { Comment, Entry } from '../../types';
import { posterMovie, timeAgo } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { Avatar } from './Avatar';
import { LogModal } from './LogModal';
import { ReviewCard } from './ReviewCard';

export function ReviewPage({ entryId, todayIso }: { entryId: number; todayIso: string }) {
  const { me, requireAuth, refreshLibrary } = useAuth();
  const [entry, setEntry] = useState<Entry | null>(null);
  const [comments, setComments] = useState<Comment[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [text, setText] = useState('');
  const [posting, setPosting] = useState(false);
  const [editing, setEditing] = useState(false);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    setError(null);
    api.entry(entryId).then(setEntry).catch((e: Error) => setError(e.message));
    api.comments(entryId).then(setComments).catch(() => setComments([]));
  }, [entryId, me?.id, version]);

  async function post(e: React.FormEvent) {
    e.preventDefault();
    if (!requireAuth('Sign in to comment.') || !text.trim()) return;
    setPosting(true);
    try {
      const c = await api.addComment(entryId, text);
      setComments((cs) => [...cs, c]);
      setText('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not post the comment.');
    } finally {
      setPosting(false);
    }
  }

  async function removeComment(id: number) {
    await api.deleteComment(id).catch(() => undefined);
    setComments((cs) => cs.filter((c) => c.id !== id));
  }

  async function removeEntry() {
    if (!entry || !window.confirm('Delete this entry? Its likes and comments go too.')) return;
    await api.deleteEntry(entry.id);
    refreshLibrary();
    go(memberPath(entry.user.username));
  }

  if (error && !entry) return <p className="py-20 text-center text-zinc-300">{error}</p>;
  if (!entry) return <div className="poster-loading mt-6 h-64 rounded-xl" />;

  return (
    <div className="mx-auto max-w-3xl pt-2">
      <button type="button" onClick={() => history.back()} className="mb-4 inline-flex items-center gap-1.5 rounded-full px-2 py-1 -ml-2 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100">
        <ArrowLeft className="h-4 w-4" /> Back
      </button>

      <div className="flex gap-5">
        <button type="button" onClick={() => go(filmPath(entry.movie.id))} className="relative shrink-0 self-start" aria-label={`Open ${entry.movie.title}`}>
          <PosterImage movie={posterMovie(entry.movie)} className="aspect-[2/3] w-24 rounded-lg ring-1 ring-white/10 sm:w-32" />
          <RatingBadge imdb={entry.movie.imdbRating} rt={entry.movie.rtScore} size="sm" className="absolute top-1.5 right-1.5" />
        </button>
        <div className="min-w-0 flex-1">
          <ReviewCard key={`${entry.id}-${version}`} entry={entry} showFilm showPoster={false} clamp={false} onChange={setEntry} />
          {entry.mine && (
            <div className="-mt-2 flex gap-2">
              <button type="button" onClick={() => setEditing(true)} className="rounded-full bg-zinc-800 px-3 py-1 text-sm text-zinc-100 hover:bg-zinc-700">
                Edit
              </button>
              <button type="button" onClick={removeEntry} className="rounded-full px-3 py-1 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-rose-300">
                Delete
              </button>
            </div>
          )}
        </div>
      </div>

      <section className="mt-10">
        <h2 className="font-display text-2xl font-bold text-zinc-100">
          Comments <span className="font-sans text-base font-normal text-zinc-500">{comments.length}</span>
        </h2>
        <ul className="mt-3 divide-y divide-zinc-800">
          {comments.map((c) => (
            <li key={c.id} className="flex gap-3 py-4">
              <button type="button" onClick={() => go(memberPath(c.user.username))} aria-label={c.user.displayName}>
                <Avatar user={c.user} size={32} />
              </button>
              <div className="min-w-0 flex-1">
                <p className="text-sm">
                  <button type="button" onClick={() => go(memberPath(c.user.username))} className="font-semibold text-zinc-100 hover:underline">
                    {c.user.displayName}
                  </button>
                  <span className="ml-2 text-xs text-zinc-500">{timeAgo(c.createdAt)}</span>
                </p>
                <p className="mt-1 text-[15px] leading-relaxed whitespace-pre-line text-zinc-200">{c.text}</p>
              </div>
              {c.canDelete && (
                <button type="button" onClick={() => removeComment(c.id)} aria-label="Delete comment" className="self-start rounded p-1.5 text-zinc-500 hover:bg-zinc-900 hover:text-rose-300">
                  <Trash2 className="h-4 w-4" />
                </button>
              )}
            </li>
          ))}
        </ul>

        <form onSubmit={post} className="mt-3">
          <textarea
            value={text}
            onChange={(e) => setText(e.target.value)}
            onFocus={() => !me && requireAuth('Sign in to comment.')}
            rows={3}
            maxLength={2000}
            placeholder={me ? 'Reply to this review...' : 'Sign in to reply'}
            className="w-full rounded-xl border border-zinc-700 bg-zinc-950 px-3.5 py-3 text-[15px] text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
          />
          <div className="mt-2 flex justify-end">
            <button type="submit" disabled={posting || !text.trim()} className="rounded-full bg-amber-400 px-4 py-1.5 text-sm font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-50">
              {posting ? 'Posting...' : 'Post comment'}
            </button>
          </div>
        </form>
      </section>

      {editing && (
        <LogModal
          movie={entry.movie}
          todayIso={todayIso}
          existing={entry}
          onClose={() => setEditing(false)}
          onSaved={(saved) => {
            setEditing(false);
            setEntry(saved);
            setVersion((v) => v + 1);
            refreshLibrary();
          }}
        />
      )}
    </div>
  );
}
