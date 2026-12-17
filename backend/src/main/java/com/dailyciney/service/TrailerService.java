package com.dailyciney.service;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.SocialDtos.TrailerDto;
import com.dailyciney.model.Movie;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.service.tmdb.TmdbClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Finds a film's trailer on TMDB (YouTube) and remembers it; without a key, offers a YouTube search instead. */
@Service
public class TrailerService {

    private static final Logger log = LoggerFactory.getLogger(TrailerService.class);
    private static final Duration KEEP_FOUND = Duration.ofDays(30);
    /** A film with no trailer yet often gets one close to release, so look again sooner. */
    private static final Duration KEEP_MISSING = Duration.ofDays(3);

    private final MovieRepository movies;
    private final TmdbClient tmdb;
    private final TransactionTemplate tx;

    public TrailerService(MovieRepository movies, TmdbClient tmdb, TransactionTemplate tx) {
        this.movies = movies;
        this.tmdb = tmdb;
        this.tx = tx;
    }

    public TrailerDto trailer(long movieId) {
        return tx.execute(s -> {
            Movie m = movies.findById(movieId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That film isn't in DailyCiney."));
            String query = m.getTitle() + (m.getPrimaryReleaseDate() == null ? "" : " " + m.getPrimaryReleaseDate().getYear())
                    + " trailer";
            String search = "https://www.youtube.com/results?search_query=" + TmdbClient.enc(query);
            boolean configured = tmdb.hasKey();
            String known = m.getTrailerKey();
            Instant checked = m.getTrailerCheckedAt();
            boolean fresh = known != null && checked != null
                    && checked.isAfter(Instant.now().minus(known.isEmpty() ? KEEP_MISSING : KEEP_FOUND));
            if (fresh || !configured) {
                return new TrailerDto(known == null || known.isEmpty() ? null : known, null, search, configured);
            }
            String key = "";
            String name = null;
            try {
                Long id = tmdb.idFor(m);
                if (id != null) {
                    String lang = m.getOriginalLanguage() == null ? "" : m.getOriginalLanguage() + ",";
                    JsonNode results = tmdb.get("/movie/" + id + "/videos?include_video_language=en," + lang + "null",
                            Duration.ofDays(1)).path("results");
                    List<JsonNode> videos = new ArrayList<>();
                    results.forEach(v -> {
                        String type = v.path("type").asText("");
                        if ("YouTube".equals(v.path("site").asText("")) && !v.path("key").asText("").isBlank()
                                && (type.equals("Trailer") || type.equals("Teaser"))) videos.add(v);
                    });
                    // Official trailers first, then teasers; newest first within each.
                    videos.sort(Comparator
                            .comparingInt((JsonNode v) -> v.path("type").asText("").equals("Trailer") ? 0 : 1)
                            .thenComparingInt(v -> v.path("official").asBoolean(false) ? 0 : 1)
                            .thenComparing(v -> v.path("published_at").asText(""), Comparator.reverseOrder()));
                    if (!videos.isEmpty()) {
                        key = videos.get(0).path("key").asText("");
                        name = videos.get(0).path("name").asText(null);
                    }
                }
            } catch (Exception e) {
                log.debug("Trailer lookup failed for film {}: {}", movieId, e.getMessage());
                return new TrailerDto(known == null || known.isEmpty() ? null : known, null, search, true);
            }
            m.setTrailerKey(key.length() > 40 ? "" : key);
            m.setTrailerCheckedAt(Instant.now());
            return new TrailerDto(key.isEmpty() ? null : key, name, search, true);
        });
    }
}
