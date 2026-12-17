package com.dailyciney.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import java.time.Instant;

/** One member's current relationship with one film: watched, liked, rating, watchlist. */
@Entity
@Table(name = "user_films",
        uniqueConstraints = @UniqueConstraint(name = "uq_user_film", columnNames = {"user_id", "movie_id"}),
        indexes = {
                @Index(name = "idx_uf_movie", columnList = "movie_id"),
                @Index(name = "idx_uf_user", columnList = "user_id")
        })
public class UserFilm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Movie movie;

    private boolean watched;
    private boolean liked;
    private boolean watchlisted;

    /** Half-stars: 1 = ½ star ... 10 = 5 stars. Null = not rated. */
    private Integer rating;

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    /** When the film was added to the watchlist (for ordering). */
    private Instant watchlistedAt;

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public Movie getMovie() { return movie; }
    public void setMovie(Movie movie) { this.movie = movie; }
    public boolean isWatched() { return watched; }
    public void setWatched(boolean watched) { this.watched = watched; }
    public boolean isLiked() { return liked; }
    public void setLiked(boolean liked) { this.liked = liked; }
    public boolean isWatchlisted() { return watchlisted; }
    public void setWatchlisted(boolean watchlisted) { this.watchlisted = watchlisted; }
    public Integer getRating() { return rating; }
    public void setRating(Integer rating) { this.rating = rating; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getWatchlistedAt() { return watchlistedAt; }
    public void setWatchlistedAt(Instant watchlistedAt) { this.watchlistedAt = watchlistedAt; }
}
