package com.dailyciney.controller;

import com.dailyciney.auth.AdminAccess;
import com.dailyciney.auth.ApiException;
import com.dailyciney.auth.AuthUser;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.ResendMailer;
import com.dailyciney.service.VisitCounter;
import com.dailyciney.service.WeeklyVisitReport;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Visit counts for admins only. Nothing on the site uses these; they're for checking and for a test email. */
@RestController
@RequestMapping("/api/admin/visits")
public class VisitController {

    private final AdminAccess adminAccess;
    private final VisitCounter counter;
    private final WeeklyVisitReport report;
    private final ResendMailer mailer;

    public VisitController(AdminAccess adminAccess, VisitCounter counter, WeeklyVisitReport report, ResendMailer mailer) {
        this.adminAccess = adminAccess;
        this.counter = counter;
        this.report = report;
        this.mailer = mailer;
    }

    public record EmailStatus(boolean ready, boolean mailerOn, String sendsTo) {}

    public record SummaryDto(WeeklyVisitReport.Stats stats, EmailStatus email) {}

    public record TestDto(boolean sent, String to, String id) {}

    /** One week's counts; the week holding {@code week} (any day, yyyy-mm-dd), this week by default. */
    @GetMapping
    public SummaryDto summary(HttpServletRequest request, @AuthUser(required = false) AppUser user,
                              @RequestParam(required = false) String week) {
        adminAccess.require(request, user);
        counter.flush();
        LocalDate today = LocalDate.now(VisitCounter.INDIA);
        LocalDate day = today;
        if (week != null && !week.isBlank()) {
            try {
                day = LocalDate.parse(week.strip());
            } catch (DateTimeParseException e) {
                throw ApiException.badRequest("Give the week as a date, like 2026-12-14.");
            }
        }
        LocalDate start = VisitCounter.weekStart(day);
        LocalDate through = start.plusDays(6).isAfter(today) ? today : start.plusDays(6);
        return new SummaryDto(report.stats(start, through), emailStatus());
    }

    /** Emails this week's counts so far, marked as a test. */
    @PostMapping("/test-email")
    public TestDto testEmail(HttpServletRequest request, @AuthUser(required = false) AppUser user) {
        adminAccess.require(request, user);
        if (!report.ready()) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_NOT_SET_UP", report.recipient() == null
                    ? "There's no address to send to: set DAILYCINEY_REPORT_EMAIL in Render."
                    : "Email isn't set up: add RESEND_API_KEY in Render.");
        }
        counter.flush();
        try {
            return new TestDto(true, report.recipient(), report.sendTest());
        } catch (ResendMailer.MailRefused e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "EMAIL_REFUSED",
                    "Resend didn't send it (" + e.status() + "): " + e.getMessage());
        }
    }

    private EmailStatus emailStatus() {
        return new EmailStatus(report.ready(), mailer.enabled(), report.recipient());
    }
}
