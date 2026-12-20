package com.dailyciney.repository;

import com.dailyciney.model.VisitSalt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

public interface VisitSaltRepository extends JpaRepository<VisitSalt, LocalDate> {

    @Modifying
    @Transactional
    @Query("DELETE FROM VisitSalt s WHERE s.weekStart < :before")
    int deleteBefore(@Param("before") LocalDate before);
}
