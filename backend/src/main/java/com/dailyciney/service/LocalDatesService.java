package com.dailyciney.service;

import com.dailyciney.model.CountryRelease;
import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseType;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.service.tmdb.TmdbClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Release lists only give a film's home-country date (Hollywood films get their US date). With a TMDB key, this
 * looks each upcoming and recent film up on TMDB and adds its cinema dates in the other countries TMDB knows,
 * so a Hollywood film shows on its India date in India. Dates already known for a country are never touched.
 */
@Service
public class LocalDatesService {

    private static final Logger log = LoggerFactory.getLogger(LocalDatesService.class);
    private static final int PER_RUN = 150;
    private static final Duration RECHECK = Duration.ofDays(3);
    static final String NOTE = "Date from TMDB";

    private final MovieRepository movieRepository;
    private final TmdbClient tmdb;
    private final TransactionTemplate tx;
    private volatile boolean running;

    public LocalDatesService(MovieRepository movieRepository, TmdbClient tmdb, TransactionTemplate tx) {
        this.movieRepository = movieRepository;
        this.tmdb = tmdb;
        this.tx = tx;
    }

    @Async
    public void fillAsync() {
        fill();
    }

    @Scheduled(cron = "${dailyciney.local-dates.cron:0 30 6 * * *}")
    public void daily() {
        fill();
    }

    /** Looks up to {@value #PER_RUN} films. Returns how many films got new dates. */
    public int fill() {
        if (running || !tmdb.hasKey()) return 0;
        running = true;
        int updated = 0;
        try {
            LocalDate today = LocalDate.now();
            List<Long> ids = movieRepository.findLocalDateCandidates(today.minusDays(30), today.plusDays(240),
                    Instant.now().minus(RECHECK), PageRequest.of(0, PER_RUN));
            for (Long id : ids) {
                try {
                    Boolean changed = tx.execute(s -> fillOne(id, today));
                    if (Boolean.TRUE.equals(changed)) updated++;
                } catch (Exception e) {
                    log.debug("TMDB dates failed for film {}: {}", id, e.getMessage());
                    tx.executeWithoutResult(s -> movieRepository.findById(id)
                            .ifPresent(m -> m.setLocalDatesCheckedAt(Instant.now())));
                }
            }
            if (updated > 0) log.info("Added other countries' release dates to {} films from TMDB", updated);
        } finally {
            running = false;
        }
        return updated;
    }

    private boolean fillOne(long movieId, LocalDate today) {
        Movie m = movieRepository.findById(movieId).orElse(null);
        if (m == null) return false;
        m.setLocalDatesCheckedAt(Instant.now());
        Long tmdbId = tmdb.idFor(m);
        if (tmdbId == null) return false;

        LocalDate anchor = Optional.ofNullable(MovieStatusCalculator.earliestDate(m)).orElse(m.getPrimaryReleaseDate());
        Set<String> known = new HashSet<>();
        m.getCountryReleases().forEach(cr -> known.add(cr.getCountryCode()));
        boolean added = false;
        for (JsonNode country : tmdb.get("/movie/" + tmdbId + "/release_dates", Duration.ofDays(1)).path("results")) {
            String code = country.path("iso_3166_1").asText("").toUpperCase(Locale.ROOT);
            if (code.length() != 2 || known.contains(code)) continue;
            // The country's cinema opening: wide release (3) first, otherwise limited (2).
            JsonNode best = null;
            for (int type : new int[] {3, 2}) {
                for (JsonNode d : country.path("release_dates")) {
                    if (d.path("type").asInt() != type) continue;
                    LocalDate day = parse(d.path("release_date").asText(""));
                    if (day == null) continue;
                    if (best == null || day.isBefore(parse(best.path("release_date").asText("")))) best = d;
                }
                if (best != null) break;
            }
            if (best == null) continue;
            LocalDate day = parse(best.path("release_date").asText(""));
            // Ignore stray dates far from the film's release (old festival screenings, re-releases).
            if (anchor != null && (day.isBefore(anchor.minusDays(120)) || day.isAfter(anchor.plusDays(400)))) continue;
            CountryRelease cr = new CountryRelease();
            cr.setCountryCode(code);
            cr.setCountryName(CountryMetadata.countryName(code));
            cr.setContinent(CountryMetadata.continent(code));
            cr.setReleaseDate(day);
            cr.setReleaseType(best.path("type").asInt() == 3 ? ReleaseType.THEATRICAL : ReleaseType.THEATRICAL_LIMITED);
            String cert = best.path("certification").asText("");
            if (!cert.isBlank()) cr.setCertification(cert.length() > 30 ? cert.substring(0, 30) : cert);
            cr.setNote(NOTE);
            m.addCountryRelease(cr);
            known.add(code);
            added = true;
        }
        if (added) {
            LocalDate earliest = MovieStatusCalculator.earliestDate(m);
            if (earliest != null) m.setPrimaryReleaseDate(earliest);
            m.setReleaseBucket(MovieStatusCalculator.calculateBucket(m, today));
        }
        return added;
    }

    private static LocalDate parse(String iso) {
        try {
            return iso != null && iso.length() >= 10 ? LocalDate.parse(iso.substring(0, 10)) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
