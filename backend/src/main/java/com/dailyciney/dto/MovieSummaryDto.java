package com.dailyciney.dto;

import com.dailyciney.model.ReleaseBucket;
import java.time.LocalDate;
import java.util.List;

public record MovieSummaryDto(
        Long id,
        Long tmdbId,
        String wikidataId,
        String title,
        String originalTitle,
        String overview,
        String originalLanguage,
        String originalLanguageName,
        String originCountries,
        String genres,
        Integer runtimeMinutes,
        String posterUrl,
        String backdropUrl,
        LocalDate primaryReleaseDate,
        ReleaseBucket releaseBucket,
        Double popularity,
        Double voteAverage,
        Integer voteCount,
        String director,
        String source,
        int countryCount,
        List<CountryReleaseDto> sampleCountries,
        /** Null, POSTPONED (date to be announced) or RESCHEDULED. */
        String releaseStatus,
        /** The date it was due before it was postponed or moved. */
        LocalDate previousReleaseDate,
        /** IMDb rating out of 10, for the badge on posters. */
        Double imdbRating,
        /** Rotten Tomatoes score (%), for the badge on posters. */
        Integer rtScore
) {
}
