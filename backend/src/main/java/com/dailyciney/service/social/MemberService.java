package com.dailyciney.service.social;

import com.dailyciney.auth.ApiException;
import com.dailyciney.auth.AuthService;
import com.dailyciney.auth.OAuthProvider;
import com.dailyciney.dto.PageResponse;
import com.dailyciney.dto.SocialDtos.*;
import com.dailyciney.model.*;
import com.dailyciney.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Profiles, members, follows, and each member's diary / reviews / films. */
@Service
public class MemberService {

    private final AppUserRepository userRepository;
    private final UserFilmRepository userFilmRepository;
    private final LogEntryRepository logEntryRepository;
    private final FilmListRepository filmListRepository;
    private final FollowRepository followRepository;
    private final MovieRepository movieRepository;
    private final ActivityService activityService;
    private final FilmSocialService filmSocialService;
    private final SocialMapper mapper;
    private final OAuthIdentityRepository identityRepository;

    public MemberService(AppUserRepository userRepository, UserFilmRepository userFilmRepository,
                         LogEntryRepository logEntryRepository, FilmListRepository filmListRepository,
                         FollowRepository followRepository, MovieRepository movieRepository,
                         OAuthIdentityRepository identityRepository,
                         ActivityService activityService, FilmSocialService filmSocialService, SocialMapper mapper) {
        this.userRepository = userRepository;
        this.identityRepository = identityRepository;
        this.userFilmRepository = userFilmRepository;
        this.logEntryRepository = logEntryRepository;
        this.filmListRepository = filmListRepository;
        this.followRepository = followRepository;
        this.movieRepository = movieRepository;
        this.activityService = activityService;
        this.filmSocialService = filmSocialService;
        this.mapper = mapper;
    }

    public MeDto me(AppUser u) {
        List<ConnectionDto> connections = identityRepository.findByUserId(u.getId()).stream()
                .map(i -> new ConnectionDto(i.getProvider(),
                        OAuthProvider.byId(i.getProvider()).map(OAuthProvider::label).orElse(i.getProvider()),
                        i.getAccountName(), i.getCreatedAt()))
                .toList();
        List<Integer> providers = u.getStreamingProviders() == null || u.getStreamingProviders().isBlank()
                ? List.of()
                : java.util.Arrays.stream(u.getStreamingProviders().split(","))
                        .map(String::strip).filter(x -> x.matches("\\d{1,9}")).map(Integer::valueOf).toList();
        return new MeDto(u.getId(), u.getUsername(), u.getDisplayName(), u.getBio(),
                SocialMapper.ids(u.getFavoriteMovieIds()), u.getCreatedAt(), u.getAvatarUrl(),
                u.hasPassword(), connections, u.getRegion(), providers, u.getPhone());
    }

    /** Saves the member's region and streaming services (TMDB provider ids). */
    @Transactional
    public MeDto updateStreamingPrefs(AppUser user, com.dailyciney.dto.SocialDtos.StreamingPrefsRequest req) {
        AppUser u = userRepository.findById(user.getId()).orElseThrow(ApiException::unauthorized);
        if (req.region() != null) {
            String region = req.region().strip().toUpperCase(java.util.Locale.ROOT);
            u.setRegion(region.isEmpty() ? null : region);
        }
        if (req.providers() != null) {
            String csv = req.providers().stream().filter(Objects::nonNull).filter(id -> id > 0).distinct()
                    .map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
            u.setStreamingProviders(csv.isEmpty() ? null : csv);
        }
        return me(userRepository.save(u));
    }

