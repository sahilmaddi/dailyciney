package com.dailyciney.dto;

import com.dailyciney.model.ActivityType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Request and response shapes for accounts, ratings, diary, reviews, lists, follows and activity. */
public final class SocialDtos {

    private SocialDtos() {}

    /* ---------- people ---------- */

    public record UserRef(Long id, String username, String displayName, String avatarUrl) {}

    /** A Google/GitHub/Discord account connected to the signed-in member. */
    public record ConnectionDto(String provider, String label, String accountName, Instant connectedAt) {}

    public record MeDto(Long id, String username, String displayName, String bio,
                        List<Long> favoriteMovieIds, Instant createdAt, String avatarUrl,
                        boolean hasPassword, List<ConnectionDto> connections,
                        String region, List<Integer> streamingProviders, String phone) {}

    /** Region and streaming services; either may be left out to keep the saved value. */
    public record StreamingPrefsRequest(@Pattern(regexp = "^[A-Za-z]{2}$|^$") String region,
                                        @Size(max = 40) List<Integer> providers) {}

    public record SignUpRequest(@NotBlank String username, String displayName, @NotBlank String password) {}

    public record SignInRequest(@NotBlank String username, @NotBlank String password) {}

    public record UpdateProfileRequest(@Size(max = 40) String displayName, @Size(max = 500) String bio,
                                       @Size(max = 4) List<Long> favoriteMovieIds,
                                       @Size(max = 21) String username, Boolean removeAvatar) {}

    /** currentPassword may be left out when the account has no password yet (made with Google/GitHub/Discord). */
    public record ChangePasswordRequest(String currentPassword, @NotBlank String newPassword) {}

    public record ProfileStats(long filmsWatched, long filmsThisYear, long reviews, long lists,
                               long following, long followers, long likes, long watchlist) {}

    public record ProfileDto(UserRef user, String bio, Instant joinedAt, List<MovieRef> favorites,
                             ProfileStats stats, List<Long> ratingHistogram,
                             boolean isMe, boolean followedByMe, boolean followsMe) {}

    public record MemberDto(UserRef user, long filmsWatched, long reviews, long followers, boolean followedByMe) {}

    /* ---------- films ---------- */

    /** imdbRating and rtScore feed the "IMDb | Rotten Tomatoes" badge on posters. */
    public record MovieRef(Long id, String title, String originalTitle, String posterUrl,
                           LocalDate releaseDate, String language, Double imdbRating, Integer rtScore) {}

    public record FilmStats(long watchedCount, long likeCount, long watchlistCount, long ratingCount,
                            Double averageRating, List<Long> histogram, long reviewCount, long listCount) {}

    public record MyFilmState(boolean watched, boolean liked, boolean watchlisted, Integer rating, long timesLogged) {}

    public record FriendRating(UserRef user, Integer rating, boolean liked) {}

    public record FilmSocialDto(FilmStats stats, MyFilmState me, List<FriendRating> friends) {}

    /** Any field left null is unchanged. rating: 1..10 half-stars, 0 clears it. */
    public record FilmActionRequest(Boolean watched, Boolean liked, Boolean watchlisted, Integer rating) {}

    public record UserFilmDto(MovieRef movie, Integer rating, boolean liked, boolean watched) {}

    public record LibraryDto(List<Long> watchlist, List<Long> watched, List<Long> liked, Map<Long, Integer> ratings) {}

    public record ImportWatchlistRequest(@NotNull @Size(max = 500) List<Long> movieIds) {}

    /* ---------- diary & reviews ---------- */

    public record LogRequest(LocalDate watchedOn, Integer rating, Boolean liked, Boolean rewatch,
                             @Size(max = 10000) String review, Boolean containsSpoilers,
                             @Size(max = 10) List<@Size(max = 30) String> tags) {}

    public record EntryDto(Long id, UserRef user, MovieRef movie, LocalDate watchedOn, Integer rating,
                           boolean liked, boolean rewatch, boolean containsSpoilers, String reviewText,
                           List<String> tags, int likeCount, int commentCount, boolean likedByMe,
                           boolean mine, Instant createdAt, Instant editedAt) {}

    public record CommentRequest(@NotBlank @Size(max = 2000) String text) {}

    public record CommentDto(Long id, UserRef user, String text, Instant createdAt, boolean canDelete) {}

    /* ---------- lists ---------- */

    public record ListItemInput(@NotNull Long movieId, @Size(max = 500) String note) {}

    public record ListRequest(@NotBlank @Size(max = 100) String name, @Size(max = 2000) String description,
                              Boolean ranked, @Size(max = 500) List<@Valid ListItemInput> items) {}

    public record ListItemDto(int position, String note, MovieRef movie) {}

    public record ListSummaryDto(Long id, String name, String description, boolean ranked, UserRef owner,
                                 int filmCount, int likeCount, List<MovieRef> preview, Instant updatedAt) {}

    public record ListDetailDto(Long id, String name, String description, boolean ranked, UserRef owner,
                                int likeCount, boolean likedByMe, boolean mine, Instant createdAt, Instant updatedAt,
                                List<ListItemDto> items) {}

    /* ---------- activity ---------- */

    public record ActivityEntryRef(Long id, Integer rating, boolean hasReview, String excerpt, boolean containsSpoilers) {}

    public record ActivityListRef(Long id, String name) {}

    public record ActivityDto(Long id, ActivityType type, UserRef user, MovieRef movie, ActivityEntryRef entry,
                              ActivityListRef list, UserRef targetUser, Integer rating, Instant createdAt) {}

    /** One line of a film's change history. */
    public record FilmChangeDto(long id, String actor, String action, String detail, LocalDate previousDate,
                                Instant createdAt, Instant undoneAt, String undoneBy, boolean canUndo) {}

    /** One alert under the bell. */
    public record NotificationDto(long id, String type, String message, Long movieId, String movieTitle,
                                  String posterUrl, Instant createdAt, boolean read) {}

    public record NotificationsDto(long unread, List<NotificationDto> items) {}

    /**
     * The member's watchlist calendar: a file to download, and a feed link calendar apps can subscribe to.
     * reachableFromInternet is false while DailyCiney only runs on this computer (Google can't fetch the feed then).
     */
    public record CalendarLinkDto(String feedUrl, String downloadUrl, boolean reachableFromInternet, String publicUrl) {}

    /** A film's trailer: a YouTube id when TMDB has one, and always a YouTube search link to fall back on. */
    public record TrailerDto(String youtubeKey, String name, String searchUrl, boolean tmdbConfigured) {}
}
