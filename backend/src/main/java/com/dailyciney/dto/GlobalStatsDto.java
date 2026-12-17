package com.dailyciney.dto;

import java.time.LocalDate;
import java.util.List;

public record GlobalStatsDto(
        LocalDate today,
        long totalMovies,
        long releasingToday,
        long inTheatres,
        long upcoming,
        long archive,
        long countriesCovered,
        List<FacetCountDto> topCountries,
        List<FacetCountDto> continents,
        List<LanguageOptionDto> languages
) {
    public record FacetCountDto(String code, String name, String continent, long count) {}
    public record LanguageOptionDto(String code, String name, long count) {}
}
