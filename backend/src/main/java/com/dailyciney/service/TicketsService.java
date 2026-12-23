package com.dailyciney.service;

import com.dailyciney.dto.TicketDtos.TicketEventDto;
import com.dailyciney.dto.TicketDtos.TicketShowDto;
import com.dailyciney.dto.TicketDtos.TicketsDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The shows on sale at the ticket site (Kursi), read from its public catalog. Turned on by DAILYCINEY_TICKETS_URL.
 * The Tickets page may use a list up to a minute old. Film pages accept one up to six hours old, so browsing films
 * doesn't keep the ticket site's free server awake.
 */
@Service
public class TicketsService {

    private static final Logger log = LoggerFactory.getLogger(TicketsService.class);
    private static final Duration FRESH = Duration.ofMinutes(1);
    private static final Duration FRESH_FOR_FILMS = Duration.ofHours(6);
    private static final Duration RETRY_AFTER = Duration.ofSeconds(4);

    private final String baseUrl;
    private final RestClient http;
    private final ObjectMapper json = new ObjectMapper();
    private final ReentrantLock loading = new ReentrantLock();

    private record Loaded(boolean demo, List<TicketEventDto> events, Instant at) {}

    private volatile Loaded last;
    private volatile Instant failedAt = Instant.EPOCH;

    public TicketsService(@Value("${dailyciney.tickets.url:}") String url) {
        String u = url == null ? "" : url.strip().replaceAll("/+$", "");
        if (!u.isEmpty() && !u.matches("https?://\\S+")) {
            log.warn("DAILYCINEY_TICKETS_URL must start with https://. The Tickets section stays off.");
            u = "";
        }
        this.baseUrl = u;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public boolean enabled() {
        return !baseUrl.isEmpty();
    }

    public TicketsDto tickets(boolean forFilmPage) {
        if (!enabled()) return new TicketsDto("OFF", null, false, List.of());
        Loaded l = load(forFilmPage ? FRESH_FOR_FILMS : FRESH);
        String mine = baseUrl + "/?from=dailyciney#tickets";
        if (l == null) return new TicketsDto("WAITING", mine, false, List.of());
        return new TicketsDto("OK", mine, l.demo(), upcoming(l.events()));
    }

    /** A recent enough list, a newly loaded one, or (if the site doesn't answer) the last one there was. */
    private Loaded load(Duration maxAge) {
        Loaded have = last;
        if (have != null && have.at().plus(maxAge).isAfter(Instant.now())) return have;
        if (failedAt.plus(RETRY_AFTER).isAfter(Instant.now())) return have;
        // One request at a time: everyone else gets the last list instead of tying up a server thread.
        if (!loading.tryLock()) return have;
        try {
            String body = http.get().uri(java.net.URI.create(baseUrl + "/api/catalog"))
                    .header("User-Agent", "DailyCiney/1.0")
                    .retrieve()
                    .body(String.class);
            last = parse(json.readTree(body == null ? "" : body));
            return last;
        } catch (Exception e) {
            failedAt = Instant.now();
            log.info("Ticket site didn't answer: {}", e.getMessage());
            return have;
        } finally {
            loading.unlock();
        }
    }

    private Loaded parse(JsonNode root) {
        if (root == null || !root.path("shows").isArray() || !root.path("events").isArray()) {
            throw new IllegalStateException("not a ticket catalog");
        }
        Map<String, JsonNode> venues = new HashMap<>();
        root.path("venues").forEach(v -> venues.put(v.path("id").asText(), v));
        Map<String, List<TicketShowDto>> shows = new HashMap<>();
        for (JsonNode s : root.path("shows")) {
            JsonNode venue = venues.get(s.path("venue_id").asText());
            BigDecimal from = null;
            for (JsonNode p : s.path("prices")) {
                if (p.isNumber() && (from == null || p.decimalValue().compareTo(from) < 0)) from = p.decimalValue();
            }
            if (venue == null || from == null) continue;
            shows.computeIfAbsent(s.path("event_id").asText(), k -> new ArrayList<>()).add(new TicketShowDto(
                    venue.path("name").asText(), venue.path("city").asText(), Instant.parse(s.path("starts_at").asText()), from,
                    baseUrl + "/?from=dailyciney#show-" + URLEncoder.encode(s.path("id").asText(), StandardCharsets.UTF_8)));
        }
        List<TicketEventDto> events = new ArrayList<>();
        for (JsonNode e : root.path("events")) {
            List<TicketShowDto> own = shows.get(e.path("id").asText());
            if (own == null) continue;
            own.sort(Comparator.comparing(TicketShowDto::startsAt));
            events.add(new TicketEventDto(e.path("id").asText(), e.path("title").asText(), e.path("category").asText(),
                    text(e, "language"), text(e, "certificate"),
                    e.path("duration_min").isNumber() ? e.path("duration_min").asInt() : null, text(e, "about"), poster(e),
                    e.path("tmdb_id").isNumber() ? e.path("tmdb_id").asLong() : null, e.path("is_sample").asBoolean(false), own));
        }
        return new Loaded(!"razorpay".equals(root.path("payments").asText()), events, Instant.now());
    }

    private String poster(JsonNode e) {
        String url = text(e, "poster_url");
        if (url != null && url.startsWith("https://")) return url;
        String art = text(e, "art");
        return art != null && art.matches("[a-z]{1,20}") ? baseUrl + "/art/" + art + ".jpg" : null;
    }

    private static String text(JsonNode node, String field) {
        String v = node.path(field).asText("").strip();
        return v.isEmpty() || node.path(field).isNull() ? null : v;
    }

    /** Leaves out shows that have started since the list was loaded. */
    private static List<TicketEventDto> upcoming(List<TicketEventDto> events) {
        Instant now = Instant.now();
        return events.stream().map(e -> new TicketEventDto(e.id(), e.title(), e.category(), e.language(), e.certificate(),
                        e.durationMinutes(), e.about(), e.posterUrl(), e.tmdbId(), e.sample(),
                        e.shows().stream().filter(s -> s.startsAt().isAfter(now)).toList()))
                .filter(e -> !e.shows().isEmpty())
                .sorted(Comparator.comparing(e -> e.shows().get(0).startsAt()))
                .toList();
    }
}
