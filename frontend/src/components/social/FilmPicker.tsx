import { useEffect, useRef, useState } from 'react';
import { Search } from 'lucide-react';
import { api } from '../../api';
import type { MovieRef } from '../../types';
import { posterMovie, releaseYear } from '../../utils';
import { PosterImage } from '../PosterImage';

/** Search box that suggests films from the catalogue. */
export function FilmPicker({
  onPick,
  placeholder = 'Search for a film to add',
  excludeIds = [],
  autoFocus = false,
}: {
  onPick: (movie: MovieRef) => void;
  placeholder?: string;
  excludeIds?: number[];
  autoFocus?: boolean;
}) {
  const [q, setQ] = useState('');
  const [results, setResults] = useState<MovieRef[]>([]);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const seq = useRef(0);

  useEffect(() => {
    const term = q.trim();
    if (term.length < 2) {
      setResults([]);
      return;
    }
    const mySeq = ++seq.current;
    const t = setTimeout(() => {
      api
        .listMovies({ q: term, size: 8, sort: 'popularity' })
        .then((res) => {
          if (mySeq !== seq.current) return;
          setResults(
            res.content.map((m) => ({
              id: m.id,
              title: m.title,
              originalTitle: m.originalTitle,
              posterUrl: m.posterUrl,
              releaseDate: m.primaryReleaseDate,
              language: m.originalLanguageName,
            }))
          );
          setActive(0);
          setOpen(true);
        })
        .catch(() => setResults([]));
    }, 200);
    return () => clearTimeout(t);
  }, [q]);

  const shown = results.filter((r) => !excludeIds.includes(r.id));

  function pick(m: MovieRef) {
    onPick(m);
    setQ('');
    setResults([]);
    setOpen(false);
  }

  return (
    <div className="relative">
      <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-zinc-500" />
      <input
        autoFocus={autoFocus}
        value={q}
        onChange={(e) => setQ(e.target.value)}
        onFocus={() => shown.length > 0 && setOpen(true)}
        onBlur={() => setTimeout(() => setOpen(false), 150)}
        onKeyDown={(e) => {
          if (!open || shown.length === 0) return;
          if (e.key === 'ArrowDown') {
            e.preventDefault();
            setActive((a) => Math.min(shown.length - 1, a + 1));
          } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            setActive((a) => Math.max(0, a - 1));
          } else if (e.key === 'Enter') {
            e.preventDefault();
            pick(shown[active]);
          }
        }}
        placeholder={placeholder}
        role="combobox"
        aria-expanded={open}
        aria-autocomplete="list"
        className="w-full rounded-lg border border-zinc-700 bg-zinc-950 py-2 pr-3 pl-9 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
      />
      {open && shown.length > 0 && (
        <ul role="listbox" className="absolute z-20 mt-1 max-h-80 w-full overflow-y-auto rounded-lg bg-zinc-800 p-1 shadow-xl ring-1 ring-white/10">
          {shown.map((m, i) => (
            <li key={m.id} role="option" aria-selected={i === active}>
              <button
                type="button"
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => pick(m)}
                onMouseEnter={() => setActive(i)}
                className={`flex w-full items-center gap-3 rounded-md px-2 py-1.5 text-left ${i === active ? 'bg-zinc-700' : ''}`}
              >
                <PosterImage movie={posterMovie(m)} size="sm" className="h-12 w-8 shrink-0 rounded" />
                <span className="min-w-0">
                  <span className="block truncate text-sm font-medium text-zinc-100">{m.title}</span>
                  <span className="text-xs text-zinc-400">
                    {releaseYear(m.releaseDate)} {m.language}
                  </span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
