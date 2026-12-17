import { Heart } from 'lucide-react';
import { go, memberPath } from '../../router';
import type { ListSummary } from '../../types';
import { posterMovie } from '../../utils';
import { PosterImage } from '../PosterImage';
import { Avatar } from './Avatar';

/** A list shown as a fanned stack of its first posters, with its name and owner. */
export function ListCard({ list }: { list: ListSummary }) {
  const slots = Array.from({ length: 5 }, (_, i) => list.preview[i] ?? null);
  return (
    <article className="group">
      <button type="button" onClick={() => go(`list/${list.id}`)} className="block w-full text-left" aria-label={`Open list ${list.name}`}>
        <div className="flex rounded-lg bg-zinc-900 p-1.5 ring-1 ring-zinc-800 transition group-hover:ring-amber-400/50">
          {slots.map((m, i) => (
            <div
              key={i}
              className="relative aspect-[2/3] flex-1 overflow-hidden rounded-md shadow-[4px_0_10px_rgba(0,0,0,0.5)]"
              style={{ marginLeft: i === 0 ? 0 : '-14%', zIndex: 5 - i }}
            >
              {m ? <PosterImage movie={posterMovie(m)} size="sm" className="h-full w-full" /> : <div className="h-full w-full bg-zinc-800" />}
            </div>
          ))}
        </div>
        <h3 className="mt-2.5 line-clamp-2 text-[15px] font-semibold text-zinc-50 group-hover:text-amber-300">{list.name}</h3>
      </button>
      <div className="mt-1 flex items-center gap-3 text-xs text-zinc-400">
        <button type="button" onClick={() => go(memberPath(list.owner.username))} className="inline-flex items-center gap-1.5 hover:text-zinc-100">
          <Avatar user={list.owner} size={18} />
          {list.owner.displayName}
        </button>
        <span>{list.filmCount} {list.filmCount === 1 ? 'film' : 'films'}</span>
        {list.likeCount > 0 && (
          <span className="inline-flex items-center gap-1">
            <Heart className="h-3 w-3" /> {list.likeCount}
          </span>
        )}
      </div>
    </article>
  );
}