    @Transactional
    public MeDto updateProfile(AppUser user, UpdateProfileRequest req) {
        AppUser u = userRepository.findById(user.getId()).orElseThrow(ApiException::unauthorized);
        if (req.displayName() != null) {
            String name = req.displayName().strip();
            if (name.isEmpty()) throw ApiException.badRequest("Your name can't be empty.");
            u.setDisplayName(name);
        }
        if (req.username() != null) {
            String username = AuthService.normalizeUsername(req.username());
            if (!username.equals(u.getUsername())) {
                if (!AuthService.isValidUsername(username)) {
                    throw ApiException.badRequest("Usernames are 3 to 20 characters: letters, numbers and underscores.");
                }
                if (userRepository.existsByUsername(username)) {
                    throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "USERNAME_TAKEN",
                            "That username is taken. Try another one.");
                }
                u.setUsername(username);
            }
        }
        if (Boolean.TRUE.equals(req.removeAvatar())) u.setAvatarUrl(null);
        if (req.bio() != null) u.setBio(req.bio().isBlank() ? null : req.bio().strip());
        if (req.favoriteMovieIds() != null) {
            List<Long> ids = req.favoriteMovieIds().stream().filter(Objects::nonNull).distinct().limit(4)
                    .filter(movieRepository::existsById).toList();
            u.setFavoriteMovieIds(ids.isEmpty() ? null : ids.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
        return me(userRepository.save(u));
    }

    @Transactional(readOnly = true)
    public ProfileDto profile(String username, AppUser viewer) {
        AppUser u = byUsername(username);
        List<Long> favIds = SocialMapper.ids(u.getFavoriteMovieIds());
        Map<Long, Movie> favMovies = movieRepository.findAllById(favIds).stream()
                .collect(Collectors.toMap(Movie::getId, Function.identity()));
        List<MovieRef> favorites = favIds.stream().map(favMovies::get).filter(Objects::nonNull).map(mapper::movie).toList();

        LocalDate today = LocalDate.now();
        ProfileStats stats = new ProfileStats(
                userFilmRepository.countByUserIdAndWatchedTrue(u.getId()),
                logEntryRepository.countFilmsWatchedBetween(u.getId(), today.withDayOfYear(1), today),
                logEntryRepository.countReviewsByUser(u.getId()),
                filmListRepository.countByUserId(u.getId()),
                followRepository.countByFollowerId(u.getId()),
                followRepository.countByFolloweeId(u.getId()),
                userFilmRepository.countByUserIdAndLikedTrue(u.getId()),
                userFilmRepository.countByUserIdAndWatchlistedTrue(u.getId()));

        long[] buckets = new long[10];
        for (Object[] row : userFilmRepository.userRatingHistogram(u.getId())) {
            int r = ((Number) row[0]).intValue();
            if (r >= 1 && r <= 10) buckets[r - 1] = ((Number) row[1]).longValue();
        }

        boolean isMe = viewer != null && viewer.getId().equals(u.getId());
        boolean followedByMe = viewer != null && !isMe && followRepository.existsByFollowerIdAndFolloweeId(viewer.getId(), u.getId());
        boolean followsMe = viewer != null && !isMe && followRepository.existsByFollowerIdAndFolloweeId(u.getId(), viewer.getId());
        return new ProfileDto(mapper.user(u), u.getBio(), u.getCreatedAt(), favorites, stats,
                Arrays.stream(buckets).boxed().toList(), isMe, followedByMe, followsMe);
    }

    @Transactional(readOnly = true)
    public PageResponse<MemberDto> members(String q, int page, int size, AppUser viewer) {
        String pattern = "%" + (q == null ? "" : q.trim().toLowerCase(Locale.ROOT)) + "%";
        Page<AppUser> users = userRepository.search(pattern,
                PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50), Sort.by(Sort.Order.desc("createdAt"))));
        Set<Long> following = viewer == null ? Set.of() : new HashSet<>(followRepository.findFolloweeIds(viewer.getId()));
        return PageResponse.from(users.map(u -> new MemberDto(mapper.user(u),
                userFilmRepository.countByUserIdAndWatchedTrue(u.getId()),
                logEntryRepository.countReviewsByUser(u.getId()),
                followRepository.countByFolloweeId(u.getId()),
                following.contains(u.getId()))));
    }

    @Transactional
    public ProfileDto follow(String username, AppUser viewer, boolean follow) {
        AppUser target = byUsername(username);
        if (target.getId().equals(viewer.getId())) throw ApiException.badRequest("You can't follow yourself.");
        Optional<Follow> existing = followRepository.findByFollowerIdAndFolloweeId(viewer.getId(), target.getId());
        if (follow && existing.isEmpty()) {
            Follow f = new Follow();
            f.setFollower(viewer);
            f.setFollowee(target);
            followRepository.save(f);
            activityService.record(viewer, ActivityType.FOLLOWED, null, null, null, target, null);
        } else if (!follow && existing.isPresent()) {
            followRepository.delete(existing.get());
        }
        return profile(username, viewer);
    }

    @Transactional(readOnly = true)
    public List<UserRef> following(String username) {
        return followRepository.findFollowing(byUsername(username).getId()).stream().map(f -> mapper.user(f.getFollowee())).toList();
    }

    @Transactional(readOnly = true)
    public List<UserRef> followers(String username) {
        return followRepository.findFollowers(byUsername(username).getId()).stream().map(f -> mapper.user(f.getFollower())).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryDto> diary(String username, int page, int size, AppUser viewer) {
        AppUser u = byUsername(username);
        Page<LogEntry> entries = logEntryRepository.findDiary(u.getId(), PageRequest.of(Math.max(0, page),
                Math.min(Math.max(1, size), 100), Sort.by(Sort.Order.desc("watchedOn"), Sort.Order.desc("createdAt"))));
        return PageResponse.from(filmSocialService.withLikes(entries, viewer));
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryDto> reviews(String username, int page, int size, AppUser viewer) {
        AppUser u = byUsername(username);
        Page<LogEntry> entries = logEntryRepository.findReviewsByUser(u.getId(), PageRequest.of(Math.max(0, page),
                Math.min(Math.max(1, size), 50), Sort.by(Sort.Order.desc("createdAt"))));
        return PageResponse.from(filmSocialService.withLikes(entries, viewer));
    }

    /** filter: watched | liked | watchlist */
    @Transactional(readOnly = true)
    public PageResponse<UserFilmDto> films(String username, String filter, int page, int size) {
        AppUser u = byUsername(username);
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100));
        Page<UserFilm> films = switch (filter == null ? "watched" : filter) {
            case "liked" -> userFilmRepository.findLiked(u.getId(), pr);
            case "watchlist" -> userFilmRepository.findWatchlist(u.getId(), pr);
            default -> userFilmRepository.findWatched(u.getId(), pr);
        };
        return PageResponse.from(films.map(uf -> new UserFilmDto(mapper.movie(uf.getMovie()), uf.getRating(), uf.isLiked(), uf.isWatched())));
    }

    @Transactional(readOnly = true)
    public AppUser byUsername(String username) {
        return userRepository.findByUsername(username == null ? "" : username.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound("Member"));
    }
}
