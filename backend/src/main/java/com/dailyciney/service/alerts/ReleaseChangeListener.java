package com.dailyciney.service.alerts;

import com.dailyciney.model.FilmChange;
import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseStatus;
import com.dailyciney.repository.MovieRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** After a release change is saved: writes the history line and alerts the people waiting for the film. */
@Component
public class ReleaseChangeListener {

    private static final Logger log = LoggerFactory.getLogger(ReleaseChangeListener.class);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);

    private final MovieRepository movies;
    private final ChangeHistoryService history;
    private final NotificationService notifications;

    public ReleaseChangeListener(MovieRepository movies, ChangeHistoryService history, NotificationService notifications) {
        this.movies = movies;
        this.history = history;
        this.notifications = notifications;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(ReleaseChangeEvent e) {
        try {
            Movie m = movies.findById(e.movieId()).orElse(null);
            if (m == null) return;
            history.record(m, e.actor(), e.kind(), describe(e, m), e.previousDate());
            notifications.releaseChanged(m, e);
        } catch (Exception ex) {
            log.warn("Couldn't record the release change for film {}: {}", e.movieId(), ex.getMessage());
        }
    }

    private static String describe(ReleaseChangeEvent e, Movie m) {
        boolean sync = ReleaseStatus.BY_SYNC.equals(e.actor());
        String text = switch (e.kind()) {
            case FilmChange.POSTPONED -> sync && m.getReleaseStatusNote() != null
                    ? "Marked it postponed. " + m.getReleaseStatusNote()
                    : "Marked it postponed" + due(" It was due on ", e.previousDate());
            case FilmChange.UNPOSTPONED -> "Took off the postponed mark" + due(" It opens on ", e.newDate());
            case FilmChange.BACK_ON -> "Listed again on its date, so no longer postponed" + due(" It opens on ", e.newDate());
            case FilmChange.MOVED -> "Moved" + (e.previousDate() != null ? " from " + DAY_YEAR.format(e.previousDate()) : "")
                    + (e.newDate() != null ? " to " + DAY_YEAR.format(e.newDate()) : "") + ".";
            default -> e.kind();
        };
        return e.note() == null ? text : text + " " + e.note();
    }

    private static String due(String lead, LocalDate d) {
        return d == null ? "." : "." + lead + DAY_YEAR.format(d) + ".";
    }
}
