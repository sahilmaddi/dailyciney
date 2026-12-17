package com.dailyciney.service;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.MovieDetailDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseStatus;
import com.dailyciney.model.FilmChange;
import com.dailyciney.repository.MovieRepository;
import com.dailyciney.service.alerts.ReleaseChangeEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Lets members mark a film as postponed when the news says so before the release lists catch up. The mark
 * keeps the film's dates (so it can be undone) but takes it off the calendar. The Wikipedia sync clears it
 * once the list shows a new date, and leaves it alone while the list still shows the old one.
 */
@Service
public class ReleaseStatusService {

    private final MovieRepository movieRepository;
    private final MovieQueryService movieQueryService;
    private final ApplicationEventPublisher events;

    public ReleaseStatusService(MovieRepository movieRepository, MovieQueryService movieQueryService,
                                ApplicationEventPublisher events) {
        this.movieRepository = movieRepository;
        this.movieQueryService = movieQueryService;
        this.events = events;
    }

    @Transactional
    public MovieDetailDto setPostponed(long movieId, boolean postponed, AppUser user) {
        return setPostponed(movieId, postponed, user, null);
    }

    /** @param note extra words for the film's history, e.g. when this undoes someone else's change */
    @Transactional
    public MovieDetailDto setPostponed(long movieId, boolean postponed, AppUser user, String note) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That film isn't in DailyCiney."));
        LocalDate today = LocalDate.now();

        if (postponed && !movie.isPostponed()) {
            LocalDate due = MovieStatusCalculator.nextDate(movie, today);
            if (due == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_OPENED",
                        "This film has already opened, so it can't be marked as postponed.");
            }
            movie.applyReleaseStatus(ReleaseStatus.POSTPONED, due, null, user.getUsername());
            events.publishEvent(new ReleaseChangeEvent(movie.getId(), FilmChange.POSTPONED, due, null,
                    user.getUsername(), note));
        } else if (!postponed && movie.isPostponed()) {
            LocalDate wasDue = movie.getPreviousReleaseDate();
            movie.applyReleaseStatus(null, null, null, null);
            events.publishEvent(new ReleaseChangeEvent(movie.getId(), FilmChange.UNPOSTPONED, wasDue,
                    MovieStatusCalculator.nextDate(movie, today), user.getUsername(), note));
        }
        movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));
        movieRepository.save(movie);
        return movieQueryService.getMovieDetail(movieId).orElseThrow();
    }
}
