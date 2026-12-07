package com.rolelens.api.job.repository;

import com.rolelens.api.job.entity.CvProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CvProfileRepository extends JpaRepository<CvProfileEntity, UUID> {
}
