package com.dailyciney.auth;

import com.dailyciney.auth.OAuthProvider.Profile;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.OAuthIdentity;
import com.dailyciney.repository.AppUserRepository;
import com.dailyciney.repository.OAuthIdentityRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/** Members created from, and connected to, Google/GitHub/Discord accounts. */
@Service
public class OAuthAccountService {

    public record LoginResult(AppUser user, boolean created) {}

    public enum LinkResult { LINKED, ALREADY_LINKED, TAKEN, DUPLICATE }

    private final AppUserRepository userRepository;
    private final OAuthIdentityRepository identityRepository;
    private final SecureRandom random = new SecureRandom();

    public OAuthAccountService(AppUserRepository userRepository, OAuthIdentityRepository identityRepository) {
        this.userRepository = userRepository;
        this.identityRepository = identityRepository;
    }

    /** Finds the member connected to this provider account, or creates one. */
    @Transactional
    public LoginResult signIn(OAuthProvider provider, Profile profile) {
        Optional<OAuthIdentity> existing = identityRepository.findByProviderAndSubject(provider.id(), profile.subject());
        if (existing.isPresent()) {
            OAuthIdentity identity = existing.get();
            identity.setLastUsedAt(Instant.now());
            if (profile.accountName() != null) identity.setAccountName(cut(profile.accountName(), 200));
            AppUser user = identity.getUser();
            user.getUsername(); // load it while the transaction is open
            return new LoginResult(user, false);
        }
        AppUser user = new AppUser();
        user.setUsername(uniqueUsername(provider, profile));
        String name = firstNonBlank(profile.displayName(), profile.usernameHint(), user.getUsername());
        user.setDisplayName(cut(name, 40));
        user.setPasswordHash(AuthService.NO_PASSWORD);
        user.setAvatarUrl(safeAvatar(profile.avatarUrl()));
        AppUser saved = userRepository.save(user);
        identityRepository.save(identity(saved, provider, profile));
        return new LoginResult(saved, true);
    }

    /** Connects a provider account to a signed-in member. */
    @Transactional
    public LinkResult link(Long userId, OAuthProvider provider, Profile profile) {
        Optional<OAuthIdentity> existing = identityRepository.findByProviderAndSubject(provider.id(), profile.subject());
        if (existing.isPresent()) {
            return existing.get().getUser().getId().equals(userId) ? LinkResult.ALREADY_LINKED : LinkResult.TAKEN;
        }
        if (identityRepository.findByUserIdAndProvider(userId, provider.id()).isPresent()) {
            return LinkResult.DUPLICATE;
        }
        AppUser user = userRepository.findById(userId).orElseThrow(ApiException::unauthorized);
        if (user.getAvatarUrl() == null) user.setAvatarUrl(safeAvatar(profile.avatarUrl()));
        identityRepository.save(identity(user, provider, profile));
        return LinkResult.LINKED;
    }

    /** Disconnects a provider, as long as the member can still sign in some other way. */
    @Transactional
    public void unlink(AppUser user, String providerId) {
        OAuthProvider provider = OAuthProvider.byId(providerId).orElseThrow(() -> ApiException.notFound("Sign-in provider"));
        OAuthIdentity identity = identityRepository.findByUserIdAndProvider(user.getId(), provider.id())
                .orElseThrow(() -> ApiException.notFound(provider.label() + " connection"));
        AppUser fresh = userRepository.findById(user.getId()).orElseThrow(ApiException::unauthorized);
        if (!fresh.hasPassword() && fresh.getPhone() == null && identityRepository.countByUserId(user.getId()) <= 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LAST_SIGN_IN_METHOD",
                    "Set a password or connect another account first, so you can still sign in.");
        }
        identityRepository.delete(identity);
    }

    private OAuthIdentity identity(AppUser user, OAuthProvider provider, Profile profile) {
        OAuthIdentity identity = new OAuthIdentity();
        identity.setUser(user);
        identity.setProvider(provider.id());
        identity.setSubject(cut(profile.subject(), 100));
        identity.setAccountName(profile.accountName() == null ? null : cut(profile.accountName(), 200));
        identity.setLastUsedAt(Instant.now());
        return identity;
    }

    /** A free username built from the provider username, email or name, e.g. "maddi", "maddi_2". */
    String uniqueUsername(OAuthProvider provider, Profile profile) {
        return uniqueUsername(profile.usernameHint(), profile.displayName(), provider.id() + "_member");
    }

    /** A free username built from a hint or a name, e.g. "maddi", "maddi_2"; fallback when neither gives one. */
    String uniqueUsername(String hint, String name, String fallback) {
        String base = slug(hint);
        if (base.length() < 3) base = slug(name);
        if (base.length() < 3) base = fallback;
        if (!userRepository.existsByUsername(base)) return base;
        for (int n = 2; n < 1000; n++) {
            String suffix = "_" + n;
            String candidate = base.substring(0, Math.min(base.length(), 20 - suffix.length())) + suffix;
            if (!userRepository.existsByUsername(candidate)) return candidate;
        }
        while (true) {
            String candidate = "member_" + (100000 + random.nextInt(900000));
            if (!userRepository.existsByUsername(candidate)) return candidate;
        }
    }

    static String slug(String raw) {
        if (raw == null) return "";
        String ascii = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String s = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        if (s.length() > 16) s = s.substring(0, 16).replaceAll("_$", "");
        return s;
    }

    /** Only plain https image addresses are kept. */
    static String safeAvatar(String url) {
        if (url == null || url.length() > 500 || !url.startsWith("https://")) return null;
        return url.matches("https://[A-Za-z0-9.\\-]+(:\\d+)?/[A-Za-z0-9._~:/?#\\[\\]@!$&()*+,;=%\\-]*") ? url : null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.strip();
        return "Member";
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
