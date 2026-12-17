import { useEffect, useState } from 'react';
import { Check, Plus, X } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import type { ListSummary, MovieRef } from '../../types';
import { ListEditor } from './ListEditor';

/** Adds one film to any of the member's lists, or starts a new list with it. */
export function AddToListModal({ movie, onClose }: { movie: MovieRef; onClose: () => void }) {
  const { me } = useAuth();
  const [lists, setLists] = useState<ListSummary[] | null>(null);
  const [added, setAdded] = useState<number[]>([]);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!me) return;
    api.memberLists(me.username).then(setLists).catch(() => setLists([]));
  }, [me]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && !creating && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [creating, onClose]);

  async function add(list: ListSummary) {
    setError(null);
    try {
      await api.addToList(list.id, movie.id);
      setAdded((a) => [...a, list.id]);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not add the film.');
    }
  }

  if (creating) {
    return <ListEditor initialFilms={[movie]} onClose={() => setCreating(false)} onSaved={() => onClose()} />;
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/75 backdrop-blur-sm sm:items-center sm:p-6" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Add to lists"
        onClick={(e) => e.stopPropagation()}
        className="relative w-full max-w-md rounded-t-2xl bg-zinc-900 p-5 shadow-2xl ring-1 ring-white/10 sm:rounded-2xl"
      >
        <button type="button" onClick={onClose} aria-label="Close" className="absolute top-3 right-3 flex h-8 w-8 items-center justify-center rounded-full text-zinc-400 hover:bg-zinc-800 hover:text-white">
          <X className="h-4 w-4" />
        </button>
        <h2 className="pr-8 font-display text-3xl font-extrabold text-zinc-50">Add to lists</h2>
        <p className="mt-1 truncate text-sm text-zinc-400">{movie.title}</p>

        <button
          type="button"
          onClick={() => setCreating(true)}
          className="mt-4 inline-flex w-full items-center gap-2 rounded-lg bg-zinc-800 px-3 py-2.5 text-sm font-medium text-zinc-100 hover:bg-zinc-700"
        >
          <Plus className="h-4 w-4" /> New list with this film
        </button>

        <ul className="mt-3 max-h-72 divide-y divide-zinc-800 overflow-y-auto">
          {lists === null && <li className="py-3 text-sm text-zinc-500">Loading your lists...</li>}
          {lists?.length === 0 && <li className="py-3 text-sm text-zinc-500">You haven't made any lists yet.</li>}
          {lists?.map((l) => {
            const done = added.includes(l.id);
            return (
              <li key={l.id} className="flex items-center justify-between gap-3 py-2.5">
                <span className="min-w-0">
                  <span className="block truncate text-sm font-medium text-zinc-100">{l.name}</span>
                  <span className="text-xs text-zinc-500">{l.filmCount} {l.filmCount === 1 ? 'film' : 'films'}</span>
                </span>
                <button
                  type="button"
                  disabled={done}
                  onClick={() => add(l)}
                  className={`inline-flex shrink-0 items-center gap-1 rounded-full px-3 py-1 text-sm ${
                    done ? 'text-emerald-300' : 'bg-zinc-800 text-zinc-100 hover:bg-zinc-700'
                  }`}
                >
                  {done ? <Check className="h-4 w-4" /> : <Plus className="h-4 w-4" />}
                  {done ? 'Added' : 'Add'}
                </button>
              </li>
            );
          })}
        </ul>
        {error && <p className="mt-2 text-sm text-rose-300">{error}</p>}
      </div>
    </div>
  );
}
