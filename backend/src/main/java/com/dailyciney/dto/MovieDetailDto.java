package com.dailyciney.dto;

import com.dailyciney.model.ReleaseBucket;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record MovieDetailDto(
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
        String castSummary,
        String source,
        Instant lastSyncedAt,
        List<CountryReleaseDto> countryReleases,
        String imdbId,
        ExternalRatingsDto ratings,
        String releaseStatus,
        LocalDate previousReleaseDate,
        String releaseStatusNote,
        /** Username of the member who marked it postponed, or "sync". */
        String releaseStatusBy,
        Instant releaseStatusAt
) {
}
