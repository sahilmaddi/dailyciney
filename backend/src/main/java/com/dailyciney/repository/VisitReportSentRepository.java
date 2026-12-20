package com.dailyciney.repository;

import com.dailyciney.model.VisitReportSent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface VisitReportSentRepository extends JpaRepository<VisitReportSent, LocalDate> {
}
