package com.dailyciney.service.streaming;

import com.dailyciney.model.ApiCacheEntry;
import com.dailyciney.model.AppSettings;
import com.dailyciney.repository.ApiCacheRepository;
import com.dailyciney.repository.AppSettingsRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The Streaming Availability API (Movie of the Night): direct links to a title on each streaming service, and what's
 * leaving each service soon. Needs a key, from RapidAPI (free plan available) or from movieofthenight.com (keys
 * starting "motn-key-"). Plans have a small daily allowance, so every answer is saved in the api_cache table and
 * DailyCiney stops asking for the rest of the day when the allowance (or its own limit) is used up.
 */
@Component
public class StreamingAvailabilityClient {

    private static final Logger log = LoggerFactory.getLogger(StreamingAvailabilityClient.class);

    /** Why a request couldn't be answered. */
    public enum Problem { NO_KEY, BAD_KEY, LIMIT, REJECTED, UNAVAILABLE }

    public static final class SaException extends RuntimeException {
        private final Problem problem;

        SaException(Problem problem, String message) {
            super(message);
            this.problem = problem;
        }

        public Problem problem() {
            return problem;
        }
    }

    /** An answer, possibly an older saved one when a fresh one couldn't be had. */
    public record Answer(JsonNode body, Instant fetchedAt, boolean stale, Problem problem) {}

    private final AppSettingsRepository settingsRepository;
    private final ApiCacheRepository cacheRepository;
    private final ObjectMapper mapper;
    private final RestClient http;
    private final String rapidApiUrl;
    private final String directUrl;
    private final int dailyLimit;
    private final Map<LocalDate, AtomicInteger> calls = new ConcurrentHashMap<>();
    private volatile LocalDate exhaustedOn;

