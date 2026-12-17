package com.dailyciney.repository;

import com.dailyciney.model.ReviewLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReviewLikeRepository extends JpaRepository<ReviewLike, Long> {

    Optional<ReviewLike> findByUserIdAndEntryId(Long userId, Long entryId);

    @Query("SELECT l.entry.id FROM ReviewLike l WHERE l.user.id = :userId AND l.entry.id IN :entryIds")
    List<Long> findLikedEntryIds(@Param("userId") Long userId, @Param("entryIds") Collection<Long> entryIds);
}
