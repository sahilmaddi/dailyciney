package com.dailyciney.auth;

import com.dailyciney.model.AppUser;
import com.dailyciney.model.AuthSession;
import com.dailyciney.repository.AppUserRepository;
import com.dailyciney.repository.AuthSessionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Accounts and cookie sessions. */
@Service
public class AuthService {

    public static final String COOKIE = "dc_session";
    /** Stored instead of a hash for accounts made with Google/GitHub/Discord that have not set a password. */
    public static final String NO_PASSWORD = "none";
    private static final Duration SESSION_LENGTH = Duration.ofDays(30);
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9_]{3,20}$");
    private static final int MAX_FAILED_LOGINS = 8;
    private static final Duration LOCKOUT = Duration.ofMinutes(5);
    private static final String REQUEST_ATTR = AuthService.class.getName() + ".user";

    private final AppUserRepository userRepository;
    @PersistenceContext
    private EntityManager entityManager;
    private final AuthSessionRepository sessionRepository;
    private final PasswordHasher passwordHasher;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, FailedLogins> failedLogins = new ConcurrentHashMap<>();
    /** Cookies are marked Secure when the app is served over https. */
    private final boolean secureCookies;

    public AuthService(AppUserRepository userRepository, AuthSessionRepository sessionRepository, PasswordHasher passwordHasher,
                       @Value("${dailyciney.auth.public-url:http://localhost:5173}") String publicUrl) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.passwordHasher = passwordHasher;
        this.secureCookies = publicUrl != null && publicUrl.startsWith("https://");
    }

    public static boolean isValidUsername(String username) {
        return username != null && USERNAME.matcher(username).matches();
    }

    public boolean secureCookies() {
        return secureCookies;
    }

    private record FailedLogins(int count, Instant since) {}

    @Transactional
    public AppUser signUp(String rawUsername, String displayName, String password, HttpServletResponse response) {
        String username = normalizeUsername(rawUsername);
        if (!USERNAME.matcher(username).matches()) {
            throw ApiException.badRequest("Usernames are 3 to 20 characters: letters, numbers and underscores.");
        }
        if (password == null || password.length() < 8) {
            throw ApiException.badRequest("Use a password with at least 8 characters.");
        }
        if (password.length() > 200) {
            throw ApiException.badRequest("That password is too long.");
        }
        if (userRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "That username is taken. Try another one.");
        }
        AppUser user = new AppUser();
        user.setUsername(username);
        String name = displayName == null || displayName.isBlank() ? username : displayName.trim();
        user.setDisplayName(name.length() > 40 ? name.substring(0, 40) : name);
        user.setPasswordHash(passwordHasher.hash(password));
        AppUser saved = userRepository.save(user);
        startSession(saved, response);
        return saved;
    }

    @Transactional
    public AppUser signIn(String rawUsername, String password, HttpServletResponse response) {
        String username = normalizeUsername(rawUsername);
        FailedLogins failed = failedLogins.get(username);
        if (failed != null && failed.count() >= MAX_FAILED_LOGINS && failed.since().plus(LOCKOUT).isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many wrong passwords. Wait five minutes and try again.");
        }
        Optional<AppUser> user = userRepository.findByUsername(username);
        if (user.isEmpty() || !passwordHasher.matches(password, user.get().getPasswordHash())) {
            failedLogins.merge(username, new FailedLogins(1, Instant.now()), (old, n) ->
                    old.since().plus(LOCKOUT).isBefore(Instant.now()) ? n : new FailedLogins(old.count() + 1, old.since()));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Wrong username or password.");
        }
        failedLogins.remove(username);
        startSession(user.get(), response);
        return user.get();
    }

    @Transactional
    public void signOut(HttpServletRequest request, HttpServletResponse response) {
        readToken(request).ifPresent(token -> sessionRepository.deleteByTokenHash(sha256(token)));
        clearCookie(response);
    }

    /**
     * Deletes the member and everything that belongs to them (diary, reviews, lists, likes, follows, sessions,
     * connected accounts). The database removes those rows with the member; counts on other people's reviews and
     * lists are lowered first. Members with a password must give it; everyone types their username to confirm.
     */
    @Transactional
    public void deleteAccount(AppUser user, String confirmUsername, String password, HttpServletResponse response) {
        AppUser fresh = userRepository.findById(user.getId()).orElseThrow(ApiException::unauthorized);
        if (confirmUsername == null || !confirmUsername.strip().replaceFirst("^@", "").equalsIgnoreCase(fresh.getUsername())) {
            throw ApiException.badRequest("Type your username to confirm.");
        }
        if (fresh.hasPassword() && (password == null || !passwordHasher.matches(password, fresh.getPasswordHash()))) {
            throw ApiException.badRequest("Your password is not right.");
        }
        Long id = fresh.getId();
        entityManager.createNativeQuery("""
                UPDATE film_lists SET like_count = GREATEST(like_count
                    - (SELECT COUNT(*) FROM list_likes l WHERE l.list_id = film_lists.id AND l.user_id = :id), 0)
                WHERE id IN (SELECT list_id FROM list_likes WHERE user_id = :id)""").setParameter("id", id).executeUpdate();
        entityManager.createNativeQuery("""
                UPDATE log_entries SET
                    like_count = GREATEST(like_count
                        - (SELECT COUNT(*) FROM review_likes r WHERE r.entry_id = log_entries.id AND r.user_id = :id), 0),
                    comment_count = GREATEST(comment_count
                        - (SELECT COUNT(*) FROM review_comments c WHERE c.entry_id = log_entries.id AND c.user_id = :id), 0)
                WHERE id IN (SELECT entry_id FROM review_likes WHERE user_id = :id
                             UNION SELECT entry_id FROM review_comments WHERE user_id = :id)""")
                .setParameter("id", id).executeUpdate();
        entityManager.flush();
        entityManager.createNativeQuery("DELETE FROM app_users WHERE id = :id").setParameter("id", id).executeUpdate();
        entityManager.clear();
        clearCookie(response);
    }

    @Transactional
    public void changePassword(AppUser user, String currentPassword, String newPassword, HttpServletRequest request) {
        AppUser fresh = userRepository.findById(user.getId()).orElseThrow(ApiException::unauthorized);
        // Accounts made with Google/GitHub/Discord can set a first password without a current one.
        if (fresh.hasPassword() && !passwordHasher.matches(currentPassword, fresh.getPasswordHash())) {
            throw ApiException.badRequest("Your current password is not right.");
        }
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 200) {
            throw ApiException.badRequest("Use a new password with at least 8 characters.");
        }
        fresh.setPasswordHash(passwordHasher.hash(newPassword));
        userRepository.save(fresh);
        // Sign out every other browser, keep this one.
        readToken(request).ifPresent(token -> sessionRepository.deleteOtherSessions(fresh.getId(), sha256(token)));
    }

    /** The signed-in member for this request, if any (cached on the request). */
    @Transactional(readOnly = true)
    public Optional<AppUser> currentUser(HttpServletRequest request) {
        Object cached = request.getAttribute(REQUEST_ATTR);
        if (cached instanceof AppUser u) return Optional.of(u);
        if (cached != null) return Optional.empty();
        Optional<AppUser> user = readToken(request)
                .flatMap(token -> sessionRepository.findByTokenHash(sha256(token)))
                .filter(s -> s.getExpiresAt().isAfter(Instant.now()))
                .map(AuthSession::getUser);
        request.setAttribute(REQUEST_ATTR, user.isPresent() ? user.get() : Boolean.FALSE);
        return user;
    }

    /** How the current session was started ("password", "phone", "google", ...); empty when signed out. */
    public Optional<String> sessionMethod(HttpServletRequest request) {
        return readToken(request)
                .flatMap(token -> sessionRepository.findByTokenHash(sha256(token)))
                .filter(s -> s.getExpiresAt().isAfter(Instant.now()))
                .map(s -> s.getMethod() == null ? "password" : s.getMethod());
    }

    @Scheduled(cron = "0 17 3 * * *")
    @Transactional
    public void purgeExpiredSessions() {
        sessionRepository.deleteExpired(Instant.now());
    }

    public static String normalizeUsername(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
    }

    public void startSession(AppUser user, HttpServletResponse response) {
        startSession(user, response, "password");
    }

    /** method: how the person proved who they are ("password", "phone", or a provider id such as "google"). */
    public void startSession(AppUser user, HttpServletResponse response, String method) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setTokenHash(sha256(token));
        session.setExpiresAt(Instant.now().plus(SESSION_LENGTH));
        session.setMethod(method);
        sessionRepository.save(session);
        ResponseCookie cookie = ResponseCookie.from(COOKIE, token)
                .httpOnly(true)
                .secure(secureCookies)
                .sameSite("Lax")
                .path("/")
                .maxAge(SESSION_LENGTH)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE, "").httpOnly(true).secure(secureCookies).sameSite("Lax").path("/").maxAge(0).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    static Optional<String> readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return Optional.empty();
        for (Cookie c : cookies) {
            if (name.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                return Optional.of(c.getValue());
            }
        }
        return Optional.empty();
    }

    private Optional<String> readToken(HttpServletRequest request) {
        return readCookie(request, COOKIE);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
