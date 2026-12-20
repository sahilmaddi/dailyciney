package com.dailyciney.repository;

import com.dailyciney.model.SiteVisit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SiteVisitRepository extends JpaRepository<SiteVisit, Long> {

    Optional<SiteVisit> findByVisitDayAndVisitorHash(LocalDate visitDay, String visitorHash);

    /** Per day: [day, visitors, page views]. */
    @Query("SELECT v.visitDay, COUNT(v), COALESCE(SUM(v.pageViews), 0) FROM SiteVisit v "
            + "WHERE v.visitDay BETWEEN :from AND :to GROUP BY v.visitDay ORDER BY v.visitDay")
    List<Object[]> perDay(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Different visitors in the range. Only meaningful within one week, as codes change every week. */
    @Query("SELECT COUNT(DISTINCT v.visitorHash) FROM SiteVisit v WHERE v.visitDay BETWEEN :from AND :to")
    long visitors(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(v.pageViews), 0) FROM SiteVisit v WHERE v.visitDay BETWEEN :from AND :to")
    long pageViews(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COUNT(DISTINCT v.visitorHash) FROM SiteVisit v "
            + "WHERE v.visitDay BETWEEN :from AND :to AND v.signedIn = true")
    long signedInVisitors(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** [device, visitors]. */
    @Query("SELECT v.device, COUNT(DISTINCT v.visitorHash) FROM SiteVisit v "
            + "WHERE v.visitDay BETWEEN :from AND :to GROUP BY v.device")
    List<Object[]> devices(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** [referrer, visitors], most first. */
    @Query("SELECT v.referrer, COUNT(DISTINCT v.visitorHash) FROM SiteVisit v "
            + "WHERE v.visitDay BETWEEN :from AND :to AND v.referrer IS NOT NULL "
            + "GROUP BY v.referrer ORDER BY COUNT(DISTINCT v.visitorHash) DESC, v.referrer")
    List<Object[]> referrers(@Param("from") LocalDate from, @Param("to") LocalDate to, Pageable page);

    @Query("SELECT MIN(v.visitDay) FROM SiteVisit v")
    LocalDate firstDay();

    @Modifying
    @Transactional
    @Query("DELETE FROM SiteVisit v WHERE v.visitDay < :before")
    int deleteBefore(@Param("before") LocalDate before);
}
