package com.dailyciney.repository;

import com.dailyciney.model.CountryRelease;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;

public interface CountryReleaseRepository extends JpaRepository<CountryRelease, Long> {

    @Query("SELECT cr.countryCode, cr.countryName, cr.continent, COUNT(DISTINCT cr.movie.id) " +
           "FROM CountryRelease cr GROUP BY cr.countryCode, cr.countryName, cr.continent " +
           "ORDER BY COUNT(DISTINCT cr.movie.id) DESC, cr.countryName ASC")
    List<Object[]> findCountryReleaseCounts();

    @Query("SELECT cr.continent, COUNT(DISTINCT cr.movie.id) FROM CountryRelease cr GROUP BY cr.continent ORDER BY COUNT(DISTINCT cr.movie.id) DESC")
    List<Object[]> findContinentCounts();

    @Query("SELECT cr.releaseDate, COUNT(DISTINCT cr.movie.id) FROM CountryRelease cr " +
           "WHERE cr.releaseDate BETWEEN :startDate AND :endDate " +
           "AND (cr.movie.releaseStatus IS NULL OR cr.movie.releaseStatus <> 'POSTPONED') " +
           "GROUP BY cr.releaseDate ORDER BY cr.releaseDate ASC")
    List<Object[]> findCalendarCountsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT cr FROM CountryRelease cr JOIN FETCH cr.movie m " +
           "WHERE cr.releaseDate BETWEEN :startDate AND :endDate " +
           "AND (m.releaseStatus IS NULL OR m.releaseStatus <> 'POSTPONED') ORDER BY cr.releaseDate ASC")
    List<CountryRelease> findWithMovieBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    /** Ids of films with at least one release date in a country. */
    @Query("SELECT DISTINCT cr.movie.id FROM CountryRelease cr WHERE cr.countryCode = :country")
    java.util.Set<Long> findMovieIdsReleasedIn(@Param("country") String country);

    @Query("SELECT COUNT(DISTINCT cr.countryCode) FROM CountryRelease cr")
    long countDistinctCountries();

    @Query("SELECT COUNT(DISTINCT cr.movie.id) FROM CountryRelease cr WHERE cr.releaseDate = :date " +
           "AND (cr.movie.releaseStatus IS NULL OR cr.movie.releaseStatus <> 'POSTPONED')")
    long countDistinctMoviesOnDate(@Param("date") LocalDate date);
}
