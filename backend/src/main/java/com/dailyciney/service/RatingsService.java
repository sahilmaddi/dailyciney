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
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Collects ratings from other sites for every film:
 * <ol>
 *   <li>Links films to Wikidata (through their Wikipedia article) and finds IMDb ids (Wikidata first, then a strict
 *       IMDb title + year search).</li>
 *   <li>Wikidata: Rotten Tomatoes / Metacritic / Letterboxd / TMDB page ids and any review scores it records.</li>
 *   <li>IMDb's daily ratings file (datasets.imdbws.com): IMDb rating and vote count for every film with an IMDb id.</li>
 *   <li>OMDb, if a free key is set: Rotten Tomatoes and Metacritic scores for newer films (1,000 requests a day).</li>
 *   <li>TMDB, if a key is set: the TMDB rating.</li>
 * </ol>
 * It runs after every sync and poster check, and when an OMDb or TMDB key is added. Every step is optional:
 * if a site can't be reached the others still run.
 */
@Service
public class RatingsService {

    private static final Logger log = LoggerFactory.getLogger(RatingsService.class);
    private static final String USER_AGENT = "DailyCiney/1.0 (personal film calendar; https://dailyciney.local)";

    /** Wikidata items for review aggregators and the "review score by" methods we read. */
    private static final String WD_ROTTEN_TOMATOES = "Q105584";
    private static final String WD_METACRITIC = "Q150248";
    private static final String WD_IMDB = "Q37312";
    private static final String WD_RT_AVERAGE_METHOD = "Q108403540"; // average rating, not the Tomatometer

    private static final Duration LOOKUP_RETRY = Duration.ofDays(3);
    private static final Duration OMDB_REFRESH = Duration.ofDays(14);
    private static final Duration IMDB_FILE_REFRESH = Duration.ofHours(20);
    private static final int OMDB_DAILY_LIMIT = 900;
    private static final int MAX_SEARCHES_PER_RUN = 400;
    private static final int SPARQL_BATCH = 150;

    private final MovieRepository movieRepository;
    private final AppSettingsRepository appSettingsRepository;
    private final PosterResolverService posterResolver;
    private final SyncStateWriter syncStateWriter;
    private final TransactionTemplate tx;
    private final RestClient http;
    private final HttpClient download = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();
    private final String sparqlUrl;
    private final String imdbRatingsUrl;
    private final String omdbUrl;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean rerunRequested = new AtomicBoolean(false);
    private final AtomicReference<Instant> imdbFileLoadedAt = new AtomicReference<>();
    private final Map<LocalDate, AtomicInteger> omdbCalls = new ConcurrentHashMap<>();

    public RatingsService(MovieRepository movieRepository,
                          AppSettingsRepository appSettingsRepository,
                          PosterResolverService posterResolver,
                          SyncStateWriter syncStateWriter,
                          TransactionTemplate tx,
                          RestClient.Builder restClientBuilder,
                          @Value("${dailyciney.ratings.wikidata-sparql-url:https://query.wikidata.org/sparql}") String sparqlUrl,
                          @Value("${dailyciney.ratings.imdb-ratings-url:https://datasets.imdbws.com/title.ratings.tsv.gz}") String imdbRatingsUrl,
                          @Value("${dailyciney.ratings.omdb-url:https://www.omdbapi.com/}") String omdbUrl) {
        this.movieRepository = movieRepository;
        this.appSettingsRepository = appSettingsRepository;
        this.posterResolver = posterResolver;
        this.syncStateWriter = syncStateWriter;
        this.tx = tx;
        this.http = restClientBuilder.clone().build();
        this.sparqlUrl = sparqlUrl;
        this.imdbRatingsUrl = imdbRatingsUrl;
        this.omdbUrl = omdbUrl;
    }

    public boolean isRunning() {
        return running.get();
    }

    /** Runs in the background; if a pass is already running, one more runs right after it. */
    @Async
    public void refreshAsync(boolean force) {
        refresh(force);
    }