    public StreamingAvailabilityClient(AppSettingsRepository settingsRepository,
                                       ApiCacheRepository cacheRepository,
                                       ObjectMapper mapper,
                                       RestClient.Builder restClientBuilder,
                                       @Value("${dailyciney.streaming-availability.rapidapi-url:https://streaming-availability.p.rapidapi.com}") String rapidApiUrl,
                                       @Value("${dailyciney.streaming-availability.direct-url:https://api.movieofthenight.com/v4}") String directUrl,
                                       @Value("${dailyciney.streaming-availability.daily-limit:100}") int dailyLimit) {
        this.settingsRepository = settingsRepository;
        this.cacheRepository = cacheRepository;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(10));
        timeouts.setReadTimeout(Duration.ofSeconds(25));
        this.http = restClientBuilder.clone().requestFactory(timeouts).build();
        this.rapidApiUrl = rapidApiUrl.replaceAll("/+$", "");
        this.directUrl = directUrl.replaceAll("/+$", "");
        this.dailyLimit = Math.max(1, dailyLimit);
    }

    public boolean configured() {
        return !key().isEmpty();
    }

    /** Requests made today (UTC) and the daily limit DailyCiney keeps to. */
    public int usedToday() {
        AtomicInteger n = calls.get(LocalDate.now(ZoneOffset.UTC));
        return n == null ? 0 : n.get();
    }

    public int dailyLimit() {
        return dailyLimit;
    }

    /**
     * A saved answer if it's younger than {@code ttl}, otherwise a fresh one (saved for next time). When a fresh
     * one can't be had, an older saved answer is returned with {@code stale} set; with none saved, this throws.
     */
    public Answer get(String cacheKey, String pathAndQuery, Duration ttl) {
        ApiCacheEntry saved = cacheRepository.findById(cacheKey).orElse(null);
        if (saved != null && saved.getFetchedAt().isAfter(Instant.now().minus(ttl))) {
            JsonNode body = parse(saved.getBody());
            if (body != null) return new Answer(body, saved.getFetchedAt(), false, null);
        }
        try {
            JsonNode body = fetch(pathAndQuery);
            put(cacheKey, body);
            return new Answer(body, Instant.now(), false, null);
        } catch (SaException e) {
            JsonNode old = saved == null ? null : parse(saved.getBody());
            if (old != null && e.problem() != Problem.NO_KEY) return new Answer(old, saved.getFetchedAt(), true, e.problem());
            throw e;
        }
    }

    /** Saves something DailyCiney built from several answers (e.g. the whole "leaving soon" list). */
    public void put(String cacheKey, JsonNode body) {
        try {
            String json = mapper.writeValueAsString(body);
            ApiCacheEntry entry = cacheRepository.findById(cacheKey).orElse(null);
            if (entry == null) entry = new ApiCacheEntry(cacheKey, json, Instant.now());
            else {
                entry.setBody(json);
                entry.setFetchedAt(Instant.now());
            }
            cacheRepository.save(entry);
        } catch (Exception e) {
            log.debug("Couldn't save Streaming Availability answer {}: {}", cacheKey, e.getMessage());
        }
    }

    /** A saved answer of any age, or null. */
    public Answer saved(String cacheKey) {
        ApiCacheEntry saved = cacheRepository.findById(cacheKey).orElse(null);
        JsonNode body = saved == null ? null : parse(saved.getBody());
        return body == null ? null : new Answer(body, saved.getFetchedAt(), false, null);
    }

    /** One request, counted against the daily limit. */
    public JsonNode fetch(String pathAndQuery) {
        String key = key();
        if (key.isEmpty()) throw new SaException(Problem.NO_KEY, "No Streaming Availability key");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (today.equals(exhaustedOn)) {
            throw new SaException(Problem.LIMIT, "Streaming Availability's daily allowance is used up until tomorrow");
        }
        calls.keySet().removeIf(d -> d.isBefore(today));
        if (calls.computeIfAbsent(today, d -> new AtomicInteger()).incrementAndGet() > dailyLimit) {
            throw new SaException(Problem.LIMIT, "DailyCiney's daily limit of " + dailyLimit
                    + " Streaming Availability requests is used up until tomorrow");
        }
        boolean direct = key.startsWith("motn-key-");
        String base = direct ? directUrl : rapidApiUrl;
        RestClient.RequestHeadersSpec<?> req = http.get().uri(URI.create(base + pathAndQuery)).accept(MediaType.APPLICATION_JSON);
        if (direct) {
            req = req.header("X-API-Key", key);
        } else {
            req = req.header("X-RapidAPI-Key", key).header("X-RapidAPI-Host", URI.create(base).getHost());
        }
        try {
            JsonNode body = req.retrieve().body(JsonNode.class);
            if (body == null) throw new SaException(Problem.UNAVAILABLE, "Empty answer from Streaming Availability");
            return body;
        } catch (HttpClientErrorException e) {
            int status = e.getStatusCode().value();
            if (status == 429) {
                exhaustedOn = today;
                throw new SaException(Problem.LIMIT, "Streaming Availability's daily allowance is used up until tomorrow");
            }
            if (status == 401 || status == 403) {
                throw new SaException(Problem.BAD_KEY, "Streaming Availability didn't accept the key (HTTP " + status + ")");
            }
            if (status == 404) {
                return mapper.createObjectNode().put("notFound", true);
            }
            if (status == 400 || status == 422) {
                throw new SaException(Problem.REJECTED, "Streaming Availability rejected the request (HTTP " + status + ")");
            }
            throw new SaException(Problem.UNAVAILABLE, "Streaming Availability answered HTTP " + status);
        } catch (RestClientException e) {
            throw new SaException(Problem.UNAVAILABLE, "Couldn't reach Streaming Availability: " + e.getMessage());
        }
    }

    private JsonNode parse(String json) {
        try {
            return json == null ? null : mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private String key() {
        AppSettings s = settingsRepository.findById(1L).orElse(null);
        return s == null ? "" : s.getStreamingAvailabilityKey().trim();
    }
}
