package com.dailyciney.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** An alert for one member: a watchlisted film opens soon, was postponed or moved, or arrived on streaming. */
@Entity
@Table(name = "notifications",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_dedupe", columnNames = {"user_id", "dedupeKey"}),
        indexes = @Index(name = "idx_notification_user_time", columnList = "user_id, createdAt"))
public class Notification {

    /** What the alert is about. */
    public static final String OPENS_TOMORROW = "OPENS_TOMORROW";
    public static final String OPENS_TODAY = "OPENS_TODAY";
    public static final String POSTPONED = "POSTPONED";
    public static final String MOVED = "MOVED";
    public static final String BACK_ON = "BACK_ON";
    public static final String NOW_STREAMING = "NOW_STREAMING";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movie_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Movie movie;

    @Column(nullable = false, length = 24)
    private String type;

    @Column(nullable = false, length = 400)
    private String message;

    /** Stops the same alert from being sent twice. */
    @Column(nullable = false, length = 120)
    private String dedupeKey;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant readAt;

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public Movie getMovie() { return movie; }
    public void setMovie(Movie movie) { this.movie = movie; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getDedupeKey() { return dedupeKey; }
    public void setDedupeKey(String dedupeKey) { this.dedupeKey = dedupeKey; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getReadAt() { return readAt; }
    public void setReadAt(Instant readAt) { this.readAt = readAt; }
}
