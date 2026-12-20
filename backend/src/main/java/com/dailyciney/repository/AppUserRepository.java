package com.dailyciney.repository;

import com.dailyciney.model.AppUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    List<AppUser> findBySiteAdminTrueOrderByUsernameAsc();

    Optional<AppUser> findByCalendarToken(String calendarToken);

    boolean existsByUsername(String username);

    Optional<AppUser> findByPhone(String phone);

    @Query("SELECT u FROM AppUser u WHERE LOWER(u.username) LIKE :q OR LOWER(u.displayName) LIKE :q")
    Page<AppUser> search(@Param("q") String likePattern, Pageable pageable);

    List<AppUser> findByIdIn(Collection<Long> ids);

    /** Members who joined at or after {@code from} and before {@code to}. */
    @Query("SELECT COUNT(u) FROM AppUser u WHERE u.createdAt >= :from AND u.createdAt < :to")
    long countJoined(@Param("from") java.time.Instant from, @Param("to") java.time.Instant to);
}
