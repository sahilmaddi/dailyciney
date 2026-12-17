import type { ReactNode } from 'react';
import { ArrowUpRight } from 'lucide-react';
import type { ExternalRatings as Ratings } from '../../types';
import { timeAgo } from '../../utils';

const compact = new Intl.NumberFormat('en', { notation: 'compact', maximumFractionDigits: 1 });

/** Metacritic's own bands: 61+ favourable, 40-60 mixed, below 40 unfavourable. */
function metaTone(score: number) {
  if (score >= 61) return 'bg-emerald-400 text-zinc-950';
  if (score >= 40) return 'bg-yellow-300 text-zinc-950';
  return 'bg-rose-400 text-zinc-950';
}

function Tile({
  site,
  href,
  score,
  detail,
  empty = 'No score yet',
}: {
  site: string;
  href?: string;
  score?: ReactNode;
  detail?: ReactNode;
  empty?: string;
}) {
  const body = (
    <>
      <span className="flex items-center gap-1 truncate text-xs text-zinc-400 group-hover:text-zinc-200">
        {site}
        {href && <ArrowUpRight className="h-3 w-3 opacity-60" aria-hidden="true" />}
      </span>
      {score != null ? (
        <span className="mt-1 font-display text-[28px] leading-none font-bold text-zinc-50 tabular">{score}</span>
      ) : (
        <span className="mt-2 text-sm text-zinc-500">{empty}</span>
      )}
      {score != null && detail && <span className="mt-1 text-[11px] text-zinc-400">{detail}</span>}
    </>
  );
  const cls = 'group flex min-w-0 flex-col rounded-xl bg-zinc-900/70 px-3.5 py-3 ring-1 ring-zinc-800';
  return href ? (
    <a href={href} target="_blank" rel="noreferrer" className={`${cls} transition hover:bg-zinc-800/80 hover:ring-zinc-600`}>
      {body}
    </a>
  ) : (
    <div className={cls}>{body}</div>
  );
}

/**
 * Scores from IMDb, Rotten Tomatoes, Metacritic, TMDB and DailyCiney members side by side. Each tile opens the
 * film on that site (or a search there when the film's page isn't known).
 */
export function ExternalRatings({
  ratings,
  member,
  released,
}: {
  ratings?: Ratings | null;
  member?: { averageRating: number | null; ratingCount: number } | null;
  released: boolean;
}) {
  if (!ratings) return null;
  const empty = released ? 'No score yet' : 'After release';
  const rt = ratings.rottenTomatoes;
  return (
    <section className="mt-6 max-w-3xl" aria-labelledby="ratings-web">
      <h2 id="ratings-web" className="sr-only">
        Ratings around the web
      </h2>
      <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
        <Tile
          site="IMDb"
          href={ratings.imdbUrl}
          empty={empty}
          score={
            ratings.imdbRating != null ? (
              <>
                {ratings.imdbRating.toFixed(1)}
                <span className="ml-0.5 font-sans text-sm font-normal text-zinc-500">/10</span>
              </>
            ) : null
          }
          detail={ratings.imdbVotes ? `${compact.format(ratings.imdbVotes)} votes` : null}
        />
        <Tile
          site="Rotten Tomatoes"
          href={ratings.rottenTomatoesUrl}
          empty={empty}
          score={rt != null ? `${rt}%` : null}
          detail={rt != null ? (rt >= 60 ? 'Tomatometer · fresh' : 'Tomatometer · rotten') : null}
        />
        <Tile
          site="Metacritic"
          href={ratings.metacriticUrl}
          empty={empty}
          score={
            ratings.metascore != null ? (
              <span className={`inline-block rounded-md px-1.5 py-0.5 text-[24px] ${metaTone(ratings.metascore)}`}>
                {ratings.metascore}
              </span>
            ) : null
          }
          detail="Metascore"
        />
        <Tile
          site="TMDB"
          href={ratings.tmdbUrl}
          empty={empty}
          score={
            ratings.tmdbRating != null ? (
              <>
                {ratings.tmdbRating.toFixed(1)}
                <span className="ml-0.5 font-sans text-sm font-normal text-zinc-500">/10</span>
              </>
            ) : null
          }
          detail={ratings.tmdbVotes ? `${compact.format(ratings.tmdbVotes)} votes` : null}
        />
        <Tile
          site="DailyCiney"
          empty="Be the first"
          score={
            member && member.averageRating != null && member.ratingCount > 0 ? (
              <>
                {member.averageRating.toFixed(1)}
                <span className="ml-0.5 text-lg text-amber-400">★</span>
              </>
            ) : null
          }
          detail={member ? `${member.ratingCount} ${member.ratingCount === 1 ? 'member rating' : 'member ratings'}` : null}
        />
        <Tile site="Letterboxd" href={ratings.letterboxdUrl} empty="Open reviews" />
      </div>
      <p className="mt-2 text-[11px] text-zinc-500">
        Scores from IMDb, Wikidata, OMDb and TMDB{ratings.updatedAt ? `, updated ${timeAgo(ratings.updatedAt)}` : ''}. Tiles open the
        film on each site.
      </p>
    </section>
  );
}
