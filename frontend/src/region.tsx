import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { Globe } from 'lucide-react';
import { api } from './api';
import { useAuth } from './auth';
import type { FacetCount } from './types';

const STORAGE_KEY = 'dailyciney.region';
const WORLDWIDE = 'WORLD';

/** Time zones mapped to the country most people in them live in; good enough for a first guess. */
const TIME_ZONES: Record<string, string> = {
  'Asia/Calcutta': 'IN', 'Asia/Kolkata': 'IN', 'Asia/Karachi': 'PK', 'Asia/Dhaka': 'BD', 'Asia/Colombo': 'LK',
  'Asia/Kathmandu': 'NP', 'Asia/Tokyo': 'JP', 'Asia/Seoul': 'KR', 'Asia/Shanghai': 'CN', 'Asia/Hong_Kong': 'HK',
  'Asia/Taipei': 'TW', 'Asia/Manila': 'PH', 'Asia/Singapore': 'SG', 'Asia/Kuala_Lumpur': 'MY', 'Asia/Jakarta': 'ID',
  'Asia/Bangkok': 'TH', 'Asia/Ho_Chi_Minh': 'VN', 'Asia/Dubai': 'AE', 'Asia/Riyadh': 'SA', 'Asia/Tehran': 'IR',
  'Europe/London': 'GB', 'Europe/Dublin': 'IE', 'Europe/Paris': 'FR', 'Europe/Berlin': 'DE', 'Europe/Madrid': 'ES',
  'Europe/Rome': 'IT', 'Europe/Amsterdam': 'NL', 'Europe/Stockholm': 'SE', 'Europe/Warsaw': 'PL', 'Europe/Istanbul': 'TR',
  'Europe/Moscow': 'RU', 'Africa/Lagos': 'NG', 'Africa/Johannesburg': 'ZA', 'Africa/Cairo': 'EG', 'Africa/Nairobi': 'KE',
  'America/New_York': 'US', 'America/Chicago': 'US', 'America/Denver': 'US', 'America/Los_Angeles': 'US',
  'America/Phoenix': 'US', 'America/Toronto': 'CA', 'America/Vancouver': 'CA', 'America/Mexico_City': 'MX',
  'America/Sao_Paulo': 'BR', 'America/Argentina/Buenos_Aires': 'AR', 'America/Bogota': 'CO', 'America/Lima': 'PE',
  'America/Santiago': 'CL', 'Australia/Sydney': 'AU', 'Australia/Melbourne': 'AU', 'Australia/Perth': 'AU',
  'Pacific/Auckland': 'NZ',
};

/** Best guess at the visitor's country: time zone first, then the browser language ("en-IN" -> IN). */
export function detectRegion(): string {
  try {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
    if (tz && TIME_ZONES[tz]) return TIME_ZONES[tz];
  } catch {
    // older browsers
  }
  for (const lang of navigator.languages ?? [navigator.language]) {
    const m = /-([A-Z]{2})$/i.exec(lang ?? '');
    if (m) return m[1].toUpperCase();
  }
  return '';
}

const displayNames = (() => {
  try {
    return new Intl.DisplayNames(['en'], { type: 'region' });
  } catch {
    return null;
  }
})();

export function regionLabel(code: string): string {
  if (!code) return 'Worldwide';
  try {
    return displayNames?.of(code) ?? code;
  } catch {
    return code;
  }
}

function readStored(): string | null {
  try {
    const v = localStorage.getItem(STORAGE_KEY);
    if (v === WORLDWIDE) return '';
    return v && /^[A-Z]{2}$/.test(v) ? v : null;
  } catch {
    return null;
  }
}

const HOLLYWOOD_KEY = 'dailyciney.region.hollywood';

/**
 * Countries whose dates stand in for a country's own when DailyCiney has no date there: Hollywood (and British)
 * films usually open in other countries too, but their lists only give US/UK dates. Undefined when off.
 */
