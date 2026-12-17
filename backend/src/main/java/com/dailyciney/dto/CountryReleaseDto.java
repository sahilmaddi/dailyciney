package com.dailyciney.dto;

import com.dailyciney.model.ReleaseType;
import java.time.LocalDate;

public record CountryReleaseDto(
        Long id,
        String countryCode,
        String countryName,
        String continent,
        LocalDate releaseDate,
        ReleaseType releaseType,
        String certification,
        String note
) {
}
