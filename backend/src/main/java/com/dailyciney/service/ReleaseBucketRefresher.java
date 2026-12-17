package com.dailyciney.service;

import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseBucket;
import com.dailyciney.repository.MovieRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Release buckets (Today / In Theatres / Upcoming / Archive) are stored on each movie, so they must be
 * recalculated whenever the date changes - otherwise "Releasing Today" never moves on while the server runs.
 */
@Service
public class ReleaseBucketRefresher {

    private final MovieRepository movieRepository;

    public ReleaseBucketRefresher(MovieRepository movieRepository) {
        this.movieRepository = movieRepository;
    }

    @Transactional
    public int refreshAll() {
        LocalDate today = LocalDate.now();
        List<Movie> movies = movieRepository.findAll();
        int changed = 0;
        for (Movie movie : movies) {
            ReleaseBucket next = MovieStatusCalculator.calculateBucket(movie, today);
            if (next != movie.getReleaseBucket()) {
                movie.setReleaseBucket(next);
                changed++;
            }
        }
        return changed;
    }
}
