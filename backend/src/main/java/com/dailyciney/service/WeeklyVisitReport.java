package com.dailyciney.service;

import com.dailyciney.model.VisitReportSent;
import com.dailyciney.repository.AppUserRepository;
import com.dailyciney.repository.SiteVisitRepository;
import com.dailyciney.repository.VisitReportSentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.dailyciney.service.VisitCounter.INDIA;
import static com.dailyciney.service.VisitCounter.weekStart;

/**
 * Emails last week's visit counts every Monday at 9 AM (India time), through Resend. If the site was asleep or
 * Resend failed then, it tries again every half hour that week. Goes to DAILYCINEY_REPORT_EMAIL, or else to the
 * first email address in DAILYCINEY_ADMINS.
 */
@Component
public class WeeklyVisitReport {

    private static final Logger log = LoggerFactory.getLogger(WeeklyVisitReport.class);
    private static final int MAX_TRIES_PER_WEEK = 6;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("d", Locale.ENGLISH);
    private static final DateTimeFormatter D_MMM = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    public record DayCount(LocalDate day, long visitors, long pageViews) {}

    public record Source(String name, long visitors) {}

    /** One week's counts, Monday to {@code through}. */
    public record Stats(LocalDate weekStart, LocalDate through, boolean finished, long visitors, long pageViews,
                        Long previousVisitors, Long previousPageViews, List<DayCount> days, long newMembers,
                        long members, long signedInVisitors, Map<String, Long> devices, List<Source> sources,
                        LocalDate countingSince) {}

    public record Email(String subject, String html, String text) {}

    private final SiteVisitRepository visits;
    private final VisitReportSentRepository sent;
    private final AppUserRepository users;
    private final ResendMailer mailer;
    private final String recipient;
    private final String siteUrl;
    private final Map<LocalDate, Integer> tries = new ConcurrentHashMap<>();

    public WeeklyVisitReport(SiteVisitRepository visits, VisitReportSentRepository sent, AppUserRepository users,
                             ResendMailer mailer,
                             @Value("${dailyciney.visits.report-email:}") String reportEmail,
                             @Value("${dailyciney.admins:}") String admins,
                             @Value("${dailyciney.auth.public-url:}") String publicUrl) {
        this.visits = visits;
        this.sent = sent;
        this.users = users;
        this.mailer = mailer;
        this.recipient = chooseRecipient(reportEmail, admins);
        this.siteUrl = publicUrl == null || publicUrl.isBlank() ? "https://dailyciney.dpdns.org" : publicUrl.replaceAll("/+$", "");
    }

