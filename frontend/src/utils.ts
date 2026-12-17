import type { ReleaseBucket, ReleaseType } from './types';

export function countryFlag(code?: string | null): string {
  if (!code || code.length !== 2 || code.toUpperCase() === 'WW') {
    return '🌐';
  }
  const upper = code.toUpperCase();
  const points = [...upper].map((c) => 0x1f1e6 - 65 + c.charCodeAt(0));
  return String.fromCodePoint(...points);
}

export function formatReleaseDate(iso?: string | null): string {
  if (!iso) return 'TBA';
  const [y, m, d] = iso.split('-').map(Number);
  if (!y || !m || !d) return iso;
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.toLocaleDateString('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    timeZone: 'UTC',
  });
}

export function formatShortDay(iso: string): { weekday: string; dayNum: string; month: string } {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return {
    weekday: dt.toLocaleDateString('en-US', { weekday: 'short', timeZone: 'UTC' }),
    dayNum: String(d),
    month: dt.toLocaleDateString('en-US', { month: 'short', timeZone: 'UTC' }),
  };
}

export function bucketMeta(bucket: ReleaseBucket): {
  label: string;
  badgeClass: string;
  dotClass: string;
} {
  switch (bucket) {
    case 'RELEASING_TODAY':
      return {
        label: 'Opening today',
        badgeClass: 'bg-amber-500/20 text-amber-300 border-amber-400/40',
        dotClass: 'bg-amber-400 animate-pulse',
      };
    case 'IN_THEATRES':
      return {
        label: 'Now showing',
        badgeClass: 'bg-emerald-500/15 text-emerald-300 border-emerald-400/35',
        dotClass: 'bg-emerald-400',
      };
    case 'UPCOMING':
      return {
        label: 'Coming soon',
        badgeClass: 'bg-sky-500/15 text-sky-300 border-sky-400/35',
        dotClass: 'bg-sky-400',
      };
    default:
      return {
        label: 'Earlier release',
        badgeClass: 'bg-zinc-700/40 text-zinc-300 border-zinc-600/50',
        dotClass: 'bg-zinc-400',
      };
  }
}

export function releaseTypeLabel(type: ReleaseType): string {
  switch (type) {
    case 'THEATRICAL':
      return 'Wide release';
    case 'THEATRICAL_LIMITED':
      return 'Limited release';
    case 'PREMIERE':
      return 'Premiere';
    case 'FESTIVAL':
      return 'Festival';
    case 'RE_RELEASE':
      return 'Re-release';
    default:
      return type;
  }
}

export function sourceLabel(source: string): string {
  switch (source) {
    case 'TMDB_GLOBAL':
      return 'TMDB Global';
    case 'WIKIDATA_LIVE':
      return 'Wikidata Live';
    case 'WIKIPEDIA_GLOBAL':
      return 'Live World Feed';
    case 'USER_SUBMITTED':
      return 'Community';
    default:
      return 'Global Catalog';
  }
}

const POSTER_PALETTES = [
  'from-amber-950 via-stone-900 to-zinc-950',
  'from-emerald-950 via-zinc-900 to-slate-950',
  'from-rose-950 via-zinc-900 to-neutral-950',
  'from-sky-950 via-slate-900 to-zinc-950',
  'from-teal-950 via-zinc-900 to-stone-950',
  'from-orange-950 via-neutral-900 to-zinc-950',
];

export function posterGradient(seed: number | string): string {
  const num = typeof seed === 'number' ? seed : seed.length;
  return POSTER_PALETTES[Math.abs(num) % POSTER_PALETTES.length];
}

/* ---------- dates ---------- */

/** Adds days to an ISO date (YYYY-MM-DD) without timezone drift. */
export function addDays(iso: string, days: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return dt.toISOString().slice(0, 10);
}

export function daysBetween(fromIso: string, toIso: string): number {
  const [y1, m1, d1] = fromIso.split('-').map(Number);
  const [y2, m2, d2] = toIso.split('-').map(Number);
  return Math.round((Date.UTC(y2, m2 - 1, d2) - Date.UTC(y1, m1 - 1, d1)) / 86_400_000);
}

