package com.dailyciney.dto;

import java.time.LocalDate;
import java.util.List;

/** One day in the release calendar list: every film that opens somewhere on that date. */
public record AgendaDayDto(
        LocalDate date,
        List<Entry> movies
) {
    /** A film plus the countries where it opens on this particular day. */
    public record Entry(MovieSummaryDto movie, List<CountryReleaseDto> countries) {}
}
