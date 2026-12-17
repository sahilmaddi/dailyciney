package com.dailyciney.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A saved answer from a rate-limited web service (Streaming Availability), so restarting DailyCiney doesn't spend
 * the day's requests again. Keyed by what was asked, e.g. "sa:show:movie/550:in".
 */
@Entity
@Table(name = "api_cache")
public class ApiCacheEntry {

    @Id
    @Column(length = 250)
    private String cacheKey;

    // Long text: "text" on Postgres (a plain @Lob would become a Postgres large object), a long varchar on H2.
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false)
    private String body;

    @Column(nullable = false)
    private Instant fetchedAt;

    protected ApiCacheEntry() {
    }

    public ApiCacheEntry(String cacheKey, String body, Instant fetchedAt) {
        this.cacheKey = cacheKey;
        this.body = body;
        this.fetchedAt = fetchedAt;
    }

    public String getCacheKey() { return cacheKey; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public Instant getFetchedAt() { return fetchedAt; }
    public void setFetchedAt(Instant fetchedAt) { this.fetchedAt = fetchedAt; }
}
