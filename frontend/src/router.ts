import { useEffect, useState } from 'react';

/**
 * Hash routes, e.g. #home, #calendar, #film/12, #review/5, #list/3, #member/maddi/diary.
 * Hash routing keeps the Vite dev server and the Spring backend free of extra routing config.
 */
export interface Route {
  view: string;
  param?: string;
  sub?: string;
}

export function parseRoute(hash = window.location.hash): Route {
  const [view = 'home', param, sub] = hash.replace(/^#\/?/, '').split('/').map(decodeURIComponent);
  return { view: view || 'home', param, sub };
}

export function go(path: string) {
  const next = `#${path}`;
  if (window.location.hash !== next) window.location.hash = path;
  window.scrollTo({ top: 0 });
}

export function useRoute(): Route {
  const [route, setRoute] = useState<Route>(() => parseRoute());
  useEffect(() => {
    const onHash = () => setRoute(parseRoute());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);
  return route;
}

export const filmPath = (id: number) => `film/${id}`;
export const memberPath = (username: string, tab?: string) => `member/${encodeURIComponent(username)}${tab ? `/${tab}` : ''}`;
