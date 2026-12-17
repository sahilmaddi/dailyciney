package com.dailyciney.dto;

public record UpdateSettingsRequest(
        String tmdbBearerToken,
        String tmdbApiKey,
        Boolean autoDailySync,
        Integer maxPagesPerWindow,
        String omdbApiKey,
        String anthropicApiKey,
        String streamingAvailabilityKey
) {
}
