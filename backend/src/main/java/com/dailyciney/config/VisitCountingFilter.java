package com.dailyciney.config;

import com.dailyciney.service.VisitCounter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Counts a visit each time a person's browser opens the site's page. The site's tabs change only the part of the
 * address after #, which never reaches the server, so this counts page openings, not tab switches.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class VisitCountingFilter extends OncePerRequestFilter {

    private final VisitCounter counter;

    public VisitCountingFilter(VisitCounter counter) {
        this.counter = counter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"GET".equals(request.getMethod())) return true;
        String path = request.getRequestURI();
        return !("/".equals(path) || "/index.html".equals(path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(request, response);
        int status = response.getStatus();
        boolean pageShown = (status >= 200 && status < 300) || status == 304; // not redirects or errors
        if (pageShown && VisitCounter.isPersonOpeningPage(request)) counter.record(request);
    }
}
