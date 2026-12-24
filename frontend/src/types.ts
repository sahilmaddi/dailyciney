export type ReleaseBucket = 'RELEASING_TODAY' | 'IN_THEATRES' | 'UPCOMING' | 'ARCHIVE';

export type ReleaseType =
  | 'THEATRICAL'
  | 'THEATRICAL_LIMITED'
  | 'PREMIERE'
  | 'FESTIVAL'
  | 'RE_RELEASE';

export interface CountryRelease {
  id: number;
  countryCode: string;
  countryName: string;
  continent: string;
  releaseDate: string;
  releaseType: ReleaseType;
  certification?: string | null;
  note?: string | null;
}

export interface MovieSummary {
  id: number;
  tmdbId?: number | null;
  wikidataId?: string | null;
  title: string;
  originalTitle?: string | null;
  overview?: string | null;
  originalLanguage: string;
  originalLanguageName: string;
  originCountries?: string | null;
  genres?: string | null;
  runtimeMinutes?: number | null;
  posterUrl?: string | null;
  backdropUrl?: string | null;
  primaryReleaseDate?: string | null;
  releaseBucket: ReleaseBucket;
  popularity: number;
  voteAverage: number;
  voteCount: number;
  director?: string | null;
  source: string;
  countryCount: number;
  sampleCountries: CountryRelease[];
  /** POSTPONED: no longer opening on its date, new date to be announced. RESCHEDULED: moved to a new date. */
  releaseStatus?: 'POSTPONED' | 'RESCHEDULED' | null;
  /** The date it was due before it was postponed or moved. */
  previousReleaseDate?: string | null;
  /** IMDb rating out of 10 and Rotten Tomatoes score, for the badge on posters. */
  imdbRating?: number | null;
  rtScore?: number | null;
}

/** Ratings from other sites. A null score means that site has no score for the film (yet); links always work. */
export interface ExternalRatings {
  imdbRating?: number | null;
  imdbVotes?: number | null;
  imdbUrl: string;
  rottenTomatoes?: number | null;
  rottenTomatoesUrl: string;
  metascore?: number | null;
  metacriticUrl: string;
  tmdbRating?: number | null;
  tmdbVotes?: number | null;
  tmdbUrl: string;
  letterboxdUrl: string;
  updatedAt?: string | null;
}

export interface MovieDetail extends MovieSummary {
  castSummary?: string | null;
  lastSyncedAt?: string | null;
  countryReleases: CountryRelease[];
  imdbId?: string | null;
  ratings?: ExternalRatings | null;
  releaseStatusNote?: string | null;
  /** Username of the member who marked it postponed, or "sync". */
  releaseStatusBy?: string | null;
  releaseStatusAt?: string | null;
}

/** Shows on sale at the ticket site (Kursi). */
export interface TicketShow {
  venue: string;
  city: string;
  startsAt: string;
  fromPrice: number;
  bookUrl: string;
}

export interface TicketEvent {
  id: string;
  title: string;
  category: string;
  language?: string | null;
  certificate?: string | null;
  durationMinutes?: number | null;
  about?: string | null;
  posterUrl?: string | null;
  tmdbId?: number | null;
  sample: boolean;
  shows: TicketShow[];
}

export interface Tickets {
  status: 'OFF' | 'OK' | 'WAITING';
  myTicketsUrl: string | null;
  demoPayments: boolean;
  events: TicketEvent[];
}

export interface PagedResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  last: boolean;
  first: boolean;
}

export interface CalendarDay {
  date: string;
  movieCount: number;
}

export interface FacetCount {
  code: string;
  name: string;
  continent: string;
  count: number;
}

export interface LanguageOption {
  code: string;
  name: string;
  count: number;
}

export interface AgendaEntry {
  movie: MovieSummary;
  /** Countries where the film opens on this particular day */
  countries: CountryRelease[];
}

export interface AgendaDay {
  date: string;
  movies: AgendaEntry[];
}

export interface GlobalStats {
  today: string;
  totalMovies: number;
  releasingToday: number;
  inTheatres: number;
  upcoming: number;
  archive: number;
  countriesCovered: number;
  topCountries: FacetCount[];
  continents: FacetCount[];
  languages: LanguageOption[];
}

export interface SyncState {
  status: 'IDLE' | 'RUNNING' | 'COMPLETED' | 'FAILED';
  provider: string;
  pagesFetched: number;
  totalPages: number;
  moviesSynced: number;
  countriesDiscovered: number;
  startedAt?: string | null;
  finishedAt?: string | null;
  message: string;
}

