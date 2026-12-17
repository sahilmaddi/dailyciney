package com.dailyciney.service.tmdb;

import com.dailyciney.model.AppSettings;
import com.dailyciney.model.Movie;
import com.dailyciney.repository.AppSettingsRepository;
import com.dailyciney.service.PosterResolverService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Cached reads from TMDB with the key saved in Data sources, plus finding a film's TMDB id. */
@Service
public class TmdbClient {

    private record Cached(JsonNode body, Instant expires) {}

    private final AppSettingsRepository settingsRepository;
    private final PosterResolverService posterResolver;
    private final RestClient http;
    private final String baseUrl;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public TmdbClient(AppSettingsRepository settingsRepository,
                      PosterResolverService posterResolver,
                      RestClient.Builder restClientBuilder,
                      @Value("${dailyciney.tmdb.base-url:https://api.themoviedb.org/3}") String baseUrl) {
        this.settingsRepository = settingsRepository;
        this.posterResolver = posterResolver;
        this.http = restClientBuilder.clone().build();
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public boolean hasKey() {
        return posterResolver.hasTmdbKey();
    }

    /** GET a TMDB path (e.g. "/movie/603/videos"), cached for {@code ttl}. Throws if there's no key or TMDB fails. */
    public JsonNode get(String pathAndQuery, Duration ttl) {
        Cached hit = cache.get(pathAndQuery);
        if (hit != null && hit.expires().isAfter(Instant.now())) return hit.body();
        AppSettings s = settingsRepository.findById(1L).orElseThrow(() -> new IllegalStateException("no settings"));
        String bearer = s.getTmdbBearerToken() == null ? "" : s.getTmdbBearerToken().trim();
        String apiKey = s.getTmdbApiKey() == null ? "" : s.getTmdbApiKey().trim();
        if (bearer.isEmpty() && apiKey.isEmpty()) throw new IllegalStateException("no TMDB key");
        String url = baseUrl + pathAndQuery
                + (bearer.isEmpty() ? (pathAndQuery.contains("?") ? "&" : "?") + "api_key=" + enc(apiKey) : "");
        RestClient.RequestHeadersSpec<?> req = http.get().uri(URI.create(url)).accept(MediaType.APPLICATION_JSON);
        if (!bearer.isEmpty()) req = req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        JsonNode body = req.retrieve().body(JsonNode.class);
        if (body == null) throw new IllegalStateException("empty TMDB answer");
        if (cache.size() > 4000) cache.clear();
        cache.put(pathAndQuery, new Cached(body, Instant.now().plus(ttl)));
        return body;
    }

    /**
     * The film's TMDB id: its synced id, the one found before (tmdbRef), or a title + year search. A found id is
     * written to tmdbRef on the (managed) film so the caller's transaction saves it. Null if TMDB doesn't know it.
     */
    public Long idFor(Movie m) {
        if (m.getTmdbId() != null) return m.getTmdbId();
        if (m.getTmdbRef() != null && m.getTmdbRef().matches("\\d+")) return Long.parseLong(m.getTmdbRef());
        Integer year = m.getPrimaryReleaseDate() == null ? null : m.getPrimaryReleaseDate().getYear();
        PosterResolverService.TmdbMatch match = posterResolver.lookupTmdbMatch(m.getTitle(), year, m.getOriginalLanguage(), false);
        if (match == null) return null;
        m.setTmdbRef(String.valueOf(match.id()));
        return match.id();
    }

    public static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
