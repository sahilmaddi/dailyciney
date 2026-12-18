package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.Instant;

/** A member account. Usernames are stored lowercase and are unique. */
@Entity
@Table(name = "app_users", indexes = @Index(name = "idx_users_username", columnList = "username", unique = true))
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String username;

    @Column(nullable = false, length = 40)
    private String displayName;

    /** "pbkdf2$iterations$saltBase64$hashBase64", or "none" for accounts that only sign in with Google/GitHub/Discord. */
    @Column(nullable = false, length = 200)
    private String passwordHash;

    /** Profile photo from a connected sign-in provider (https only). Null shows the initial instead. */
    @Column(length = 500)
    private String avatarUrl;

    @Column(length = 500)
    private String bio;

    /** Up to four film ids shown on the profile, comma separated, in order. */
    @Column(length = 100)
    private String favoriteMovieIds;

    /** Two-letter country the member browses and streams from, e.g. "IN". */
    @Column(length = 2)
    private String region;

    /** TMDB watch-provider ids of the streaming services the member uses, comma separated. */
    @Column(length = 300)
    private String streamingProviders;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    /** Secret part of the member's calendar feed link; null until they ask for a link. */
    @Column(unique = true, length = 48)
    private String calendarToken;

    /** Can change Data sources (keys, syncs) from any device. The computer DailyCiney runs on always can. */
    @Column(name = "site_admin")
    private Boolean siteAdmin;

    /** Mobile number used to sign in with a texted code, in international form (+919876543210). */
    @Column(unique = true, length = 16)
    private String phone;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public boolean hasPassword() { return passwordHash != null && passwordHash.startsWith("pbkdf2$"); }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getStreamingProviders() { return streamingProviders; }
    public void setStreamingProviders(String streamingProviders) { this.streamingProviders = streamingProviders; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public String getFavoriteMovieIds() { return favoriteMovieIds; }
    public void setFavoriteMovieIds(String favoriteMovieIds) { this.favoriteMovieIds = favoriteMovieIds; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public boolean isSiteAdmin() { return Boolean.TRUE.equals(siteAdmin); }
    public void setSiteAdmin(boolean siteAdmin) { this.siteAdmin = siteAdmin; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getCalendarToken() { return calendarToken; }
    public void setCalendarToken(String calendarToken) { this.calendarToken = calendarToken; }
}
