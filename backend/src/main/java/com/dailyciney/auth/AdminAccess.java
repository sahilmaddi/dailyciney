package com.dailyciney.auth;

import com.dailyciney.model.AppUser;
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
 * <p>In the cloud nobody is "on this computer", so the owner is named in DAILYCINEY_ADMINS (usernames, separated by
 * commas): those members can always change Data sources and choose other admins.
 */
@Component
public class AdminAccess {

    private static final List<String> PROXY_HEADERS = List.of(
            "X-Forwarded-For", "X-Forwarded-Host", "X-Forwarded-Proto", "Forwarded", "X-Real-IP",
            "CF-Connecting-IP", "CF-Ray", "CF-Visitor", "True-Client-IP", "Cdn-Loop");

    private final Set<String> owners;

    public AdminAccess(@Value("${dailyciney.admins:}") String owners) {
        this.owners = Arrays.stream(owners == null ? new String[0] : owners.split(","))
                .map(o -> o.strip().replaceFirst("^@", "").toLowerCase(Locale.ROOT))
                .filter(o -> !o.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** True for a member named in DAILYCINEY_ADMINS. */
    public boolean isOwner(AppUser user) {
        return user != null && user.getUsername() != null
                && owners.contains(user.getUsername().toLowerCase(Locale.ROOT));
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
        return isLocal(request) || (user != null && user.isSiteAdmin()) || isOwner(user);
    }

    /** Throws 403 unless the request may change Data sources. */
    public void require(HttpServletRequest request, AppUser user) {
        if (canManage(request, user)) return;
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
