package com.dailyciney.repository;

import com.dailyciney.model.Follow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FollowRepository extends JpaRepository<Follow, Long> {

    Optional<Follow> findByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    boolean existsByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    long countByFollowerId(Long followerId);

    long countByFolloweeId(Long followeeId);

    @Query("SELECT f FROM Follow f JOIN FETCH f.followee WHERE f.follower.id = :userId ORDER BY f.createdAt DESC")
    List<Follow> findFollowing(@Param("userId") Long userId);

    @Query("SELECT f FROM Follow f JOIN FETCH f.follower WHERE f.followee.id = :userId ORDER BY f.createdAt DESC")
    List<Follow> findFollowers(@Param("userId") Long userId);

    @Query("SELECT f.followee.id FROM Follow f WHERE f.follower.id = :userId")
    List<Long> findFolloweeIds(@Param("userId") Long userId);
}