export function hollywoodFallback(country: string | undefined, on: boolean): string[] | undefined {
  if (!on || !country || country === 'US') return undefined;
  return ['US', 'GB'].filter((c) => c !== country);
}

interface RegionState {
  /** Two-letter country, or '' for worldwide. */
  region: string;
  regionName: string;
  /** What the browser suggests, even if the visitor picked something else. */
  detected: string;
  setRegion: (code: string) => void;
  /** Also show Hollywood and British films that have no date in the chosen country (on their US/UK date). */
  withHollywood: boolean;
  setWithHollywood: (on: boolean) => void;
}

const RegionContext = createContext<RegionState | null>(null);

export function RegionProvider({ children }: { children: ReactNode }) {
  const { me } = useAuth();
  const detected = useMemo(detectRegion, []);
  const [region, setRegionState] = useState<string>(() => readStored() ?? detected);
  const [withHollywood, setHollywoodState] = useState<boolean>(() => {
    try {
      return localStorage.getItem(HOLLYWOOD_KEY) !== '0';
    } catch {
      return true;
    }
  });
  const setWithHollywood = useCallback((on: boolean) => {
    setHollywoodState(on);
    try {
      localStorage.setItem(HOLLYWOOD_KEY, on ? '1' : '0');
    } catch {
      // private mode
    }
  }, []);

  // A signed-in member's saved region wins; if they have none yet, save the one in use.
  useEffect(() => {
    if (!me) return;
    if (me.region && /^[A-Z]{2}$/.test(me.region)) {
      setRegionState(me.region);
    } else if (region) {
      api.saveStreamingPrefs({ region }).catch(() => undefined);
    }
    // only when the signed-in member changes
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [me?.id]);

  const setRegion = useCallback(
    (code: string) => {
      const next = /^[A-Z]{2}$/.test(code) ? code : '';
      setRegionState(next);
      try {
        localStorage.setItem(STORAGE_KEY, next || WORLDWIDE);
      } catch {
        // private mode
      }
      if (me) api.saveStreamingPrefs({ region: next }).catch(() => undefined);
    },
    [me]
  );

  const value = useMemo(
    () => ({ region, regionName: regionLabel(region), detected, setRegion, withHollywood, setWithHollywood }),
    [region, detected, setRegion, withHollywood, setWithHollywood]
  );
  return <RegionContext.Provider value={value}>{children}</RegionContext.Provider>;
}

export function useRegion(): RegionState {
  const ctx = useContext(RegionContext);
  if (!ctx) throw new Error('useRegion outside RegionProvider');
  return ctx;
}

/** Compact country picker for the header: Worldwide plus every country with releases. */
export function RegionPicker({ countries, className = '' }: { countries: FacetCount[]; className?: string }) {
  const { region, detected, setRegion } = useRegion();
  const options = useMemo(() => {
    const list = countries.map((c) => ({ code: c.code, name: c.name || regionLabel(c.code) }));
    for (const extra of [region, detected]) {
      if (extra && !list.some((c) => c.code === extra)) list.push({ code: extra, name: regionLabel(extra) });
    }
    return list.sort((a, b) => a.name.localeCompare(b.name));
  }, [countries, region, detected]);

  return (
    // Display (hidden / inline-flex) comes from className so callers can show it per screen size.
    <label className={`relative items-center ${className}`}>
      <span className="sr-only">Region</span>
      <Globe className="pointer-events-none absolute left-2.5 h-4 w-4 text-zinc-400" aria-hidden="true" />
      <select
        value={region}
        onChange={(e) => setRegion(e.target.value)}
        title="Show releases and streaming for this region"
        className="w-[8.5rem] cursor-pointer appearance-none truncate rounded-full bg-zinc-900 py-1.5 pr-3 pl-8 text-sm text-zinc-200 ring-1 ring-zinc-800 hover:bg-zinc-800 focus:ring-amber-400 focus:outline-none"
      >
        <option value="">Worldwide</option>
        {options.map((c) => (
          <option key={c.code} value={c.code}>
            {c.name}
          </option>
        ))}
      </select>
    </label>
  );
}
