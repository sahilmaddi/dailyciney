import type { ReactNode } from 'react';
import { filmPath, go, memberPath } from '../../router';
import type { ActivityItem } from '../../types';
import { posterMovie, releaseYear, timeAgo } from '../../utils';
import { PosterImage } from '../PosterImage';
import { RatingBadge } from '../RatingBadge';
import { Avatar } from './Avatar';
import { StarsText } from './Stars';

function Name({ user }: { user: { username: string; displayName: string } }) {
  return (
    <button type="button" onClick={() => go(memberPath(user.username))} className="font-semibold text-zinc-100 hover:underline">
      {user.displayName}
    </button>
  );
}

/** One feed line, e.g. "Maddi reviewed Rough Draft ★★★★". */
export function ActivityLine({ item, showActor = true }: { item: ActivityItem; showActor?: boolean }) {
  const film = item.movie ? (
    <button type="button" onClick={() => go(filmPath(item.movie!.id))} className="font-semibold text-zinc-100 hover:text-amber-300">
      {item.movie.title}
      {item.movie.releaseDate && <span className="ml-1 font-normal text-zinc-500">{releaseYear(item.movie.releaseDate)}</span>}
    </button>
  ) : null;
  const list = item.list ? (
    <button type="button" onClick={() => go(`list/${item.list!.id}`)} className="font-semibold text-zinc-100 hover:text-amber-300">
      {item.list.name}
    </button>
  ) : null;
  const own = item.targetUser && item.targetUser.id === item.user.id;
  const target = item.targetUser ? <Name user={item.targetUser} /> : null;
  const whose = own ? <>their own</> : <>{target}'s</>;

  let sentence: ReactNode;
  switch (item.type) {
    case 'REVIEWED':
      sentence = <>reviewed {film} <StarsText rating={item.rating} /></>;
      break;
    case 'LOGGED':
      sentence = <>watched {film} <StarsText rating={item.rating} /></>;
      break;
    case 'RATED':
      sentence = <>rated {film} <StarsText rating={item.rating} /></>;
      break;
    case 'LIKED_FILM':
      sentence = <>liked {film}</>;
      break;
    case 'WATCHLISTED':
      sentence = <>added {film} to their watchlist</>;
      break;
    case 'LIKED_REVIEW':
      sentence = <>liked {whose} review of {film}</>;
      break;
    case 'COMMENTED':
      sentence = <>replied to {whose} review of {film}</>;
      break;
    case 'CREATED_LIST':
      sentence = <>made a list: {list}</>;
      break;
    case 'LIKED_LIST':
      sentence = <>liked {whose} list {list}</>;
      break;
    case 'FOLLOWED':
      sentence = <>started following {target}</>;
      break;
    default:
      sentence = null;
  }

  const showExcerpt = item.entry?.hasReview && (item.type === 'REVIEWED');

  return (
    <li className="flex gap-3 py-4">
      {showActor && (
        <button type="button" onClick={() => go(memberPath(item.user.username))} aria-label={item.user.displayName} className="shrink-0">
          <Avatar user={item.user} size={36} />
        </button>
      )}
      <div className="min-w-0 flex-1">
        <p className="text-[15px] leading-snug text-zinc-300">
          {showActor && <Name user={item.user} />} {sentence}
        </p>
        {showExcerpt && item.entry && (
          <button type="button" onClick={() => go(`review/${item.entry!.id}`)} className="mt-1.5 block text-left">
            <span className="line-clamp-3 max-w-[70ch] text-sm leading-relaxed text-zinc-400 hover:text-zinc-200">
              {item.entry.containsSpoilers ? 'This review may contain spoilers. Open it to read.' : item.entry.excerpt}
            </span>
          </button>
        )}
        <p className="mt-1 text-xs text-zinc-500">{timeAgo(item.createdAt)}</p>
      </div>
      {item.movie && (
        <button type="button" onClick={() => go(filmPath(item.movie!.id))} className="flex shrink-0 flex-col items-end gap-1" aria-label={`Open ${item.movie.title}`}>
          <PosterImage movie={posterMovie(item.movie)} size="sm" className="h-[60px] w-10 rounded ring-1 ring-white/10" />
          <RatingBadge imdb={item.movie.imdbRating} rt={item.movie.rtScore} size="sm" />
        </button>
      )}
    </li>
  );
}
