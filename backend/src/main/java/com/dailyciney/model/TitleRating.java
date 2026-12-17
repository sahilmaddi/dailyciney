package com.dailyciney.model;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * The Rotten Tomatoes score of any film or series by IMDb id, for titles that aren't in the DailyCiney catalogue
 * (streaming lists). A row with no score records that none was found, so it isn't looked up again too soon.
 */
@Entity
@Table(name = "title_ratings")
public class TitleRating {

    @Id
    @Column(length = 16)
    private String imdbId;

    private Integer rtScore;

    /** WIKIDATA, OMDB or CATALOGUE. */
    @Column(length = 16)
    private String source;

    @Column(nullable = false)
    private Instant checkedAt;

    protected TitleRating() {
    }

    public TitleRating(String imdbId) {
        this.imdbId = imdbId;
        this.checkedAt = Instant.now();
    }

    public String getImdbId() { return imdbId; }
    public Integer getRtScore() { return rtScore; }
    public void setRtScore(Integer rtScore) { this.rtScore = rtScore; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Instant getCheckedAt() { return checkedAt; }
    public void setCheckedAt(Instant checkedAt) { this.checkedAt = checkedAt; }
}
