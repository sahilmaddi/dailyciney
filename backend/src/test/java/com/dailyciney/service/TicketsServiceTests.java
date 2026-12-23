package com.dailyciney.service;

import com.dailyciney.dto.TicketDtos.TicketEventDto;
import com.dailyciney.dto.TicketDtos.TicketsDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TicketsServiceTests {

    private HttpServer site;
    private String url;
    private volatile String body;
    private volatile int status = 200;
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        site = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        site.createContext("/api/catalog", x -> {
            calls.incrementAndGet();
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(status, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        site.start();
        url = "http://127.0.0.1:" + site.getAddress().getPort();
        Instant soon = Instant.now().plus(Duration.ofHours(5)), past = Instant.now().minus(Duration.ofHours(1));
        body = """
                {"payments":"demo","venues":[{"id":"v1","name":"Lantern","city":"Hyderabad"}],
                 "events":[{"id":"e1","title":"Orbit Nine","category":"Movies","language":null,"art":"orbit","poster_url":null,"tmdb_id":77,"is_sample":true},
                           {"id":"e2","title":"Over","category":"Comedy","art":"../x","poster_url":"javascript:alert(1)"}],
                 "shows":[{"id":"s1","event_id":"e1","venue_id":"v1","starts_at":"%s","prices":{"front":180,"classic":120.5}},
                          {"id":"s2","event_id":"e2","venue_id":"v1","starts_at":"%s","prices":{"front":100}}]}
                """.formatted(soon, past);
    }

    @AfterEach
    void stop() {
        site.stop(0);
    }

    @Test
    void listsUpcomingShowsWithTheLowestPriceAndABookingLink() {
        TicketsDto t = new TicketsService(url + "/").tickets(false);
        assertEquals("OK", t.status());
        assertTrue(t.demoPayments());
        assertEquals(1, t.events().size(), "a show that has started is left out");
        TicketEventDto e = t.events().get(0);
        assertNull(e.language());
        assertEquals(77L, e.tmdbId());
        assertEquals(url + "/art/orbit.jpg", e.posterUrl());
        assertEquals("120.5", e.shows().get(0).fromPrice().toPlainString());
        assertEquals(url + "/?from=dailyciney#show-s1", e.shows().get(0).bookUrl());
    }

    @Test
    void asksTheTicketSiteOnceAndKeepsTheListWhenItGoesDown() {
        TicketsService s = new TicketsService(url);
        s.tickets(false);
        s.tickets(false);
        status = 503;
        assertEquals("OK", s.tickets(true).status());
        assertEquals(1, calls.get());
    }

    @Test
    void waitsWhenTheSiteIsStillWakingUp() {
        status = 502;
        TicketsService s = new TicketsService(url);
        assertEquals("WAITING", s.tickets(false).status());
        assertEquals("WAITING", s.tickets(false).status());
        assertEquals(1, calls.get(), "failures are not retried straight away");
    }

    @Test
    void offWithoutAnAddressOrWithABadOne() {
        assertEquals("OFF", new TicketsService("").tickets(false).status());
        assertFalse(new TicketsService("javascript:alert(1)").enabled());
    }
}
