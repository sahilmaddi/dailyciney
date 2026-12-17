package com.dailyciney.service;

import com.dailyciney.model.AppSettings;
import com.dailyciney.model.Movie;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

@Service
public class PosterResolverService {

    private static final Logger log = LoggerFactory.getLogger(PosterResolverService.class);
    private static final String USER_AGENT = "DailyCiney/1.0 (https://dailyciney.local)";
    /** Films whose poster could not be found are tried again after this long (new posters appear near release). */
    private static final Duration RETRY_AFTER = Duration.ofDays(3);
    /** Larger originals (often multi-MB scans) are swapped for a 500px thumbnail so the grid loads quickly. */
    private static final int MAX_ORIGINAL_WIDTH = 900;

    private final RestClient restClient;
    private final MovieRepository movieRepository;
    private final TransactionTemplate transactionTemplate;
    private final AppSettingsRepository appSettingsRepository;
    private final String tmdbBaseUrl;
    private final String tmdbImageBaseUrl;

    public PosterResolverService(
            RestClient.Builder restClientBuilder,
            MovieRepository movieRepository,
            TransactionTemplate transactionTemplate,
            AppSettingsRepository appSettingsRepository,
            @Value("${dailyciney.tmdb.base-url:https://api.themoviedb.org/3}") String tmdbBaseUrl,
            @Value("${dailyciney.tmdb.image-base-url:https://image.tmdb.org/t/p/w500}") String tmdbImageBaseUrl) {
        this.restClient = restClientBuilder.clone().build();
        this.movieRepository = movieRepository;
        this.transactionTemplate = transactionTemplate;
        this.appSettingsRepository = appSettingsRepository;
        this.tmdbBaseUrl = tmdbBaseUrl.replaceAll("/+$", "");
        this.tmdbImageBaseUrl = tmdbImageBaseUrl.replaceAll("/+$", "");
    }