const MONTHS_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const MONTHS_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
const WEEKDAYS_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const WEEKDAYS_LONG = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/** "Fri 18 Dec 2026" */
export function fullDayLabel(iso: string): string {
  const p = dayParts(iso);
  return `${p.weekday} ${p.day} ${p.month} ${p.year}`;
}

export function dayParts(iso: string): {
  weekday: string;
  weekdayLong: string;
  day: string;
  month: string;
  monthLong: string;
  year: number;
} {
  const [y, m, d] = iso.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  return {
    weekday: WEEKDAYS_SHORT[dow],
    weekdayLong: WEEKDAYS_LONG[dow],
    day: String(d),
    month: MONTHS_SHORT[m - 1],
    monthLong: MONTHS_LONG[m - 1],
    year: y,
  };
}

/** "Today", "Tomorrow", "Yesterday" or null */
export function relativeDayName(iso: string, todayIso: string): string | null {
  const diff = daysBetween(todayIso, iso);
  if (diff === 0) return 'Today';
  if (diff === 1) return 'Tomorrow';
  if (diff === -1) return 'Yesterday';
  return null;
}

/** Short, human release label used under posters: "Opens Fri 18 Dec", "Out since 11 Dec", "Opens today". */
export function releaseLabel(iso: string | null | undefined, todayIso: string): string {
  if (!iso) return 'Date to be announced';
  const diff = daysBetween(todayIso, iso);
  const p = dayParts(iso);
  if (diff === 0) return 'Opens today';
  if (diff === 1) return 'Opens tomorrow';
  if (diff > 1 && diff < 7) return `Opens ${p.weekday} ${p.day} ${p.month}`;
  if (diff >= 7) return `Opens ${p.day} ${p.month}${p.year !== Number(todayIso.slice(0, 4)) ? ` ${p.year}` : ''}`;
  if (diff === -1) return 'Opened yesterday';
  return `Out since ${p.day} ${p.month}`;
}

/* ---------- posters ---------- */

/**
 * Image URLs to try, best first. Wikimedia originals can be several MB, so a 500px thumbnail is tried
 * first and the original is the fallback (Wikimedia refuses thumbnails wider than the original).
 */
export function posterCandidates(url?: string | null): string[] {
  if (!url) return [];
  const clean = url.includes('upload.wikimedia.org') ? url.split('?')[0] : url;
  const m = clean.match(/^https:\/\/upload\.wikimedia\.org\/wikipedia\/([^/]+)\/(?!thumb\/)([0-9a-f])\/([0-9a-f]{2})\/([^/]+)$/);
  if (m) {
    const [, project, a, ab, file] = m;
    const ext = file.toLowerCase().endsWith('.svg') ? '.png' : '';
    const thumb = `https://upload.wikimedia.org/wikipedia/${project}/thumb/${a}/${ab}/${file}/500px-${file}${ext}`;
    return [thumb, clean];
  }
  return [clean];
}

/** "India", "India +2": the first country a film opens in, plus how many others. */
export function countryLabel(movie: { sampleCountries: { countryName: string }[]; countryCount: number }): string {
  const first = movie.sampleCountries[0]?.countryName;
  if (!first) return '';
  return movie.countryCount > 1 ? `${first} +${movie.countryCount - 1}` : first;
}

/** "just now", "5m", "3h", "2d", then a date. */
export function timeAgo(isoInstant: string): string {
  const then = new Date(isoInstant).getTime();
  const secs = Math.max(0, Math.round((Date.now() - then) / 1000));
  if (secs < 60) return 'just now';
  const mins = Math.round(secs / 60);
  if (mins < 60) return `${mins}m ago`;
  const hours = Math.round(mins / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.round(hours / 24);
  if (days < 7) return `${days}d ago`;
  return new Date(isoInstant).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function releaseYear(iso?: string | null): string {
  return iso ? iso.slice(0, 4) : '';
}

/** Adapts a compact film reference to what PosterImage needs. */
export function posterMovie(ref: { id: number; title: string; originalTitle?: string | null; posterUrl?: string | null; language?: string | null }) {
  return {
    id: ref.id,
    title: ref.title,
    originalTitle: ref.originalTitle ?? null,
    posterUrl: ref.posterUrl ?? null,
    originalLanguageName: ref.language ?? '',
    originalLanguage: '',
  };
}
