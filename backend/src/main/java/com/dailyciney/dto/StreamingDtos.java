package com.dailyciney.dto;

import java.time.Instant;
import java.util.List;

/** Streaming services and recommendations (data from TMDB, whose watch data comes from JustWatch). */
public final class StreamingDtos {

    private StreamingDtos() {
    }

    public record ProviderDto(int id, String name, String logoUrl) {}

    public record ProvidersDto(String region, String regionName, boolean configured, List<ProviderDto> providers) {}

    public record PickDto(
            long tmdbId,
            String title,
            String originalTitle,
            Integer year,
            String language,
            String languageName,
            List<String> genres,
            String overview,
            String posterUrl,
            Double rating,
            Integer voteCount,
            List<ProviderDto> providers,
            String watchUrl,
            String reason,
            boolean onWatchlist
    ) {}

    /**
     * status: OK, NEEDS_TMDB_KEY (streaming data needs a TMDB key) or UNAVAILABLE (TMDB couldn't be reached).
     * source: CLAUDE when Claude picked and explained them, BUILT_IN otherwise.
     */
    public record RecommendationsDto(
            String status,
            String source,
            boolean personalized,
            boolean aiAvailable,
            String aiNote,
            String region,
            String regionName,
            List<String> basedOn,
            List<PickDto> items,
            Instant generatedAt
    ) {}

    /** A film coming to (or just arrived on) streaming in a region, from TMDB's digital release dates. */
    public record OttItemDto(
            long tmdbId,
            String title,
            Integer year,
            String languageName,
            String posterUrl,
            java.time.LocalDate date,
            List<ProviderDto> providers,
            String watchUrl,
            /** The film's DailyCiney id when it's in the catalogue, so the card can open its page. */
            Long filmId,
            /** True when it's on one of the services the member picked. */
            boolean onYourServices
    ) {}

    /** status: OK, NEEDS_TMDB_KEY or UNAVAILABLE. */
    public record OttDto(String status, String region, String regionName, List<OttItemDto> upcoming,
                         List<OttItemDto> recent, Instant generatedAt) {}

    /** A streaming service carrying a title in the region; access is subscription, free or ads. */
    public record PlatformDto(int id, String name, String logoUrl, String access) {}

    public record LanguageDto(String code, String name) {}

    /** The services streaming one film in the region (empty: none that TMDB knows of). */
    public record OnStreamingItemDto(long tmdbId, List<PlatformDto> platforms, String watchUrl) {}

    /** Films TMDB couldn't be asked about are left out. status: OK or NEEDS_TMDB_KEY. */
    public record OnStreamingDto(String status, String region, List<OnStreamingItemDto> items) {}

    /** A film or series on streaming in a region. kind is movie or tv. */
    public record CatalogItemDto(
            String kind,
            long tmdbId,
            String title,
            String originalTitle,
            Integer year,
            String languageName,
            String overview,
            String posterUrl,
            Double tmdbRating,
            String imdbId,
            Double imdbRating,
            Integer imdbVotes,
            Integer rtScore,
            /** True while the Rotten Tomatoes (or IMDb) rating is still being looked up: ask /streaming/ratings. */
            boolean ratingsPending,
            List<PlatformDto> platforms,
            /** TMDB's where-to-watch page for the region. */
            String watchUrl,
            /** The film's DailyCiney id when it's in the catalogue. */
            Long filmId
    ) {}

    /**
     * One page of everything streaming in a region. status: OK, NEEDS_TMDB_KEY or UNAVAILABLE.
     * directLinks: a Streaming Availability key is set, so platform links open the title itself.
     */
    public record CatalogDto(
            String status,
            String message,
            String region,
            String regionName,
            String kind,
            String sort,
            String language,
            List<Integer> platforms,
            int page,
            int totalPages,
            long totalResults,
            List<CatalogItemDto> items,
            List<LanguageDto> languages,
            boolean directLinks,
            Instant generatedAt
    ) {}

    /** ref is kind:tmdbId (e.g. movie:550) or the IMDb id that was asked for. */
    public record TitleRatingsDto(String ref, String imdbId, Double imdb, Integer imdbVotes, Integer rt) {}

    /** pending: IMDb's ratings file is still loading, so ask again in a few seconds. */
    public record RatingsDto(boolean pending, List<TitleRatingsDto> items) {}

    /** A title leaving a streaming service soon (from Streaming Availability). */
    public record LeavingItemDto(
            String kind,
            Long tmdbId,
            String imdbId,
            String title,
            Integer year,
            String posterUrl,
            List<String> genres,
            String serviceId,
            String serviceName,
            String serviceLogoUrl,
            /** The matching TMDB service id in the region, so the page can tell if it's one of the member's. */
            Integer providerId,
            /** subscription, free, addon (e.g. a Prime Video channel), rent or buy. */
            String access,
            String addonName,
            java.time.LocalDate leavesOn,
            /** Opens the title on the service. */
            String link,
            Integer rating,
            Double imdbRating,
            Integer imdbVotes,
            Integer rtScore,
            /** IMDb 7+ (with 1,000+ votes) or Rotten Tomatoes 75%+, or a high overall score when neither is known. */
            boolean goodWatch,
            Long filmId
    ) {}

    public record LeavingServiceDto(String id, String name, String logoUrl, Integer providerId) {}

    /** status: OK, NEEDS_KEY, BAD_KEY, LIMIT, UNAVAILABLE or NEEDS_TMDB_KEY. */
    public record LeavingDto(
            String status,
            String message,
            String region,
            String regionName,
            int days,
            List<LeavingItemDto> items,
            List<LeavingServiceDto> services,
            Instant updatedAt,
            boolean stale
    ) {}
}
