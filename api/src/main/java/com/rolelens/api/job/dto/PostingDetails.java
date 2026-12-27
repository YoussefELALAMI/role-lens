package com.rolelens.api.job.dto;

import com.rolelens.api.job.entity.JobPosting;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A saved ad with what it asks for.
 *
 * @param posting an {@link ExtractedPosting}, or null when the ad has to be saved again to be read: the model
 *                could not read it, or it was read by a version of RoleLens that had another shape
 */
public record PostingDetails(
        UUID id,
        String title,
        String company,
        OffsetDateTime createdAt,
        String text,
        JsonNode posting
) {

    public static PostingDetails from(JobPosting entity) {
        return new PostingDetails(
                entity.getId(),
                entity.getTitle(),
                entity.getCompany(),
                entity.getCreatedAt(),
                entity.getRawText(),
                ExtractedPosting.SCHEMA_VERSION.equals(entity.getSchemaVersion()) ? entity.getExtracted() : null);
    }
}