    /**
     * Refreshes every film now: downloads IMDb's file again and repeats the searches. OMDb is only asked about
     * films it hasn't seen in two weeks, so the free daily quota isn't spent on one click; with newOmdbKey (a key
     * was just saved) every film is asked again.
     */
    @Async
    public void refreshEverythingAsync(boolean newOmdbKey) {
        if (newOmdbKey) movieRepository.clearRatingsLookups();
        imdbFileLoadedAt.set(null);
        refresh(true);
    }

    public void refresh(boolean force) {
        if (!running.compareAndSet(false, true)) {
            rerunRequested.set(true);
            return;
        }
        try {
            status("RUNNING", "Updating ratings from IMDb, Rotten Tomatoes and Metacritic...");
            Summary summary = new Summary();
            List<Long> ids = movieRepository.findAllExceptSource(StarterCatalog.SOURCE).stream().map(Movie::getId).toList();

            safely("Wikipedia links", () -> linkWikidataFromWikipedia(ids, summary));
            safely("IMDb ids", () -> findImdbIds(ids, force, summary));
            safely("Wikidata", () -> readWikidata(ids, summary));
            safely("IMDb ratings", () -> readImdbRatingsFile(ids, force, summary));
            AppSettings settings = appSettingsRepository.findById(1L).orElse(null);
            if (settings != null && !settings.getOmdbApiKey().isBlank()) {
                safely("OMDb", () -> readOmdb(ids, settings.getOmdbApiKey().trim(), summary));
            }
            if (posterResolver.hasTmdbKey()) {
                safely("TMDB", () -> readTmdb(ids, force, summary));
            }
            String message = summary.message();
            log.info("Ratings pass finished: {}", message);
            status("COMPLETED", message);
        } catch (Exception e) {
            log.warn("Ratings pass failed: {}", e.getMessage());
            status("FAILED", "Could not update ratings: " + e.getMessage());
        } finally {
            running.set(false);
            if (rerunRequested.getAndSet(false)) refresh(false);
        }
    }

    // --- 1. Links and ids ---------------------------------------------------------------------------------------

    /** Films with a Wikipedia article but no Wikidata id: look the item up through the article's sitelink. */
    void linkWikidataFromWikipedia(List<Long> ids, Summary summary) {
        Map<String, Long> byTitle = new LinkedHashMap<>();
        forEachMovie(ids, m -> {
            if (blank(m.getWikidataId()) && !blank(m.getWikipediaTitle())) {
                byTitle.putIfAbsent(m.getWikipediaTitle().replace('_', ' ').strip(), m.getId());
            }
        });
        List<String> titles = new ArrayList<>(byTitle.keySet());
        for (int i = 0; i < titles.size(); i += SPARQL_BATCH) {
            List<String> batch = titles.subList(i, Math.min(titles.size(), i + SPARQL_BATCH));
            String values = batch.stream().map(t -> "\"" + sparqlString(t) + "\"@en").reduce((a, b) -> a + " " + b).orElse("");
            String q = "SELECT ?item ?title WHERE { VALUES ?title { " + values + " } "
                    + "?article schema:about ?item ; schema:isPartOf <https://en.wikipedia.org/> ; schema:name ?title . }";
            for (JsonNode row : sparql(q)) {
                String qid = entity(row, "item");
                Long movieId = byTitle.get(row.path("title").path("value").asText());
                if (qid == null || movieId == null) continue;
                update(movieId, m -> {
                    if (blank(m.getWikidataId()) && movieRepository.findByWikidataId(qid).isEmpty()) {
                        m.setWikidataId(qid);
                        summary.linked++;
                    }
                });
            }
        }
    }

