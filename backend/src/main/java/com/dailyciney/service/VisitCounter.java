package com.dailyciney.service;

import com.dailyciney.auth.AuthService;
import com.dailyciney.controller.PhoneAuthController;
import com.dailyciney.model.SiteVisit;
import com.dailyciney.model.VisitSalt;
import com.dailyciney.repository.SiteVisitRepository;
import com.dailyciney.repository.VisitSaltRepository;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Counts visits on the server, with nothing added to the pages: no cookies, no outside analytics service.
 *
 * <p>Each time a browser opens the site, it's counted under a visitor code: a SHA-256 of the internet address and
 * browser name, mixed with a secret that changes every Monday (India time). The secret is deleted once its week is
 * over, so a code can't be turned back into an address or matched across weeks. Bots, link previews and monitors are
 * left out. Counts are gathered in memory and written once a minute.
 */
@Component
public class VisitCounter {

    private static final Logger log = LoggerFactory.getLogger(VisitCounter.class);

    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    /** Visit rows older than this are deleted. */
    public static final int KEEP_DAYS = 70;

    /** Most visitor-days held in memory between writes, so a flood of made-up browsers can't fill the memory. */
    private static final int MAX_PENDING = 20_000;

    private static final Pattern BOT = Pattern.compile(
            "bot|crawl|spider|slurp|preview|facebookexternalhit|whatsapp|telegram|discord|slack|embedly|headless"
                    + "|lighthouse|pagespeed|gtmetrix|render|uptime|monitor|pingdom|curl|wget|python|java/|go-http"
                    + "|okhttp|axios|node-fetch|undici|cloudflare|scrapy|httpclient|feed|validator|qwantify|bingpreview",
            Pattern.CASE_INSENSITIVE);

    /** Hosts that send people back here after signing in; they aren't where visitors found the site. */
    private static final Set<String> SIGN_IN_HOSTS = Set.of(
            "accounts.google.com", "github.com", "discord.com", "www.facebook.com", "m.facebook.com", "facebook.com");

    private static final Map<String, String> APPS = Map.ofEntries(
            Map.entry("com.whatsapp", "WhatsApp"),
            Map.entry("com.whatsapp.w4b", "WhatsApp"),
            Map.entry("com.google.android.gm", "Gmail"),
            Map.entry("com.google.android.googlequicksearchbox", "Google app"),
            Map.entry("com.instagram.android", "Instagram"),
            Map.entry("com.facebook.katana", "Facebook"),
            Map.entry("com.facebook.orca", "Messenger"),
            Map.entry("org.telegram.messenger", "Telegram"),
            Map.entry("com.linkedin.android", "LinkedIn"),
            Map.entry("com.twitter.android", "X (Twitter)"),
            Map.entry("com.reddit.frontpage", "Reddit"),
            Map.entry("com.google.android.youtube", "YouTube"));

    private static final Map<String, String> SITES = Map.ofEntries(
            Map.entry("l.facebook.com", "Facebook"),
            Map.entry("lm.facebook.com", "Facebook"),
            Map.entry("l.instagram.com", "Instagram"),
            Map.entry("t.co", "X (Twitter)"),
            Map.entry("x.com", "X (Twitter)"),
            Map.entry("twitter.com", "X (Twitter)"),
            Map.entry("lnkd.in", "LinkedIn"),
            Map.entry("linkedin.com", "LinkedIn"),
            Map.entry("web.whatsapp.com", "WhatsApp"),
            Map.entry("wa.me", "WhatsApp"),
            Map.entry("out.reddit.com", "Reddit"),
            Map.entry("reddit.com", "Reddit"),
            Map.entry("youtube.com", "YouTube"),
            Map.entry("mail.google.com", "Gmail"));

    private final SiteVisitRepository visits;
    private final VisitSaltRepository salts;
    private final Set<String> ownHosts;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private volatile VisitSalt currentSalt;

    public VisitCounter(SiteVisitRepository visits, VisitSaltRepository salts,
                        @Value("${dailyciney.auth.public-url:}") String publicUrl,
                        @Value("${dailyciney.redirect-from:}") String redirectFrom) {
        this.visits = visits;
        this.salts = salts;
        Set<String> hosts = new java.util.HashSet<>(Set.of("localhost", "127.0.0.1",
                "dailyciney.dpdns.org", "dailyciney.onrender.com", "dailyciney.online", "www.dailyciney.online"));
        String publicHost = host(publicUrl);
        if (publicHost != null) hosts.add(publicHost);
        if (redirectFrom != null) {
            for (String h : redirectFrom.split(",")) if (!h.isBlank()) hosts.add(h.strip().toLowerCase(Locale.ROOT));
        }
        this.ownHosts = Set.copyOf(hosts);
    }