/** Who may change Data sources: this computer, or members marked as admins. */
export interface AdminAccess {
  canManage: boolean;
  /** On the computer DailyCiney runs on. */
  local: boolean;
  /** The signed-in member is an admin. */
  admin: boolean;
  /** Members who may change Data sources from any device (only listed for those who can manage). */
  admins: string[];
}

export interface SettingsDto {
  hasTmdbCredentials: boolean;
  maskedTmdbBearerToken: string;
  maskedTmdbApiKey: string;
  autoDailySync: boolean;
  maxPagesPerWindow: number;
  hasOmdbKey: boolean;
  maskedOmdbApiKey: string;
  hasAnthropicKey: boolean;
  maskedAnthropicApiKey: string;
  hasStreamingAvailabilityKey: boolean;
  maskedStreamingAvailabilityKey: string;
}

export interface CreateMoviePayload {
  title: string;
  originalTitle?: string;
  overview?: string;
  originalLanguage: string;
  genres?: string;
  runtimeMinutes?: number;
  posterUrl?: string;
  director?: string;
  castSummary?: string;
  releases: Array<{
    countryCode: string;
    releaseDate: string;
    releaseType: ReleaseType;
    certification?: string;
    note?: string;
  }>;
}

/* ---------- members & social ---------- */

export interface UserRef {
  id: number;
  username: string;
  displayName: string;
  /** Photo from a connected Google/Facebook/GitHub/Discord account; null shows the initial. */
  avatarUrl?: string | null;
}

export type OAuthProviderId = 'google' | 'facebook' | 'github' | 'discord';

export interface OAuthProviderInfo {
  id: OAuthProviderId;
  label: string;
  /** False until the server has a client id and secret for it. */
  enabled: boolean;
}

export interface Connection {
  provider: OAuthProviderId;
  label: string;
  accountName?: string | null;
  connectedAt: string;
}

export interface Me extends UserRef {
  bio?: string | null;
  favoriteMovieIds: number[];
  createdAt: string;
  /** False for accounts made with Google/Facebook/GitHub/Discord that haven't set a password. */
  hasPassword: boolean;
  connections: Connection[];
  /** Two-letter country the member browses and streams from. */
  region?: string | null;
  /** TMDB ids of the member's streaming services. */
  streamingProviders: number[];
  /** Mobile number they sign in with by text code (+919876543210), if any. */
  phone?: string | null;
}

/** Whether sign-in with a texted code is set up on this server. */
export interface PhoneConfig {
  enabled: boolean;
  countryCode: string;
  codeLength: number;
}

export interface PhoneStartResult {
  /** The number as shown, e.g. "+91 ••••• •3210". */
  sentTo: string;
  resendAfterSeconds: number;
}

export interface PhoneVerifyResult {
  status: 'signed-in' | 'needs-name';
  me?: Me | null;
  ticket?: string | null;
}

export interface StreamingProvider {
  id: number;
  name: string;
  logoUrl?: string | null;
}

export interface StreamingProviders {
  region: string;
  regionName: string;
  /** False until a TMDB key is added (streaming data comes from TMDB/JustWatch). */
  configured: boolean;
  providers: StreamingProvider[];
}

export interface StreamingPick {
  tmdbId: number;
  title: string;
  originalTitle?: string | null;
  year?: number | null;
  language?: string | null;
  languageName?: string | null;
  genres: string[];
  overview: string;
  posterUrl?: string | null;
  rating?: number | null;
  voteCount?: number | null;
  providers: StreamingProvider[];
  watchUrl: string;
  reason: string;
  onWatchlist: boolean;
}

export interface StreamingRecommendations {
  status: 'OK' | 'NEEDS_TMDB_KEY' | 'UNAVAILABLE';
  source: 'CLAUDE' | 'BUILT_IN';
  personalized: boolean;
  aiAvailable: boolean;
  aiNote?: string | null;
  region: string;
  regionName: string;
  basedOn: string[];
  items: StreamingPick[];
  generatedAt: string;
}

export interface Library {
  watchlist: number[];
  watched: number[];
  liked: number[];
  /** movie id -> half-stars (1..10) */
  ratings: Record<string, number>;
}

export interface MovieRef {
  id: number;
  title: string;
  originalTitle?: string | null;
  posterUrl?: string | null;
  releaseDate?: string | null;
  language?: string | null;
  imdbRating?: number | null;
  rtScore?: number | null;
}