    /** IMDb ids: from Wikidata for linked films, else a strict IMDb search (identical title, same or adjacent year). */
    void findImdbIds(List<Long> ids, boolean force, Summary summary) {
        Map<String, Long> byQid = new LinkedHashMap<>();
        forEachMovie(ids, m -> {
            if (blank(m.getImdbId()) && !blank(m.getWikidataId())) byQid.put(m.getWikidataId(), m.getId());
        });
        List<String> qids = new ArrayList<>(byQid.keySet());
        for (int i = 0; i < qids.size(); i += SPARQL_BATCH) {
            List<String> batch = qids.subList(i, Math.min(qids.size(), i + SPARQL_BATCH));
            String q = "SELECT ?item ?imdb WHERE { VALUES ?item { " + wdValues(batch) + " } ?item wdt:P345 ?imdb . }";
            for (JsonNode row : sparql(q)) {
                String qid = entity(row, "item");
                String imdb = row.path("imdb").path("value").asText("");
                Long movieId = byQid.get(qid);
                if (movieId != null && imdb.matches("tt\\d{5,10}")) {
                    update(movieId, m -> {
                        if (blank(m.getImdbId())) {
                            m.setImdbId(imdb);
                            summary.imdbIds++;
                        }
                    });
                }
            }
        }

        // Strict IMDb search for the rest (released or within a month of release), a few hundred per run.
        Instant retryBefore = Instant.now().minus(LOOKUP_RETRY);
        LocalDate soon = LocalDate.now().plusDays(31);
        List<Movie> toSearch = new ArrayList<>();
        forEachMovie(ids, m -> {
            if (blank(m.getImdbId()) && m.getPrimaryReleaseDate() != null && !m.getPrimaryReleaseDate().isAfter(soon)
                    && (force || m.getRatingsLookupAt() == null || m.getRatingsLookupAt().isBefore(retryBefore))) {
                toSearch.add(m);
            }
        });
        toSearch.sort(Comparator.comparing(Movie::getPrimaryReleaseDate).reversed());
        List<Movie> limited = toSearch.subList(0, Math.min(MAX_SEARCHES_PER_RUN, toSearch.size()));
        AtomicInteger done = new AtomicInteger();
        parallel(limited, 6, m -> {
            String imdb = posterResolver.findImdbIdStrict(m.getTitle(), m.getPrimaryReleaseDate().getYear());
            update(m.getId(), fresh -> {
                fresh.setRatingsLookupAt(Instant.now());
                if (imdb != null && blank(fresh.getImdbId())) {
                    fresh.setImdbId(imdb);
                    summary.imdbIds++;
                }
            });
            int n = done.incrementAndGet();
            if (n % 25 == 0) status("RUNNING", String.format("Finding films on IMDb (%d/%d)...", n, limited.size()));
        });
    }

    // --- 2. Wikidata: page ids and review scores --------------------------------------------------------------

