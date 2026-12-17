package com.dailyciney.repository;

import com.dailyciney.model.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface AuthSessionRepository extends JpaRepository<AuthSession, Long> {

    Optional<AuthSession> findByTokenHash(String tokenHash);

    @Modifying
    @Query("DELETE FROM AuthSession s WHERE s.tokenHash = :tokenHash")
    void deleteByTokenHash(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("DELETE FROM AuthSession s WHERE s.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM AuthSession s WHERE s.user.id = :userId AND s.tokenHash <> :keepTokenHash")
    void deleteOtherSessions(@Param("userId") Long userId, @Param("keepTokenHash") String keepTokenHash);
}