export interface FilmStats {
  watchedCount: number;
  likeCount: number;
  watchlistCount: number;
  ratingCount: number;
  averageRating: number | null;
  histogram: number[];
  reviewCount: number;
  listCount: number;
}

export interface MyFilmState {
  watched: boolean;
  liked: boolean;
  watchlisted: boolean;
  rating: number | null;
  timesLogged: number;
}

export interface FilmSocial {
  stats: FilmStats;
  me: MyFilmState | null;
  friends: { user: UserRef; rating: number | null; liked: boolean }[];
}

export interface FilmAction {
  watched?: boolean;
  liked?: boolean;
  watchlisted?: boolean;
  /** 1..10 half-stars; 0 clears */
  rating?: number;
}

export interface Entry {
  id: number;
  user: UserRef;
  movie: MovieRef;
  watchedOn: string | null;
  rating: number | null;
  liked: boolean;
  rewatch: boolean;
  containsSpoilers: boolean;
  reviewText: string | null;
  tags: string[];
  likeCount: number;
  commentCount: number;
  likedByMe: boolean;
  mine: boolean;
  createdAt: string;
  editedAt: string | null;
}

export interface LogPayload {
  watchedOn: string | null;
  rating: number | null;
  liked: boolean;
  rewatch: boolean;
  review: string | null;
  containsSpoilers: boolean;
  tags: string[];
}

export interface Comment {
  id: number;
  user: UserRef;
  text: string;
  createdAt: string;
  canDelete: boolean;
}

export interface ListSummary {
  id: number;
  name: string;
  description: string | null;
  ranked: boolean;
  owner: UserRef;
  filmCount: number;
  likeCount: number;
  preview: MovieRef[];
  updatedAt: string;
}

export interface ListDetail {
  id: number;
  name: string;
  description: string | null;
  ranked: boolean;
  owner: UserRef;
  likeCount: number;
  likedByMe: boolean;
  mine: boolean;
  createdAt: string;
  updatedAt: string;
  items: { position: number; note: string | null; movie: MovieRef }[];
}

export interface ListPayload {
  name: string;
  description?: string | null;
  ranked: boolean;
  items?: { movieId: number; note?: string | null }[];
}

export type ActivityType =
  | 'LOGGED'
  | 'REVIEWED'
  | 'RATED'
  | 'LIKED_FILM'
  | 'WATCHLISTED'
  | 'LIKED_REVIEW'
  | 'COMMENTED'
  | 'CREATED_LIST'
  | 'LIKED_LIST'
  | 'FOLLOWED';

export interface ActivityItem {
  id: number;
  type: ActivityType;
  user: UserRef;
  movie: MovieRef | null;
  entry: { id: number; rating: number | null; hasReview: boolean; excerpt: string | null; containsSpoilers: boolean } | null;
  list: { id: number; name: string } | null;
  targetUser: UserRef | null;
  rating: number | null;
  createdAt: string;
}

export interface Profile {
  user: UserRef;
  bio: string | null;
  joinedAt: string;
  favorites: MovieRef[];
  stats: {
    filmsWatched: number;
    filmsThisYear: number;
    reviews: number;
    lists: number;
    following: number;
    followers: number;
    likes: number;
    watchlist: number;
  };
  ratingHistogram: number[];
  isMe: boolean;
  followedByMe: boolean;
  followsMe: boolean;
}

export interface Member {
  user: UserRef;
  filmsWatched: number;
  reviews: number;
  followers: number;
  followedByMe: boolean;
}

export interface UserFilm {
  movie: MovieRef;
  rating: number | null;
  liked: boolean;
  watched: boolean;
}

/** An alert under the bell: a watchlisted film opens soon, was postponed or moved, or arrived on streaming. */
export interface AppNotification {
  id: number;
  type: 'OPENS_TOMORROW' | 'OPENS_TODAY' | 'POSTPONED' | 'MOVED' | 'BACK_ON' | 'NOW_STREAMING' | string;
  message: string;
  movieId: number | null;
  movieTitle: string | null;
  posterUrl: string | null;
  createdAt: string;
  read: boolean;
}

export interface AppNotifications {
  unread: number;
  items: AppNotification[];
}

/** One line of a film's change history. */
export interface FilmChange {
  id: number;
  /** Username of the member, or "sync". */
  actor: string;
  action: 'ADDED' | 'REMOVED' | 'POSTPONED' | 'UNPOSTPONED' | 'MOVED' | 'BACK_ON' | string;
  detail: string | null;
  previousDate: string | null;
  createdAt: string;
  undoneAt: string | null;
  undoneBy: string | null;
  canUndo: boolean;
}

