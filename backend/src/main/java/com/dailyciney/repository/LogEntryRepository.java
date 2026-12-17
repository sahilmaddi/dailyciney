package com.dailyciney.repository;

import com.dailyciney.model.LogEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;

public interface LogEntryRepository extends JpaRepository<LogEntry, Long> {

    @Query(value = "SELECT e FROM LogEntry e JOIN FETCH e.user WHERE e.movie.id = :movieId AND e.reviewText IS NOT NULL AND e.reviewText <> ''",
           countQuery = "SELECT COUNT(e) FROM LogEntry e WHERE e.movie.id = :movieId AND e.reviewText IS NOT NULL AND e.reviewText <> ''")
    Page<LogEntry> findReviewsForMovie(@Param("movieId") Long movieId, Pageable pageable);

    @Query("SELECT COUNT(e) FROM LogEntry e WHERE e.movie.id = :movieId AND e.reviewText IS NOT NULL AND e.reviewText <> ''")
    long countReviewsForMovie(@Param("movieId") Long movieId);

    @Query(value = "SELECT e FROM LogEntry e JOIN FETCH e.movie WHERE e.user.id = :userId AND e.watchedOn IS NOT NULL",
           countQuery = "SELECT COUNT(e) FROM LogEntry e WHERE e.user.id = :userId AND e.watchedOn IS NOT NULL")
    Page<LogEntry> findDiary(@Param("userId") Long userId, Pageable pageable);

    @Query(value = "SELECT e FROM LogEntry e JOIN FETCH e.movie WHERE e.user.id = :userId AND e.reviewText IS NOT NULL AND e.reviewText <> ''",
           countQuery = "SELECT COUNT(e) FROM LogEntry e WHERE e.user.id = :userId AND e.reviewText IS NOT NULL AND e.reviewText <> ''")
    Page<LogEntry> findReviewsByUser(@Param("userId") Long userId, Pageable pageable);

    @Query("SELECT COUNT(e) FROM LogEntry e WHERE e.user.id = :userId AND e.reviewText IS NOT NULL AND e.reviewText <> ''")
    long countReviewsByUser(@Param("userId") Long userId);

    @Query("SELECT COUNT(DISTINCT e.movie.id) FROM LogEntry e WHERE e.user.id = :userId AND e.watchedOn >= :from AND e.watchedOn <= :to")
    long countFilmsWatchedBetween(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Reviews with the most likes among those written after a point in time (ties: newest first). */
    @Query(value = "SELECT e FROM LogEntry e JOIN FETCH e.user JOIN FETCH e.movie WHERE e.reviewText IS NOT NULL AND e.reviewText <> '' " +
                   "AND e.createdAt >= :since",
           countQuery = "SELECT COUNT(e) FROM LogEntry e WHERE e.reviewText IS NOT NULL AND e.reviewText <> '' AND e.createdAt >= :since")
    Page<LogEntry> findReviewsSince(@Param("since") Instant since, Pageable pageable);

    long countByUserIdAndMovieId(Long userId, Long movieId);
}
