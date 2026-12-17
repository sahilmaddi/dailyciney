package com.dailyciney.repository;

import com.dailyciney.model.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("SELECT n FROM Notification n LEFT JOIN FETCH n.movie WHERE n.user.id = :userId ORDER BY n.createdAt DESC, n.id DESC")
    List<Notification> findRecent(@Param("userId") Long userId, Pageable page);

    long countByUserIdAndReadAtIsNull(Long userId);

    boolean existsByUserIdAndDedupeKey(Long userId, String dedupeKey);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :at WHERE n.user.id = :userId AND n.readAt IS NULL")
    int markAllRead(@Param("userId") Long userId, @Param("at") Instant at);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :at WHERE n.user.id = :userId AND n.id = :id AND n.readAt IS NULL")
    int markRead(@Param("userId") Long userId, @Param("id") Long id, @Param("at") Instant at);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.movie.id = :movieId")
    int deleteByMovie(@Param("movieId") Long movieId);
}
