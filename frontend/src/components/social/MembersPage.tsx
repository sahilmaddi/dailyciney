import { useEffect, useState } from 'react';
import { Search } from 'lucide-react';
import { api } from '../../api';
import { useAuth } from '../../auth';
import { go, memberPath } from '../../router';
import type { Member } from '../../types';
import { Avatar } from './Avatar';

export function MembersPage() {
  const { me, requireAuth } = useAuth();
  const [q, setQ] = useState('');
  const [members, setMembers] = useState<Member[] | null>(null);

  useEffect(() => {
    const t = setTimeout(() => {
      api.members(q.trim()).then((r) => setMembers(r.content)).catch(() => setMembers([]));
    }, 200);
    return () => clearTimeout(t);
  }, [q, me?.id]);

  async function toggleFollow(m: Member) {
    if (!requireAuth('Sign in to follow members.')) return;
    await api.follow(m.user.username, !m.followedByMe);
    setMembers((ms) =>
      ms?.map((x) =>
        x.user.id === m.user.id ? { ...x, followedByMe: !m.followedByMe, followers: x.followers + (m.followedByMe ? -1 : 1) } : x
      ) ?? null
    );
  }

  return (
    <div className="mx-auto max-w-3xl pt-2">
      <h1 className="font-display text-[40px] leading-none font-extrabold text-zinc-50">Members</h1>
      <p className="mt-1 text-sm text-zinc-400">Follow people to see their ratings on film pages and their activity in your feed.</p>
      <label className="relative mt-4 block">
        <span className="sr-only">Search members</span>
        <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-zinc-500" />
        <input
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="Search by name or username"
          className="w-full rounded-lg border border-zinc-800 bg-zinc-900 py-2 pr-3 pl-9 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-amber-400 focus:outline-none"
        />
      </label>

      <ul className="mt-4 divide-y divide-zinc-800">
        {members === null && <li className="poster-loading h-16 rounded-lg" />}
        {members?.length === 0 && <li className="py-8 text-center text-sm text-zinc-400">No members found.</li>}
        {members?.map((m) => {
          const isMe = me?.id === m.user.id;
          return (
            <li key={m.user.id} className="flex items-center gap-4 py-3">
              <button type="button" onClick={() => go(memberPath(m.user.username))} className="flex min-w-0 flex-1 items-center gap-3 text-left">
                <Avatar user={m.user} size={44} />
                <span className="min-w-0">
                  <span className="block truncate font-semibold text-zinc-100">{m.user.displayName}</span>
                  <span className="text-sm text-zinc-500">
                    @{m.user.username} <span className="ml-2">{m.filmsWatched} {m.filmsWatched === 1 ? 'film' : 'films'}</span> <span className="ml-2">{m.reviews} {m.reviews === 1 ? 'review' : 'reviews'}</span>{' '}
                    <span className="ml-2">{m.followers} followers</span>
                  </span>
                </span>
              </button>
              {!isMe && (
                <button
                  type="button"
                  onClick={() => toggleFollow(m)}
                  aria-pressed={m.followedByMe}
                  className={`shrink-0 rounded-full px-4 py-1.5 text-sm font-medium ${
                    m.followedByMe ? 'bg-zinc-800 text-zinc-200 hover:bg-zinc-700' : 'bg-zinc-100 text-zinc-950 hover:bg-white'
                  }`}
                >
                  {m.followedByMe ? 'Following' : 'Follow'}
                </button>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
