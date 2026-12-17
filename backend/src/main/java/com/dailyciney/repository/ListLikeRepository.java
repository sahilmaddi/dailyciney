package com.dailyciney.repository;

import com.dailyciney.model.ListLike;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ListLikeRepository extends JpaRepository<ListLike, Long> {

    Optional<ListLike> findByUserIdAndListId(Long userId, Long listId);
}
