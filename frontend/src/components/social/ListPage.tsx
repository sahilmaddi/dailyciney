import { useEffect, useState } from 'react';
import { ArrowLeft, Heart, Pencil } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { filmPath, go, memberPath } from '../../router';
import type { ListDetail } from '../../types';
import { posterMovie, releaseYear, timeAgo } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { Avatar } from './Avatar';
import { ListEditor } from './ListEditor';
import { StarsText } from './Stars';

export function ListPage({ listId }: { listId: number }) {
  const { me, library, requireAuth } = useAuth();
  const [list, setList] = useState<ListDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);

  useEffect(() => {
    api.list(listId).then(setList).catch((e: Error) => setError(e.message));
  }, [listId, me?.id]);

  async function toggleLike() {
    if (!list || !requireAuth('Sign in to like lists.')) return;
    setList(await api.likeList(list.id, !list.likedByMe));
  }

  async function remove() {
    if (!list || !window.confirm(`Delete "${list.name}"?`)) return;
    await api.deleteList(list.id);
    go(memberPath(list.owner.username, 'lists'));
  }

  if (error) return <p className="py-20 text-center text-zinc-300">{error}</p>;
  if (!list) return <div className="poster-loading mt-6 h-64 rounded-xl" />;

  return (
    <div className="pt-2">
      <button type="button" onClick={() => history.back()} className="mb-4 inline-flex items-center gap-1.5 rounded-full px-2 py-1 -ml-2 text-sm text-zinc-400 hover:bg-zinc-900 hover:text-zinc-100">
        <ArrowLeft className="h-4 w-4" /> Back
      </button>
      <header className="max-w-3xl">
        <button type="button" onClick={() => go(memberPath(list.owner.username))} className="inline-flex items-center gap-2 text-sm text-zinc-300 hover:text-white">
          <Avatar user={list.owner} size={24} /> List by {list.owner.displayName}
        </button>
        <h1 className="mt-2 font-display text-[48px] leading-[0.95] font-extrabold text-zinc-50">{list.name}</h1>
        {list.description && <p className="mt-3 max-w-[68ch] text-[15px] leading-relaxed whitespace-pre-line text-zinc-300">{list.description}</p>}
        <div className="mt-4 flex flex-wrap items-center gap-2 text-sm text-zinc-400">
          <span>{list.items.length} {list.items.length === 1 ? 'film' : 'films'}</span>
          <span className="ml-2">Updated {timeAgo(list.updatedAt)}</span>
          {list.mine ? (
            <>
              <button type="button" onClick={() => setEditing(true)} className="ml-2 inline-flex items-center gap-1.5 rounded-full bg-zinc-800 px-3 py-1 text-zinc-100 hover:bg-zinc-700">
                <Pencil className="h-3.5 w-3.5" /> Edit list
              </button>
              <button type="button" onClick={remove} className="rounded-full px-3 py-1 hover:bg-zinc-900 hover:text-rose-300">
                Delete
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={toggleLike}
              aria-pressed={list.likedByMe}
              className={`ml-2 inline-flex items-center gap-1.5 rounded-full px-3 py-1 ${list.likedByMe ? 'bg-rose-500/15 text-rose-200' : 'bg-zinc-800 text-zinc-100 hover:bg-zinc-700'}`}
            >
              <Heart className={`h-3.5 w-3.5 ${list.likedByMe ? 'fill-rose-400 text-rose-400' : ''}`} />
              {list.likedByMe ? 'Liked' : 'Like'}
            </button>
          )}
          {list.likeCount > 0 && (
            <span className="ml-1">
              {list.likeCount} {list.likeCount === 1 ? 'like' : 'likes'}
            </span>
          )}
        </div>
      </header>

      {list.items.length === 0 ? (
        <p className="mt-10 rounded-xl border border-dashed border-zinc-800 px-6 py-10 text-center text-sm text-zinc-400">This list is empty.</p>
      ) : (
        <ol className="mt-8 grid grid-cols-3 gap-x-4 gap-y-7 sm:grid-cols-4 md:grid-cols-5 lg:grid-cols-6 xl:grid-cols-7">
          {list.items.map((item) => (
            <li key={item.movie.id}>
              <button type="button" onClick={() => go(filmPath(item.movie.id))} className="group block w-full text-left">
                <div className="relative">
                  <PosterImage movie={posterMovie(item.movie)} className="aspect-[2/3] w-full rounded-lg ring-1 ring-white/5 group-hover:ring-amber-400/60" />
                  <RatingBadge imdb={item.movie.imdbRating} rt={item.movie.rtScore} size="sm" className="absolute top-1.5 right-1.5" />
                  {list.ranked && (
                    <span className="absolute -top-2 -left-2 flex h-8 min-w-8 items-center justify-center rounded-full bg-zinc-100 px-2 font-display text-lg font-extrabold text-zinc-950 shadow tabular">
                      {item.position}
                    </span>
                  )}
                </div>
                <p className="mt-2 line-clamp-2 text-sm font-medium text-zinc-100 group-hover:text-amber-300">{item.movie.title}</p>
              </button>
              <p className="text-xs text-zinc-500">
                {releaseYear(item.movie.releaseDate)} <StarsText rating={library.ratings[item.movie.id]} />
              </p>
              {item.note && <p className="mt-1 text-xs text-zinc-400 italic">{item.note}</p>}
            </li>
          ))}
        </ol>
      )}

      {editing && (
        <ListEditor
          existing={list}
          onClose={() => setEditing(false)}
          onSaved={(saved) => {
            setEditing(false);
            setList(saved);
          }}
        />
      )}
    </div>
  );
}