    static String chooseRecipient(String reportEmail, String admins) {
        if (reportEmail != null && reportEmail.contains("@")) return reportEmail.strip();
        if (admins == null) return null;
        return Arrays.stream(admins.split(",")).map(String::strip)
                .filter(a -> a.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")).findFirst().orElse(null);
    }

    public String recipient() { return recipient; }

    public boolean ready() { return mailer.enabled() && recipient != null; }

    /** Sends last week's email once it's Monday 9 AM or later, if it hasn't gone yet. */
    @Scheduled(cron = "${dailyciney.visits.report-check-cron:0 5/30 * * * *}", zone = "Asia/Kolkata")
    public void sendIfDue() {
        if (!ready()) return;
        ZonedDateTime now = ZonedDateTime.now(INDIA);
        LocalDate thisWeek = weekStart(now.toLocalDate());
        if (now.toLocalDateTime().isBefore(thisWeek.atTime(9, 0))) return;
        LocalDate lastWeek = thisWeek.minusWeeks(1);
        if (sent.existsById(lastWeek)) return;
        LocalDate first = visits.firstDay();
        if (first == null || first.isAfter(lastWeek.plusDays(6))) return; // counting hadn't started yet
        int tried = tries.merge(lastWeek, 1, Integer::sum);
        if (tried > MAX_TRIES_PER_WEEK) return;
        try {
            Email email = email(stats(lastWeek, lastWeek.plusDays(6)), false);
            String id = mailer.send(recipient, email.subject(), email.html(), email.text());
            sent.save(new VisitReportSent(lastWeek));
            log.info("Weekly visit email for the week of {} sent (Resend id {})", lastWeek, id);
        } catch (ResendMailer.MailRefused e) {
            log.warn("Weekly visit email not sent (Resend said {}: {}). Try {} of {}.", e.status(), e.getMessage(), tried, MAX_TRIES_PER_WEEK);
        } catch (RuntimeException e) {
            log.warn("Weekly visit email not sent: {}. Try {} of {}.", e.toString(), tried, MAX_TRIES_PER_WEEK);
        }
    }

    /** Sends this week's counts so far, marked as a test. Returns Resend's ID for the email. */
    public String sendTest() {
        LocalDate today = LocalDate.now(INDIA);
        Email email = email(stats(weekStart(today), today), true);
        return mailer.send(recipient, email.subject(), email.html(), email.text());
    }

    public Stats stats(LocalDate weekStart, LocalDate through) {
        LocalDate end = weekStart.plusDays(6);
        if (through.isAfter(end)) through = end;
        LocalDate today = LocalDate.now(INDIA);
        boolean finished = today.isAfter(end);

        Map<LocalDate, long[]> byDay = new HashMap<>();
        for (Object[] r : visits.perDay(weekStart, through)) {
            byDay.put((LocalDate) r[0], new long[]{((Number) r[1]).longValue(), ((Number) r[2]).longValue()});
        }
        List<DayCount> days = new ArrayList<>();
        for (LocalDate d = weekStart; !d.isAfter(through); d = d.plusDays(1)) {
            long[] c = byDay.getOrDefault(d, new long[]{0, 0});
            days.add(new DayCount(d, c[0], c[1]));
        }

        LocalDate countingSince = visits.firstDay();
        LocalDate previousStart = weekStart.minusWeeks(1);
        boolean previousCounted = countingSince != null && !countingSince.isAfter(previousStart);
        Long previousVisitors = previousCounted ? visits.visitors(previousStart, previousStart.plusDays(6)) : null;
        Long previousPageViews = previousCounted ? visits.pageViews(previousStart, previousStart.plusDays(6)) : null;

        Map<String, Long> devices = new HashMap<>();
        for (Object[] r : visits.devices(weekStart, through)) {
            devices.put(r[0] == null ? "computer" : (String) r[0], ((Number) r[1]).longValue());
        }
        List<Source> sources = new ArrayList<>();
        for (Object[] r : visits.referrers(weekStart, through, PageRequest.of(0, 5))) {
            sources.add(new Source((String) r[0], ((Number) r[1]).longValue()));
        }

        Instant from = weekStart.atStartOfDay(INDIA).toInstant();
        Instant to = through.plusDays(1).atStartOfDay(INDIA).toInstant();
        return new Stats(weekStart, through, finished, visits.visitors(weekStart, through),
                visits.pageViews(weekStart, through), previousVisitors, previousPageViews, days,
                users.countJoined(from, to), users.count(), visits.signedInVisitors(weekStart, through), devices,
                sources, countingSince);
    }

    public Email email(Stats s, boolean test) {
        String range = range(s.weekStart(), s.through());
        String when = s.finished() ? "last week" : "this week so far";
        String subject = (test ? "Test: " : "") + "DailyCiney " + when + ": " + plural(s.visitors(), "visitor")
                + " (" + range + ")";

        String change = change(s.visitors(), s.previousVisitors());
        String partial = s.countingSince() != null && s.countingSince().isAfter(s.weekStart())
                ? "Counting started on " + s.countingSince().format(DAY) + ", so this week is only partly counted."
                : null;
        long devicesTotal = s.devices().values().stream().mapToLong(Long::longValue).sum();
        String deviceLine = devicesTotal == 0 ? "No visits yet." : String.join(", ",
                deviceShare("Phones", s.devices().getOrDefault("phone", 0L), devicesTotal),
                deviceShare("computers", s.devices().getOrDefault("computer", 0L), devicesTotal),
                deviceShare("tablets", s.devices().getOrDefault("tablet", 0L), devicesTotal));
        String footnote = "A visitor is one browser on one device, so someone on both a phone and a laptop counts twice. "
                + "Your own visits are included: " + plural(s.signedInVisitors(), "visitor") + " this week "
                + (s.signedInVisitors() == 1 ? "was" : "were") + " signed in.";

        // Plain text
        StringBuilder t = new StringBuilder();
        t.append("DailyCiney, ").append(when).append(" (").append(range).append(")\n\n");
        t.append("Visitors: ").append(s.visitors()).append(change == null ? "" : " (" + change + ")").append('\n');
        t.append("Page loads: ").append(s.pageViews()).append('\n');
        t.append("New members: ").append(s.newMembers()).append(" (").append(s.members()).append(" in all)\n\n");
        for (DayCount d : s.days()) {
            t.append(d.day().format(DAY)).append(": ").append(plural(d.visitors(), "visitor")).append(", ")
                    .append(plural(d.pageViews(), "page load")).append('\n');
        }
        t.append('\n').append(deviceLine).append('\n');
        t.append(sourcesText(s)).append('\n');
        if (partial != null) t.append('\n').append(partial).append('\n');
        t.append('\n').append(footnote).append('\n');
        t.append('\n').append(siteUrl).append('\n');
        t.append("\nSent every Monday at 9 AM by DailyCiney. To stop these emails, remove RESEND_API_KEY in Render.\n");

        // HTML
        long maxDay = s.days().stream().mapToLong(DayCount::visitors).max().orElse(0);
        StringBuilder rows = new StringBuilder();
        for (DayCount d : s.days()) {
            int width = maxDay == 0 ? 0 : (int) Math.max(d.visitors() > 0 ? 4 : 0, Math.round(90.0 * d.visitors() / maxDay));
            rows.append("<tr>")
                    .append(td(esc(d.day().format(DAY)), "left"))
                    .append(td(String.valueOf(d.visitors()), "right"))
                    .append(td(String.valueOf(d.pageViews()), "right"))
                    .append("<td style=\"padding:6px 0 6px 4px;width:90px\">")
                    .append(width == 0 ? "" : "<div style=\"background:#e0a526;height:10px;border-radius:5px;width:" + width + "px\"></div>")
                    .append("</td></tr>");
        }
        StringBuilder h = new StringBuilder();
        h.append("<!doctype html><html><body style=\"margin:0;background:#f3f4f4;font-family:Segoe UI,Roboto,Helvetica,Arial,sans-serif;color:#1d2a2c\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\" style=\"padding:24px 12px\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:560px;background:#ffffff;border-radius:12px;overflow:hidden\">")
                .append("<tr><td style=\"background:#05171a;color:#ffffff;padding:20px 24px\">")
                .append("<div style=\"font-size:20px;font-weight:700\">DailyCiney</div>")
                .append("<div style=\"font-size:14px;color:#b9c7c9;margin-top:4px\">")
                .append(test ? "Test email: " : "").append(esc(capitalise(when))).append(", ").append(esc(range)).append("</div></td></tr>")
                .append("<tr><td style=\"padding:20px 24px 4px\"><table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr>")
                .append(bigNumber(s.visitors(), "Visitors", change))
                .append(bigNumber(s.pageViews(), "Page loads", null))
                .append(bigNumber(s.newMembers(), "New members", s.members() + " in all"))
                .append("</tr></table></td></tr>")
                .append("<tr><td style=\"padding:12px 24px\"><table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"font-size:14px;border-collapse:collapse\">")
                .append("<tr style=\"color:#5b6b6d;font-size:12px\">").append(td("Day", "left")).append(td("Visitors", "right"))
                .append(td("Page loads", "right")).append("<td></td></tr>")
                .append(rows).append("</table></td></tr>")
                .append("<tr><td style=\"padding:4px 24px;font-size:14px;line-height:1.5\">")
                .append("<p style=\"margin:8px 0\">").append(esc(deviceLine)).append("</p>")
                .append("<p style=\"margin:8px 0\">").append(sourcesHtml(s)).append("</p>");
        if (partial != null) h.append("<p style=\"margin:8px 0;color:#8a5a00\">").append(esc(partial)).append("</p>");
        h.append("<p style=\"margin:16px 0 8px\"><a href=\"").append(esc(siteUrl))
                .append("\" style=\"display:inline-block;background:#e0a526;color:#05171a;text-decoration:none;font-weight:600;padding:9px 16px;border-radius:8px\">Open DailyCiney</a></p>")
                .append("</td></tr>")
                .append("<tr><td style=\"padding:12px 24px 20px;font-size:12px;line-height:1.5;color:#5b6b6d\">")
                .append(esc(footnote)).append("<br><br>Sent every Monday at 9 AM by DailyCiney. To stop these emails, remove RESEND_API_KEY in Render.")
                .append("</td></tr></table></td></tr></table></body></html>");
        return new Email(subject, h.toString(), t.toString());
    }

    private static String change(long now, Long before) {
        if (before == null) return null;
        if (before == 0) return now == 0 ? "same as the week before" : "none the week before";
        long pct = Math.round(100.0 * (now - before) / before);
        if (pct == 0) return "same as the week before (" + before + ")";
        return (pct > 0 ? "up " : "down ") + Math.abs(pct) + "% from " + before;
    }

    private static String deviceShare(String label, long n, long total) {
        return label + " " + Math.round(100.0 * n / total) + "%";
    }

    private static String sourcesText(Stats s) {
        if (s.sources().isEmpty()) {
            return "Where they came from: nobody arrived from a link that said where it was (people typed the address, "
                    + "or tapped a link in an app that doesn't say).";
        }
        List<String> parts = new ArrayList<>();
        for (Source src : s.sources()) parts.add(src.name() + " " + src.visitors());
        return "Where they came from: " + String.join(", ", parts)
                + ". Everyone else typed the address or tapped a link in an app that doesn't say.";
    }

    private static String sourcesHtml(Stats s) {
        if (s.sources().isEmpty()) return esc(sourcesText(s));
        List<String> parts = new ArrayList<>();
        for (Source src : s.sources()) parts.add("<b>" + esc(src.name()) + "</b> " + src.visitors());
        return "Where they came from: " + String.join(", ", parts)
                + ". Everyone else typed the address or tapped a link in an app that doesn't say.";
    }

    private static String bigNumber(long n, String label, String note) {
        return "<td valign=\"top\" style=\"padding:0 8px 8px 0\"><div style=\"font-size:28px;font-weight:700;color:#05171a\">" + n
                + "</div><div style=\"font-size:13px;color:#5b6b6d\">" + esc(label) + "</div>"
                + (note == null ? "" : "<div style=\"font-size:12px;color:#5b6b6d\">" + esc(note) + "</div>") + "</td>";
    }

    private static String td(String content, String align) {
        return "<td style=\"padding:6px 12px 6px 0;white-space:nowrap;text-align:" + align + "\">" + content + "</td>";
    }

    static String range(LocalDate from, LocalDate to) {
        if (from.equals(to)) return from.format(D_MMM);
        if (from.getMonth() == to.getMonth()) return from.format(D) + "–" + to.format(D_MMM);
        return from.format(D_MMM) + " – " + to.format(D_MMM);
    }

    private static String plural(long n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
