package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.LocalDate;

/**
 * The secret mixed into visitor codes for one week (Monday to Sunday, India time). It's kept only while that week
 * runs, so codes from a finished week can never be recomputed or matched to anyone.
 */
@Entity
@Table(name = "visit_salts")
public class VisitSalt {

    @Id
    @Column(name = "week_start")
    private LocalDate weekStart;

    @Column(nullable = false, length = 64)
    private String salt;

    protected VisitSalt() {
    }

    public VisitSalt(LocalDate weekStart, String salt) {
        this.weekStart = weekStart;
        this.salt = salt;
    }

    public LocalDate getWeekStart() { return weekStart; }
    public String getSalt() { return salt; }
}
