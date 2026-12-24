import type {
  ActivityItem,
  Comment,
  Entry,
  FilmAction,
  FilmSocial,
  LanguageOption,
  Library,
  ListDetail,
  ListPayload,
  ListSummary,
  LogPayload,
  Me,
  OAuthProviderId,
  OAuthProviderInfo,
  PhoneConfig,
  PhoneStartResult,
  PhoneVerifyResult,
  StreamingProviders,
  StreamingRecommendations,
  Member,
  Profile,
  UserFilm,
  UserRef,
  AgendaDay,
  CalendarDay,
  CreateMoviePayload,
  GlobalStats,
  MovieDetail,
  MovieSummary,
  PagedResponse,
  ReleaseBucket,
  ReleaseType,
  SettingsDto,
  SyncState,
  AppNotifications,
  FilmChange,
  CalendarLink,
  Trailer,
  ComingToStreaming,
  AdminAccess,
  LeavingSoon,
  StreamingCatalog,
  TitleKind,
  TitleRatingsResponse,
  Tickets,
  OnStreaming,
} from './types';

export interface MovieQueryParams {
  ids?: number[];
  bucket?: ReleaseBucket | '';
  date?: string;
  country?: string;
  /** Countries whose dates count for films with no date in `country` (e.g. US and UK for Hollywood films). */
  fallback?: string[];
  continent?: string;
  language?: string;
  releaseType?: ReleaseType | '';
  q?: string;
  hasPoster?: boolean;
  sort?: string;
  page?: number;
  size?: number;
}

export interface AgendaQueryParams {
  start: string;
  end: string;
  ids?: number[];
  country?: string;
  fallback?: string[];
  continent?: string;
  language?: string;
  q?: string;
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  let res: Response;
  try {
    res = await fetch(url, {
      ...init,
      // Spread init first so custom headers are merged instead of replacing the JSON content type.
      headers: {
        ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
        ...(init?.headers ?? {}),
      },
    });
  } catch {
    throw new Error('Cannot reach the DailyCiney backend. Is it running on http://localhost:8080?');
  }
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    try {
      const body = await res.json();
      if (body?.message) msg = body.message;
    } catch {
      // Not JSON: Vite's dev proxy answers with an empty 5xx when the Java backend is down.
      if (res.status >= 500) {
        msg = 'The Java backend is not responding. Start it with .\\gradlew.bat bootRun in the backend folder.';
      }
    }
    throw new Error(msg);
  }
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

const json = (method: string, body?: unknown): RequestInit => ({
  method,
  body: body === undefined ? undefined : JSON.stringify(body),
});
const enc = encodeURIComponent;

