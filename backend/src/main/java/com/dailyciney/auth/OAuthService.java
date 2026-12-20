package com.dailyciney.auth;

import com.dailyciney.auth.OAuthAccountService.LinkResult;
import com.dailyciney.auth.OAuthAccountService.LoginResult;
import com.dailyciney.auth.OAuthProvider.Profile;
import com.dailyciney.model.AppUser;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Sign in with Google, GitHub or Discord (OAuth 2.0 authorization code flow, PKCE where supported).
 *
 * <p>Flow: the browser opens {@code /api/auth/oauth/{provider}}, we remember a random state (server side, tied to
 * this browser by an HttpOnly cookie) and send the browser to the provider. The provider sends it back to
 * {@code /api/auth/oauth/{provider}/callback} with a code; we check the state, swap the code for a token, read the
 * profile, start a normal DailyCiney session and send the browser back into the app with a short status in the URL.
 */
@Service
public class OAuthService {

    private static final Logger log = LoggerFactory.getLogger(OAuthService.class);

    static final String STATE_COOKIE = "dc_oauth_state";
    private static final String COOKIE_PATH = "/api/auth/oauth";
    private static final Duration FLOW_TIMEOUT = Duration.ofMinutes(10);
    private static final int MAX_PENDING = 5_000;
    private static final Pattern RETURN_TO = Pattern.compile("^[A-Za-z0-9/_\\-]{0,200}$");

    public record ProviderInfo(String id, String label, boolean enabled) {}

    private record Pending(OAuthProvider provider, String verifier, boolean link, Long userId, String returnTo,
                           Instant expiresAt) {}

    private final Environment env;
    private final AuthService authService;
    private final OAuthAccountService accounts;
    private final RestClient http;
    private final String publicUrl;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();

