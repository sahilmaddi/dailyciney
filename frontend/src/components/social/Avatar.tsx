import { useState } from 'react';
import type { UserRef } from '../../types';

const COLORS = ['#fe9647', '#7fd6a8', '#8fc0ff', '#f08fa8', '#f2cf62', '#6fd3d8', '#d7b48a'];

/** Profile photo from a connected sign-in account, or the initial on a colour picked from the username. */
export function Avatar({
  user,
  size = 32,
}: {
  user: Pick<UserRef, 'username' | 'displayName'> & { avatarUrl?: string | null };
  size?: number;
}) {
  const [failed, setFailed] = useState<string | null>(null);
  const photo = user.avatarUrl && failed !== user.avatarUrl ? user.avatarUrl : null;
  if (photo) {
    return (
      <img
        src={photo}
        alt=""
        width={size}
        height={size}
        loading="lazy"
        referrerPolicy="no-referrer"
        onError={() => setFailed(photo)}
        className="inline-block shrink-0 rounded-full bg-zinc-800 object-cover"
        style={{ width: size, height: size }}
      />
    );
  }
  let hash = 0;
  for (const ch of user.username) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
  const bg = COLORS[hash % COLORS.length];
  const initial = (user.displayName || user.username).trim().charAt(0).toUpperCase();
  return (
    <span
      aria-hidden="true"
      className="inline-flex shrink-0 items-center justify-center rounded-full font-display font-extrabold text-zinc-950"
      style={{ width: size, height: size, background: bg, fontSize: size * 0.5 }}
    >
      {initial}
    </span>
  );
}
