import { useEffect, useState } from 'react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { go } from '../../router';
import type { ActivityItem } from '../../types';
import { ActivityLine } from './ActivityLine';

export function ActivityPage() {
  const { me } = useAuth();
  const [scope, setScope] = useState<'following' | 'everyone'>(me ? 'following' : 'everyone');
  const [items, setItems] = useState<ActivityItem[] | null>(null);
  const [page, setPage] = useState(0);
  const [last, setLast] = useState(true);

  // Signed-in members start on their friends' feed; guests see everyone.
  useEffect(() => {
    setScope(me ? 'following' : 'everyone');
  }, [me?.id]);

  useEffect(() => {
    setItems(null);
    api
      .activity(scope, 0)
      .then((r) => {
        setItems(r.content);
        setPage(0);
        setLast(r.last);
      })
      .catch(() => setItems([]));
  }, [scope, me?.id]);

  function more() {
    api.activity(scope, page + 1).then((r) => {
      setItems((prev) => [...(prev ?? []), ...r.content]);
      setPage(page + 1);
      setLast(r.last);
    });
  }

  return (
    <div className="mx-auto max-w-3xl pt-2">
      <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Activity</h1>
      <p className="mt-1 text-sm text-zinc-400">What members are watching, rating and reviewing.</p>
      {me && (
        <div className="mt-4 flex gap-1" role="tablist" aria-label="Whose activity">
          {(['following', 'everyone'] as const).map((s) => (
            <button
              key={s}
              type="button"
              role="tab"
              aria-selected={scope === s}
              onClick={() => setScope(s)}
              className={`rounded-full px-3.5 py-1.5 text-sm ${scope === s ? 'bg-zinc-100 font-medium text-zinc-950' : 'bg-zinc-900 text-zinc-300 hover:bg-zinc-800'}`}
            >
              {s === 'following' ? 'You and friends' : 'Everyone'}
            </button>
          ))}
        </div>
      )}

      {items === null ? (
        <div className="mt-6 space-y-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <div key={i} className="poster-loading h-16 rounded-lg" />
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="mt-8 rounded-xl border border-dashed border-zinc-800 px-6 py-12 text-center">
          <h2 className="font-display text-3xl font-bold text-zinc-100">Quiet in here</h2>
          <p className="mt-2 text-sm text-zinc-400">
            {scope === 'following' ? 'Follow members to see what they watch.' : 'Rate or review a film to get things going.'}
          </p>
          {scope === 'following' && (
            <button type="button" onClick={() => go('members')} className="mt-4 rounded-full bg-amber-400 px-4 py-2 text-sm font-semibold text-zinc-950">
              Find members
            </button>
          )}
        </div>
      ) : (
        <>
          <ul className="mt-4 divide-y divide-zinc-800">
            {items.map((a) => (
              <ActivityLine key={a.id} item={a} />
            ))}
          </ul>
          {!last && (
            <button type="button" onClick={more} className="mt-3 rounded-full bg-zinc-800 px-4 py-2 text-sm text-zinc-100 hover:bg-zinc-700">
              Older activity
            </button>
          )}
        </>
      )}
    </div>
  );
}
