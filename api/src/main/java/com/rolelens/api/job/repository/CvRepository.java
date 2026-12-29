package com.rolelens.api.job.repository;

import com.rolelens.api.job.entity.Cv;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** A request must only use the methods that take its visitor: an id alone could be somebody else's. */
public interface CvRepository extends JpaRepository<Cv, UUID> {

    Optional<Cv> findByVisitorAndFileSha256(String visitor, byte[] fileSha256);

    /** The current CV of a visitor: the last one uploaded, or uploaded again. */
    Optional<Cv> findFirstByVisitorOrderByUploadedAtDesc(String visitor);

    /** The old CVs of all the visitors, with their match reports. For DailyDeletion, never for a request. */
    @Transactional
    @Modifying
    @Query("DELETE FROM Cv cv WHERE cv.uploadedAt < :limit")
    int deleteUploadedBefore(OffsetDateTime limit);
}
