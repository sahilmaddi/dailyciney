package com.dailyciney.model;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One change to a film's catalogue data, by a member or by the sync: added, marked postponed, moved, and so on.
 * Kept as plain ids and text so the record survives the film being removed.
 */
@Entity
@Table(name = "film_changes", indexes = {
        @Index(name = "idx_change_movie_time", columnList = "movieId, createdAt"),
        @Index(name = "idx_change_time", columnList = "createdAt")
})
public class FilmChange {

    public static final String ADDED = "ADDED";
    public static final String REMOVED = "REMOVED";
    public static final String POSTPONED = "POSTPONED";
    public static final String UNPOSTPONED = "UNPOSTPONED";
    public static final String MOVED = "MOVED";
    public static final String BACK_ON = "BACK_ON";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long movieId;

    @Column(nullable = false, length = 480)
    private String movieTitle;

    /** Username of the member, or "sync". */
    @Column(nullable = false, length = 40)
    private String actor;

    @Column(nullable = false, length = 24)
    private String action;

    @Column(length = 300)
    private String detail;

    /** The date the film was due before the change, where that matters (postponed, moved). */
    private LocalDate previousDate;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant undoneAt;

    @Column(length = 40)
    private String undoneBy;

    public Long getId() { return id; }
    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }
    public String getMovieTitle() { return movieTitle; }
    public void setMovieTitle(String movieTitle) { this.movieTitle = movieTitle; }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public LocalDate getPreviousDate() { return previousDate; }
    public void setPreviousDate(LocalDate previousDate) { this.previousDate = previousDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUndoneAt() { return undoneAt; }
    public void setUndoneAt(Instant undoneAt) { this.undoneAt = undoneAt; }
    public String getUndoneBy() { return undoneBy; }
    public void setUndoneBy(String undoneBy) { this.undoneBy = undoneBy; }
}
