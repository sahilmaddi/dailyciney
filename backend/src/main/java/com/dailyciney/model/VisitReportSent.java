package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/** Notes that the visit email for a week (Monday, India time) went out, so it's sent only once. */
@Entity
@Table(name = "visit_reports_sent")
public class VisitReportSent {

    @Id
    @Column(name = "week_start")
    private LocalDate weekStart;

    @Column(nullable = false)
    private Instant sentAt = Instant.now();

    protected VisitReportSent() {
    }

    public VisitReportSent(LocalDate weekStart) {
        this.weekStart = weekStart;
    }

    public LocalDate getWeekStart() { return weekStart; }
    public Instant getSentAt() { return sentAt; }
}