    public OAuthService(Environment env, AuthService authService, OAuthAccountService accounts,
                        RestClient.Builder restClientBuilder,
                        @Value("${dailyciney.auth.public-url:http://localhost:5173}") String publicUrl) {
        this.env = env;
        this.authService = authService;
        this.accounts = accounts;
        this.http = restClientBuilder.clone().build();
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    public List<ProviderInfo> providers() {
        return Arrays.stream(OAuthProvider.values())
                .map(p -> new ProviderInfo(p.id(), p.label(), enabled(p)))
                .toList();
    }

    public boolean enabled(OAuthProvider p) {
        return !setting(p, "client-id").isBlank() && !setting(p, "client-secret").isBlank();
    }

    public String redirectUri(OAuthProvider p) {
        return publicUrl + "/api/auth/oauth/" + p.id() + "/callback";
    }

    /**
     * The same address at the public URL when the request came in under a different host name (for example
     * http://localhost:8080 while DailyCiney is published at https://dailyciney.dpdns.org), otherwise null.
     * Only the path and query are carried over, so this never sends anyone to another site.
     */
    public String publicAddressFor(HttpServletRequest request) {
        String publicHost;
        try {
            publicHost = URI.create(publicUrl).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
        String host = request.getServerName();
        if (publicHost == null || host == null || publicHost.equalsIgnoreCase(host)) return null;
        String query = request.getQueryString();
        return publicUrl + request.getRequestURI() + (query == null || query.isEmpty() ? "" : "?" + query);
    }

    /** Where to send the browser to begin: the provider's consent page, or back into the app with an error. */
    public String start(String providerId, String mode, String returnTo, AppUser currentUser, HttpServletResponse response) {
        String back = cleanReturnTo(returnTo, "home");
        Optional<OAuthProvider> found = OAuthProvider.byId(providerId);
        if (found.isEmpty() || !enabled(found.get())) {
            return appUrl("error", found.map(OAuthProvider::id).orElse(null), "disabled", back);
        }
        OAuthProvider p = found.get();
        boolean link = "link".equals(mode);
        if (link && currentUser == null) return appUrl("error", p.id(), "signin", back);

        purgeExpired();
        if (pending.size() >= MAX_PENDING) return appUrl("error", p.id(), "busy", back);
        String state = randomToken(32);
        String verifier = p.pkce() ? randomToken(48) : null;
        pending.put(state, new Pending(p, verifier, link, link ? currentUser.getId() : null, back,
                Instant.now().plus(FLOW_TIMEOUT)));
        setStateCookie(response, state, FLOW_TIMEOUT);

        Map<String, String> q = new LinkedHashMap<>();
        q.put("response_type", "code");
        q.put("client_id", setting(p, "client-id"));
        q.put("redirect_uri", redirectUri(p));
        q.put("scope", p.scope());
        q.put("state", state);
        if (verifier != null) {
            q.put("code_challenge", s256(verifier));
            q.put("code_challenge_method", "S256");
        }
        if (p == OAuthProvider.GOOGLE) q.put("prompt", "select_account");
        String base = uri(p, "authorization-uri", p.defaultAuthorizationUri());
        return base + (base.contains("?") ? "&" : "?") + query(q);
    }

    /** Handles the provider's redirect back and returns where to send the browser in the app. */
    public String callback(String providerId, String code, String state, String error,
                           HttpServletRequest request, HttpServletResponse response) {
        setStateCookie(response, "", Duration.ZERO);
        Optional<OAuthProvider> found = OAuthProvider.byId(providerId);
        if (found.isEmpty()) return appUrl("error", null, "failed", "home");
        OAuthProvider p = found.get();

        Pending flow = state == null ? null : pending.remove(state);
        String cookieState = AuthService.readCookie(request, STATE_COOKIE).orElse(null);
        boolean valid = flow != null && cookieState != null && flow.provider() == p
                && flow.expiresAt().isAfter(Instant.now())
                && MessageDigest.isEqual(cookieState.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8));
        String back = flow != null ? flow.returnTo() : "home";
        if (error != null && !error.isBlank()) {
            return appUrl("error", p.id(), "access_denied".equals(error) ? "cancelled" : "failed", back);
        }
        if (!valid) return appUrl("error", p.id(), "expired", back);
        if (code == null || code.isBlank()) return appUrl("error", p.id(), "failed", back);

        Profile profile;
        try {
            String token = exchangeCode(p, code, flow.verifier());
            profile = p.profile(fetchUserInfo(p, token));
        } catch (ResourceAccessException e) {
            log.warn("Could not reach {} during sign-in: {}", p.label(), e.getMessage());
            return appUrl("error", p.id(), "unreachable", back);
        } catch (RestClientException | IllegalStateException e) {
            log.warn("{} sign-in failed: {}", p.label(), e.getMessage());
            return appUrl("error", p.id(), "failed", back);
        }
        if (profile.subject() == null) return appUrl("error", p.id(), "failed", back);

        if (flow.link()) {
            AppUser current = authService.currentUser(request).orElse(null);
            if (current == null || !current.getId().equals(flow.userId())) return appUrl("error", p.id(), "signin", back);
            LinkResult result = accounts.link(current.getId(), p, profile);
            return switch (result) {
                case LINKED, ALREADY_LINKED -> appUrl("linked", p.id(), null, back);
                case TAKEN -> appUrl("error", p.id(), "taken", back);
                case DUPLICATE -> appUrl("error", p.id(), "duplicate", back);
            };
        }
        LoginResult result = accounts.signIn(p, profile);
        authService.startSession(result.user(), response, p.id());
        return result.created() ? appUrl("welcome", p.id(), null, "settings") : appUrl("signed-in", p.id(), null, back);
    }

    private String exchangeCode(OAuthProvider p, String code, String verifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri(p));
        form.add("client_id", setting(p, "client-id"));
        form.add("client_secret", setting(p, "client-secret"));
        if (verifier != null) form.add("code_verifier", verifier);
        JsonNode body = http.post()
                .uri(uri(p, "token-uri", p.defaultTokenUri()))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.USER_AGENT, "DailyCiney")
                .body(form)
                .retrieve()
                .body(JsonNode.class);
        JsonNode token = body == null ? null : body.get("access_token");
        if (token == null || token.asText().isBlank()) {
            String reason = body != null && body.hasNonNull("error") ? body.get("error").asText() : "no access token";
            throw new IllegalStateException("token exchange refused: " + reason);
        }
        return token.asText();
    }

    private JsonNode fetchUserInfo(OAuthProvider p, String accessToken) {
        JsonNode body = http.get()
                .uri(uri(p, "user-info-uri", p.defaultUserInfoUri()))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header(HttpHeaders.USER_AGENT, "DailyCiney")
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);
        if (body == null) throw new IllegalStateException("empty profile");
        return body;
    }

    /** App address with the outcome, e.g. http://localhost:5173/?auth=signed-in&provider=google#home */
    private String appUrl(String status, String provider, String reason, String returnTo) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("auth", status);
        if (provider != null) q.put("provider", provider);
        if (reason != null) q.put("reason", reason);
        return publicUrl + "/?" + query(q) + "#" + cleanReturnTo(returnTo, "home");
    }

    /** Only in-app hash routes such as "film/12" are allowed, never other sites. */
    static String cleanReturnTo(String raw, String fallback) {
        if (raw == null) return fallback;
        String r = raw.replaceFirst("^#?/?", "");
        return r.isEmpty() || !RETURN_TO.matcher(r).matches() ? fallback : r;
    }

    private void setStateCookie(HttpServletResponse response, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(STATE_COOKIE, value)
                .httpOnly(true)
                .secure(authService.secureCookies())
                .sameSite("Lax")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        pending.values().removeIf(f -> f.expiresAt().isBefore(now));
    }

    private String setting(OAuthProvider p, String key) {
        return env.getProperty("dailyciney.auth.oauth." + p.id() + "." + key, "").strip();
    }

    /** Endpoints can be overridden in config (used for testing against a local stand-in provider). */
    private String uri(OAuthProvider p, String key, String fallback) {
        String v = setting(p, key);
        return v.isEmpty() ? fallback : v;
    }

    private String randomToken(int bytes) {
        byte[] b = new byte[bytes];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String s256(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String query(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
