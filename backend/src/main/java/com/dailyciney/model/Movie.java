package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "movies", indexes = {
        @Index(name = "idx_movies_bucket", columnList = "releaseBucket"),
        @Index(name = "idx_movies_primary_date", columnList = "primaryReleaseDate"),
        @Index(name = "idx_movies_lang", columnList = "originalLanguage")
})
public class Movie {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private Long tmdbId;

    @Column(unique = true, length = 64)
    private String wikidataId;

    @Column(length = 500)
    private String wikipediaTitle;

    @Column(length = 32)
    private String imdbId;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(length = 500)
    private String originalTitle;

    @Column(length = 4000)
    private String overview;

    @Column(length = 16)
    private String originalLanguage;

    @Column(length = 100)
    private String originalLanguageName;

    @Column(length = 255)
    private String originCountries;

    @Column(length = 500)
    private String genres;

    private Integer runtimeMinutes;

    @Column(length = 1000)
    private String posterUrl;

    @Column(length = 1000)
    private String backdropUrl;

    private LocalDate primaryReleaseDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReleaseBucket releaseBucket = ReleaseBucket.IN_THEATRES;

    private Double popularity = 0.0;

    private Double voteAverage = 0.0;

    private Integer voteCount = 0;

    @Column(length = 500)
    private String director;

    @Column(length = 1000)
    private String castSummary;

    @Column(nullable = false, length = 50)
    private String source = "GLOBAL_CATALOG";

    private Instant lastSyncedAt;

    /** When a poster lookup was last attempted, so films without a findable poster aren't retried on every sync. */
    private Instant posterLookupAt;

    // --- Ratings from other sites (null = not known yet) ------------------------------------------
    /** IMDb user rating out of 10, from IMDb's daily ratings file (or Wikidata/OMDb as a fallback). */
    private Double imdbRating;
    private Integer imdbVotes;
    /** Rotten Tomatoes Tomatometer, 0-100. */
    private Integer rtScore;
    /** Metacritic Metascore, 0-100. */
    private Integer metascore;
    /** Page ids on other sites, used for links: "m/inception", "movie/inception", "inception". */
    @Column(length = 200)
    private String rtId;
    @Column(length = 200)
    private String metacriticId;
    @Column(length = 200)
    private String letterboxdId;
    /** TMDB id found for films that didn't come from TMDB (tmdbId is reserved for TMDB-synced films). */
    @Column(length = 32)
    private String tmdbRef;
    /** When the per-film searches (IMDb id, TMDB, OMDb by title) last ran, so they aren't repeated every sync. */
    private Instant ratingsLookupAt;
    /** When OMDb was last asked about this film (OMDb's free tier allows 1,000 requests a day). */
    private Instant omdbCheckedAt;
    /** When any rating last changed. */
    private Instant ratingsUpdatedAt;

    /**
     * Null while the film keeps its date. POSTPONED: no longer opening on its date and no new date yet (its
     * dates are kept but it leaves the calendar). RESCHEDULED: moved to a new date. See {@link ReleaseStatus}.
     */
    @Column(length = 16)
    private String releaseStatus;
    /** The date the film was due to open before it was postponed or moved. */
    private LocalDate previousReleaseDate;
    /** Why, when the sync set the status (e.g. the film left Wikipedia's list). */
    @Column(length = 300)
    private String releaseStatusNote;
    /** Username of the member who marked it postponed, or "sync". */
    @Column(length = 40)
    private String releaseStatusBy;
    private Instant releaseStatusAt;

    /** When TMDB was last asked for this film's dates in other countries. */
    private Instant localDatesCheckedAt;
    /** YouTube id of the trailer ("" when TMDB had none), and when that was looked up. */
    @Column(length = 40)
    private String trailerKey;
    private Instant trailerCheckedAt;

