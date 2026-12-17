package com.dailyciney.service;

import com.dailyciney.model.*;
import com.dailyciney.repository.MovieRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class WikidataGlobalSyncService {

    private static final Logger log = LoggerFactory.getLogger(WikidataGlobalSyncService.class);

    private final RestClient restClient;
    private final MovieRepository movieRepository;
    private final SyncStateWriter syncStateWriter;
    private final StarterCatalog starterCatalog;
    private final TransactionTemplate transactionTemplate;
    private final RatingsService ratingsService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${dailyciney.wikidata.sparql-url:https://query.wikidata.org/sparql}")
    private String sparqlUrl;

    public WikidataGlobalSyncService(
            RestClient.Builder restClientBuilder,
            MovieRepository movieRepository,
            SyncStateWriter syncStateWriter,
            StarterCatalog starterCatalog,
            TransactionTemplate transactionTemplate,
            RatingsService ratingsService) {
        this.ratingsService = ratingsService;
        this.restClient = restClientBuilder.build();
        this.movieRepository = movieRepository;
        this.syncStateWriter = syncStateWriter;
        this.starterCatalog = starterCatalog;
        this.transactionTemplate = transactionTemplate;
    }

    public boolean isRunning() {
        return running.get();
    }

    @Async
    public void syncWorldwideAsync() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        updateSyncState("RUNNING", "WIKIDATA_LIVE", 0, 1, 0, 0,
                "Querying Wikidata global film releases (no API key required)...");
        try {
            LocalDate today = LocalDate.now();
            LocalDate from = today.minusDays(45);
            LocalDate to = today.plusDays(90);

            String sparql = """
                    SELECT DISTINCT ?film ?filmLabel ?filmDescription ?pubDate ?countryCode ?langCode ?directorLabel ?runtime WHERE {
                      ?film wdt:P31 wd:Q11424 .
                      ?film wdt:P577 ?pubDate .
                      FILTER(?pubDate >= "%sT00:00:00Z"^^xsd:dateTime && ?pubDate <= "%sT23:59:59Z"^^xsd:dateTime)
                      OPTIONAL {
                        ?film wdt:P495 ?country .
                        ?country wdt:P297 ?countryCode .
                      }
                      OPTIONAL {
                        ?film wdt:P364 ?lang .
                        ?lang wdt:P218 ?langCode .
                      }
                      OPTIONAL { ?film wdt:P57 ?director . }
                      OPTIONAL { ?film wdt:P2047 ?runtime . }
                      SERVICE wikibase:label { bd:serviceParam wikibase:language "en,[AUTO_LANGUAGE]". }
                    }
                    ORDER BY DESC(?pubDate)
                    LIMIT 250
                    """.formatted(from, to);

            // URI.create: the query is already percent-encoded. Passing a String makes RestClient encode it a
            // second time ("%20" -> "%2520"), which Wikidata rejects, so this sync could never succeed.
            String encoded = URLEncoder.encode(sparql, StandardCharsets.UTF_8);
            JsonNode response = restClient.get()
                    .uri(URI.create(sparqlUrl + "?format=json&query=" + encoded))
                    .header("User-Agent", "DailyCiney/1.0 (https://dailyciney.local)")
                    .header("Accept", "application/sparql-results+json")
                    .retrieve()
                    .body(JsonNode.class);

            Set<String> countriesSeen = new HashSet<>();
            int synced = 0;

            if (response != null && response.path("results").path("bindings").isArray()) {
                for (JsonNode row : response.path("results").path("bindings")) {
                    String filmUri = row.path("film").path("value").asText("");
                    String qid = filmUri.contains("/") ? filmUri.substring(filmUri.lastIndexOf('/') + 1) : filmUri;
                    String title = row.path("filmLabel").path("value").asText("");
                    if (qid.isBlank() || title.isBlank() || title.equals(qid)) {
                        continue;
                    }
                    String dateRaw = row.path("pubDate").path("value").asText("");
                    if (dateRaw.length() < 10) continue;
                    LocalDate pubDate;
                    try {
                        pubDate = LocalDate.parse(dateRaw.substring(0, 10));
                    } catch (Exception e) {
                        continue;
                    }

                    String countryCode = CountryMetadata.normalizeCountryCode(row.path("countryCode").path("value").asText("WW"));
                    String langCode = row.path("langCode").path("value").asText("en");
                    String description = row.path("filmDescription").path("value").asText("");
                    String director = row.path("directorLabel").path("value").asText("");
                    int runtime = (int) Math.round(row.path("runtime").path("value").asDouble(0));

                    upsertWikidataFilm(qid, title, description, langCode, countryCode, pubDate, director, runtime, today);
                    countriesSeen.add(countryCode);
                    synced++;
                }
            }

            if (synced > 0) {
                starterCatalog.retireIfLiveDataPresent();
                syncStateWriter.markLiveSyncCompleted();
            }
            updateSyncState("COMPLETED", "WIKIDATA_LIVE", 1, 1, synced, countriesSeen.size(),
                    String.format("Wikidata live sync finished: %d global film releases across %d countries.",
                            synced, countriesSeen.size()));
        } catch (Exception ex) {
            log.warn("Wikidata live sync failed: {}", ex.getMessage());
            updateSyncState("FAILED", "WIKIDATA_LIVE", 0, 1, 0, 0,
                    "Wikidata sync failed: " + ex.getMessage());
        } finally {
            running.set(false);
            ratingsService.refreshAsync(false);
        }
    }

    private void upsertWikidataFilm(
            String qid, String title, String description, String langCode,
            String countryCode, LocalDate pubDate, String director, int runtime, LocalDate today) {
        transactionTemplate.executeWithoutResult(st -> {
            Movie movie = movieRepository.findByWikidataId(qid).orElseGet(Movie::new);
            movie.setWikidataId(qid);
            movie.setTitle(title.length() > 480 ? title.substring(0, 480) : title);
            if (movie.getOriginalTitle() == null || movie.getOriginalTitle().isBlank()) {
                movie.setOriginalTitle(movie.getTitle());
            }
            if (!description.isBlank() && (movie.getOverview() == null || movie.getOverview().isBlank())) {
                movie.setOverview(description);
            }
            movie.setOriginalLanguage(langCode);
            movie.setOriginalLanguageName(CountryMetadata.languageName(langCode));
            movie.setOriginCountries(countryCode);
            if (!director.isBlank()) movie.setDirector(director);
            if (runtime > 0) movie.setRuntimeMinutes(runtime);
            if (movie.getPrimaryReleaseDate() == null || pubDate.isBefore(movie.getPrimaryReleaseDate())) {
                movie.setPrimaryReleaseDate(pubDate);
            }
            movie.setSource("WIKIDATA_LIVE");
            movie.setLastSyncedAt(Instant.now());

            boolean hasCountryDate = movie.getCountryReleases().stream()
                    .anyMatch(cr -> countryCode.equals(cr.getCountryCode()) && pubDate.equals(cr.getReleaseDate()));
            if (!hasCountryDate) {
                CountryRelease cr = new CountryRelease();
                cr.setCountryCode(countryCode);
                cr.setCountryName(CountryMetadata.countryName(countryCode));
                cr.setContinent(CountryMetadata.continent(countryCode));
                cr.setReleaseDate(pubDate);
                cr.setReleaseType(ReleaseType.THEATRICAL);
                cr.setNote("Wikidata worldwide record");
                movie.addCountryRelease(cr);
            }

            movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));
            movieRepository.save(movie);
        });
    }

    private void updateSyncState(
            String status, String provider, int pagesFetched, int totalPages,
            int moviesSynced, int countriesDiscovered, String message) {
        syncStateWriter.update(status, provider, pagesFetched, totalPages, moviesSynced, countriesDiscovered, message);
    }
}
