package com.dailyciney.repository;

import com.dailyciney.model.Movie;
import com.dailyciney.model.ReleaseBucket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MovieRepository extends JpaRepository<Movie, Long>, JpaSpecificationExecutor<Movie> {

    Optional<Movie> findByTmdbId(Long tmdbId);

    Optional<Movie> findByWikidataId(String wikidataId);

    Optional<Movie> findFirstByTitleIgnoreCaseAndOriginalLanguageIgnoreCase(String title, String originalLanguage);

    @Query("SELECT m FROM Movie m WHERE m.posterUrl IS NULL AND m.source <> :excludedSource " +
           "AND (m.posterLookupAt IS NULL OR m.posterLookupAt < :retryBefore)")
    List<Movie> findPosterCandidates(@Param("excludedSource") String excludedSource,
                                     @Param("retryBefore") Instant retryBefore);

    /** Makes every film still missing a poster eligible for a new lookup straight away (e.g. after a TMDB key is added). */
    @Modifying
    @Transactional
    @Query("UPDATE Movie m SET m.posterLookupAt = NULL WHERE m.posterUrl IS NULL AND m.posterLookupAt IS NOT NULL")
    int clearPosterLookups();

    /** Lets the per-film rating searches run again for every film (e.g. after an OMDb or TMDB key is added). */
    @Modifying
    @Transactional
    @Query("UPDATE Movie m SET m.ratingsLookupAt = NULL, m.omdbCheckedAt = NULL")
    int clearRatingsLookups();

    @Query("SELECT m FROM Movie m WHERE m.source <> :excludedSource")
    List<Movie> findAllExceptSource(@Param("excludedSource") String excludedSource);

    List<Movie> findByImdbId(String imdbId);

    List<Movie> findByImdbIdIn(java.util.Collection<String> imdbIds);

    List<Movie> findByTmdbIdIn(java.util.Collection<Long> tmdbIds);

    @Query("SELECT COUNT(m) FROM Movie m WHERE m.posterUrl IS NULL AND m.source <> :excludedSource " +
           "AND (m.posterLookupAt IS NULL OR m.posterLookupAt < :retryBefore)")
    long countPosterCandidates(@Param("excludedSource") String excludedSource,
                               @Param("retryBefore") Instant retryBefore);

    /** Wikipedia lists contain placeholder rows such as "Untitled film" / "Untitled Rajinikanth project". */
    void deleteByTitleStartingWithIgnoreCaseAndSource(String titlePrefix, String source);

    void deleteBySource(String source);

    long countBySourceNot(String source);

    long countBySource(String source);

    long countBySourceIn(Collection<String> sources);

    long countByReleaseBucket(ReleaseBucket releaseBucket);

    @Query("SELECT m.originalLanguage, MAX(m.originalLanguageName), COUNT(m) FROM Movie m " +
           "WHERE m.originalLanguage IS NOT NULL GROUP BY m.originalLanguage ORDER BY COUNT(m) DESC, MAX(m.originalLanguageName) ASC")
    List<Object[]> findLanguageCounts();

    /** Language counts for films with a release in one country (the "industries" tabs when a region is chosen). */
    Optional<Movie> findFirstByTmdbRefAndTmdbIdIsNull(String tmdbRef);

    /**
     * Films not from TMDB, due between two dates, whose other-country dates haven't been looked up lately.
     * Hollywood and British films come first, then the soonest.
     */
    @Query("SELECT m.id FROM Movie m WHERE m.tmdbId IS NULL " +
           "AND (m.releaseStatus IS NULL OR m.releaseStatus <> 'POSTPONED') " +
           "AND (m.localDatesCheckedAt IS NULL OR m.localDatesCheckedAt < :checkedBefore) " +
           "AND EXISTS (SELECT 1 FROM CountryRelease cr WHERE cr.movie = m AND cr.releaseDate BETWEEN :from AND :to) " +
           "ORDER BY CASE WHEN m.originCountries LIKE '%US%' OR m.originCountries LIKE '%GB%' THEN 0 ELSE 1 END, " +
           "m.primaryReleaseDate ASC")
    List<Long> findLocalDateCandidates(@Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to,
                                       @Param("checkedBefore") java.time.Instant checkedBefore,
                                       org.springframework.data.domain.Pageable page);

    /** "title|language" (lower case) of every film, for the sync to tell which listed films it already has. */
    @Query("SELECT CONCAT(LOWER(m.title), '|', LOWER(m.originalLanguage)) FROM Movie m")
    List<String> findTitleLanguageKeys();

    /**
     * Films the Wikipedia sync added for one language list that are due to open in a country between two dates
     * (theatrical), and aren't already marked postponed.
     */
    @Query("SELECT DISTINCT m FROM Movie m JOIN m.countryReleases cr WHERE m.source = 'WIKIPEDIA_GLOBAL' " +
           "AND LOWER(m.originalLanguage) = :language AND cr.countryCode = :country " +
           "AND cr.releaseType = com.dailyciney.model.ReleaseType.THEATRICAL " +
           "AND cr.releaseDate BETWEEN :from AND :to " +
           "AND (m.releaseStatus IS NULL OR m.releaseStatus <> 'POSTPONED')")
    List<Movie> findListedBetween(@Param("language") String language, @Param("country") String country,
                                  @Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);

    @Query("SELECT m.originalLanguage, MAX(m.originalLanguageName), COUNT(DISTINCT m.id) FROM Movie m JOIN m.countryReleases cr " +
           "WHERE cr.countryCode = :country AND m.originalLanguage IS NOT NULL " +
           "GROUP BY m.originalLanguage ORDER BY COUNT(DISTINCT m.id) DESC, MAX(m.originalLanguageName) ASC")
    List<Object[]> findLanguageCountsForCountry(@Param("country") String country);
}
