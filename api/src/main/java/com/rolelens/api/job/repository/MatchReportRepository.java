package com.rolelens.api.job.repository;

import com.rolelens.api.job.entity.MatchReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MatchReportRepository extends JpaRepository<MatchReport, UUID> {

    Optional<MatchReport> findByInputHash(byte[] inputHash);
}
