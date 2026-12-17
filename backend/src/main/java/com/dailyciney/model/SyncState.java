package com.dailyciney.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "sync_state")
public class SyncState {

    @Id
    private Long id = 1L;

    @Column(nullable = false, length = 32)
    private String status = "IDLE";

    @Column(length = 64)
    private String provider = "GLOBAL_CATALOG";

    private int pagesFetched;
    private int totalPages;
    private int moviesSynced;
    private int countriesDiscovered;
    private Instant startedAt;
    private Instant finishedAt;

    @Column(length = 1000)
    private String message = "Ready";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public int getPagesFetched() { return pagesFetched; }
    public void setPagesFetched(int pagesFetched) { this.pagesFetched = pagesFetched; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }

    public int getMoviesSynced() { return moviesSynced; }
    public void setMoviesSynced(int moviesSynced) { this.moviesSynced = moviesSynced; }

    public int getCountriesDiscovered() { return countriesDiscovered; }
    public void setCountriesDiscovered(int countriesDiscovered) { this.countriesDiscovered = countriesDiscovered; }

    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
}
