package com.dailyciney.service;

import com.dailyciney.auth.ApiException;
import com.dailyciney.dto.SocialDtos.CalendarLinkDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.model.Movie;
import com.dailyciney.model.UserFilm;
import com.dailyciney.repository.AppUserRepository;
import com.dailyciney.repository.UserFilmRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;

/**
 * A member's watchlist as a calendar (iCalendar): one all-day event per film on the day it opens in their
 * region. Download it once, or subscribe to the feed link so Google Calendar keeps it up to date.
 */
@Service
public class CalendarService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserFilmRepository userFilms;
    private final AppUserRepository users;
    private final TransactionTemplate tx;
    private final String publicUrl;

    public CalendarService(UserFilmRepository userFilms, AppUserRepository users, TransactionTemplate tx,
                           @Value("${dailyciney.auth.public-url:http://localhost:5173}") String publicUrl) {
        this.userFilms = userFilms;
        this.users = users;
        this.tx = tx;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    public String watchlistIcs(AppUser user) {
        return tx.execute(s -> build(users.findById(user.getId()).orElse(user)));
    }

    /** The feed for a calendar link; 404 for an unknown or revoked link. */
    public String feed(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{20,48}")) throw notFound();
        return tx.execute(s -> build(users.findByCalendarToken(token).orElseThrow(CalendarService::notFound)));
    }

    /** The member's links. {@code reset} replaces the feed link, so an old shared link stops working. */
    public CalendarLinkDto link(AppUser user, boolean reset) {
        return tx.execute(s -> {
            AppUser u = users.findById(user.getId()).orElseThrow();
            if (u.getCalendarToken() == null || reset) {
                byte[] bytes = new byte[24];
                RANDOM.nextBytes(bytes);
                u.setCalendarToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
            }
            return new CalendarLinkDto(publicUrl + "/api/calendar/" + u.getCalendarToken() + ".ics",
                    "/api/me/calendar.ics", reachableFromInternet(publicUrl), publicUrl);
        });
    }

    private String build(AppUser user) {
        LocalDate today = LocalDate.now();
        List<String> lines = new ArrayList<>(List.of(
                "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//DailyCiney//Watchlist//EN", "CALSCALE:GREGORIAN",
                "METHOD:PUBLISH", "X-WR-CALNAME:DailyCiney watchlist",
                "X-WR-CALDESC:Opening days of the films on " + escape(user.getDisplayName()) + "'s DailyCiney watchlist",
                "REFRESH-INTERVAL;VALUE=DURATION:PT6H", "X-PUBLISHED-TTL:PT6H"));
        String stamp = STAMP.format(ZonedDateTime.now(ZoneOffset.UTC));
        List<UserFilm> waiting = new ArrayList<>(userFilms.findWaitingByUser(user.getId()));
        waiting.sort(Comparator.comparing(uf -> uf.getMovie().getTitle()));
        for (UserFilm uf : waiting) {
            Movie m = uf.getMovie();
            if (m.isPostponed()) continue;  // no date to put in a calendar
            LocalReleaseDate local = LocalReleaseDate.of(m, user.getRegion());
            if (local == null || local.date().isBefore(today.minusDays(30))) continue;
            String where = local.wherePhrase();
            String summary = local.local() || local.countryCode() == null
                    ? m.getTitle() + " opens" + where
                    : m.getTitle() + " opens" + where + " (no date for your region yet)";
            StringBuilder desc = new StringBuilder();
            if (m.getDirector() != null && !m.getDirector().isBlank()) desc.append("Directed by ").append(m.getDirector()).append("\n");
            if (m.getOriginalLanguageName() != null) desc.append(m.getOriginalLanguageName()).append("\n");
            desc.append(publicUrl).append("/#film/").append(m.getId());
            lines.add("BEGIN:VEVENT");
            lines.add("UID:movie-" + m.getId() + "@dailyciney");
            lines.add("DTSTAMP:" + stamp);
            lines.add("DTSTART;VALUE=DATE:" + DAY.format(local.date()));
            lines.add("DTEND;VALUE=DATE:" + DAY.format(local.date().plusDays(1)));
            lines.add("SUMMARY:" + escape(summary));
            lines.add("DESCRIPTION:" + escape(desc.toString()));
            lines.add("URL:" + publicUrl + "/#film/" + m.getId());
            lines.add("TRANSP:TRANSPARENT");
            lines.add("END:VEVENT");
        }
        lines.add("END:VCALENDAR");
        StringBuilder out = new StringBuilder();
        for (String line : lines) out.append(fold(line)).append("\r\n");
        return out.toString();
    }

    /** Text values escape backslash, semicolon, comma and newlines (RFC 5545 3.3.11). */
    static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "");
    }

    /** Lines longer than 75 bytes continue on the next line after a space (RFC 5545 3.1). */
    static String fold(String line) {
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) return line;
        StringBuilder out = new StringBuilder();
        int used = 0;
        int limit = 75;
        for (int i = 0; i < line.length(); ) {
            int cp = line.codePointAt(i);
            int len = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (used + len > limit) {
                out.append("\r\n ");
                used = 1;
                limit = 75;
            }
            out.appendCodePoint(cp);
            used += len;
            i += Character.charCount(cp);
        }
        return out.toString();
    }

    /** False for this computer and home-network addresses, which Google's servers can't reach. */
    static boolean reachableFromInternet(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) return false;
            host = host.toLowerCase();
            if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")
                    || host.equals("::1") || host.equals("[::1]") || host.equals("0.0.0.0")) return false;
            if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return false;
            if (host.matches("172\\.(1[6-9]|2\\d|3[01])\\..*")) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This calendar link doesn't work any more.");
    }
}
