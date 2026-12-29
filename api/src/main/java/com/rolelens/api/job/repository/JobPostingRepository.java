package com.rolelens.api.job.repository;

import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.ExtractionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A request must only use the methods that take its visitor: an id alone could be somebody else's. */
public interface JobPostingRepository extends JpaRepository<JobPosting, UUID> {

    Optional<JobPosting> findByVisitorAndId(String visitor, UUID id);

    Optional<JobPosting> findByVisitorAndContentHash(String visitor, byte[] contentHash);

    List<JobPosting> findByVisitorAndExtractionStatusNotOrderByCreatedAtDesc(String visitor, ExtractionStatus status);

    boolean existsByVisitorAndId(String visitor, UUID id);

    @Transactional
    void deleteByVisitorAndId(String visitor, UUID id);

    /** The old ads of all the visitors, with their match reports. For DailyDeletion, never for a request. */
    @Transactional
    @Modifying
    @Query("DELETE FROM JobPosting posting WHERE posting.createdAt < :limit")
    int deleteSavedBefore(OffsetDateTime limit);
}
