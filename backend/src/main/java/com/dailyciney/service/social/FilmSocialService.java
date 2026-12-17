package com.dailyciney.service.social;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.*;
import com.dailyciney.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** Ratings, likes, watched/watchlist, diary entries, reviews, review likes and comments. */
@Service
public class FilmSocialService {

    private final MovieRepository movieRepository;
    private final UserFilmRepository userFilmRepository;
    private final LogEntryRepository logEntryRepository;
    private final ReviewLikeRepository reviewLikeRepository;
    private final ReviewCommentRepository commentRepository;
    private final FilmListRepository filmListRepository;
    private final ActivityService activityService;
    private final SocialMapper mapper;

    public FilmSocialService(MovieRepository movieRepository, UserFilmRepository userFilmRepository,
                             LogEntryRepository logEntryRepository, ReviewLikeRepository reviewLikeRepository,
                             ReviewCommentRepository commentRepository, FilmListRepository filmListRepository,
                             ActivityService activityService, SocialMapper mapper) {
        this.movieRepository = movieRepository;
        this.userFilmRepository = userFilmRepository;
        this.logEntryRepository = logEntryRepository;
        this.reviewLikeRepository = reviewLikeRepository;
        this.commentRepository = commentRepository;
        this.filmListRepository = filmListRepository;
        this.activityService = activityService;
        this.mapper = mapper;
    }

    /* ---------- film page ---------- */

    @Transactional(readOnly = true)
    public FilmSocialDto filmSocial(Long movieId, AppUser viewer) {
        Movie movie = movie(movieId);
        MyFilmState me = null;
        List<FriendRating> friends = List.of();
        if (viewer != null) {
            UserFilm uf = userFilmRepository.findByUserIdAndMovieId(viewer.getId(), movie.getId()).orElse(null);
            long logged = logEntryRepository.countByUserIdAndMovieId(viewer.getId(), movie.getId());
            me = uf == null
                    ? new MyFilmState(false, false, false, null, logged)
                    : new MyFilmState(uf.isWatched(), uf.isLiked(), uf.isWatchlisted(), uf.getRating(), logged);
            friends = userFilmRepository.findFriendActivityForMovie(movie.getId(), viewer.getId()).stream()
                    .map(f -> new FriendRating(mapper.user(f.getUser()), f.getRating(), f.isLiked()))
                    .toList();
        }
        return new FilmSocialDto(stats(movie.getId()), me, friends);
    }

    private FilmStats stats(Long movieId) {
        long[] buckets = new long[10];
        long count = 0;
        long sum = 0;
        for (Object[] row : userFilmRepository.ratingHistogram(movieId)) {
            int rating = ((Number) row[0]).intValue();
            long n = ((Number) row[1]).longValue();
            if (rating >= 1 && rating <= 10) {
                buckets[rating - 1] += n;
                count += n;
                sum += (long) rating * n;
            }
        }
        Double average = count == 0 ? null : Math.round((sum / (double) count / 2.0) * 100.0) / 100.0;
        List<Long> histogram = Arrays.stream(buckets).boxed().toList();
        return new FilmStats(
                userFilmRepository.countWatched(movieId),
                userFilmRepository.countLiked(movieId),
                userFilmRepository.countWatchlisted(movieId),
                count, average, histogram,
                logEntryRepository.countReviewsForMovie(movieId),
                filmListRepository.countContainingMovie(movieId));
    }