    void readWikidata(List<Long> ids, Summary summary) {
        Map<String, List<Long>> byQid = new LinkedHashMap<>();
        Map<String, List<Long>> byImdb = new LinkedHashMap<>();
        forEachMovie(ids, m -> {
            if (!blank(m.getWikidataId())) byQid.computeIfAbsent(m.getWikidataId(), k -> new ArrayList<>()).add(m.getId());
            else if (!blank(m.getImdbId())) byImdb.computeIfAbsent(m.getImdbId(), k -> new ArrayList<>()).add(m.getId());
        });

        // Films known only by IMDb id: find their Wikidata item first.
        List<String> imdbIds = new ArrayList<>(byImdb.keySet());
        for (int i = 0; i < imdbIds.size(); i += SPARQL_BATCH) {
            List<String> batch = imdbIds.subList(i, Math.min(imdbIds.size(), i + SPARQL_BATCH));
            String values = batch.stream().map(t -> "\"" + sparqlString(t) + "\"").reduce((a, b) -> a + " " + b).orElse("");
            String q = "SELECT ?item ?imdb WHERE { VALUES ?imdb { " + values + " } ?item wdt:P345 ?imdb . }";
            for (JsonNode row : sparql(q)) {
                String qid = entity(row, "item");
                List<Long> movieIds = byImdb.get(row.path("imdb").path("value").asText());
                if (qid != null && movieIds != null) byQid.computeIfAbsent(qid, k -> new ArrayList<>()).addAll(movieIds);
            }
        }

        List<String> qids = new ArrayList<>(byQid.keySet());
        for (int i = 0; i < qids.size(); i += SPARQL_BATCH) {
            List<String> batch = qids.subList(i, Math.min(qids.size(), i + SPARQL_BATCH));
            String idsQuery = "SELECT ?item ?rt ?mc ?lb ?tmdb WHERE { VALUES ?item { " + wdValues(batch) + " } "
                    + "OPTIONAL { ?item wdt:P1258 ?rt } OPTIONAL { ?item wdt:P1712 ?mc } "
                    + "OPTIONAL { ?item wdt:P6127 ?lb } OPTIONAL { ?item wdt:P4947 ?tmdb } }";
            Map<String, String[]> pageIds = new HashMap<>();
            for (JsonNode row : sparql(idsQuery)) {
                String qid = entity(row, "item");
                if (qid == null) continue;
                String[] v = pageIds.computeIfAbsent(qid, k -> new String[4]);
                v[0] = first(v[0], value(row, "rt"));
                v[1] = first(v[1], value(row, "mc"));
                v[2] = first(v[2], value(row, "lb"));
                v[3] = first(v[3], value(row, "tmdb"));
            }
            String scoresQuery = "SELECT ?item ?score ?by ?method ?when ?n WHERE { VALUES ?item { " + wdValues(batch) + " } "
                    + "?item p:P444 ?st . ?st ps:P444 ?score ; pq:P447 ?by . "
                    + "FILTER(?by IN (wd:" + WD_ROTTEN_TOMATOES + ", wd:" + WD_METACRITIC + ", wd:" + WD_IMDB + ")) "
                    + "OPTIONAL { ?st pq:P459 ?method } OPTIONAL { ?st pq:P585 ?when } OPTIONAL { ?st pq:P7887 ?n } }";
            Map<String, Scores> scores = new HashMap<>();
            for (JsonNode row : sparql(scoresQuery)) {
                String qid = entity(row, "item");
                if (qid != null) scores.computeIfAbsent(qid, k -> new Scores()).add(row);
            }

            for (String qid : batch) {
                String[] v = pageIds.get(qid);
                Scores s = scores.get(qid);
                for (Long movieId : byQid.get(qid)) {
                    update(movieId, m -> {
                        boolean changed = false;
                        if (v != null) {
                            // Page ids only build links, so they don't count as a rating change.
                            if (v[0] != null && v[0].matches("[a-z]/[A-Za-z0-9_\\-]+")) m.setRtId(v[0]);
                            if (v[1] != null && v[1].matches("movie/[a-z0-9\\-]+")) m.setMetacriticId(v[1]);
                            if (v[2] != null && v[2].matches("[a-z0-9\\-]+")) m.setLetterboxdId(v[2]);
                            if (v[3] != null && v[3].matches("\\d+") && m.getTmdbId() == null) m.setTmdbRef(v[3]);
                        }
                        if (s != null) {
                            if (s.rt != null && !s.rt.equals(m.getRtScore())) { m.setRtScore(s.rt); changed = true; summary.rt++; }
                            if (s.mc != null && !s.mc.equals(m.getMetascore())) { m.setMetascore(s.mc); changed = true; summary.mc++; }
                            // IMDb's own file is fresher; Wikidata's IMDb score is only a fallback.
                            if (s.imdb != null && m.getImdbRating() == null) {
                                m.setImdbRating(s.imdb);
                                m.setImdbVotes(s.imdbVotes);
                                changed = true;
                            }
                        }
                        if (changed) m.setRatingsUpdatedAt(Instant.now());
                    });
                }
            }
            status("RUNNING", String.format("Reading Wikidata (%d/%d)...", Math.min(qids.size(), i + SPARQL_BATCH), qids.size()));
        }
    }

