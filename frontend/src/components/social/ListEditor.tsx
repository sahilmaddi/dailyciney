import { useEffect, useState } from 'react';
import { ArrowDown, ArrowUp, Trash2, X } from 'lucide-react';
import { api } from '../../api';
import type { ListDetail, MovieRef } from '../../types';
import { posterMovie, releaseYear } from '../../utils';
import { PosterImage } from '../PosterImage';
import { FilmPicker } from './FilmPicker';

interface Row {
  movie: MovieRef;
  note: string;
}

/** Create or edit a list: name, description, ranked or not, and the films in order. */
export function ListEditor({
  existing,
  initialFilms = [],
  onClose,
  onSaved,
}: {
  existing?: ListDetail | null;
  initialFilms?: MovieRef[];
  onClose: () => void;
  onSaved: (list: ListDetail) => void;
}) {
  const [name, setName] = useState(existing?.name ?? '');
  const [description, setDescription] = useState(existing?.description ?? '');
  const [ranked, setRanked] = useState(existing?.ranked ?? false);
  const [rows, setRows] = useState<Row[]>(
    existing ? existing.items.map((i) => ({ movie: i.movie, note: i.note ?? '' })) : initialFilms.map((m) => ({ movie: m, note: '' }))
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && !busy && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [busy, onClose]);

  function move(i: number, dir: -1 | 1) {
    setRows((r) => {
      const next = [...r];
      const j = i + dir;
      if (j < 0 || j >= next.length) return r;
      [next[i], next[j]] = [next[j], next[i]];
      return next;
    });
  }

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const payload = {
      name,
      description: description.trim() || null,
      ranked,
      items: rows.map((r) => ({ movieId: r.movie.id, note: r.note.trim() || null })),
    };
    try {
      const saved = existing ? await api.updateList(existing.id, payload) : await api.createList(payload);
      onSaved(saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the list.');
      setBusy(false);
    }
  }

  const field =
    'w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none';

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 backdrop-blur-sm sm:items-center sm:p-6" onClick={onClose}>
      <form
        role="dialog"
        aria-modal="true"
        aria-label={existing ? 'Edit list' : 'New list'}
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
        <h2 className="font-display text-3xl font-extrabold text-zinc-50">{existing ? 'Edit list' : 'New list'}</h2>

        <div className="mt-4 space-y-3">
          <input required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} placeholder="List name" className={field} />
          <textarea
            rows={3}
            maxLength={2000}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="What's this list about? (optional)"
            className={field}
          />
          <label className="inline-flex items-center gap-2 text-sm text-zinc-300">
            <input type="checkbox" checked={ranked} onChange={(e) => setRanked(e.target.checked)} className="accent-amber-400" />
            Ranked list (show numbers)
          </label>
        </div>

        <div className="mt-5">
          <FilmPicker
            excludeIds={rows.map((r) => r.movie.id)}
            onPick={(m) => setRows((r) => [...r, { movie: m, note: '' }])}
          />
          {rows.length === 0 ? (
            <p className="mt-3 rounded-lg border border-dashed border-zinc-700 px-4 py-6 text-center text-sm text-zinc-500">
              Search above to add films.
            </p>
          ) : (
            <ol className="mt-3 divide-y divide-zinc-800 rounded-lg ring-1 ring-zinc-800">
              {rows.map((r, i) => (
                <li key={r.movie.id} className="flex items-center gap-3 px-3 py-2">
                  {ranked && <span className="w-6 text-right font-display text-xl font-bold text-zinc-400 tabular">{i + 1}</span>}
                  <PosterImage movie={posterMovie(r.movie)} size="sm" className="h-12 w-8 shrink-0 rounded" />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium text-zinc-100">
                      {r.movie.title} <span className="text-zinc-500">{releaseYear(r.movie.releaseDate)}</span>
                    </p>
                    <input
                      value={r.note}
                      maxLength={500}
                      onChange={(e) => setRows((rs) => rs.map((x, j) => (j === i ? { ...x, note: e.target.value } : x)))}
                      placeholder="Note (optional)"
                      className="mt-0.5 w-full bg-transparent text-xs text-zinc-300 placeholder:text-zinc-600 focus:outline-none"
                    />
                  </div>
                  <div className="flex shrink-0 items-center">
                    <button type="button" aria-label="Move up" onClick={() => move(i, -1)} disabled={i === 0} className="rounded p-1.5 text-zinc-400 hover:bg-zinc-800 hover:text-white disabled:opacity-30">
                      <ArrowUp className="h-4 w-4" />
                    </button>
                    <button type="button" aria-label="Move down" onClick={() => move(i, 1)} disabled={i === rows.length - 1} className="rounded p-1.5 text-zinc-400 hover:bg-zinc-800 hover:text-white disabled:opacity-30">
                      <ArrowDown className="h-4 w-4" />
                    </button>
                    <button type="button" aria-label={`Remove ${r.movie.title}`} onClick={() => setRows((rs) => rs.filter((_, j) => j !== i))} className="rounded p-1.5 text-zinc-400 hover:bg-zinc-800 hover:text-rose-300">
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                </li>
              ))}
            </ol>
          )}
        </div>

        {error && <p className="mt-3 rounded-lg bg-rose-500/10 px-3 py-2 text-sm text-rose-200">{error}</p>}

        <div className="mt-5 flex justify-end gap-2">
          <button type="button" onClick={onClose} className="rounded-full px-4 py-2 text-sm text-zinc-300 hover:bg-zinc-800">
            Cancel
          </button>
          <button type="submit" disabled={busy} className="rounded-full bg-amber-400 px-5 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300 disabled:opacity-60">
            {busy ? 'Saving...' : existing ? 'Save list' : 'Create list'}
          </button>
        </div>
      </form>
    </div>
  );
}
