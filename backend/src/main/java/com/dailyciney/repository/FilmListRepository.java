package com.dailyciney.repository;

import com.dailyciney.model.FilmList;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FilmListRepository extends JpaRepository<FilmList, Long> {

    @Query(value = "SELECT l FROM FilmList l JOIN FETCH l.user", countQuery = "SELECT COUNT(l) FROM FilmList l")
    Page<FilmList> findAllWithUser(Pageable pageable);

    @Query("SELECT l FROM FilmList l WHERE l.user.id = :userId ORDER BY l.updatedAt DESC")
    List<FilmList> findByUser(@Param("userId") Long userId);

    long countByUserId(Long userId);

    @Query("SELECT DISTINCT l FROM FilmList l JOIN l.items i JOIN FETCH l.user WHERE i.movie.id = :movieId ORDER BY l.likeCount DESC")
    List<FilmList> findContainingMovie(@Param("movieId") Long movieId, Pageable pageable);

    @Query("SELECT COUNT(DISTINCT l) FROM FilmList l JOIN l.items i WHERE i.movie.id = :movieId")
    long countContainingMovie(@Param("movieId") Long movieId);
}
