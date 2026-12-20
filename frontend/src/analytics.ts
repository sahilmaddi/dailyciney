/**
 * Google Analytics (GA4) for the live site: how many people visit, which pages they open, and where they came from.
 *
 * The site uses hash routes (#film/12), which GA can't tell apart on its own, so every route change is sent
 * as a page view with the route as its path (#film/12 -> /film/12) and the section as its title ("Film").
 * GA's own history-based page views are switched off in the GA stream settings, so nothing is counted twice.
 *
 * Nothing is sent from localhost or the Vite dev server, only from the live domains below.
 */
const MEASUREMENT_ID = 'G-ZF6JL4FY8Z';
const LIVE_HOSTS = ['dailyciney.dpdns.org', 'dailyciney.online', 'dailyciney.onrender.com'];

declare global {
  interface Window {
    dataLayer: unknown[];
    gtag: (...args: unknown[]) => void;
  }
}

let started = false;
let lastSent = '';

function isLiveSite(): boolean {
  const host = window.location.hostname;
  return import.meta.env.PROD && LIVE_HOSTS.some((live) => host === live || host.endsWith(`.${live}`));
}

function currentRoute(): string {
  return window.location.hash.replace(/^#\/?/, '') || 'home';
}

/** The route as a path. Only campaign tags (utm_*) are kept from the query, so links like ?utm_source=linkedin still count. */
function pageLocation(route: string): string {
  const campaign = new URLSearchParams();
  new URLSearchParams(window.location.search).forEach((value, key) => {
    if (key.startsWith('utm_')) campaign.append(key, value);
  });
  const query = campaign.toString();
  return `${window.location.origin}/${route}${query ? `?${query}` : ''}`;
}

/** "film/12" -> "Film", "member/maddi/diary" -> "Member": GA's Pages report then groups visits by section. */
function pageTitle(route: string): string {
  const view = route.split('/')[0];
  return view.charAt(0).toUpperCase() + view.slice(1);
}

function sendPageView() {
  const route = currentRoute();
  const location = pageLocation(route);
  if (location === lastSent) return;
  lastSent = location;
  window.gtag('event', 'page_view', { page_location: location, page_title: pageTitle(route) });
}

export function initAnalytics() {
  if (started || !isLiveSite()) return;
  started = true;

  window.dataLayer = window.dataLayer || [];
  window.gtag = function gtag() {
    // gtag.js reads the arguments object itself, not an array copy of it.
    // eslint-disable-next-line prefer-rest-params
    window.dataLayer.push(arguments);
  };
  window.gtag('js', new Date());
  window.gtag('config', MEASUREMENT_ID, { send_page_view: false });

  const script = document.createElement('script');
  script.async = true;
  script.src = `https://www.googletagmanager.com/gtag/js?id=${MEASUREMENT_ID}`;
  document.head.appendChild(script);

  sendPageView();
  window.addEventListener('hashchange', sendPageView);
}
