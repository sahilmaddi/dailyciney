package com.dailyciney.service;

import com.dailyciney.model.AppSettings;
import com.dailyciney.model.Movie;
import com.dailyciney.model.TitleRating;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.TitleRatingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * IMDb and Rotten Tomatoes ratings for any film or series by IMDb id, for the streaming lists (most of those titles
 * aren't in the DailyCiney catalogue). IMDb ratings come from IMDb's daily file ({@link ImdbRatingsIndex}).
 * Rotten Tomatoes scores come from the catalogue when the film is in it, then Wikidata, then OMDb when an OMDb key
 * is set; answers (and "none found") are saved in the title_ratings table.
 */
@Service
public class TitleRatingsService {

    private static final Logger log = LoggerFactory.getLogger(TitleRatingsService.class);
    private static final String USER_AGENT = "DailyCiney/1.0 (personal film calendar; https://dailyciney.local)";
    private static final String WD_ROTTEN_TOMATOES = "Q105584";
    private static final String WD_RT_AVERAGE_METHOD = "Q108403540";
    private static final Duration KEEP_FOUND = Duration.ofDays(14);
    private static final Duration KEEP_MISSING = Duration.ofDays(5);
    private static final int SPARQL_BATCH = 120;
    /** OMDb's free key allows 1,000 requests a day, shared with the catalogue's ratings pass. */
    private static final int OMDB_DAILY_LIMIT = 150;
    private static final int OMDB_PER_CALL = 8;

    /** A title's ratings; any part may be null. */
    public record Ratings(String imdbId, Double imdb, Integer imdbVotes, Integer rt) {}

    private final ImdbRatingsIndex imdbIndex;
    private final TitleRatingRepository repository;
    private final MovieRepository movieRepository;
    private final AppSettingsRepository settingsRepository;
    private final RestClient http;
    private final String sparqlUrl;
    private final String omdbUrl;
    private final ReentrantLock fetchLock = new ReentrantLock();
    private final Map<LocalDate, AtomicInteger> omdbCalls = new ConcurrentHashMap<>();

    public TitleRatingsService(ImdbRatingsIndex imdbIndex,
                               TitleRatingRepository repository,
                               MovieRepository movieRepository,
                               AppSettingsRepository settingsRepository,
                               RestClient.Builder restClientBuilder,
                               @Value("${dailyciney.ratings.wikidata-sparql-url:https://query.wikidata.org/sparql}") String sparqlUrl,
                               @Value("${dailyciney.ratings.omdb-url:https://www.omdbapi.com/}") String omdbUrl) {
        this.imdbIndex = imdbIndex;
        this.repository = repository;
        this.movieRepository = movieRepository;
        this.settingsRepository = settingsRepository;
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(10));
        timeouts.setReadTimeout(Duration.ofSeconds(25));
        this.http = restClientBuilder.clone().requestFactory(timeouts).build();
        this.sparqlUrl = sparqlUrl;
        this.omdbUrl = omdbUrl;
    }

    /** True while IMDb's ratings file is still being read, so IMDb ratings may be missing for now. */
    public boolean imdbLoading() {
        imdbIndex.ensureLoaded();
        return !imdbIndex.ready() && (imdbIndex.isLoading() || imdbIndex.problem() == null);
    }

    /** IMDb rating only (instant). */
    public ImdbRatingsIndex.Rating imdb(String imdbId) {
        return imdbIndex.get(imdbId);
    }

    /** Rotten Tomatoes scores already known (saved or in the catalogue), without looking anything up. */
    public Map<String, Integer> knownRt(Collection<String> imdbIds) {
        Map<String, Integer> out = new HashMap<>();
        List<String> ids = clean(imdbIds);
        if (ids.isEmpty()) return out;
        for (TitleRating r : repository.findAllById(ids)) if (r.getRtScore() != null) out.put(r.getImdbId(), r.getRtScore());
        for (Movie m : movieRepository.findByImdbIdIn(ids)) {
            if (m.getRtScore() != null) out.putIfAbsent(m.getImdbId(), m.getRtScore());
        }
        return out;
    }

    /** The ids with no Rotten Tomatoes answer (a score, or "none found") or only an old one. */
    public Set<String> needingLookup(Collection<String> imdbIds) {
        List<String> ids = clean(imdbIds);
        Set<String> need = new LinkedHashSet<>(ids);
        Instant now = Instant.now();
        for (TitleRating r : repository.findAllById(ids)) {
            Duration keep = r.getRtScore() != null ? KEEP_FOUND : KEEP_MISSING;
            if (r.getCheckedAt().isAfter(now.minus(keep))) need.remove(r.getImdbId());
        }
        for (Movie m : movieRepository.findByImdbIdIn(ids)) if (m.getRtScore() != null) need.remove(m.getImdbId());
        return need;
    }

    /**
     * Ratings for these IMDb ids. With {@code lookUp}, Rotten Tomatoes scores that aren't known yet are fetched
     * (Wikidata, then OMDb) and saved first; this takes a second or two.
     */
    public Map<String, Ratings> ratings(Collection<String> imdbIds, boolean lookUp) {
        List<String> ids = clean(imdbIds);
        if (ids.isEmpty()) return Map.of();
        if (lookUp) {
            Set<String> need = needingLookup(ids);
            if (!need.isEmpty()) fetchRt(need);
        }
        Map<String, Integer> rt = knownRt(ids);
        Map<String, Ratings> out = new LinkedHashMap<>();
        for (String id : ids) {
            ImdbRatingsIndex.Rating r = imdbIndex.get(id);
            out.put(id, new Ratings(id, r == null ? null : r.rating(), r == null ? null : r.votes(), rt.get(id)));
        }
        return out;
    }

    // --- Rotten Tomatoes --------------------------------------------------------------------------------------

    private void fetchRt(Set<String> wanted) {
        fetchLock.lock();
        try {
            // Another request may have fetched some of them while this one waited.
            Set<String> need = needingLookup(wanted);
            if (need.isEmpty()) return;
            Map<String, Integer> found = new HashMap<>();
            Set<String> answered = new HashSet<>();
            List<String> list = new ArrayList<>(need);
            for (int i = 0; i < list.size(); i += SPARQL_BATCH) {
                List<String> batch = list.subList(i, Math.min(list.size(), i + SPARQL_BATCH));
                try {
                    found.putAll(wikidataRt(batch));
                    answered.addAll(batch);
                } catch (Exception e) {
                    log.info("Wikidata Rotten Tomatoes lookup failed: {}", e.getMessage());
                }
            }
            Map<String, String> sources = new HashMap<>();
            found.keySet().forEach(k -> sources.put(k, "WIKIDATA"));

            AppSettings settings = settingsRepository.findById(1L).orElse(null);
            String omdbKey = settings == null ? "" : settings.getOmdbApiKey().trim();
            if (!omdbKey.isEmpty()) {
                List<String> omdbFor = list.stream().filter(id -> !found.containsKey(id))
                        .filter(id -> {
                            ImdbRatingsIndex.Rating r = imdbIndex.get(id);
                            return r != null && r.votes() >= 1000; // well-known enough for a review score
                        })
                        .sorted(Comparator.comparingInt((String id) -> imdbIndex.get(id).votes()).reversed())
                        .limit(OMDB_PER_CALL).toList();
                for (String id : omdbFor) {
                    if (!omdbAllowed()) break;
                    try {
                        Integer score = omdbRt(omdbKey, id);
                        answered.add(id);
                        if (score != null) {
                            found.put(id, score);
                            sources.put(id, "OMDB");
                        }
                    } catch (Exception e) {
                        log.debug("OMDb lookup failed for {}: {}", id, e.getMessage());
                        break;
                    }
                }
            }

            Instant now = Instant.now();
            for (String id : answered) {
                try {
                    TitleRating row = repository.findById(id).orElseGet(() -> new TitleRating(id));
                    Integer score = found.get(id);
                    // Keep an older score if this lookup simply found nothing new.
                    if (score != null || row.getRtScore() == null) {
                        row.setRtScore(score);
                        row.setSource(score == null ? null : sources.get(id));
                    }
                    row.setCheckedAt(now);
                    repository.save(row);
                } catch (Exception e) {
                    log.debug("Couldn't save rating for {}: {}", id, e.getMessage());
                }
            }
        } finally {
            fetchLock.unlock();
        }
    }

    private Map<String, Integer> wikidataRt(List<String> imdbIds) {
        StringBuilder values = new StringBuilder();
        for (String id : imdbIds) values.append('"').append(id).append("\" ");
        String q = "SELECT ?imdb ?score ?method ?when WHERE { VALUES ?imdb { " + values + "} "
                + "?item wdt:P345 ?imdb . ?item p:P444 ?st . ?st ps:P444 ?score ; pq:P447 wd:" + WD_ROTTEN_TOMATOES + " . "
                + "OPTIONAL { ?st pq:P459 ?method } OPTIONAL { ?st pq:P585 ?when } }";
        JsonNode root = http.post()
                .uri(URI.create(sparqlUrl))
                .header(HttpHeaders.USER_AGENT, USER_AGENT)
                .header(HttpHeaders.ACCEPT, "application/sparql-results+json")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("query=" + URLEncoder.encode(q, StandardCharsets.UTF_8))
                .retrieve()
                .body(JsonNode.class);
        Map<String, Integer> best = new HashMap<>();
        Map<String, String> bestWhen = new HashMap<>();
        if (root == null) return best;
        for (JsonNode row : root.path("results").path("bindings")) {
            String imdb = RatingsService.value(row, "imdb");
            if (imdb == null) continue;
            if (WD_RT_AVERAGE_METHOD.equals(RatingsService.entity(row, "method"))) continue;
            Integer pct = RatingsService.percent(RatingsService.value(row, "score"));
            if (pct == null) continue;
            String when = Optional.ofNullable(RatingsService.value(row, "when")).orElse("");
            if (when.compareTo(bestWhen.getOrDefault(imdb, "")) >= 0) {
                best.put(imdb, pct);
                bestWhen.put(imdb, when);
            }
        }
        return best;
    }

    private Integer omdbRt(String key, String imdbId) {
        String url = omdbUrl + (omdbUrl.contains("?") ? "&" : "?") + "apikey=" + URLEncoder.encode(key, StandardCharsets.UTF_8)
                + "&i=" + imdbId;
        JsonNode root = http.get().uri(URI.create(url)).accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
        if (root == null) return null;
        if (!"True".equalsIgnoreCase(root.path("Response").asText())) {
            String err = root.path("Error").asText("");
            if (err.toLowerCase(Locale.ROOT).contains("limit") || err.toLowerCase(Locale.ROOT).contains("key")) {
                throw new IllegalStateException(err);
            }
            return null;
        }
        for (JsonNode r : root.path("Ratings")) {
            if ("Rotten Tomatoes".equalsIgnoreCase(r.path("Source").asText())) {
                return RatingsService.percent(r.path("Value").asText(""));
            }
        }
        return null;
    }

    private boolean omdbAllowed() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        omdbCalls.keySet().removeIf(d -> d.isBefore(today));
        return omdbCalls.computeIfAbsent(today, d -> new AtomicInteger()).incrementAndGet() <= OMDB_DAILY_LIMIT;
    }

    private static List<String> clean(Collection<String> imdbIds) {
        if (imdbIds == null) return List.of();
        return imdbIds.stream().filter(Objects::nonNull).map(String::strip)
                .filter(s -> s.matches("tt\\d{5,10}")).distinct().limit(300).toList();
    }
}
