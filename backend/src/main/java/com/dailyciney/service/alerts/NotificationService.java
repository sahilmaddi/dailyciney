package com.dailyciney.service.alerts;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.SocialDtos.NotificationDto;
import com.dailyciney.dto.SocialDtos.NotificationsDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.FilmChange;
import com.dailyciney.model.Movie;
import com.dailyciney.model.Notification;
import com.dailyciney.model.UserFilm;
import com.dailyciney.repository.AppUserRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.NotificationRepository;
import com.dailyciney.repository.UserFilmRepository;
import com.dailyciney.service.CountryMetadata;
import com.dailyciney.service.LocalReleaseDate;
import com.dailyciney.service.tmdb.TmdbClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Alerts for members about films on their watchlist: opening tomorrow and today (in their region), postponed,
 * moved or back on, and arrived on streaming. Shown under the bell in the header.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    /** TMDB lookups per run for "now streaming", so a big watchlist can't hammer TMDB. */
    private static final int STREAMING_CHECKS_PER_RUN = 60;

    private final NotificationRepository notifications;
    private final UserFilmRepository userFilms;
    private final MovieRepository movies;
    private final AppUserRepository users;
    private final TmdbClient tmdb;
    private final TransactionTemplate tx;

    public NotificationService(NotificationRepository notifications, UserFilmRepository userFilms,
                               MovieRepository movies, AppUserRepository users, TmdbClient tmdb, TransactionTemplate tx) {
        this.notifications = notifications;
        this.userFilms = userFilms;
        this.movies = movies;
        this.users = users;
        this.tmdb = tmdb;
        this.tx = tx;
    }

    // --- Reading ------------------------------------------------------------------------------------------------

    public NotificationsDto list(AppUser user, int limit) {
        return tx.execute(s -> {
            List<NotificationDto> items = notifications.findRecent(user.getId(), PageRequest.of(0, Math.max(1, Math.min(limit, 100))))
                    .stream().map(n -> new NotificationDto(n.getId(), n.getType(), n.getMessage(),
                            n.getMovie() == null ? null : n.getMovie().getId(),
                            n.getMovie() == null ? null : n.getMovie().getTitle(),
                            n.getMovie() == null ? null : n.getMovie().getPosterUrl(),
                            n.getCreatedAt(), n.getReadAt() != null)).toList();
            return new NotificationsDto(notifications.countByUserIdAndReadAtIsNull(user.getId()), items);
        });
    }

    public long unread(AppUser user) {
        return notifications.countByUserIdAndReadAtIsNull(user.getId());
    }

    public void markRead(AppUser user, Long id) {
        tx.executeWithoutResult(s -> {
            if (id == null) notifications.markAllRead(user.getId(), Instant.now());
            else if (notifications.markRead(user.getId(), id, Instant.now()) == 0 && !notifications.existsById(id)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That alert is gone.");
            }
        });
    }

    // --- Release changes (called after the change has been saved) --------------------------------------------

    /** Tells everyone waiting for the film (on their watchlist, not yet watched), except whoever made the change. */
    public int releaseChanged(Movie m, ReleaseChangeEvent e) {
        int sent = 0;
        for (UserFilm uf : userFilms.findWaitingFor(m.getId())) {
            AppUser user = uf.getUser();
            if (user.getUsername().equals(e.actor())) continue;
            LocalReleaseDate local = LocalReleaseDate.of(m, user.getRegion());
            String title = m.getTitle();
            String type;
            String message;
            switch (e.kind()) {
                case FilmChange.POSTPONED -> {
                    type = Notification.POSTPONED;
                    message = title + " has been postponed" + (e.previousDate() != null
                            ? ". It was due on " + DAY_YEAR.format(e.previousDate()) + "." : ".")
                            + " No new date yet.";
                }
                case FilmChange.MOVED -> {
                    type = Notification.MOVED;
                    LocalDate now = local != null ? local.date() : e.newDate();
                    message = title + " has moved" + (now != null ? ": it now opens on " + DAY_YEAR.format(now)
                            + (local != null ? local.wherePhrase() : "") : "")
                            + (e.previousDate() != null ? " (it was due on " + DAY.format(e.previousDate()) + ")." : ".");
                }
                case FilmChange.UNPOSTPONED, FilmChange.BACK_ON -> {
                    type = Notification.BACK_ON;
                    message = title + " is back on" + (local != null
                            ? ": it opens on " + DAY_YEAR.format(local.date()) + local.wherePhrase() + "." : ".");
                }
                default -> { continue; }
            }
            String key = "release:" + m.getId() + ":" + e.kind() + ":" + e.previousDate() + ":" + e.newDate()
                    + ":" + (m.getReleaseStatusAt() == null ? "" : m.getReleaseStatusAt().getEpochSecond());
            if (send(user, m, type, message, key)) sent++;
        }
        return sent;
    }

    // --- Daily reminders ---------------------------------------------------------------------------------------

    @Scheduled(cron = "${dailyciney.alerts.cron:0 0 7 * * *}")
    public void daily() {
        runReminders();
    }

    /** Catches up after the app was closed overnight. */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        try {
            Thread.sleep(Duration.ofSeconds(20));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        runReminders();
    }

    /** Opening reminders and "now streaming" alerts. Returns how many alerts were created. */
    public synchronized int runReminders() {
        try {
            int sent = tx.execute(s -> openingReminders(LocalDate.now()));
            sent += nowStreaming(LocalDate.now());
            if (sent > 0) log.info("Sent {} watchlist alerts", sent);
            return sent;
        } catch (Exception e) {
            log.warn("Watchlist alerts failed: {}", e.getMessage());
            return 0;
        }
    }

    private int openingReminders(LocalDate today) {
        int sent = 0;
        for (UserFilm uf : userFilms.findAllWaiting()) {
            Movie m = uf.getMovie();
            if (m.isPostponed()) continue;
            LocalReleaseDate local = LocalReleaseDate.of(m, uf.getUser().getRegion());
            if (local == null) continue;
            String where = local.wherePhrase();
            if (local.date().equals(today)) {
                sent += send(uf.getUser(), m, Notification.OPENS_TODAY, m.getTitle() + " opens today" + where + ".",
                        "open:" + m.getId() + ":" + local.date() + ":today") ? 1 : 0;
            } else if (local.date().equals(today.plusDays(1))) {
                sent += send(uf.getUser(), m, Notification.OPENS_TOMORROW,
                        m.getTitle() + " opens tomorrow" + where + " (" + DAY.format(local.date()) + ").",
                        "open:" + m.getId() + ":" + local.date() + ":tomorrow") ? 1 : 0;
            }
        }
        return sent;
    }

    /**
     * Films on a watchlist that opened in cinemas a while ago and have just come out on streaming in the member's
     * country (TMDB's digital release date), with the services it's on.
     */
    private int nowStreaming(LocalDate today) {
        if (!tmdb.hasKey()) return 0;
        record Check(long movieId, String region) {}
        Map<Check, List<Long>> waiting = new LinkedHashMap<>();
        tx.executeWithoutResult(s -> {
            for (UserFilm uf : userFilms.findAllWaiting()) {
                Movie m = uf.getMovie();
                LocalDate opened = m.getPrimaryReleaseDate();
                if (opened == null || opened.isAfter(today.minusDays(7)) || opened.isBefore(today.minusDays(400))) continue;
                String region = uf.getUser().getRegion() == null || uf.getUser().getRegion().isBlank()
                        ? "IN" : uf.getUser().getRegion().toUpperCase(Locale.ROOT);
                waiting.computeIfAbsent(new Check(m.getId(), region), k -> new ArrayList<>()).add(uf.getUser().getId());
            }
        });
        int sent = 0;
        int checks = 0;
        for (Map.Entry<Check, List<Long>> e : waiting.entrySet()) {
            if (checks++ >= STREAMING_CHECKS_PER_RUN) break;
            Check c = e.getKey();
            try {
                Integer n = tx.execute(s -> {
                    Movie m = movies.findById(c.movieId()).orElse(null);
                    if (m == null) return 0;
                    Long id = tmdb.idFor(m);
                    if (id == null) return 0;
                    LocalDate digital = null;
                    for (JsonNode r : tmdb.get("/movie/" + id + "/release_dates", Duration.ofHours(20)).path("results")) {
                        if (!c.region().equals(r.path("iso_3166_1").asText())) continue;
                        for (JsonNode d : r.path("release_dates")) {
                            if (d.path("type").asInt() != 4) continue;
                            LocalDate day = parseDay(d.path("release_date").asText(""));
                            if (day != null && (digital == null || day.isBefore(digital))) digital = day;
                        }
                    }
                    if (digital == null || digital.isAfter(today) || digital.isBefore(today.minusDays(3))) return 0;
                    List<String> services = new ArrayList<>();
                    JsonNode here = tmdb.get("/movie/" + id + "/watch/providers", Duration.ofHours(20))
                            .path("results").path(c.region());
                    here.path("flatrate").forEach(p -> services.add(p.path("provider_name").asText("")));
                    services.removeIf(String::isBlank);
                    String on = services.isEmpty() ? "" : " on " + String.join(", ", services.stream().limit(3).toList());
                    String message = m.getTitle() + " is now streaming in "
                            + CountryMetadata.countryName(c.region()) + on + ".";
                    int count = 0;
                    for (Long userId : e.getValue()) {
                        AppUser user = users.findById(userId).orElse(null);
                        if (user != null && send(user, m, Notification.NOW_STREAMING, message,
                                "stream:" + m.getId() + ":" + c.region())) count++;
                    }
                    return count;
                });
                sent += n == null ? 0 : n;
            } catch (Exception ex) {
                log.debug("Streaming check failed for film {}: {}", c.movieId(), ex.getMessage());
            }
        }
        return sent;
    }

    private boolean send(AppUser user, Movie movie, String type, String message, String dedupeKey) {
        String key = dedupeKey.length() > 120 ? dedupeKey.substring(0, 120) : dedupeKey;
        if (notifications.existsByUserIdAndDedupeKey(user.getId(), key)) return false;
        Notification n = new Notification();
        n.setUser(user);
        n.setMovie(movie);
        n.setType(type);
        n.setMessage(message.length() > 400 ? message.substring(0, 399) + "…" : message);
        n.setDedupeKey(key);
        notifications.save(n);
        return true;
    }

    private static LocalDate parseDay(String iso) {
        try {
            return iso.length() >= 10 ? LocalDate.parse(iso.substring(0, 10)) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
