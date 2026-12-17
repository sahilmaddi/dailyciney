package com.dailyciney.dto;

import com.dailyciney.model.ReleaseType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record CreateMovieRequest(
        @NotBlank @Size(max = 480) String title,
        @Size(max = 480) String originalTitle,
        @Size(max = 3900) String overview,
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{2,3}$", message = "must be a 2 or 3 letter ISO language code (e.g. en, hi, yue)")
        String originalLanguage,
        @Size(max = 480) String genres,
        @Positive @Max(1000) Integer runtimeMinutes,
        @Size(max = 1000) String posterUrl,
        @Size(max = 480) String director,
        @Size(max = 980) String castSummary,
        @NotEmpty List<@Valid @NotNull CountryReleaseEntry> releases
) {
    public record CountryReleaseEntry(
            @NotBlank
            @Pattern(regexp = "^[A-Za-z]{2}$", message = "must be a 2-letter ISO country code (e.g. US, IN)")
            String countryCode,
            @NotNull LocalDate releaseDate,
            ReleaseType releaseType,
            @Size(max = 30) String certification,
            @Size(max = 250) String note
    ) {}
}
