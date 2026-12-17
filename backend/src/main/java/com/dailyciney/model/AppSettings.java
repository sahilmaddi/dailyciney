package com.dailyciney.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "app_settings")
public class AppSettings {

    @Id
    private Long id = 1L;

    @Column(length = 1000)
    private String tmdbBearerToken = "";

    @Column(length = 255)
    private String tmdbApiKey = "";

    /** Optional free OMDb key (omdbapi.com): adds Rotten Tomatoes and Metacritic scores for newer films. */
    @Column(length = 100)
    private String omdbApiKey = "";

    /** Optional Anthropic API key: Claude re-ranks streaming recommendations and explains each pick. */
    @Column(length = 300)
    private String anthropicApiKey = "";

    /**
     * Optional Streaming Availability key (Movie of the Night, via RapidAPI or their own site): links straight to a
     * title on each streaming service, and the "Leaving soon" list.
     */
    @Column(length = 300)
    private String streamingAvailabilityKey = "";

    private boolean autoDailySync = true;

    private int maxPagesPerWindow = 25;

    /** Last time a live sync (Wikipedia / Wikidata / TMDB) finished successfully. */
    private Instant lastLiveSyncAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTmdbBearerToken() { return tmdbBearerToken; }
    public void setTmdbBearerToken(String tmdbBearerToken) { this.tmdbBearerToken = tmdbBearerToken; }

    public String getTmdbApiKey() { return tmdbApiKey; }
    public void setTmdbApiKey(String tmdbApiKey) { this.tmdbApiKey = tmdbApiKey; }

    public String getAnthropicApiKey() { return anthropicApiKey == null ? "" : anthropicApiKey; }
    public void setAnthropicApiKey(String anthropicApiKey) { this.anthropicApiKey = anthropicApiKey; }
    public String getOmdbApiKey() { return omdbApiKey == null ? "" : omdbApiKey; }
    public void setOmdbApiKey(String omdbApiKey) { this.omdbApiKey = omdbApiKey; }

    public String getStreamingAvailabilityKey() { return streamingAvailabilityKey == null ? "" : streamingAvailabilityKey; }
    public void setStreamingAvailabilityKey(String key) { this.streamingAvailabilityKey = key; }

    public boolean isAutoDailySync() { return autoDailySync; }
    public void setAutoDailySync(boolean autoDailySync) { this.autoDailySync = autoDailySync; }

    public Instant getLastLiveSyncAt() { return lastLiveSyncAt; }
    public void setLastLiveSyncAt(Instant lastLiveSyncAt) { this.lastLiveSyncAt = lastLiveSyncAt; }

    public int getMaxPagesPerWindow() { return maxPagesPerWindow; }
    public void setMaxPagesPerWindow(int maxPagesPerWindow) { this.maxPagesPerWindow = maxPagesPerWindow; }
}
