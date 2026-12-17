package com.dailyciney.service.social;

import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.*;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/** Entity to DTO conversions shared by the social services. Call inside a transaction (lazy relations). */
@Component
public class SocialMapper {

    private final com.dailyciney.service.ImdbRatingsIndex imdbIndex;

    public SocialMapper(com.dailyciney.service.ImdbRatingsIndex imdbIndex) {
        this.imdbIndex = imdbIndex;
    }

    public UserRef user(AppUser u) {
        return u == null ? null : new UserRef(u.getId(), u.getUsername(), u.getDisplayName(), u.getAvatarUrl());
    }

    public MovieRef movie(Movie m) {
        return m == null ? null : new MovieRef(m.getId(), m.getTitle(), m.getOriginalTitle(), m.getPosterUrl(),
                m.getPrimaryReleaseDate(), m.getOriginalLanguageName(), imdbIndex.ratingOf(m), m.getRtScore());
    }

    public EntryDto entry(LogEntry e, boolean likedByMe, AppUser viewer) {
        return new EntryDto(
                e.getId(), user(e.getUser()), movie(e.getMovie()), e.getWatchedOn(), e.getRating(),
                e.isLiked(), e.isRewatch(), e.isContainsSpoilers(), e.getReviewText(), tags(e.getTags()),
                e.getLikeCount(), e.getCommentCount(), likedByMe,
                viewer != null && viewer.getId().equals(e.getUser().getId()),
                e.getCreatedAt(), e.getEditedAt());
    }

    public CommentDto comment(ReviewComment c, AppUser viewer) {
        boolean canDelete = viewer != null && (viewer.getId().equals(c.getUser().getId())
                || viewer.getId().equals(c.getEntry().getUser().getId()));
        return new CommentDto(c.getId(), user(c.getUser()), c.getText(), c.getCreatedAt(), canDelete);
    }

    public ListSummaryDto listSummary(FilmList l) {
        List<MovieRef> preview = l.getItems().stream().limit(5).map(i -> movie(i.getMovie())).toList();
        return new ListSummaryDto(l.getId(), l.getName(), l.getDescription(), l.isRanked(), user(l.getUser()),
                l.getItems().size(), l.getLikeCount(), preview, l.getUpdatedAt());
    }

    public ActivityDto activity(Activity a) {
        ActivityEntryRef entryRef = null;
        LogEntry e = a.getEntry();
        if (e != null) {
            String text = e.getReviewText();
            String excerpt = text == null ? null : (text.length() > 280 ? text.substring(0, 280).trim() + "..." : text);
            entryRef = new ActivityEntryRef(e.getId(), e.getRating(), e.hasReview(), excerpt, e.isContainsSpoilers());
        }
        ActivityListRef listRef = a.getList() == null ? null : new ActivityListRef(a.getList().getId(), a.getList().getName());
        return new ActivityDto(a.getId(), a.getType(), user(a.getUser()), movie(a.getMovie()), entryRef, listRef,
                user(a.getTargetUser()), a.getRating(), a.getCreatedAt());
    }

    public static List<String> tags(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public static List<Long> ids(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> s.matches("\\d+")).map(Long::valueOf).toList();
    }
}
