package com.dailyciney.auth;

import com.dailyciney.model.AppUser;
import com.dailyciney.repository.OAuthIdentityRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Who may change Data sources (API keys, syncs): anyone using DailyCiney on the computer it runs on, and members
 * marked as admins, from anywhere.
 *
 * <p>"On this computer" means the request comes from this machine, to a localhost address, without having passed
 * through a proxy or tunnel. A tunnel (such as Cloudflare Tunnel) also connects from this machine, so requests
 * carrying a forwarding header, or addressed to a public host name, don't count as local.
 *
 * <p>In the cloud nobody is "on this computer", so the owner is named in DAILYCINEY_ADMINS (separated by commas):
 * those members can always change Data sources and choose other admins. An entry is a username; an email address,
 * which matches the member who signs in with the Google account Google has confirmed has that address; or a mobile
 * number in international form (+919876543210), which matches the member who signs in with a code texted to it.
 *
 * <p>Owner powers from an email or a number only count in a session started that way: signed in with that Google
 * account, or with a code texted to that number. Signing in to the same account with a password doesn't give them, so
 * a guessed or leaked password can't make anyone an admin.
 */
@Component
public class AdminAccess {

    private static final List<String> PROXY_HEADERS = List.of(
            "X-Forwarded-For", "X-Forwarded-Host", "X-Forwarded-Proto", "Forwarded", "X-Real-IP",
            "CF-Connecting-IP", "CF-Ray", "CF-Visitor", "True-Client-IP", "Cdn-Loop");

    private final Set<String> owners;
    private final OAuthIdentityRepository identities;
    private final AuthService auth;

    public AdminAccess(@Value("${dailyciney.admins:}") String owners, OAuthIdentityRepository identities,
                       AuthService auth) {
        this.auth = auth;
        this.owners = Arrays.stream(owners == null ? new String[0] : owners.split(","))
                .map(o -> o.strip().replaceFirst("^@", "").toLowerCase(Locale.ROOT))
                .map(o -> o.startsWith("+") ? "+" + o.replaceAll("\\D", "") : o) // "+91 98765-43210" -> "+919876543210"
                .filter(o -> !o.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.identities = identities;
    }

    /** True for a member named in DAILYCINEY_ADMINS, by username, number or Google address (however they signed in). */
    public boolean isOwner(AppUser user) {
        return ownerByUsername(user) || ownerByPhone(user) || ownerByGoogle(user);
    }

    /**
     * Owner powers for this request: named by username, or named by number and signed in with a texted code this
     * session, or named by email and signed in with that Google account this session.
     */
    public boolean isOwnerNow(HttpServletRequest request, AppUser user) {
        if (ownerByUsername(user)) return true;
        boolean byPhone = ownerByPhone(user);
        boolean byGoogle = !byPhone && ownerByGoogle(user);
        if (!byPhone && !byGoogle) return false;
        String method = auth.sessionMethod(request).orElse("");
        return (byPhone && "phone".equals(method)) || (byGoogle && "google".equals(method))
                || (byPhone && ownerByGoogle(user) && "google".equals(method));
    }

    private boolean ownerByUsername(AppUser user) {
        return user != null && user.getUsername() != null && owners.contains(user.getUsername().toLowerCase(Locale.ROOT));
    }

    /** A member's number is only ever set by a code texted to it (PhoneAuthService), never typed in. */
    private boolean ownerByPhone(AppUser user) {
        return user != null && user.getPhone() != null && owners.contains(user.getPhone());
    }

    private boolean ownerByGoogle(AppUser user) {
        if (user == null || user.getId() == null || owners.stream().noneMatch(o -> o.contains("@"))) return false;
        // Only Google's verified address counts (OAuthProvider keeps no unverified one); a username can't contain "@".
        return identities.findByUserIdAndProvider(user.getId(), "google")
                .map(i -> i.getAccountName() == null ? "" : i.getAccountName().toLowerCase(Locale.ROOT))
                .filter(owners::contains)
                .isPresent();
    }

    /** True for a request made on the computer DailyCiney runs on (not through a tunnel or proxy). */
    public boolean isLocal(HttpServletRequest request) {
        if (!isLoopback(request.getRemoteAddr())) return false;
        for (String h : PROXY_HEADERS) {
            if (request.getHeader(h) != null) return false;
        }
        String host = request.getServerName() == null ? "" : request.getServerName().toLowerCase(Locale.ROOT);
        return host.equals("localhost") || host.endsWith(".localhost") || host.equals("127.0.0.1")
                || host.equals("::1") || host.equals("[::1]");
    }

    public boolean canManage(HttpServletRequest request, AppUser user) {
        return isLocal(request) || (user != null && user.isSiteAdmin()) || isOwnerNow(request, user);
    }

    /** Throws 403 unless the request may change Data sources. */
    public void require(HttpServletRequest request, AppUser user) {
        if (canManage(request, user)) return;
        if (user != null && isOwner(user)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_REVERIFY",
                    "To use admin settings, sign in again with your mobile number or Google, not a password.");
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_ONLY", user == null
                ? "Only DailyCiney's owner can change data sources. Sign in with an admin account."
                : "Only DailyCiney's admins can change data sources.");
    }

    static boolean isLoopback(String addr) {
        if (addr == null) return false;
        String a = addr.strip();
        if (a.startsWith("[") && a.endsWith("]")) a = a.substring(1, a.length() - 1);
        int zone = a.indexOf('%');
        if (zone >= 0) a = a.substring(0, zone);
        return a.startsWith("127.") || a.equals("::1") || a.equals("0:0:0:0:0:0:0:1") || a.equals("::ffff:127.0.0.1");
    }
}