export interface CalendarLink {
  feedUrl: string;
  downloadUrl: string;
  /** False while DailyCiney only runs on this computer: Google Calendar can't fetch the feed then. */
  reachableFromInternet: boolean;
  publicUrl: string;
}

export interface Trailer {
  youtubeKey: string | null;
  name: string | null;
  searchUrl: string;
  tmdbConfigured: boolean;
}

export interface ComingToStreamingItem {
  tmdbId: number;
  title: string;
  year: number | null;
  languageName: string | null;
  posterUrl: string | null;
  date: string;
  providers: StreamingProvider[];
  watchUrl: string | null;
  filmId: number | null;
  onYourServices: boolean;
}

export interface ComingToStreaming {
  status: 'OK' | 'NEEDS_TMDB_KEY' | 'UNAVAILABLE';
  region: string;
  regionName: string;
  upcoming: ComingToStreamingItem[];
  recent: ComingToStreamingItem[];
  generatedAt: string;
}

/** A streaming service carrying a title in the region. */
export interface StreamingPlatform {
  id: number;
  name: string;
  logoUrl?: string | null;
  access: 'subscription' | 'free' | 'ads';
}

export interface OnStreaming {
  status: 'OK' | 'NEEDS_TMDB_KEY';
  region: string;
  items: { tmdbId: number; platforms: StreamingPlatform[]; watchUrl: string }[];
}

export interface StreamingLanguage {
  code: string;
  name: string;
}

export type TitleKind = 'movie' | 'tv';

/** A film or series on streaming in a region. */
export interface CatalogItem {
  kind: TitleKind;
  tmdbId: number;
  title: string;
  originalTitle?: string | null;
  year?: number | null;
  languageName?: string | null;
  overview: string;
  posterUrl?: string | null;
  tmdbRating?: number | null;
  imdbId?: string | null;
  imdbRating?: number | null;
  imdbVotes?: number | null;
  rtScore?: number | null;
  /** The Rotten Tomatoes (or IMDb) rating is still being looked up: ask streamingRatings. */
  ratingsPending: boolean;
  platforms: StreamingPlatform[];
  watchUrl: string;
  filmId?: number | null;
}

export interface StreamingCatalog {
  status: 'OK' | 'NEEDS_TMDB_KEY' | 'UNAVAILABLE';
  message?: string | null;
  region: string;
  regionName: string;
  kind: 'all' | TitleKind;
  sort: 'popular' | 'rating' | 'newest';
  language?: string | null;
  platforms: number[];
  page: number;
  totalPages: number;
  totalResults: number;
  items: CatalogItem[];
  languages: StreamingLanguage[];
  /** A Streaming Availability key is set, so service links open the title itself. */
  directLinks: boolean;
  generatedAt: string;
}

export interface TitleRatings {
  ref: string;
  imdbId: string;
  imdb?: number | null;
  imdbVotes?: number | null;
  rt?: number | null;
}

export interface TitleRatingsResponse {
  /** IMDb's ratings file is still loading; ask again in a few seconds. */
  pending: boolean;
  items: TitleRatings[];
}

export interface LeavingItem {
  kind: TitleKind;
  tmdbId?: number | null;
  imdbId?: string | null;
  title: string;
  year?: number | null;
  posterUrl?: string | null;
  genres: string[];
  serviceId: string;
  serviceName: string;
  serviceLogoUrl?: string | null;
  /** The region's TMDB service id, to tell if it's one of the member's subscriptions. */
  providerId?: number | null;
  access?: string | null;
  addonName?: string | null;
  /** yyyy-MM-dd */
  leavesOn: string;
  link?: string | null;
  rating?: number | null;
  imdbRating?: number | null;
  imdbVotes?: number | null;
  rtScore?: number | null;
  goodWatch: boolean;
  filmId?: number | null;
}

export interface LeavingService {
  id: string;
  name: string;
  logoUrl?: string | null;
  providerId?: number | null;
}

export interface LeavingSoon {
  status: 'OK' | 'NEEDS_KEY' | 'BAD_KEY' | 'LIMIT' | 'UNAVAILABLE' | 'NEEDS_TMDB_KEY';
  message?: string | null;
  region: string;
  regionName: string;
  days: number;
  items: LeavingItem[];
  services: LeavingService[];
  updatedAt?: string | null;
  stale: boolean;
}