    /** Whether this request is a person's browser opening a page (not a bot, a link preview or a prefetch). */
    public static boolean isPersonOpeningPage(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua == null || ua.length() > 512 || !ua.startsWith("Mozilla/") || BOT.matcher(ua).find()) return false;
        String dest = request.getHeader("Sec-Fetch-Dest");
        if (dest != null && !dest.equalsIgnoreCase("document")) return false;
        String purpose = request.getHeader("Sec-Purpose");
        if (purpose == null) purpose = request.getHeader("Purpose");
        if (purpose != null && purpose.toLowerCase(Locale.ROOT).contains("prefetch")) return false;
        String accept = request.getHeader("Accept");
        return dest != null || (accept != null && accept.contains("text/html"));
    }

    /** Counts one page opening. Never throws: counting must not break the page. */
    public void record(HttpServletRequest request) {
        try {
            LocalDate today = LocalDate.now(INDIA);
            String ua = request.getHeader("User-Agent");
            String code = visitorCode(saltFor(weekStart(today)), PhoneAuthController.clientAddress(request), ua);
            String device = device(ua);
            String referrer = referrer(request.getHeader("Referer"));
            boolean signedIn = hasSessionCookie(request);
            String key = today + "|" + code;
            if (pending.size() >= MAX_PENDING && !pending.containsKey(key)) return;
            pending.compute(key, (k, p) -> {
                Pending next = p == null ? new Pending(today, code, device) : p;
                next.views++;
                if (next.referrer == null) next.referrer = referrer;
                next.signedIn |= signedIn;
                return next;
            });
        } catch (RuntimeException e) {
            log.debug("Visit not counted: {}", e.toString());
        }
    }

    /** Writes the counts gathered since the last write. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void flush() {
        int written = 0;
        for (String key : pending.keySet()) {
            Pending p = pending.remove(key);
            if (p == null) continue;
            try {
                try {
                    save(p);
                } catch (DataIntegrityViolationException e) {
                    save(p); // another write made the row first; add to it
                }
                written++;
            } catch (RuntimeException e) {
                log.warn("Couldn't save visit counts: {}", e.toString());
            }
        }
        if (written > 0) log.debug("Saved {} visitor-day counts", written);
    }

    @PreDestroy
    public void flushOnShutdown() {
        try {
            flush();
        } catch (RuntimeException e) {
            log.debug("Visit counts lost on shutdown: {}", e.toString());
        }
    }

    /** Deletes old visit rows and the secrets of finished weeks. */
    @Scheduled(cron = "0 20 6 * * *", zone = "Asia/Kolkata")
    public void purge() {
        LocalDate today = LocalDate.now(INDIA);
        int rows = visits.deleteBefore(today.minusDays(KEEP_DAYS));
        int keys = salts.deleteBefore(weekStart(today));
        if (rows + keys > 0) log.info("Visit counts: deleted {} old rows and {} old weekly secrets", rows, keys);
    }

    public static LocalDate weekStart(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private void save(Pending p) {
        SiteVisit row = visits.findByVisitDayAndVisitorHash(p.day, p.code)
                .orElseGet(() -> new SiteVisit(p.day, p.code, p.device, p.referrer, false));
        row.addPageViews(p.views);
        if (row.getReferrer() == null && p.referrer != null) row.setReferrer(p.referrer);
        if (p.signedIn) row.setSignedIn(true);
        visits.save(row);
    }

    private String saltFor(LocalDate weekStart) {
        VisitSalt s = currentSalt;
        if (s != null && s.getWeekStart().equals(weekStart)) return s.getSalt();
        synchronized (this) {
            s = currentSalt;
            if (s != null && s.getWeekStart().equals(weekStart)) return s.getSalt();
            s = salts.findById(weekStart).orElse(null);
            if (s == null) {
                byte[] bytes = new byte[32];
                random.nextBytes(bytes);
                try {
                    s = salts.save(new VisitSalt(weekStart, HexFormat.of().formatHex(bytes)));
                } catch (DataIntegrityViolationException e) {
                    s = salts.findById(weekStart).orElseThrow();
                }
            }
            currentSalt = s;
            return s.getSalt();
        }
    }

    static String visitorCode(String salt, String address, String userAgent) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest((salt + "|" + address + "|" + userAgent).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String device(String ua) {
        String u = ua == null ? "" : ua;
        if (u.contains("iPad") || u.contains("Tablet") || (u.contains("Android") && !u.contains("Mobile"))) return "tablet";
        if (u.contains("Mobi") || u.contains("iPhone") || u.contains("Android")) return "phone";
        return "computer";
    }

    /** Where the visitor came from, as a short name ("google.com", "WhatsApp"), or null for none or this site. */
    String referrer(String header) {
        if (header == null || header.isBlank() || header.length() > 2048) return null;
        String h = header.strip();
        if (h.startsWith("android-app://")) {
            String app = h.substring("android-app://".length()).split("[/?#]", 2)[0].toLowerCase(Locale.ROOT);
            if (app.isEmpty() || !app.matches("[a-z0-9._]+")) return null;
            return APPS.getOrDefault(app, trim(app));
        }
        String host = host(h);
        if (host == null || ownHosts.contains(host) || SIGN_IN_HOSTS.contains(host)) return null;
        String bare = host.startsWith("www.") ? host.substring(4) : host;
        if (SITES.containsKey(host)) return SITES.get(host);
        if (SITES.containsKey(bare)) return SITES.get(bare);
        if (bare.matches("(.+\\.)?google\\.[a-z.]+")) return "Google";
        if (bare.matches("(.+\\.)?bing\\.com")) return "Bing";
        if (bare.matches("(.+\\.)?duckduckgo\\.com")) return "DuckDuckGo";
        if (bare.matches("(.+\\.)?yahoo\\.[a-z.]+")) return "Yahoo";
        return trim(bare);
    }

    private static String host(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            String host = URI.create(url.strip()).getHost();
            if (host == null || !host.matches("[A-Za-z0-9.-]+")) return null;
            return host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String trim(String s) {
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    private static boolean hasSessionCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return false;
        for (Cookie c : cookies) {
            if (AuthService.COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) return true;
        }
        return false;
    }

    private static final class Pending {
        final LocalDate day;
        final String code;
        final String device;
        int views;
        String referrer;
        boolean signedIn;

        Pending(LocalDate day, String code, String device) {
            this.day = day;
            this.code = code;
            this.device = device;
        }
    }
}
