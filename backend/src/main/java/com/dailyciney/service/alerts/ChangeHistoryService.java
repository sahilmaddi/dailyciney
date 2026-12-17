package com.dailyciney.service.alerts;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.SocialDtos.FilmChangeDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.FilmChange;
import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseStatus;
import com.dailyciney.repository.FilmChangeRepository;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.repository.NotificationRepository;
import com.dailyciney.service.MovieStatusCalculator;
import com.dailyciney.service.ReleaseStatusService;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * The record of who changed a film's catalogue data (members and the sync), and undoing members' changes so a
 * mistake or a prank doesn't stick. Undoing is itself recorded.
 */
@Service
public class ChangeHistoryService {

    private static final Set<String> STATUS_ACTIONS =
            Set.of(FilmChange.POSTPONED, FilmChange.UNPOSTPONED, FilmChange.MOVED, FilmChange.BACK_ON);

    private final FilmChangeRepository changes;
    private final MovieRepository movies;
    private final NotificationRepository notifications;
    private final ReleaseStatusService releaseStatusService;
    private final EntityManager em;

    public ChangeHistoryService(FilmChangeRepository changes, MovieRepository movies,
                                NotificationRepository notifications, ReleaseStatusService releaseStatusService,
                                EntityManager em) {
        this.changes = changes;
        this.movies = movies;
        this.notifications = notifications;
        this.releaseStatusService = releaseStatusService;
        this.em = em;
    }

    @Transactional
    public FilmChange record(Movie movie, String actor, String action, String detail, LocalDate previousDate) {
        FilmChange c = new FilmChange();
        c.setMovieId(movie.getId());
        c.setMovieTitle(truncate(movie.getTitle(), 480));
        c.setActor(truncate(actor == null ? ReleaseStatus.BY_SYNC : actor, 40));
        c.setAction(action);
        c.setDetail(truncate(detail, 300));
        c.setPreviousDate(previousDate);
        return changes.save(c);
    }

    @Transactional(readOnly = true)
    public List<FilmChangeDto> history(long movieId, AppUser viewer) {
        Movie movie = movies.findById(movieId).orElse(null);
        List<FilmChange> list = changes.findTop50ByMovieIdOrderByCreatedAtDescIdDesc(movieId);
        Long latestStatusChange = list.stream().filter(c -> STATUS_ACTIONS.contains(c.getAction()))
                .map(FilmChange::getId).findFirst().orElse(null);
        return list.stream().map(c -> new FilmChangeDto(c.getId(), c.getActor(), c.getAction(), c.getDetail(),
                c.getPreviousDate(), c.getCreatedAt(), c.getUndoneAt(), c.getUndoneBy(),
                viewer != null && movie != null && canUndo(c, movie, viewer, latestStatusChange))).toList();
    }

    /**
     * Undoes a member's change and returns the film's id. The history line for the undo is written once this
     * commits, so read the history afterwards (outside this transaction).
     */
    @Transactional
    public long undo(long changeId, AppUser user) {
        FilmChange c = changes.findById(changeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That change isn't in the history."));
        Movie movie = movies.findById(c.getMovieId()).orElse(null);
        Long latest = changes.findTop50ByMovieIdOrderByCreatedAtDescIdDesc(c.getMovieId()).stream()
                .filter(x -> STATUS_ACTIONS.contains(x.getAction())).map(FilmChange::getId).findFirst().orElse(null);
        if (movie == null || !canUndo(c, movie, user, latest)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANT_UNDO",
                    "This change can't be undone any more: the film has changed since, or someone has already used it.");
        }
        String note = "Undid @" + c.getActor() + "'s change.";
        switch (c.getAction()) {
            case FilmChange.POSTPONED -> releaseStatusService.setPostponed(movie.getId(), false, user, note);
            case FilmChange.UNPOSTPONED -> releaseStatusService.setPostponed(movie.getId(), true, user, note);
            case FilmChange.ADDED -> {
                notifications.deleteByMovie(movie.getId());
                record(movie, user.getUsername(), FilmChange.REMOVED, "Removed the film they had added.", null);
                movies.delete(movie);
            }
            default -> throw new ApiException(HttpStatus.CONFLICT, "CANT_UNDO", "This kind of change can't be undone.");
        }
        c.setUndoneAt(Instant.now());
        c.setUndoneBy(user.getUsername());
        changes.save(c);
        return c.getMovieId();
    }

    private boolean canUndo(FilmChange c, Movie movie, AppUser viewer, Long latestStatusChange) {
        if (c.getUndoneAt() != null || ReleaseStatus.BY_SYNC.equals(c.getActor())) return false;
        return switch (c.getAction()) {
            // Only the mark that is in force now, while the film is still waiting to open.
            case FilmChange.POSTPONED -> c.getId().equals(latestStatusChange) && movie.isPostponed();
            case FilmChange.UNPOSTPONED -> c.getId().equals(latestStatusChange) && !movie.isPostponed()
                    && MovieStatusCalculator.nextDate(movie, LocalDate.now()) != null;
            // Only the member who added it, and only while nobody has logged, rated or listed it.
            case FilmChange.ADDED -> viewer.getUsername().equals(c.getActor()) && unused(movie.getId());
            default -> false;
        };
    }

    private boolean unused(long movieId) {
        long uses = em.createQuery("SELECT COUNT(uf) FROM UserFilm uf WHERE uf.movie.id = :id", Long.class)
                .setParameter("id", movieId).getSingleResult()
                + em.createQuery("SELECT COUNT(e) FROM LogEntry e WHERE e.movie.id = :id", Long.class)
                .setParameter("id", movieId).getSingleResult()
                + em.createQuery("SELECT COUNT(i) FROM FilmListItem i WHERE i.movie.id = :id", Long.class)
                .setParameter("id", movieId).getSingleResult();
        return uses == 0;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