    /** Watched / like / watchlist / rating changes from the film page or a poster. */
    @Transactional
    public FilmSocialDto updateFilmState(Long movieId, AppUser user, FilmActionRequest req) {
        Movie movie = movie(movieId);
        UserFilm uf = userFilm(user, movie);
        Integer previousRating = uf.getRating();
        boolean wasLiked = uf.isLiked();
        boolean wasWatchlisted = uf.isWatchlisted();

        if (req.watched() != null) {
            uf.setWatched(req.watched());
            if (!req.watched()) {
                uf.setRating(null);
                uf.setLiked(false);
            }
        }
        if (req.liked() != null) {
            uf.setLiked(req.liked());
            if (req.liked()) uf.setWatched(true);
        }
        if (req.rating() != null) {
            int r = req.rating();
            if (r == 0) {
                uf.setRating(null);
            } else {
                validateRating(r);
                uf.setRating(r);
                uf.setWatched(true);
            }
        }
        if (req.watchlisted() != null) {
            uf.setWatchlisted(req.watchlisted());
            uf.setWatchlistedAt(req.watchlisted() ? Instant.now() : null);
        }
        // Watching a film takes it off the watchlist, unless this very request put it there.
        if (uf.isWatched() && uf.isWatchlisted() && !Boolean.TRUE.equals(req.watchlisted())) {
            uf.setWatchlisted(false);
            uf.setWatchlistedAt(null);
        }
        uf.setUpdatedAt(Instant.now());
        userFilmRepository.save(uf);

        if (uf.getRating() != null && !uf.getRating().equals(previousRating)) {
            activityService.record(user, ActivityType.RATED, movie, null, null, null, uf.getRating());
        }
        if (uf.isLiked() && !wasLiked) {
            activityService.record(user, ActivityType.LIKED_FILM, movie, null, null, null, null);
        }
        if (uf.isWatchlisted() && !wasWatchlisted) {
            activityService.record(user, ActivityType.WATCHLISTED, movie, null, null, null, null);
        }
        return filmSocial(movieId, user);
    }

    /* ---------- diary & reviews ---------- */

    @Transactional
    public EntryDto log(Long movieId, AppUser user, LogRequest req) {
        Movie movie = movie(movieId);
        String review = clean(req.review());
        if (req.watchedOn() == null && review == null) {
            throw ApiException.badRequest("Add the date you watched it, or write a review.");
        }
        LogEntry e = new LogEntry();
        e.setUser(user);
        e.setMovie(movie);
        apply(e, req, review);
        logEntryRepository.save(e);

        UserFilm uf = userFilm(user, movie);
        uf.setWatched(true);
        uf.setWatchlisted(false);
        uf.setWatchlistedAt(null);
        if (e.getRating() != null) uf.setRating(e.getRating());
        if (e.isLiked()) uf.setLiked(true);
        uf.setUpdatedAt(Instant.now());
        userFilmRepository.save(uf);

        activityService.record(user, review != null ? ActivityType.REVIEWED : ActivityType.LOGGED,
                movie, e, null, null, e.getRating());
        return mapper.entry(e, false, user);
    }

    @Transactional
    public EntryDto updateEntry(Long entryId, AppUser user, LogRequest req) {
        LogEntry e = entry(entryId);
        requireOwner(e.getUser(), user);
        String review = clean(req.review());
        if (req.watchedOn() == null && review == null) {
            throw ApiException.badRequest("Keep a watched date or a review.");
        }
        apply(e, req, review);
        e.setEditedAt(Instant.now());
        if (e.getRating() != null) {
            userFilmRepository.findByUserIdAndMovieId(user.getId(), e.getMovie().getId()).ifPresent(uf -> {
                uf.setRating(e.getRating());
                uf.setUpdatedAt(Instant.now());
            });
        }
        return mapper.entry(e, false, user);
    }

    @Transactional
    public void deleteEntry(Long entryId, AppUser user) {
        LogEntry e = entry(entryId);
        requireOwner(e.getUser(), user);
        logEntryRepository.delete(e);
    }

