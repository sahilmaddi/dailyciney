package com.dailyciney.dto;

public record SettingsDto(
        boolean hasTmdbCredentials,
        String maskedTmdbBearerToken,
        String maskedTmdbApiKey,
        boolean autoDailySync,
        int maxPagesPerWindow,
        boolean hasOmdbKey,
        String maskedOmdbApiKey,
        boolean hasAnthropicKey,
        String maskedAnthropicApiKey,
        boolean hasStreamingAvailabilityKey,
        String maskedStreamingAvailabilityKey
) {
}