    @OneToMany(mappedBy = "movie", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("releaseDate ASC, countryName ASC")
    private List<CountryRelease> countryReleases = new ArrayList<>();

    public void addCountryRelease(CountryRelease release) {
        release.setMovie(this);
        this.countryReleases.add(release);
    }

    public void clearCountryReleases() {
        for (CountryRelease cr : this.countryReleases) {
            cr.setMovie(null);
        }
        this.countryReleases.clear();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public String getWikidataId() { return wikidataId; }
    public void setWikidataId(String wikidataId) { this.wikidataId = wikidataId; }

    public String getWikipediaTitle() { return wikipediaTitle; }
    public void setWikipediaTitle(String wikipediaTitle) { this.wikipediaTitle = wikipediaTitle; }

    public String getImdbId() { return imdbId; }
    public void setImdbId(String imdbId) { this.imdbId = imdbId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getOriginalTitle() { return originalTitle; }
    public void setOriginalTitle(String originalTitle) { this.originalTitle = originalTitle; }

    public String getOverview() { return overview; }
    public void setOverview(String overview) { this.overview = overview; }

    public String getOriginalLanguage() { return originalLanguage; }
    public void setOriginalLanguage(String originalLanguage) { this.originalLanguage = originalLanguage; }

    public String getOriginalLanguageName() { return originalLanguageName; }
    public void setOriginalLanguageName(String originalLanguageName) { this.originalLanguageName = originalLanguageName; }

    public String getOriginCountries() { return originCountries; }
    public void setOriginCountries(String originCountries) { this.originCountries = originCountries; }

    public String getGenres() { return genres; }
    public void setGenres(String genres) { this.genres = genres; }

    public Integer getRuntimeMinutes() { return runtimeMinutes; }
    public void setRuntimeMinutes(Integer runtimeMinutes) { this.runtimeMinutes = runtimeMinutes; }

    public String getPosterUrl() { return posterUrl; }
    public void setPosterUrl(String posterUrl) { this.posterUrl = posterUrl; }

    public String getBackdropUrl() { return backdropUrl; }
    public void setBackdropUrl(String backdropUrl) { this.backdropUrl = backdropUrl; }

    public LocalDate getPrimaryReleaseDate() { return primaryReleaseDate; }
    public void setPrimaryReleaseDate(LocalDate primaryReleaseDate) { this.primaryReleaseDate = primaryReleaseDate; }

    public ReleaseBucket getReleaseBucket() { return releaseBucket; }
    public void setReleaseBucket(ReleaseBucket releaseBucket) { this.releaseBucket = releaseBucket; }

    public Double getPopularity() { return popularity; }
    public void setPopularity(Double popularity) { this.popularity = popularity; }

    public Double getVoteAverage() { return voteAverage; }
    public void setVoteAverage(Double voteAverage) { this.voteAverage = voteAverage; }

    public Integer getVoteCount() { return voteCount; }
    public void setVoteCount(Integer voteCount) { this.voteCount = voteCount; }

    public String getDirector() { return director; }
    public void setDirector(String director) { this.director = director; }

    public String getCastSummary() { return castSummary; }
    public void setCastSummary(String castSummary) { this.castSummary = castSummary; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }

    public Double getImdbRating() { return imdbRating; }
    public void setImdbRating(Double imdbRating) { this.imdbRating = imdbRating; }
    public Integer getImdbVotes() { return imdbVotes; }
    public void setImdbVotes(Integer imdbVotes) { this.imdbVotes = imdbVotes; }
    public Integer getRtScore() { return rtScore; }
    public void setRtScore(Integer rtScore) { this.rtScore = rtScore; }
    public Integer getMetascore() { return metascore; }
    public void setMetascore(Integer metascore) { this.metascore = metascore; }
    public String getRtId() { return rtId; }
    public void setRtId(String rtId) { this.rtId = rtId; }
    public String getMetacriticId() { return metacriticId; }
    public void setMetacriticId(String metacriticId) { this.metacriticId = metacriticId; }
    public String getLetterboxdId() { return letterboxdId; }
    public void setLetterboxdId(String letterboxdId) { this.letterboxdId = letterboxdId; }
    public String getTmdbRef() { return tmdbRef; }
    public void setTmdbRef(String tmdbRef) { this.tmdbRef = tmdbRef; }
    public Instant getRatingsLookupAt() { return ratingsLookupAt; }
    public void setRatingsLookupAt(Instant ratingsLookupAt) { this.ratingsLookupAt = ratingsLookupAt; }
    public Instant getOmdbCheckedAt() { return omdbCheckedAt; }
    public void setOmdbCheckedAt(Instant omdbCheckedAt) { this.omdbCheckedAt = omdbCheckedAt; }
    public Instant getRatingsUpdatedAt() { return ratingsUpdatedAt; }
    public void setRatingsUpdatedAt(Instant ratingsUpdatedAt) { this.ratingsUpdatedAt = ratingsUpdatedAt; }
    public String getReleaseStatus() { return releaseStatus; }
    public void setReleaseStatus(String releaseStatus) { this.releaseStatus = releaseStatus; }
    public LocalDate getPreviousReleaseDate() { return previousReleaseDate; }
    public void setPreviousReleaseDate(LocalDate previousReleaseDate) { this.previousReleaseDate = previousReleaseDate; }
    public String getReleaseStatusNote() { return releaseStatusNote; }
    public void setReleaseStatusNote(String releaseStatusNote) { this.releaseStatusNote = releaseStatusNote; }
    public String getReleaseStatusBy() { return releaseStatusBy; }
    public void setReleaseStatusBy(String releaseStatusBy) { this.releaseStatusBy = releaseStatusBy; }
    public Instant getReleaseStatusAt() { return releaseStatusAt; }
    public void setReleaseStatusAt(Instant releaseStatusAt) { this.releaseStatusAt = releaseStatusAt; }
    public Instant getLocalDatesCheckedAt() { return localDatesCheckedAt; }
    public void setLocalDatesCheckedAt(Instant localDatesCheckedAt) { this.localDatesCheckedAt = localDatesCheckedAt; }
    public String getTrailerKey() { return trailerKey; }
    public void setTrailerKey(String trailerKey) { this.trailerKey = trailerKey; }
    public Instant getTrailerCheckedAt() { return trailerCheckedAt; }
    public void setTrailerCheckedAt(Instant trailerCheckedAt) { this.trailerCheckedAt = trailerCheckedAt; }
    public boolean isPostponed() { return ReleaseStatus.POSTPONED.equals(releaseStatus); }

    /** Sets or clears the release status in one go. */
    public void applyReleaseStatus(String status, LocalDate previous, String note, String by) {
        this.releaseStatus = status;
        this.previousReleaseDate = status == null ? null : previous;
        this.releaseStatusNote = status == null ? null : note;
        this.releaseStatusBy = status == null ? null : by;
        this.releaseStatusAt = Instant.now();
    }

    public Instant getPosterLookupAt() { return posterLookupAt; }
    public void setPosterLookupAt(Instant posterLookupAt) { this.posterLookupAt = posterLookupAt; }

    public List<CountryRelease> getCountryReleases() { return countryReleases; }
    public void setCountryReleases(List<CountryRelease> countryReleases) { this.countryReleases = countryReleases; }
}
