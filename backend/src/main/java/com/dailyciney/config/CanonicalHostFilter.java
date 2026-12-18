package com.dailyciney.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Sends visitors who arrive at an old address (DAILYCINEY_REDIRECT_FROM, e.g. dailyciney.dpdns.org) to the same page
 * at the main address (DAILYCINEY_PUBLIC_URL), so old links keep working and sign-in cookies live on one site.
 * /healthz answers on every address.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CanonicalHostFilter extends OncePerRequestFilter {

    private final Set<String> oldHosts;
    private final String targetBase;
    private final String targetHost;

    public CanonicalHostFilter(@Value("${dailyciney.redirect-from:}") String redirectFrom,
                               @Value("${dailyciney.auth.public-url:}") String publicUrl) {
        this.oldHosts = Arrays.stream(redirectFrom == null ? new String[0] : redirectFrom.split(","))
                .map(h -> h.strip().toLowerCase(Locale.ROOT))
                .filter(h -> !h.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        URI target = null;
        try {
            target = publicUrl == null || publicUrl.isBlank() ? null : URI.create(publicUrl.strip());
        } catch (IllegalArgumentException ignored) {
            // no redirect without a usable public address
        }
        boolean usable = target != null && target.getScheme() != null && target.getHost() != null;
        this.targetBase = usable ? target.getScheme() + "://" + target.getRawAuthority() : null;
        this.targetHost = usable ? target.getHost().toLowerCase(Locale.ROOT) : null;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (targetBase == null || oldHosts.isEmpty() || "/healthz".equals(request.getRequestURI())) return true;
        String host = request.getServerName() == null ? "" : request.getServerName().toLowerCase(Locale.ROOT);
        return host.equals(targetHost) || !oldHosts.contains(host);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String query = request.getQueryString();
        String location = targetBase + request.getRequestURI() + (query == null ? "" : "?" + query);
        boolean safe = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        // 301 for pages; 308 keeps the method and body for anything else.
        response.setStatus(safe ? HttpServletResponse.SC_MOVED_PERMANENTLY : 308);
        response.setHeader("Location", location);
        response.setHeader("Cache-Control", "public, max-age=3600");
    }
}