    /** Review scores from Wikidata rows; keeps the most recent value per site. */
    static final class Scores {
        Integer rt; String rtWhen = "";
        Integer mc; String mcWhen = "";
        Double imdb; Integer imdbVotes; String imdbWhen = "";

        void add(JsonNode row) {
            String by = entity(row, "by");
            String method = entity(row, "method");
            String score = value(row, "score");
            String when = Optional.ofNullable(value(row, "when")).orElse("");
            if (score == null || by == null) return;
            switch (by) {
                case WD_ROTTEN_TOMATOES -> {
                    if (WD_RT_AVERAGE_METHOD.equals(method)) return;
                    Integer pct = percent(score);
                    if (pct != null && when.compareTo(rtWhen) >= 0) { rt = pct; rtWhen = when; }
                }
                case WD_METACRITIC -> {
                    Integer outOf100 = outOf(score, 100);
                    if (outOf100 != null && when.compareTo(mcWhen) >= 0) { mc = outOf100; mcWhen = when; }
                }
                case WD_IMDB -> {
                    Double ten = outOfTen(score);
                    if (ten != null && when.compareTo(imdbWhen) >= 0) {
                        imdb = ten;
                        imdbWhen = when;
                        String n = value(row, "n");
                        imdbVotes = n != null && n.matches("\\d+(\\.\\d+)?") ? (int) Double.parseDouble(n) : null;
                    }
                }
                default -> { }
            }
        }
    }

    // --- 3. IMDb ratings file -------------------------------------------------------------------------------

