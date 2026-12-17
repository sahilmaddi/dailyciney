package com.dailyciney.service;

import com.dailyciney.model.*;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class TmdbGlobalSyncService {

    private static final Logger log = LoggerFactory.getLogger(TmdbGlobalSyncService.class);

    private final RestClient restClient;
    private final MovieRepository movieRepository;
    private final SyncStateWriter syncStateWriter;
    private final StarterCatalog starterCatalog;
    private final AppSettingsRepository appSettingsRepository;
    private final TransactionTemplate transactionTemplate;
    private final RatingsService ratingsService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${dailyciney.tmdb.image-base-url:https://image.tmdb.org/t/p/w500}")
    private String imageBaseUrl;

    @Value("${dailyciney.tmdb.backdrop-base-url:https://image.tmdb.org/t/p/w1280}")
    private String backdropBaseUrl;

    public TmdbGlobalSyncService(
            RestClient.Builder restClientBuilder,
            @Value("${dailyciney.tmdb.base-url:https://api.themoviedb.org/3}") String baseUrl,
            MovieRepository movieRepository,
            SyncStateWriter syncStateWriter,
            StarterCatalog starterCatalog,
            AppSettingsRepository appSettingsRepository,
            TransactionTemplate transactionTemplate,
            RatingsService ratingsService) {
        this.ratingsService = ratingsService;
        // clone(): never mutate a shared builder - setting a base URL on it would leak into other services.
        this.restClient = restClientBuilder.clone().baseUrl(baseUrl).build();
        this.movieRepository = movieRepository;
        this.syncStateWriter = syncStateWriter;
        this.starterCatalog = starterCatalog;
        this.appSettingsRepository = appSettingsRepository;
        this.transactionTemplate = transactionTemplate;
    }

    public boolean isRunning() {
        return running.get();
    }

    public boolean hasCredentials(AppSettings settings) {
        if (settings == null) return false;
        return (settings.getTmdbBearerToken() != null && !settings.getTmdbBearerToken().isBlank())
                || (settings.getTmdbApiKey() != null && !settings.getTmdbApiKey().isBlank());
    }

    @Async
    public void syncWorldwideAsync() {
        if (!running.compareAndSet(false, true)) {
            return;
        }

        AppSettings settings = appSettingsRepository.findById(1L).orElse(new AppSettings());
        if (!hasCredentials(settings)) {
            updateSyncState("FAILED", "TMDB_GLOBAL", 0, 0, 0, 0,
                    "No TMDB API key or Bearer token configured. Open Data Sources to add a free TMDB key.");
            running.set(false);
            return;
        }

        String bearer = settings.getTmdbBearerToken() != null ? settings.getTmdbBearerToken().trim() : "";
        String apiKey = settings.getTmdbApiKey() != null ? settings.getTmdbApiKey().trim() : "";
        int maxPagesPerWindow = Math.max(1, Math.min(settings.getMaxPagesPerWindow(), 200));

        updateSyncState("RUNNING", "TMDB_GLOBAL", 0, 0, 0, 0,
                "Connecting to TMDB worldwide theatrical feed...");

        try {
            Map<Integer, String> genreMap = fetchGenreMap(bearer, apiKey);
            LocalDate today = LocalDate.now();
            Set<String> countriesSeen = new HashSet<>();
            int totalMoviesSynced = 0;
            int totalPagesFetched = 0;

            List<WindowSpec> windows = List.of(
                    new WindowSpec("Today Worldwide", today, today),
                    new WindowSpec("In Theatres Globally", today.minusDays(60), today.minusDays(1)),
                    new WindowSpec("Upcoming Worldwide", today.plusDays(1), today.plusDays(180))
            );

            for (WindowSpec window : windows) {
                int page = 1;
                int windowTotalPages = 1;

                while (page <= windowTotalPages && page <= maxPagesPerWindow) {
                    JsonNode discover = fetchDiscoverPage(bearer, apiKey, window.from, window.to, page);
                    if (discover == null || !discover.has("results")) {
                        break;
                    }
                    windowTotalPages = Math.max(1, discover.path("total_pages").asInt(1));
                    int cappedPages = Math.min(windowTotalPages, maxPagesPerWindow);

                    for (JsonNode item : discover.path("results")) {
                        long tmdbId = item.path("id").asLong(0);
                        if (tmdbId <= 0) continue;

                        JsonNode detail = fetchMovieDetailsSafe(bearer, apiKey, tmdbId);
                        Set<String> itemCountries = upsertTmdbMovie(item, detail, genreMap, today);
                        countriesSeen.addAll(itemCountries);
                        totalMoviesSynced++;
                        Thread.sleep(35);
                    }

                    totalPagesFetched++;
                    updateSyncState("RUNNING", "TMDB_GLOBAL", totalPagesFetched,
                            totalPagesFetched + Math.max(0, cappedPages - page),
                            totalMoviesSynced, countriesSeen.size(),
                            String.format("Syncing %s (page %d/%d, %d movies indexed across %d countries)...",
                                    window.label, page, cappedPages, totalMoviesSynced, countriesSeen.size()));
                    page++;
                }
            }

            if (totalMoviesSynced > 0) {
                starterCatalog.retireIfLiveDataPresent();
                syncStateWriter.markLiveSyncCompleted();
            }
            starterCatalog.seedIfNoLiveData();
            updateSyncState("COMPLETED", "TMDB_GLOBAL", totalPagesFetched, totalPagesFetched,
                    totalMoviesSynced, countriesSeen.size(),
                    String.format("Synced %d global theatrical films across %d countries.", totalMoviesSynced, countriesSeen.size()));
        } catch (Exception ex) {
            log.error("TMDB global sync failed", ex);
            try {
                starterCatalog.seedIfNoLiveData();
            } catch (Exception seedEx) {
                log.warn("Could not seed starter catalog after failed sync: {}", seedEx.getMessage());
            }
            updateSyncState("FAILED", "TMDB_GLOBAL", 0, 0, 0, 0,
                    "TMDB sync failed: " + describe(ex));
        } finally {
            running.set(false);
            ratingsService.refreshAsync(false);
        }
    }

    private JsonNode getJson(String pathWithQuery, String bearer, String apiKey) {
        String uri = pathWithQuery;
        if (bearer.isEmpty() && !apiKey.isEmpty()) {
            uri += (uri.contains("?") ? "&" : "?") + "api_key=" + apiKey;
        }
        RestClient.RequestHeadersSpec<?> req = restClient.get().uri(uri);
        if (!bearer.isEmpty()) {
            req = req.header("Authorization", "Bearer " + bearer);
        }
        return req.retrieve().body(JsonNode.class);
    }

    private Map<Integer, String> fetchGenreMap(String bearer, String apiKey) {
        Map<Integer, String> map = new HashMap<>();
        try {
            JsonNode root = getJson("/genre/movie/list?language=en-US", bearer, apiKey);
            if (root != null && root.has("genres")) {
                for (JsonNode g : root.path("genres")) {
                    map.put(g.path("id").asInt(), g.path("name").asText());
                }
            }
        } catch (Exception e) {
            log.warn("Could not load TMDB genres: {}", e.getMessage());
        }
        return map;
    }

    private JsonNode fetchDiscoverPage(String bearer, String apiKey, LocalDate from, LocalDate to, int page) {
        String uri = String.format(
                "/discover/movie?include_adult=false&include_video=false&sort_by=popularity.desc&with_release_type=2|3&release_date.gte=%s&release_date.lte=%s&page=%d",
                from, to, page);
        return getJson(uri, bearer, apiKey);
    }

    private JsonNode fetchMovieDetailsSafe(String bearer, String apiKey, long tmdbId) {
        try {
            return getJson("/movie/" + tmdbId + "?append_to_response=release_dates,credits", bearer, apiKey);
        } catch (Exception e) {
            log.debug("Detail fetch skipped for tmdbId={}: {}", tmdbId, e.getMessage());
            return null;
        }
    }

    private Set<String> upsertTmdbMovie(JsonNode item, JsonNode detail, Map<Integer, String> genreMap, LocalDate today) {
        Set<String> countries = new HashSet<>();
        transactionTemplate.executeWithoutResult(status -> {
            long tmdbId = item.path("id").asLong();
            // A film already in DailyCiney from Wikipedia that was matched to this TMDB id: update it, don't duplicate it.
            Movie movie = movieRepository.findByTmdbId(tmdbId)
                    .or(() -> movieRepository.findFirstByTmdbRefAndTmdbIdIsNull(String.valueOf(tmdbId)))
                    .orElseGet(Movie::new);
            movie.setTmdbId(tmdbId);
            movie.setTitle(item.path("title").asText(item.path("original_title").asText("Untitled")));
            movie.setOriginalTitle(item.path("original_title").asText(movie.getTitle()));
            movie.setOverview(truncate(item.path("overview").asText(""), 3900));

            String lang = item.path("original_language").asText("en");
            movie.setOriginalLanguage(lang);
            movie.setOriginalLanguageName(CountryMetadata.languageName(lang));

            String posterPath = item.path("poster_path").asText("");
            movie.setPosterUrl(posterPath.isBlank() ? null : imageBaseUrl + posterPath);

            String backdropPath = item.path("backdrop_path").asText("");
            movie.setBackdropUrl(backdropPath.isBlank() ? null : backdropBaseUrl + backdropPath);

            movie.setPopularity(item.path("popularity").asDouble(0.0));
            movie.setVoteAverage(item.path("vote_average").asDouble(0.0));
            movie.setVoteCount(item.path("vote_count").asInt(0));
            movie.setSource("TMDB_GLOBAL");
            movie.setLastSyncedAt(Instant.now());

            String releaseDateStr = item.path("release_date").asText("");
            LocalDate primaryDate = parseDateSafe(releaseDateStr);
            movie.setPrimaryReleaseDate(primaryDate);

            // Genres
            List<String> genreNames = new ArrayList<>();
            if (detail != null && detail.has("genres")) {
                for (JsonNode g : detail.path("genres")) {
                    genreNames.add(g.path("name").asText());
                }
            } else if (item.has("genre_ids")) {
                for (JsonNode gid : item.path("genre_ids")) {
                    String name = genreMap.get(gid.asInt());
                    if (name != null) genreNames.add(name);
                }
            }
            movie.setGenres(String.join(", ", genreNames));

            if (detail != null) {
                int runtime = detail.path("runtime").asInt(0);
                if (runtime > 0) movie.setRuntimeMinutes(runtime);

                List<String> originList = new ArrayList<>();
                for (JsonNode oc : detail.path("origin_country")) {
                    originList.add(oc.asText());
                }
                if (!originList.isEmpty()) {
                    movie.setOriginCountries(String.join(",", originList));
                }

                // Credits
                List<String> directors = new ArrayList<>();
                for (JsonNode crew : detail.path("credits").path("crew")) {
                    if ("Director".equalsIgnoreCase(crew.path("job").asText())) {
                        directors.add(crew.path("name").asText());
                    }
                }
                if (!directors.isEmpty()) {
                    movie.setDirector(truncate(String.join(", ", directors), 480));
                }

                List<String> castNames = new ArrayList<>();
                int count = 0;
                for (JsonNode cast : detail.path("credits").path("cast")) {
                    if (count++ >= 4) break;
                    castNames.add(cast.path("name").asText());
                }
                if (!castNames.isEmpty()) {
                    movie.setCastSummary(truncate(String.join(", ", castNames), 980));
                }

                // Regional theatrical releases
                movie.clearCountryReleases();
                JsonNode releaseResults = detail.path("release_dates").path("results");
                if (releaseResults.isArray()) {
                    for (JsonNode countryNode : releaseResults) {
                        String iso = CountryMetadata.normalizeCountryCode(countryNode.path("iso_3166_1").asText());
                        for (JsonNode rd : countryNode.path("release_dates")) {
                            int typeCode = rd.path("type").asInt(0);
                            if (typeCode != 1 && typeCode != 2 && typeCode != 3) {
                                continue;
                            }
                            LocalDate d = parseDateSafe(rd.path("release_date").asText(""));
                            if (d == null) continue;

                            CountryRelease cr = new CountryRelease();
                            cr.setCountryCode(iso);
                            cr.setCountryName(CountryMetadata.countryName(iso));
                            cr.setContinent(CountryMetadata.continent(iso));
                            cr.setReleaseDate(d);
                            cr.setReleaseType(switch (typeCode) {
                                case 1 -> ReleaseType.PREMIERE;
                                case 2 -> ReleaseType.THEATRICAL_LIMITED;
                                default -> ReleaseType.THEATRICAL;
                            });
                            cr.setCertification(truncate(rd.path("certification").asText(""), 30));
                            cr.setNote(truncate(rd.path("note").asText(""), 250));
                            movie.addCountryRelease(cr);
                            countries.add(iso);
                        }
                    }
                }
            }

            if (movie.getCountryReleases().isEmpty() && primaryDate != null) {
                String fallbackCode = (movie.getOriginCountries() != null && !movie.getOriginCountries().isBlank())
                        ? CountryMetadata.normalizeCountryCode(movie.getOriginCountries().split(",")[0])
                        : "WW";
                CountryRelease cr = new CountryRelease();
                cr.setCountryCode(fallbackCode);
                cr.setCountryName(CountryMetadata.countryName(fallbackCode));
                cr.setContinent(CountryMetadata.continent(fallbackCode));
                cr.setReleaseDate(primaryDate);
                cr.setReleaseType(ReleaseType.THEATRICAL);
                movie.addCountryRelease(cr);
                countries.add(fallbackCode);
            }

            movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));
            movieRepository.save(movie);
        });
        return countries;
    }

    private void updateSyncState(
            String status, String provider, int pagesFetched, int totalPages,
            int moviesSynced, int countriesDiscovered, String message) {
        syncStateWriter.update(status, provider, pagesFetched, totalPages, moviesSynced, countriesDiscovered, message);
    }

    private String describe(Exception ex) {
        if (ex instanceof org.springframework.web.client.HttpClientErrorException.Unauthorized) {
            return "TMDB rejected the credentials (401). Check the Read Access Token / API key in Global Feeds & Sync.";
        }
        return ex.getMessage();
    }

    private LocalDate parseDateSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            String datePart = raw.length() >= 10 ? raw.substring(0, 10) : raw;
            return LocalDate.parse(datePart);
        } catch (Exception e) {
            return null;
        }
    }

    private String truncate(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }

    private record WindowSpec(String label, LocalDate from, LocalDate to) {}
}
