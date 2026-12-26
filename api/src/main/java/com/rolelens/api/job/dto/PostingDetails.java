package com.rolelens.api.job.dto;

import com.rolelens.api.job.entity.JobPosting;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A saved ad with what it asks for.
 *
 * @param posting an {@link ExtractedPosting}, or null when the model could not read the ad this time
 */
public record PostingDetails(
        UUID id,
        String title,
        String company,
        OffsetDateTime createdAt,
        JsonNode posting
) {

    public static PostingDetails from(JobPosting entity) {
        return new PostingDetails(
                entity.getId(),
                entity.getTitle(),
                entity.getCompany(),
                entity.getCreatedAt(),
                entity.getExtracted());
    }
}
