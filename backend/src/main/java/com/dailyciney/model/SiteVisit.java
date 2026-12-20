package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.LocalDate;

/**
 * One visitor on one day (India time): how many times they opened the site, and on what kind of device.
 *
 * <p>A visitor is a scrambled code made from the browser's internet address and browser name, mixed with a secret
 * that changes every week (see {@link VisitSalt}) and is thrown away when the week ends. It tells visitors apart
 * within a week, but can't be turned back into an address or matched with another week. Rows are deleted after a
 * few weeks; only totals are ever shown.
 */
@Entity
@Table(name = "site_visits",
        uniqueConstraints = @UniqueConstraint(name = "uk_site_visits_day_visitor", columnNames = {"visit_day", "visitor_hash"}),
        indexes = @Index(name = "idx_site_visits_day", columnList = "visit_day"))
public class SiteVisit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "visit_day", nullable = false)
    private LocalDate visitDay;

    @Column(name = "visitor_hash", nullable = false, length = 32)
    private String visitorHash;

    /** How many times this visitor opened the site that day. */
    @Column(nullable = false)
    private int pageViews;

    /** "phone", "tablet" or "computer". */
    @Column(length = 8)
    private String device;

    /** The site or app that linked here on the first visit that day (e.g. "google.com", "WhatsApp"), if it said. */
    @Column(length = 80)
    private String referrer;

    /** Whether they were signed in on any visit that day. */
    @Column(nullable = false)
    private boolean signedIn;

    protected SiteVisit() {
    }

    public SiteVisit(LocalDate visitDay, String visitorHash, String device, String referrer, boolean signedIn) {
        this.visitDay = visitDay;
        this.visitorHash = visitorHash;
        this.device = device;
        this.referrer = referrer;
        this.signedIn = signedIn;
    }

    public Long getId() { return id; }
    public LocalDate getVisitDay() { return visitDay; }
    public String getVisitorHash() { return visitorHash; }
    public int getPageViews() { return pageViews; }
    public void addPageViews(int n) { this.pageViews += n; }
    public String getDevice() { return device; }
    public String getReferrer() { return referrer; }
    public void setReferrer(String referrer) { this.referrer = referrer; }
    public boolean isSignedIn() { return signedIn; }
    public void setSignedIn(boolean signedIn) { this.signedIn = signedIn; }
}
