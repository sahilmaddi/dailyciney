import { useEffect, useState } from 'react';
import { Plus } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { go } from '../../router';
import type { ListSummary } from '../../types';
import { ListCard } from './ListCard';
import { ListEditor } from './ListEditor';

export function ListsPage() {
  const { requireAuth } = useAuth();
  const [sort, setSort] = useState<'popular' | 'recent'>('popular');
  const [lists, setLists] = useState<ListSummary[] | null>(null);
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    setLists(null);
    api.lists(sort, 0, 48).then((r) => setLists(r.content)).catch(() => setLists([]));
  }, [sort]);

  return (
    <div className="pt-2">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Lists</h1>
          <p className="mt-1 text-sm text-zinc-400">Collections members put together: rankings, marathons, guilty pleasures.</p>
        </div>
        <button
          type="button"
          onClick={() => requireAuth('Sign in to make lists.') && setCreating(true)}
          className="inline-flex items-center gap-1.5 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950 hover:bg-amber-300"
        >
          <Plus className="h-4 w-4" /> New list
        </button>
      </div>
      <div className="mt-4 flex gap-1" role="tablist" aria-label="Sort lists">
        {(['popular', 'recent'] as const).map((s) => (
          <button
            key={s}
            type="button"
            role="tab"
            aria-selected={sort === s}
            onClick={() => setSort(s)}
            className={`rounded-full px-3.5 py-1.5 text-sm ${sort === s ? 'bg-zinc-100 font-medium text-zinc-950' : 'bg-zinc-900 text-zinc-300 hover:bg-zinc-800'}`}
          >
            {s === 'popular' ? 'Most liked' : 'Recently updated'}
          </button>
        ))}
      </div>

      {lists === null ? (
        <div className="mt-6 grid gap-6 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className="poster-loading h-40 rounded-lg" />
          ))}
        </div>
      ) : lists.length === 0 ? (
        <div className="mt-8 rounded-xl border border-dashed border-zinc-800 px-6 py-14 text-center">
          <h2 className="font-display text-3xl font-bold text-zinc-100">No lists yet</h2>
          <p className="mt-2 text-sm text-zinc-400">Start one: your top ten of the year, a director marathon, films to watch with family.</p>
        </div>
      ) : (
        <div className="mt-6 grid gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {lists.map((l) => (
            <ListCard key={l.id} list={l} />
          ))}
        </div>
      )}

      {creating && (
        <ListEditor
          onClose={() => setCreating(false)}
          onSaved={(saved) => {
            setCreating(false);
            go(`list/${saved.id}`);
          }}
        />
      )}
    </div>
  );
}