    /** Streams IMDb's daily title.ratings.tsv.gz (about 8 MB) and keeps the rows for our films. */
    void readImdbRatingsFile(List<Long> ids, boolean force, Summary summary) throws Exception {
        Instant last = imdbFileLoadedAt.get();
        if (!force && last != null && last.isAfter(Instant.now().minus(IMDB_FILE_REFRESH))) return;

        Map<String, List<Long>> byImdb = new HashMap<>();
        forEachMovie(ids, m -> {
            if (!blank(m.getImdbId())) byImdb.computeIfAbsent(m.getImdbId(), k -> new ArrayList<>()).add(m.getId());
        });
        if (byImdb.isEmpty()) return;
        status("RUNNING", "Downloading IMDb ratings...");

        HttpRequest request = HttpRequest.newBuilder(URI.create(imdbRatingsUrl))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofMinutes(5))
                .GET().build();
        HttpResponse<InputStream> response = download.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IllegalStateException("IMDb ratings file answered HTTP " + response.statusCode());
        }
        Map<Long, double[]> found = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(response.body(), 1 << 16), StandardCharsets.UTF_8), 1 << 16)) {
            String line = reader.readLine(); // header: tconst averageRating numVotes
            while ((line = reader.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                List<Long> movieIds = byImdb.get(line.substring(0, tab));
                if (movieIds == null) continue;
                String[] parts = line.split("\t");
                if (parts.length < 3) continue;
                try {
                    double rating = Double.parseDouble(parts[1]);
                    double votes = Double.parseDouble(parts[2]);
                    for (Long id : movieIds) found.put(id, new double[]{rating, votes});
                } catch (NumberFormatException ignored) {
                    // malformed row
                }
            }
        }
        for (Map.Entry<Long, double[]> e : found.entrySet()) {
            double rating = e.getValue()[0];
            int votes = (int) e.getValue()[1];
            update(e.getKey(), m -> {
                if (!Objects.equals(m.getImdbRating(), rating) || !Objects.equals(m.getImdbVotes(), votes)) {
                    m.setImdbRating(rating);
                    m.setImdbVotes(votes);
                    m.setRatingsUpdatedAt(Instant.now());
                }
            });
        }
        summary.imdb = found.size();
        imdbFileLoadedAt.set(Instant.now());
    }

    // --- 4. OMDb (optional key) -------------------------------------------------------------------------------

    void readOmdb(List<Long> ids, String apiKey, Summary summary) {
        LocalDate today = LocalDate.now();
        Instant refreshBefore = Instant.now().minus(OMDB_REFRESH);
        List<Movie> candidates = new ArrayList<>();
        forEachMovie(ids, m -> {
            boolean released = m.getPrimaryReleaseDate() != null && !m.getPrimaryReleaseDate().isAfter(today);
            boolean missing = m.getRtScore() == null || m.getMetascore() == null || m.getImdbRating() == null;
            boolean due = m.getOmdbCheckedAt() == null || m.getOmdbCheckedAt().isBefore(refreshBefore);
            if (released && missing && due) candidates.add(m);
        });
        candidates.sort(Comparator.comparing(Movie::getPrimaryReleaseDate).reversed());
        AtomicInteger used = omdbCalls.computeIfAbsent(today, d -> new AtomicInteger());
        omdbCalls.keySet().removeIf(d -> d.isBefore(today));
        int done = 0;
        for (Movie m : candidates) {
            if (used.get() >= OMDB_DAILY_LIMIT) {
                summary.omdbProblem = "OMDb's free daily limit is used up; the remaining films are checked tomorrow";
                break;
            }
            used.incrementAndGet();
            String url = omdbUrl + (omdbUrl.contains("?") ? "&" : "?") + "apikey=" + enc(apiKey)
                    + (blank(m.getImdbId())
                    ? "&type=movie&t=" + enc(m.getTitle()) + "&y=" + m.getPrimaryReleaseDate().getYear()
                    : "&i=" + enc(m.getImdbId()));
            JsonNode j;
            try {
                j = http.get().uri(URI.create(url)).header(HttpHeaders.USER_AGENT, USER_AGENT)
                        .accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
            } catch (Exception e) {
                String msg = String.valueOf(e.getMessage());
                if (msg.contains("401") || msg.contains("limit")) {
                    log.warn("OMDb refused the request ({}); skipping OMDb for now", msg);
                    summary.omdbProblem = msg.contains("limit") ? "OMDb's daily limit was reached" : "OMDb didn't accept the key";
                    break;
                }
                continue;
            }
            if (j == null) continue;
            if (!"True".equalsIgnoreCase(j.path("Response").asText())) {
                String err = j.path("Error").asText("");
                if (err.toLowerCase(Locale.ROOT).contains("limit") || err.toLowerCase(Locale.ROOT).contains("invalid api key")) {
                    summary.omdbProblem = err;
                    break;
                }
                update(m.getId(), fresh -> fresh.setOmdbCheckedAt(Instant.now()));
                continue;
            }
            // When searching by title, only trust an identical title released within a year.
            if (blank(m.getImdbId())) {
                String yearText = j.path("Year").asText("");
                int y = yearText.length() >= 4 && yearText.substring(0, 4).matches("\\d{4}") ? Integer.parseInt(yearText.substring(0, 4)) : 0;
                if (!norm(j.path("Title").asText("")).equals(norm(m.getTitle()))
                        || Math.abs(y - m.getPrimaryReleaseDate().getYear()) > 1) {
                    update(m.getId(), fresh -> fresh.setOmdbCheckedAt(Instant.now()));
                    continue;
                }
            }
            JsonNode body = j;
            update(m.getId(), fresh -> {
                fresh.setOmdbCheckedAt(Instant.now());
                boolean changed = false;
                String imdbId = body.path("imdbID").asText("");
                if (blank(fresh.getImdbId()) && imdbId.matches("tt\\d{5,10}")) {
                    fresh.setImdbId(imdbId);
                    summary.imdbIds++;
                }
                for (JsonNode r : body.path("Ratings")) {
                    String source = r.path("Source").asText("");
                    String value = r.path("Value").asText("");
                    if (source.equals("Rotten Tomatoes")) {
                        Integer pct = percent(value);
                        if (pct != null && !pct.equals(fresh.getRtScore())) { fresh.setRtScore(pct); changed = true; summary.rt++; }
                    } else if (source.equals("Metacritic")) {
                        Integer mc = outOf(value, 100);
                        if (mc != null && !mc.equals(fresh.getMetascore())) { fresh.setMetascore(mc); changed = true; summary.mc++; }
                    }
                }
                Double imdb = outOfTen(body.path("imdbRating").asText("") + "/10");
                if (imdb != null && fresh.getImdbRating() == null) {
                    fresh.setImdbRating(imdb);
                    String votes = body.path("imdbVotes").asText("").replace(",", "");
                    fresh.setImdbVotes(votes.matches("\\d+") ? Integer.parseInt(votes) : null);
                    changed = true;
                }
                if (changed) fresh.setRatingsUpdatedAt(Instant.now());
            });
            if (++done % 25 == 0) status("RUNNING", String.format("Asking OMDb (%d/%d)...", done, candidates.size()));
        }
    }

    // --- 5. TMDB (optional key) -------------------------------------------------------------------------------

    void readTmdb(List<Long> ids, boolean force, Summary summary) {
        Instant retryBefore = Instant.now().minus(LOOKUP_RETRY);
        LocalDate today = LocalDate.now();
        List<Movie> candidates = new ArrayList<>();
        forEachMovie(ids, m -> {
            boolean noRating = m.getTmdbId() == null && (m.getVoteCount() == null || m.getVoteCount() == 0);
            boolean released = m.getPrimaryReleaseDate() != null && !m.getPrimaryReleaseDate().isAfter(today);
            boolean due = force || m.getRatingsLookupAt() == null || m.getRatingsLookupAt().isBefore(retryBefore)
                    || m.getTmdbRef() == null;
            if (noRating && released && due) candidates.add(m);
        });
        List<Movie> limited = candidates.subList(0, Math.min(MAX_SEARCHES_PER_RUN, candidates.size()));
        parallel(limited, 4, m -> {
            PosterResolverService.TmdbMatch match = posterResolver.lookupTmdbMatch(m.getTitle(),
                    m.getPrimaryReleaseDate().getYear(), m.getOriginalLanguage(), false);
            update(m.getId(), fresh -> {
                fresh.setRatingsLookupAt(Instant.now());
                if (match == null) return;
                if (fresh.getTmdbId() == null && match.id() > 0) fresh.setTmdbRef(String.valueOf(match.id()));
                if (match.voteCount() > 0) {
                    fresh.setVoteAverage(match.voteAverage());
                    fresh.setVoteCount(match.voteCount());
                    fresh.setRatingsUpdatedAt(Instant.now());
                    summary.tmdb++;
                }
                if (fresh.getPosterUrl() == null && match.posterUrl() != null) fresh.setPosterUrl(match.posterUrl());
            });
        });
    }

    // --- helpers ----------------------------------------------------------------------------------------------

    /** Totals for the status message. */
    static final class Summary {
        int linked, imdbIds, imdb, rt, mc, tmdb;
        String omdbProblem;

        String message() {
            StringBuilder b = new StringBuilder("Ratings updated: ")
                    .append(imdb).append(" from IMDb");
            if (rt > 0) b.append(", ").append(rt).append(" new Rotten Tomatoes");
            if (mc > 0) b.append(", ").append(mc).append(" new Metacritic");
            if (tmdb > 0) b.append(", ").append(tmdb).append(" from TMDB");
            if (imdbIds > 0) b.append(". Found ").append(imdbIds).append(imdbIds == 1 ? " more film" : " more films").append(" on IMDb");
            b.append('.');
            if (omdbProblem != null) b.append(" (").append(omdbProblem).append(".)");
            return b.toString();
        }
    }

    private interface Step { void run() throws Exception; }

    private void safely(String name, Step step) {
        try {
            step.run();
        } catch (Exception e) {
            log.warn("Ratings step '{}' skipped: {}", name, e.getMessage());
        }
    }

    private void forEachMovie(List<Long> ids, Consumer<Movie> action) {
        for (int i = 0; i < ids.size(); i += 200) {
            List<Long> chunk = ids.subList(i, Math.min(ids.size(), i + 200));
            tx.executeWithoutResult(s -> movieRepository.findAllById(chunk).forEach(action));
        }
    }

    private void update(Long movieId, Consumer<Movie> change) {
        try {
            tx.executeWithoutResult(s -> movieRepository.findById(movieId).ifPresent(m -> {
                change.accept(m);
                movieRepository.save(m);
            }));
        } catch (Exception e) {
            // The film may have been removed by a sync running at the same time.
            log.debug("Rating update skipped for movie {}: {}", movieId, e.getMessage());
        }
    }

    private void parallel(List<Movie> movies, int threads, Consumer<Movie> work) {
        if (movies.isEmpty()) return;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (Movie m : movies) {
                pool.submit(() -> {
                    try {
                        work.accept(m);
                    } catch (Exception e) {
                        log.debug("Rating lookup skipped for {}: {}", m.getTitle(), e.getMessage());
                    }
                });
            }
            pool.shutdown();
            pool.awaitTermination(30, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
    }

    private Iterable<JsonNode> sparql(String query) {
        String form = "query=" + enc(query);
        JsonNode root = http.post()
                .uri(URI.create(sparqlUrl))
                .header(HttpHeaders.USER_AGENT, USER_AGENT)
                .header(HttpHeaders.ACCEPT, "application/sparql-results+json")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JsonNode.class);
        return root == null ? List.of() : root.path("results").path("bindings");
    }

    private void status(String status, String message) {
        syncStateWriter.update(status, "RATINGS", 0, 0, 0, 0, message);
    }

    private static final Pattern QID = Pattern.compile("Q\\d+");

    private static String wdValues(List<String> qids) {
        StringBuilder b = new StringBuilder();
        for (String q : qids) if (QID.matcher(q).matches()) b.append("wd:").append(q).append(' ');
        return b.toString();
    }

    /** The Q-id at the end of an entity URI, or null. */
    static String entity(JsonNode row, String field) {
        String v = row.path(field).path("value").asText("");
        int slash = v.lastIndexOf('/');
        String id = slash >= 0 ? v.substring(slash + 1) : v;
        return QID.matcher(id).matches() ? id : null;
    }

    static String value(JsonNode row, String field) {
        String v = row.path(field).path("value").asText("");
        return v.isBlank() ? null : v.strip();
    }

    private static final Pattern PERCENT = Pattern.compile("^(\\d{1,3})\\s*%$");
    private static final Pattern FRACTION = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*/\\s*(\\d+(?:\\.\\d+)?)$");

    static Integer percent(String s) {
        if (s == null) return null;
        Matcher m = PERCENT.matcher(s.strip());
        if (!m.matches()) return null;
        int v = Integer.parseInt(m.group(1));
        return v <= 100 ? v : null;
    }

    /** "74/100" -> 74 (only when the scale matches). */
    static Integer outOf(String s, int scale) {
        if (s == null) return null;
        Matcher m = FRACTION.matcher(s.strip());
        if (!m.matches() || Double.parseDouble(m.group(2)) != scale) return null;
        double v = Double.parseDouble(m.group(1));
        return v >= 0 && v <= scale ? (int) Math.round(v) : null;
    }

    /** "8.1/10" -> 8.1 */
    static Double outOfTen(String s) {
        if (s == null) return null;
        Matcher m = FRACTION.matcher(s.strip());
        if (!m.matches() || Double.parseDouble(m.group(2)) != 10) return null;
        double v = Double.parseDouble(m.group(1));
        return v >= 0 && v <= 10 ? v : null;
    }

    private static String sparqlString(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String first(String a, String b) {
        return a != null ? a : b;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String norm(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