export const api = {
  /** The services streaming these films (TMDB ids) in a region. */
  onStreaming(region: string, tmdbIds: number[]): Promise<OnStreaming> {
    return request<OnStreaming>(`/api/streaming/on?region=${enc(region)}&ids=${tmdbIds.join(',')}`);
  },
  /** Whether this site has a ticket site to list. */
  ticketsConfig(): Promise<{ enabled: boolean }> {
    return request<{ enabled: boolean }>('/api/tickets/config');
  },
  /** Shows on sale. forFilm: an older list will do. */
  tickets(forFilm = false): Promise<Tickets> {
    return request<Tickets>(`/api/tickets${forFilm ? '?film=true' : ''}`);
  },

  listMovies(params: MovieQueryParams): Promise<PagedResponse<MovieSummary>> {
    const qs = new URLSearchParams();
    if (params.ids && params.ids.length > 0) qs.set('ids', params.ids.join(','));
    if (params.bucket) qs.set('bucket', params.bucket);
    if (params.date) qs.set('date', params.date);
    if (params.country) qs.set('country', params.country);
    if (params.country && params.fallback?.length) qs.set('fallback', params.fallback.join(','));
    if (params.continent) qs.set('continent', params.continent);
    if (params.language) qs.set('language', params.language);
    if (params.releaseType) qs.set('releaseType', params.releaseType);
    if (params.q) qs.set('q', params.q);
    if (params.hasPoster) qs.set('hasPoster', 'true');
    if (params.sort) qs.set('sort', params.sort);
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(params.size ?? 24));
    return request<PagedResponse<MovieSummary>>(`/api/movies?${qs.toString()}`);
  },

  getMovie(id: number): Promise<MovieDetail> {
    return request<MovieDetail>(`/api/movies/${id}`);
  },

  /** Marks a film as postponed (its date was dropped), or takes the mark off. Needs a signed-in member. */
  setPostponed(id: number, postponed: boolean): Promise<MovieDetail> {
    return request<MovieDetail>(`/api/movies/${id}/postponed`, json('PUT', { postponed }));
  },

  getStats(): Promise<GlobalStats> {
    return request<GlobalStats>('/api/movies/stats');
  },

  getAgenda(params: AgendaQueryParams): Promise<AgendaDay[]> {
    const qs = new URLSearchParams({ start: params.start, end: params.end });
    if (params.ids && params.ids.length > 0) qs.set('ids', params.ids.join(','));
    if (params.country) qs.set('country', params.country);
    if (params.country && params.fallback?.length) qs.set('fallback', params.fallback.join(','));
    if (params.continent) qs.set('continent', params.continent);
    if (params.language) qs.set('language', params.language);
    if (params.q) qs.set('q', params.q);
    return request<AgendaDay[]>(`/api/movies/agenda?${qs.toString()}`);
  },

  getCalendar(start: string, end: string): Promise<CalendarDay[]> {
    const qs = new URLSearchParams({ start, end });
    return request<CalendarDay[]>(`/api/movies/calendar?${qs.toString()}`);
  },

  createMovie(payload: CreateMoviePayload): Promise<MovieDetail> {
    return request<MovieDetail>('/api/movies', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getSyncStatus(): Promise<SyncState> {
    return request<SyncState>('/api/sync/status');
  },

  triggerTmdbSync(): Promise<{ started: boolean; message: string }> {
    return request('/api/sync/tmdb', { method: 'POST' });
  },

  triggerWikidataSync(): Promise<{ started: boolean; message: string }> {
    return request('/api/sync/wikidata', { method: 'POST' });
  },

  triggerWikipediaSync(): Promise<{ started: boolean; message: string }> {
    return request('/api/sync/wikipedia', { method: 'POST' });
  },

  /** Original languages of films released in one country, biggest first. */
  languagesFor(country: string): Promise<LanguageOption[]> {
    return request<LanguageOption[]>(`/api/movies/languages?country=${encodeURIComponent(country)}`);
  },

  streamingProviders(region: string): Promise<StreamingProviders> {
    return request<StreamingProviders>(`/api/streaming/providers?region=${encodeURIComponent(region)}`);
  },

  streamingRecommendations(region: string, providers: number[], refresh = false): Promise<StreamingRecommendations> {
    const qs = new URLSearchParams({ region });
    if (providers.length) qs.set('providers', providers.join(','));
    if (refresh) qs.set('refresh', 'true');
    return request<StreamingRecommendations>(`/api/streaming/recommendations?${qs.toString()}`);
  },

  /** Films coming to streaming in a region soon, and those that just arrived. */
  comingToStreaming(region: string, providers: number[]): Promise<ComingToStreaming> {
    const qs = new URLSearchParams({ region });
    if (providers.length) qs.set('providers', providers.join(','));
    return request<ComingToStreaming>(`/api/streaming/coming?${qs.toString()}`);
  },

  /** One page of everything on streaming in a region. providers: TMDB service ids (empty = every service). */
  streamingCatalog(params: {
    region: string;
    kind: 'all' | TitleKind;
    providers: number[];
    lang?: string;
    sort: 'popular' | 'rating' | 'newest';
    page: number;
  }): Promise<StreamingCatalog> {
    const qs = new URLSearchParams({ region: params.region, kind: params.kind, sort: params.sort, page: String(params.page) });
    if (params.providers.length) qs.set('providers', params.providers.join(','));
    if (params.lang) qs.set('lang', params.lang);
    return request<StreamingCatalog>(`/api/streaming/catalog?${qs.toString()}`);
  },

  /** IMDb and Rotten Tomatoes ratings by reference (movie:123, tv:456 or an IMDb id). */
  streamingRatings(refs: string[]): Promise<TitleRatingsResponse> {
    return request<TitleRatingsResponse>(`/api/streaming/ratings?refs=${encodeURIComponent(refs.join(','))}`);
  },

  /** What's leaving streaming services in a region soon. */
  streamingLeaving(region: string): Promise<LeavingSoon> {
    return request<LeavingSoon>(`/api/streaming/leaving?region=${encodeURIComponent(region)}`);
  },

  notifications(limit = 30): Promise<AppNotifications> {
    return request<AppNotifications>(`/api/me/notifications?limit=${limit}`);
  },

  unreadNotifications(): Promise<{ unread: number }> {
    return request<{ unread: number }>('/api/me/notifications/unread');
  },

  /** Marks one alert read, or all of them. */
  markNotificationsRead(id?: number): Promise<{ unread: number }> {
    return request<{ unread: number }>(`/api/me/notifications/read${id ? `?id=${id}` : ''}`, json('POST'));
  },

  calendarLink(reset = false): Promise<CalendarLink> {
    return request<CalendarLink>(`/api/me/calendar/link${reset ? '?reset=true' : ''}`, json('POST'));
  },

  trailer(movieId: number): Promise<Trailer> {
    return request<Trailer>(`/api/movies/${movieId}/trailer`);
  },

  filmHistory(movieId: number): Promise<FilmChange[]> {
    return request<FilmChange[]>(`/api/movies/${movieId}/history`);
  },

  /** Undoes a member's change; returns the film's history afterwards. */
  undoChange(changeId: number): Promise<FilmChange[]> {
    return request<FilmChange[]>(`/api/history/${changeId}/undo`, json('POST'));
  },

  /** Saves the signed-in member's region and/or streaming services. */
  saveStreamingPrefs(prefs: { region?: string; providers?: number[] }): Promise<Me> {
    return request<Me>('/api/me/streaming', json('PUT', prefs));
  },

  /** Re-reads IMDb, Rotten Tomatoes, Metacritic and TMDB ratings for every film. */
  refreshRatings(): Promise<{ started: boolean; message: string }> {
    return request('/api/sync/ratings', { method: 'POST' });
  },

  /** Whether this visitor may change Data sources, and who the admins are. */
  adminAccess(): Promise<AdminAccess> {
    return request<AdminAccess>('/api/admin/access');
  },

  setAdmins(usernames: string[]): Promise<AdminAccess> {
    return request<AdminAccess>('/api/admin/admins', { method: 'PUT', body: JSON.stringify({ usernames }) });
  },

  getSettings(): Promise<SettingsDto> {
    return request<SettingsDto>('/api/settings');
  },

  /* ---------- accounts ---------- */

  me(): Promise<Me | undefined> {
    return request<Me | undefined>('/api/auth/me');
  },
  signUp(username: string, displayName: string, password: string): Promise<Me> {
    return request<Me>('/api/auth/signup', json('POST', { username, displayName, password }));
  },
  signIn(username: string, password: string): Promise<Me> {
    return request<Me>('/api/auth/login', json('POST', { username, password }));
  },
  signOut(): Promise<void> {
    return request<void>('/api/auth/logout', json('POST'));
  },
  updateProfile(payload: {
    displayName?: string;
    bio?: string;
    favoriteMovieIds?: number[];
    username?: string;
    removeAvatar?: boolean;
  }): Promise<Me> {
    return request<Me>('/api/me/profile', json('PUT', payload));
  },
  /** Leave currentPassword empty when the account has no password yet. */
  changePassword(currentPassword: string | undefined, newPassword: string): Promise<void> {
    return request<void>('/api/me/password', json('PUT', { currentPassword: currentPassword || undefined, newPassword }));
  },
  /** Deletes the account and everything in it. password is needed only when the account has one. */
  deleteAccount(username: string, password?: string): Promise<void> {
    return request<void>('/api/me', json('DELETE', { username, password: password || undefined }));
  },
  phoneConfig(): Promise<PhoneConfig> {
    return request<PhoneConfig>('/api/auth/phone');
  },
  phoneStart(phone: string): Promise<PhoneStartResult> {
    return request<PhoneStartResult>('/api/auth/phone/start', json('POST', { phone }));
  },
  phoneVerify(phone: string, code: string): Promise<PhoneVerifyResult> {
    return request<PhoneVerifyResult>('/api/auth/phone/verify', json('POST', { phone, code }));
  },
  phoneFinish(ticket: string, name: string): Promise<Me> {
    return request<Me>('/api/auth/phone/finish', json('POST', { ticket, name }));
  },
  providers(): Promise<OAuthProviderInfo[]> {
    return request<OAuthProviderInfo[]>('/api/auth/providers');
  },
  /** A page address (not a fetch): opening it sends the browser to the provider. */
  oauthUrl(provider: OAuthProviderId, mode: 'login' | 'link', returnTo: string): string {
    const qs = new URLSearchParams({ mode, returnTo: returnTo.replace(/^#\/?/, '') });
    return `/api/auth/oauth/${provider}?${qs.toString()}`;
  },
  disconnect(provider: OAuthProviderId): Promise<Me> {
    return request<Me>(`/api/me/connections/${provider}`, json('DELETE'));
  },
  library(): Promise<Library> {
    return request<Library>('/api/me/library');
  },
  importWatchlist(movieIds: number[]): Promise<Library> {
    return request<Library>('/api/me/library/import-watchlist', json('POST', { movieIds }));
  },

  /* ---------- film social ---------- */

  filmSocial(movieId: number): Promise<FilmSocial> {
    return request<FilmSocial>(`/api/movies/${movieId}/social`);
  },
  updateFilm(movieId: number, action: FilmAction): Promise<FilmSocial> {
    return request<FilmSocial>(`/api/movies/${movieId}/me`, json('PUT', action));
  },
  logFilm(movieId: number, payload: LogPayload): Promise<Entry> {
    return request<Entry>(`/api/movies/${movieId}/log`, json('POST', payload));
  },
  movieReviews(movieId: number, sort: 'popular' | 'recent', page = 0, size = 10): Promise<PagedResponse<Entry>> {
    return request<PagedResponse<Entry>>(`/api/movies/${movieId}/reviews?sort=${sort}&page=${page}&size=${size}`);
  },
  movieLists(movieId: number): Promise<ListSummary[]> {
    return request<ListSummary[]>(`/api/movies/${movieId}/lists`);
  },

  /* ---------- reviews ---------- */

  popularReviews(days = 7, size = 6): Promise<PagedResponse<Entry>> {
    return request<PagedResponse<Entry>>(`/api/reviews/popular?days=${days}&size=${size}`);
  },
  recentReviews(page = 0, size = 12): Promise<PagedResponse<Entry>> {
    return request<PagedResponse<Entry>>(`/api/reviews/recent?page=${page}&size=${size}`);
  },
  entry(id: number): Promise<Entry> {
    return request<Entry>(`/api/reviews/${id}`);
  },
  updateEntry(id: number, payload: LogPayload): Promise<Entry> {
    return request<Entry>(`/api/reviews/${id}`, json('PUT', payload));
  },
  deleteEntry(id: number): Promise<void> {
    return request<void>(`/api/reviews/${id}`, json('DELETE'));
  },
  likeEntry(id: number, like: boolean): Promise<Entry> {
    return request<Entry>(`/api/reviews/${id}/like`, json(like ? 'POST' : 'DELETE'));
  },
  comments(entryId: number): Promise<Comment[]> {
    return request<Comment[]>(`/api/reviews/${entryId}/comments`);
  },
  addComment(entryId: number, text: string): Promise<Comment> {
    return request<Comment>(`/api/reviews/${entryId}/comments`, json('POST', { text }));
  },
  deleteComment(id: number): Promise<void> {
    return request<void>(`/api/comments/${id}`, json('DELETE'));
  },

  /* ---------- lists ---------- */

  lists(sort: 'popular' | 'recent', page = 0, size = 24): Promise<PagedResponse<ListSummary>> {
    return request<PagedResponse<ListSummary>>(`/api/lists?sort=${sort}&page=${page}&size=${size}`);
  },
  list(id: number): Promise<ListDetail> {
    return request<ListDetail>(`/api/lists/${id}`);
  },
  createList(payload: ListPayload): Promise<ListDetail> {
    return request<ListDetail>('/api/lists', json('POST', payload));
  },
  updateList(id: number, payload: ListPayload): Promise<ListDetail> {
    return request<ListDetail>(`/api/lists/${id}`, json('PUT', payload));
  },
  deleteList(id: number): Promise<void> {
    return request<void>(`/api/lists/${id}`, json('DELETE'));
  },
  addToList(id: number, movieId: number): Promise<ListDetail> {
    return request<ListDetail>(`/api/lists/${id}/films`, json('POST', { movieId }));
  },
  removeFromList(id: number, movieId: number): Promise<ListDetail> {
    return request<ListDetail>(`/api/lists/${id}/films/${movieId}`, json('DELETE'));
  },
  likeList(id: number, like: boolean): Promise<ListDetail> {
    return request<ListDetail>(`/api/lists/${id}/like`, json(like ? 'POST' : 'DELETE'));
  },

  /* ---------- members & activity ---------- */

  activity(scope: 'following' | 'everyone', page = 0, size = 30): Promise<PagedResponse<ActivityItem>> {
    return request<PagedResponse<ActivityItem>>(`/api/activity?scope=${scope}&page=${page}&size=${size}`);
  },
  members(q: string, page = 0, size = 30): Promise<PagedResponse<Member>> {
    return request<PagedResponse<Member>>(`/api/members?q=${enc(q)}&page=${page}&size=${size}`);
  },
  profile(username: string): Promise<Profile> {
    return request<Profile>(`/api/members/${enc(username)}`);
  },
  follow(username: string, follow: boolean): Promise<Profile> {
    return request<Profile>(`/api/members/${enc(username)}/follow`, json(follow ? 'POST' : 'DELETE'));
  },
  following(username: string): Promise<UserRef[]> {
    return request<UserRef[]>(`/api/members/${enc(username)}/following`);
  },
  followers(username: string): Promise<UserRef[]> {
    return request<UserRef[]>(`/api/members/${enc(username)}/followers`);
  },
  diary(username: string, page = 0, size = 50): Promise<PagedResponse<Entry>> {
    return request<PagedResponse<Entry>>(`/api/members/${enc(username)}/diary?page=${page}&size=${size}`);
  },
  memberReviews(username: string, page = 0, size = 20): Promise<PagedResponse<Entry>> {
    return request<PagedResponse<Entry>>(`/api/members/${enc(username)}/reviews?page=${page}&size=${size}`);
  },
  memberFilms(username: string, filter: 'watched' | 'liked' | 'watchlist', page = 0, size = 60): Promise<PagedResponse<UserFilm>> {
    return request<PagedResponse<UserFilm>>(`/api/members/${enc(username)}/films?filter=${filter}&page=${page}&size=${size}`);
  },
  memberLists(username: string): Promise<ListSummary[]> {
    return request<ListSummary[]>(`/api/members/${enc(username)}/lists`);
  },
  memberActivity(username: string, page = 0, size = 30): Promise<PagedResponse<ActivityItem>> {
    return request<PagedResponse<ActivityItem>>(`/api/members/${enc(username)}/activity?page=${page}&size=${size}`);
  },

  updateSettings(payload: {
    tmdbBearerToken?: string;
    tmdbApiKey?: string;
    autoDailySync?: boolean;
    maxPagesPerWindow?: number;
    omdbApiKey?: string;
    anthropicApiKey?: string;
    streamingAvailabilityKey?: string;
  }): Promise<SettingsDto> {
    return request<SettingsDto>('/api/settings', {
      method: 'PUT',
      body: JSON.stringify(payload),
    });
  },
};
