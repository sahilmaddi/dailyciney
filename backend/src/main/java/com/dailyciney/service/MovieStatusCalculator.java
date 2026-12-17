package com.dailyciney.service;

import com.dailyciney.model.CountryRelease;
import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseBucket;
import java.time.LocalDate;
import java.util.List;

public final class MovieStatusCalculator {

    public static final int IN_THEATRES_WINDOW_DAYS = 75;

    private MovieStatusCalculator() {}

    public static ReleaseBucket calculateBucket(Movie movie, LocalDate today) {
        if (movie.isPostponed()) {
            return ReleaseBucket.UPCOMING;  // still to come, date to be announced
        }
        List<CountryRelease> releases = movie.getCountryReleases();
        if (releases == null || releases.isEmpty()) {
            return classifySingleDate(movie.getPrimaryReleaseDate(), today);
        }

        boolean hasToday = releases.stream().anyMatch(r -> today.equals(r.getReleaseDate()));
        if (hasToday) {
            return ReleaseBucket.RELEASING_TODAY;
        }

        LocalDate windowStart = today.minusDays(IN_THEATRES_WINDOW_DAYS);
        boolean inTheatres = releases.stream()
                .map(CountryRelease::getReleaseDate)
                .anyMatch(d -> !d.isBefore(windowStart) && d.isBefore(today));
        if (inTheatres) {
            return ReleaseBucket.IN_THEATRES;
        }

        boolean upcoming = releases.stream()
                .map(CountryRelease::getReleaseDate)
                .anyMatch(d -> d.isAfter(today));
        if (upcoming) {
            return ReleaseBucket.UPCOMING;
        }

        return ReleaseBucket.ARCHIVE;
    }

    /** Earliest of the film's release dates, or null if it has none. */
    public static LocalDate earliestDate(Movie movie) {
        return movie.getCountryReleases().stream()
                .map(CountryRelease::getReleaseDate)
                .filter(java.util.Objects::nonNull)
                .min(LocalDate::compareTo)
                .orElse(null);
    }

    /** First date on or after {@code today} the film is due to open anywhere, or null if it has opened everywhere. */
    public static LocalDate nextDate(Movie movie, LocalDate today) {
        return movie.getCountryReleases().stream()
                .map(CountryRelease::getReleaseDate)
                .filter(d -> d != null && !d.isBefore(today))
                .min(LocalDate::compareTo)
                .orElse(null);
    }

    public static ReleaseBucket classifySingleDate(LocalDate date, LocalDate today) {
        if (date == null) {
            return ReleaseBucket.UPCOMING;
        }
        if (date.equals(today)) {
            return ReleaseBucket.RELEASING_TODAY;
        }
        if (!date.isBefore(today.minusDays(IN_THEATRES_WINDOW_DAYS)) && date.isBefore(today)) {
            return ReleaseBucket.IN_THEATRES;
        }
        if (date.isAfter(today)) {
            return ReleaseBucket.UPCOMING;
        }
        return ReleaseBucket.ARCHIVE;
    }
}