    @Transactional(readOnly = true)
    public EntryDto getEntry(Long entryId, AppUser viewer) {
        LogEntry e = entry(entryId);
        boolean liked = viewer != null && reviewLikeRepository.findByUserIdAndEntryId(viewer.getId(), e.getId()).isPresent();
        return mapper.entry(e, liked, viewer);
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryDto> reviewsForMovie(Long movieId, String sort, int page, int size, AppUser viewer) {
        movie(movieId);
        Sort order = "recent".equalsIgnoreCase(sort)
                ? Sort.by(Sort.Order.desc("createdAt"))
                : Sort.by(Sort.Order.desc("likeCount"), Sort.Order.desc("commentCount"), Sort.Order.desc("createdAt"));
        Page<LogEntry> entries = logEntryRepository.findReviewsForMovie(movieId, PageRequest.of(page, clampSize(size), order));
        return PageResponse.from(withLikes(entries, viewer));
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryDto> popularReviews(int days, int page, int size, AppUser viewer) {
        Instant since = Instant.now().minus(Duration.ofDays(Math.max(1, Math.min(days, 3650))));
        Sort order = Sort.by(Sort.Order.desc("likeCount"), Sort.Order.desc("commentCount"), Sort.Order.desc("createdAt"));
        Page<LogEntry> entries = logEntryRepository.findReviewsSince(since, PageRequest.of(page, clampSize(size), order));
        return PageResponse.from(withLikes(entries, viewer));
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryDto> recentReviews(int page, int size, AppUser viewer) {
        Page<LogEntry> entries = logEntryRepository.findReviewsSince(Instant.EPOCH,
                PageRequest.of(page, clampSize(size), Sort.by(Sort.Order.desc("createdAt"))));
        return PageResponse.from(withLikes(entries, viewer));
    }

    Page<EntryDto> withLikes(Page<LogEntry> entries, AppUser viewer) {
        Set<Long> liked = viewer == null || entries.isEmpty() ? Set.of() : new HashSet<>(
                reviewLikeRepository.findLikedEntryIds(viewer.getId(), entries.map(LogEntry::getId).getContent()));
        return entries.map(e -> mapper.entry(e, liked.contains(e.getId()), viewer));
    }

    /* ---------- review likes & comments ---------- */

    @Transactional
    public EntryDto likeEntry(Long entryId, AppUser user, boolean like) {
        LogEntry e = entry(entryId);
        if (e.getUser().getId().equals(user.getId())) {
            throw ApiException.badRequest("You can't like your own review.");
        }
        Optional<ReviewLike> existing = reviewLikeRepository.findByUserIdAndEntryId(user.getId(), e.getId());
        if (like && existing.isEmpty()) {
            ReviewLike l = new ReviewLike();
            l.setUser(user);
            l.setEntry(e);
            reviewLikeRepository.save(l);
            e.setLikeCount(e.getLikeCount() + 1);
            activityService.record(user, ActivityType.LIKED_REVIEW, e.getMovie(), e, null, e.getUser(), null);
        } else if (!like && existing.isPresent()) {
            reviewLikeRepository.delete(existing.get());
            e.setLikeCount(Math.max(0, e.getLikeCount() - 1));
        }
        return mapper.entry(e, like, user);
    }

    @Transactional(readOnly = true)
    public List<CommentDto> comments(Long entryId, AppUser viewer) {
        entry(entryId);
        return commentRepository.findForEntry(entryId).stream().map(c -> mapper.comment(c, viewer)).toList();
    }

    @Transactional
    public CommentDto addComment(Long entryId, AppUser user, String text) {
        LogEntry e = entry(entryId);
        String body = clean(text);
        if (body == null) throw ApiException.badRequest("Write something first.");
        ReviewComment c = new ReviewComment();
        c.setUser(user);
        c.setEntry(e);
        c.setText(body);
        commentRepository.save(c);
        e.setCommentCount(e.getCommentCount() + 1);
        activityService.record(user, ActivityType.COMMENTED, e.getMovie(), e, null, e.getUser(), null);
        return mapper.comment(c, user);
    }

    @Transactional
    public void deleteComment(Long commentId, AppUser user) {
        ReviewComment c = commentRepository.findById(commentId).orElseThrow(() -> ApiException.notFound("Comment"));
        LogEntry e = c.getEntry();
        boolean allowed = c.getUser().getId().equals(user.getId()) || e.getUser().getId().equals(user.getId());
        if (!allowed) throw ApiException.forbidden();
        commentRepository.delete(c);
        e.setCommentCount(Math.max(0, e.getCommentCount() - 1));
    }

    /* ---------- library (state behind poster badges) ---------- */

    @Transactional(readOnly = true)
    public LibraryDto library(AppUser user) {
        List<Long> watchlist = new ArrayList<>();
        List<Long> watched = new ArrayList<>();
        List<Long> liked = new ArrayList<>();
        Map<Long, Integer> ratings = new HashMap<>();
        for (UserFilm uf : userFilmRepository.findByUserId(user.getId())) {
            Long id = uf.getMovie().getId();
            if (uf.isWatchlisted()) watchlist.add(id);
            if (uf.isWatched()) watched.add(id);
            if (uf.isLiked()) liked.add(id);
            if (uf.getRating() != null) ratings.put(id, uf.getRating());
        }
        return new LibraryDto(watchlist, watched, liked, ratings);
    }

    /** Moves a guest's browser watchlist into the account after signing in. */
    @Transactional
    public LibraryDto importWatchlist(AppUser user, List<Long> movieIds) {
        for (Long id : new LinkedHashSet<>(movieIds)) {
            movieRepository.findById(id).ifPresent(movie -> {
                UserFilm uf = userFilm(user, movie);
                if (!uf.isWatchlisted() && !uf.isWatched()) {
                    uf.setWatchlisted(true);
                    uf.setWatchlistedAt(Instant.now());
                    uf.setUpdatedAt(Instant.now());
                    userFilmRepository.save(uf);
                }
            });
        }
        return library(user);
    }

    /* ---------- helpers ---------- */

    private void apply(LogEntry e, LogRequest req, String review) {
        if (req.rating() != null && req.rating() != 0) validateRating(req.rating());
        LocalDate date = req.watchedOn();
        if (date != null && date.isAfter(LocalDate.now().plusDays(1))) {
            throw ApiException.badRequest("The watched date can't be in the future.");
        }
        e.setWatchedOn(date);
        e.setRating(req.rating() == null || req.rating() == 0 ? null : req.rating());
        e.setLiked(Boolean.TRUE.equals(req.liked()));
        e.setRewatch(Boolean.TRUE.equals(req.rewatch()));
        e.setReviewText(review);
        e.setContainsSpoilers(review != null && Boolean.TRUE.equals(req.containsSpoilers()));
        e.setTags(normalizeTags(req.tags()));
    }

    private static String normalizeTags(List<String> tags) {
        if (tags == null) return null;
        LinkedHashSet<String> clean = new LinkedHashSet<>();
        for (String t : tags) {
            if (t == null) continue;
            String v = t.trim().toLowerCase(Locale.ROOT).replace(",", " ");
            if (!v.isEmpty()) clean.add(v.length() > 30 ? v.substring(0, 30) : v);
            if (clean.size() == 10) break;
        }
        return clean.isEmpty() ? null : String.join(",", clean);
    }

    private static void validateRating(int r) {
        if (r < 1 || r > 10) throw ApiException.badRequest("Ratings go from half a star to five stars.");
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static int clampSize(int size) {
        return Math.min(Math.max(1, size), 50);
    }

    static void requireOwner(AppUser owner, AppUser user) {
        if (!owner.getId().equals(user.getId())) throw ApiException.forbidden();
    }

    private Movie movie(Long id) {
        return movieRepository.findById(id).orElseThrow(() -> ApiException.notFound("Film"));
    }

    private LogEntry entry(Long id) {
        return logEntryRepository.findById(id).orElseThrow(() -> ApiException.notFound("Review"));
    }

    private UserFilm userFilm(AppUser user, Movie movie) {
        return userFilmRepository.findByUserIdAndMovieId(user.getId(), movie.getId()).orElseGet(() -> {
            UserFilm uf = new UserFilm();
            uf.setUser(user);
            uf.setMovie(movie);
            return uf;
        });
    }
}
