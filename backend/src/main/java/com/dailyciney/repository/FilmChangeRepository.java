package com.dailyciney.repository;

import com.dailyciney.model.FilmChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FilmChangeRepository extends JpaRepository<FilmChange, Long> {

    List<FilmChange> findTop50ByMovieIdOrderByCreatedAtDescIdDesc(Long movieId);
}
