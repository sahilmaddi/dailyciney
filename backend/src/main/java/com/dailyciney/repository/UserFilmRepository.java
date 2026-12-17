package com.dailyciney.repository;

import com.dailyciney.model.UserFilm;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserFilmRepository extends JpaRepository<UserFilm, Long> {

    Optional<UserFilm> findByUserIdAndMovieId(Long userId, Long movieId);

    /** Members waiting for a film: on their watchlist and not watched yet. */
    @Query("SELECT uf FROM UserFilm uf JOIN FETCH uf.user WHERE uf.movie.id = :movieId AND uf.watchlisted = true AND uf.watched = false")
    List<UserFilm> findWaitingFor(@Param("movieId") Long movieId);

    /** Every watchlisted film nobody has watched yet, with its member and film. */
    @Query("SELECT uf FROM UserFilm uf JOIN FETCH uf.user JOIN FETCH uf.movie WHERE uf.watchlisted = true AND uf.watched = false")
    List<UserFilm> findAllWaiting();

    /** One member's waiting watchlist (for their calendar). */
    @Query("SELECT uf FROM UserFilm uf JOIN FETCH uf.movie WHERE uf.user.id = :userId AND uf.watchlisted = true AND uf.watched = false")
    List<UserFilm> findWaitingByUser(@Param("userId") Long userId);

    List<UserFilm> findByUserId(Long userId);

    @Query("SELECT COUNT(uf) FROM UserFilm uf WHERE uf.movie.id = :movieId AND uf.watched = true")
    long countWatched(@Param("movieId") Long movieId);

    @Query("SELECT COUNT(uf) FROM UserFilm uf WHERE uf.movie.id = :movieId AND uf.liked = true")
    long countLiked(@Param("movieId") Long movieId);

    @Query("SELECT COUNT(uf) FROM UserFilm uf WHERE uf.movie.id = :movieId AND uf.watchlisted = true")
    long countWatchlisted(@Param("movieId") Long movieId);

    @Query("SELECT uf.rating, COUNT(uf) FROM UserFilm uf WHERE uf.movie.id = :movieId AND uf.rating IS NOT NULL GROUP BY uf.rating")
    List<Object[]> ratingHistogram(@Param("movieId") Long movieId);

    @Query(value = "SELECT uf FROM UserFilm uf JOIN FETCH uf.movie WHERE uf.user.id = :userId AND uf.watched = true ORDER BY uf.updatedAt DESC",
           countQuery = "SELECT COUNT(uf) FROM UserFilm uf WHERE uf.user.id = :userId AND uf.watched = true")
    Page<UserFilm> findWatched(@Param("userId") Long userId, Pageable pageable);

    @Query(value = "SELECT uf FROM UserFilm uf JOIN FETCH uf.movie WHERE uf.user.id = :userId AND uf.liked = true ORDER BY uf.updatedAt DESC",
           countQuery = "SELECT COUNT(uf) FROM UserFilm uf WHERE uf.user.id = :userId AND uf.liked = true")
    Page<UserFilm> findLiked(@Param("userId") Long userId, Pageable pageable);

    @Query(value = "SELECT uf FROM UserFilm uf JOIN FETCH uf.movie WHERE uf.user.id = :userId AND uf.watchlisted = true ORDER BY uf.watchlistedAt DESC",
           countQuery = "SELECT COUNT(uf) FROM UserFilm uf WHERE uf.user.id = :userId AND uf.watchlisted = true")
    Page<UserFilm> findWatchlist(@Param("userId") Long userId, Pageable pageable);

    long countByUserIdAndWatchedTrue(Long userId);

    long countByUserIdAndLikedTrue(Long userId);

    long countByUserIdAndWatchlistedTrue(Long userId);

    @Query("SELECT uf.rating, COUNT(uf) FROM UserFilm uf WHERE uf.user.id = :userId AND uf.rating IS NOT NULL GROUP BY uf.rating")
    List<Object[]> userRatingHistogram(@Param("userId") Long userId);

    /** Ratings that people this member follows gave to a film. */
    @Query("SELECT uf FROM UserFilm uf JOIN FETCH uf.user WHERE uf.movie.id = :movieId AND (uf.rating IS NOT NULL OR uf.watched = true) " +
           "AND uf.user.id IN (SELECT f.followee.id FROM Follow f WHERE f.follower.id = :viewerId)")
    List<UserFilm> findFriendActivityForMovie(@Param("movieId") Long movieId, @Param("viewerId") Long viewerId);
}
