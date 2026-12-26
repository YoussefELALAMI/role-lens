package com.rolelens.api.job.repository;

import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.ExtractionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobPostingRepository extends JpaRepository<JobPosting, UUID> {

    Optional<JobPosting> findByContentHash(byte[] contentHash);

    List<JobPosting> findByExtractionStatusNotOrderByCreatedAtDesc(ExtractionStatus status);
}