    public int enrichMissingPosters(BiConsumer<Integer, Integer> progressCallback) {
        LocalDate today = LocalDate.now();
        // Starter-catalog titles are fictional; looking them up would attach posters of unrelated real films.
        List<Movie> candidates = movieRepository.findPosterCandidates(StarterCatalog.SOURCE, retryBefore()).stream()
                .sorted(Comparator.comparingLong(m -> {
                    LocalDate d = m.getPrimaryReleaseDate();
                    if (d == null) return 9999L;
                    return Math.abs(ChronoUnit.DAYS.between(today, d));
                }))
                .toList();
        if (candidates.isEmpty()) {
            return 0;
        }
        int total = candidates.size();
        AtomicInteger processed = new AtomicInteger(0);
        AtomicInteger enriched = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<CompletableFuture<Void>> futures = candidates.stream()
                    .map(movie -> CompletableFuture.runAsync(() -> {
                        try {
                            if (enrichSingleMovie(movie.getId())) {
                                enriched.incrementAndGet();
                            }
                        } catch (Exception e) {
                            log.debug("Poster enrich skipped for {}: {}", movie.getTitle(), e.getMessage());
                        } finally {
                            int done = processed.incrementAndGet();
                            if (progressCallback != null && (done % 8 == 0 || done == total)) {
                                progressCallback.accept(done, total);
                            }
                        }
                    }, pool))
                    .toList();
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        } finally {
            pool.shutdown();
        }
        return enriched.get();
    }

    /** Number of films that still need a poster lookup. */
    public long countCandidates() {
        return movieRepository.countPosterCandidates(StarterCatalog.SOURCE, retryBefore());
    }

    private Instant retryBefore() {
        return Instant.now().minus(RETRY_AFTER);
    }

    public boolean enrichSingleMovie(Long movieId) {
        Movie snapshot = movieRepository.findById(movieId).orElse(null);
        if (snapshot == null) return false;

        String poster = snapshot.getPosterUrl();
        String overview = snapshot.getOverview();
        String wikidataId = snapshot.getWikidataId();
        String imdbId = snapshot.getImdbId();
        String castSummary = snapshot.getCastSummary();
        Double popularity = snapshot.getPopularity();

        // 1. Try Wikipedia REST summary for official Wikipedia infobox poster + real synopsis
        if (snapshot.getWikipediaTitle() != null && !snapshot.getWikipediaTitle().isBlank()) {
            try {
                String encodedWiki = URLEncoder.encode(snapshot.getWikipediaTitle().replace(' ', '_'), StandardCharsets.UTF_8)
                        .replace("+", "%20");
                // URI.create keeps the percent-encoding as-is; passing a String would double-encode it
                // (e.g. "Thug_Life_%282025_film%29" -> "%25282025...") and every lookup would 404.
                JsonNode summary = fetchWikipediaSummary(encodedWiki);
                if (summary != null && !"disambiguation".equals(summary.path("type").asText())) {
                    if (poster == null) {
                        poster = chooseWikipediaImage(summary);
                    }
                    if (overview == null || overview.isBlank()) {
                        String extract = summary.path("extract").asText("");
                        if (!extract.isBlank()) {
                            overview = extract.length() > 3800 ? extract.substring(0, 3800) : extract;
                        }
                    }
                    if (wikidataId == null || wikidataId.isBlank()) {
                        String qid = summary.path("wikibase_item").asText("");
                        if (!qid.isBlank()) {
                            wikidataId = qid;
                        }
                    }
                }
            } catch (Exception ignored) {
                // fall through to IMDb suggestion CDN
            }
        }

        Integer year = snapshot.getPrimaryReleaseDate() != null ? snapshot.getPrimaryReleaseDate().getYear() : null;

        // 2. Fallback to IMDb public suggestion endpoint for high-resolution movie poster + IMDb ID
        if (poster == null || imdbId == null) {
            ImdbMatch match = lookupImdbSuggestion(snapshot.getTitle(), year, false);
            if ((match == null || match.imageUrl == null) && year != null) {
                // Short or common titles ("Legacy", "Columbus") are crowded out by older films; adding the year helps.
                ImdbMatch withYear = lookupImdbSuggestion(snapshot.getTitle(), year, true);
                if (withYear != null && (match == null || withYear.imageUrl != null)) {
                    match = withYear;
                }
            }
            if (match != null) {
                if (poster == null && match.imageUrl != null) {
                    poster = match.imageUrl;
                }
                if (imdbId == null && match.imdbId != null) {
                    imdbId = match.imdbId;
                }
                if ((castSummary == null || castSummary.isBlank()) && match.cast != null) {
                    castSummary = match.cast;
                }
                if (match.rank > 0 && (popularity == null || popularity < 50.0)) {
                    // Convert IMDb popularity rank to a friendly descending score
                    popularity = Math.max(40.0, 120.0 - Math.log10(Math.max(1, match.rank)) * 12.0);
                }
            }
        }

        // 3. TMDB search, when a TMDB key is set: strongest for Japanese, Indian and other regional films.
        if (poster == null) {
            String tmdbPoster = lookupTmdbPoster(snapshot.getTitle(), year, snapshot.getOriginalLanguage());
            if (tmdbPoster != null) {
                poster = tmdbPoster;
            }
        }

        // 4. Last resort for films without a linked article: guess the usual Wikipedia article names.
        if (poster == null && (snapshot.getWikipediaTitle() == null || snapshot.getWikipediaTitle().isBlank())) {
            JsonNode guessed = guessWikipediaArticle(snapshot.getTitle(),
                    snapshot.getPrimaryReleaseDate() != null ? snapshot.getPrimaryReleaseDate().getYear() : null);
            if (guessed != null) {
                poster = chooseWikipediaImage(guessed);
                if (overview == null || overview.isBlank()) {
                    String extract = guessed.path("extract").asText("");
                    if (!extract.isBlank()) {
                        overview = extract.length() > 3800 ? extract.substring(0, 3800) : extract;
                    }
                }
            }
        }

        final String finalPoster = poster;
        final String finalOverview = overview;
        final String finalWikidataId = wikidataId;
        final String finalImdbId = imdbId;
        final String finalCast = castSummary;
        final Double finalPopularity = popularity;

        transactionTemplate.executeWithoutResult(status -> {
            Movie m = movieRepository.findById(movieId).orElse(null);
            if (m == null) return;
            m.setPosterLookupAt(Instant.now());
            if (finalPoster != null && m.getPosterUrl() == null) {
                m.setPosterUrl(finalPoster);
            }
            if (finalOverview != null && (m.getOverview() == null || m.getOverview().isBlank())) {
                m.setOverview(finalOverview);
            }
            if (finalWikidataId != null && (m.getWikidataId() == null || m.getWikidataId().isBlank())) {
                if (movieRepository.findByWikidataId(finalWikidataId).isEmpty()) {
                    m.setWikidataId(finalWikidataId);
                }
            }
            if (finalImdbId != null && m.getImdbId() == null) {
                m.setImdbId(finalImdbId);
            }
            if (finalCast != null && (m.getCastSummary() == null || m.getCastSummary().isBlank())) {
                m.setCastSummary(finalCast);
            }
            if (finalPopularity != null) {
                m.setPopularity(finalPopularity);
            }
            movieRepository.save(m);
        });
        return finalPoster != null;
    }

    private JsonNode fetchWikipediaSummary(String encodedTitle) {
        // URI.create keeps the percent-encoding as-is; passing a String would double-encode it
        // (e.g. "Thug_Life_%282025_film%29" -> "%25282025...") and every lookup would 404.
        return restClient.get()
                .uri(URI.create("https://en.wikipedia.org/api/rest_v1/page/summary/" + encodedTitle))
                .header("User-Agent", USER_AGENT)
                .retrieve()
                .body(JsonNode.class);
    }

    /** Picks a poster from a Wikipedia summary: the original if it is reasonably small, otherwise a 500px thumbnail. */
    private String chooseWikipediaImage(JsonNode summary) {
        String original = summary.path("originalimage").path("source").asText("");
        int originalWidth = summary.path("originalimage").path("width").asInt(0);
        String thumb = summary.path("thumbnail").path("source").asText("");
        String chosen;
        if (!original.isBlank() && originalWidth > 0 && originalWidth <= MAX_ORIGINAL_WIDTH) {
            chosen = original;
        } else if (!thumb.isBlank()) {
            // Only upsize the thumbnail when the original is big enough, otherwise Wikimedia returns an error.
            chosen = originalWidth >= 500 ? thumb.replaceFirst("/\\d+px-", "/500px-") : thumb;
        } else {
            chosen = original.isBlank() ? null : original;
        }
        if (chosen == null) return null;
        int query = chosen.indexOf('?');
        return query >= 0 ? chosen.substring(0, query) : chosen; // drop utm_* tracking parameters
    }

    /** Tries "Title (YEAR film)", "Title (film)" and "Title"; accepts only articles that describe a film. */
    private JsonNode guessWikipediaArticle(String rawTitle, Integer year) {
        if (rawTitle == null || rawTitle.isBlank()) return null;
        String base = rawTitle.trim().replace(' ', '_');
        List<String> candidates = year != null
                ? List.of(base + "_(" + year + "_film)", base + "_(film)", base)
                : List.of(base + "_(film)", base);
        for (String candidate : candidates) {
            try {
                String encoded = URLEncoder.encode(candidate, StandardCharsets.UTF_8).replace("+", "%20");
                JsonNode summary = fetchWikipediaSummary(encoded);
                if (summary == null || !"standard".equals(summary.path("type").asText())) continue;
                String description = summary.path("description").asText("").toLowerCase(Locale.ROOT);
                boolean isFilm = description.contains("film") || description.contains("movie");
                boolean yearMatches = year == null || description.contains(String.valueOf(year))
                        || description.contains(String.valueOf(year - 1)) || description.contains(String.valueOf(year + 1))
                        || !description.matches(".*\\b(19|20)\\d{2}\\b.*");
                if (isFilm && yearMatches) {
                    return summary;
                }
            } catch (Exception ignored) {
                // 404 for a guessed name is expected; try the next one
            }
        }
        return null;
    }

    /**
     * Searches TMDB by title and accepts only a confident match: same title (or original title), release year within
     * one year, and the same original language when both are known. Returns null when no TMDB key is set.
     */
    String lookupTmdbPoster(String rawTitle, Integer releaseYear, String language) {
        TmdbMatch match = lookupTmdbMatch(rawTitle, releaseYear, language, true);
        return match == null ? null : match.posterUrl();
    }

    /** A confident TMDB search match. posterUrl is null when TMDB has no poster for it. */
    public record TmdbMatch(long id, String posterUrl, double voteAverage, int voteCount) {}

    /** True when a TMDB key or token is saved. */
    public boolean hasTmdbKey() {
        AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
        return settings != null
                && ((settings.getTmdbBearerToken() != null && !settings.getTmdbBearerToken().isBlank())
                || (settings.getTmdbApiKey() != null && !settings.getTmdbApiKey().isBlank()));
    }

    /** See {@link #lookupTmdbPoster}; with needPoster=false, matches without a poster count too (for ratings). */
    public TmdbMatch lookupTmdbMatch(String rawTitle, Integer releaseYear, String language, boolean needPoster) {
        if (rawTitle == null || rawTitle.isBlank()) return null;
        AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
        if (settings == null) return null;
        String bearer = settings.getTmdbBearerToken() == null ? "" : settings.getTmdbBearerToken().trim();
        String apiKey = settings.getTmdbApiKey() == null ? "" : settings.getTmdbApiKey().trim();
        if (bearer.isEmpty() && apiKey.isEmpty()) return null;

        String clean = rawTitle.replaceAll("\\s*\\([^)]*\\)", "").trim();
        if (clean.isEmpty()) clean = rawTitle.trim();
        String target = normalizeAlphaNum(clean);
        if (target.isEmpty()) return null;

        String url = tmdbBaseUrl + "/search/movie?include_adult=false&language=en-US&query=" + encode(clean)
                + (bearer.isEmpty() ? "&api_key=" + encode(apiKey) : "");
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get()
                    .uri(URI.create(url))
                    .accept(MediaType.APPLICATION_JSON);
            if (!bearer.isEmpty()) request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
            JsonNode root = request.retrieve().body(JsonNode.class);
            if (root == null) return null;

            int thisYear = LocalDate.now().getYear();
            JsonNode best = null;
            double bestScore = -1;
            int seen = 0;
            for (JsonNode item : root.path("results")) {
                if (++seen > 20) break;
                String posterPath = item.path("poster_path").asText("");
                boolean hasPoster = !posterPath.isBlank() && posterPath.startsWith("/");
                if (needPoster && !hasPoster) continue;

                String title = normalizeAlphaNum(item.path("title").asText(""));
                String original = normalizeAlphaNum(item.path("original_title").asText(""));
                boolean exact = target.equals(title) || target.equals(original);
                boolean prefix = !exact && target.length() >= 6 && (title.startsWith(target) || original.startsWith(target));
                if (!exact && !prefix) continue;

                String itemLanguage = item.path("original_language").asText("");
                boolean languageKnown = language != null && !language.isBlank() && !itemLanguage.isBlank();
                if (languageKnown && !sameLanguage(language, itemLanguage)) continue;

                String date = item.path("release_date").asText("");
                int itemYear = date.length() >= 4 && date.substring(0, 4).matches("\\d{4}") ? Integer.parseInt(date.substring(0, 4)) : 0;
                if (releaseYear != null && itemYear > 0 && Math.abs(itemYear - releaseYear) > 1) continue;
                // Undated TMDB entries are usually announced films: only trust them for recent or upcoming releases.
                if (releaseYear != null && itemYear == 0 && releaseYear < thisYear - 1) continue;

                double score = (exact ? 100 : 50)
                        + (releaseYear != null && itemYear == releaseYear ? 30 : 0)
                        + (languageKnown ? 20 : 0)
                        + (hasPoster ? 5 : 0)
                        + Math.min(10, item.path("popularity").asDouble(0) / 10.0);
                if (score > bestScore) {
                    bestScore = score;
                    best = item;
                }
            }
            if (best == null) return null;
            String path = best.path("poster_path").asText("");
            return new TmdbMatch(best.path("id").asLong(0),
                    path.startsWith("/") ? tmdbImageBaseUrl + path : null,
                    best.path("vote_average").asDouble(0),
                    best.path("vote_count").asInt(0));
        } catch (Exception e) {
            log.debug("TMDB poster search failed for {}: {}", rawTitle, e.getMessage());
            return null;
        }
    }

    /** TMDB files Cantonese films as "cn" while Wikipedia lists call them Chinese ("zh"). */
    private static boolean sameLanguage(String a, String b) {
        String x = a.toLowerCase(Locale.ROOT);
        String y = b.toLowerCase(Locale.ROOT);
        if (x.equals(y)) return true;
        return (x.equals("zh") || x.equals("cn")) && (y.equals("zh") || y.equals("cn"));
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private ImdbMatch lookupImdbSuggestion(String rawTitle, Integer releaseYear, boolean includeYearInQuery) {
        if (rawTitle == null || rawTitle.isBlank()) return null;
        String clean = rawTitle.replaceAll("\\s*\\([^)]*\\)", "").trim();
        if (clean.isEmpty()) clean = rawTitle.trim();
        if (includeYearInQuery && releaseYear == null) return null;

        String lower = Normalizer.normalize(clean, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        if (includeYearInQuery) lower = lower + " " + releaseYear;
        char first = 'x';
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                first = c;
                break;
            }
        }

        try {
            String encoded = URLEncoder.encode(lower, StandardCharsets.UTF_8).replace("+", "%20");
            JsonNode root = restClient.get()
                    .uri(URI.create("https://v3.sg.media-imdb.com/suggestion/" + first + "/" + encoded + ".json"))
                    .header("User-Agent", USER_AGENT)
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("d")) return null;

            String normTarget = normalizeAlphaNum(clean);
            ImdbMatch best = null;
            int bestScore = -1;

            for (JsonNode item : root.path("d")) {
                String id = item.path("id").asText("");
                if (!id.startsWith("tt")) continue;
                String qid = item.path("qid").asText("");
                if (!qid.isEmpty() && !"movie".equalsIgnoreCase(qid) && !"tvMovie".equalsIgnoreCase(qid)) {
                    continue;
                }
                String label = item.path("l").asText("");
                String normLabel = normalizeAlphaNum(label);
                if (normLabel.isEmpty()) continue;

                int score = 0;
                if (normLabel.equals(normTarget)) score += 100;
                else if (normLabel.startsWith(normTarget) || normTarget.startsWith(normLabel)) score += 60;
                else if (normLabel.contains(normTarget) || normTarget.contains(normLabel)) score += 30;
                else continue;

                int itemYear = item.path("y").asInt(0);
                if (releaseYear != null && itemYear > 0) {
                    int diff = Math.abs(releaseYear - itemYear);
                    if (diff == 0) score += 50;
                    else if (diff == 1) score += 25;
                    else if (diff > 3) continue;
                }

                String imageUrl = item.path("i").path("imageUrl").asText("");
                if (!imageUrl.isBlank()) score += 20;

                if (score > bestScore) {
                    bestScore = score;
                    best = new ImdbMatch(
                            id,
                            imageUrl.isBlank() ? null : resizeAmazonPoster(imageUrl),
                            item.path("s").asText(null),
                            item.path("rank").asInt(0),
                            score - (imageUrl.isBlank() ? 0 : 20)
                    );
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    private String resizeAmazonPoster(String url) {
        // Use IMDb/Amazon CDN thumbnail width=600 so posters load crisp & fast
        if (url.endsWith("._V1_.jpg")) {
            return url.replace("._V1_.jpg", "._V1_UX600_.jpg");
        }
        return url;
    }

    /** "Mahakāli" and "Mahakali" compare equal; punctuation and spaces are ignored. */
    private String normalizeAlphaNum(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** matchScore: 100 for an identical title, +50 same year, +25 one year off. */
    private record ImdbMatch(String imdbId, String imageUrl, String cast, int rank, int matchScore) {}

    /**
     * The IMDb id of this film, only when IMDb lists a film with exactly this title released the same year or one
     * year off. Used for ratings, where a wrong match would show another film's scores.
     */
    public String findImdbIdStrict(String title, Integer year) {
        if (year == null) return null;
        ImdbMatch match = lookupImdbSuggestion(title, year, false);
        if (match == null || match.matchScore() < 125) {
            ImdbMatch withYear = lookupImdbSuggestion(title, year, true);
            if (withYear != null && (match == null || withYear.matchScore() > match.matchScore())) match = withYear;
        }
        return match != null && match.matchScore() >= 125 ? match.imdbId() : null;
    }
}
