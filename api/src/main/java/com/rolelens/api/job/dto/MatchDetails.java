package com.rolelens.api.job.dto;

import com.rolelens.api.job.entity.MatchReport;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A saved match report.
 *
 * @param match a {@link MatchResult}
 */
public record MatchDetails(
        UUID id,
        UUID postingId,
        UUID cvId,
        OffsetDateTime createdAt,
        JsonNode match
) {

    public static MatchDetails from(MatchReport entity) {
        return new MatchDetails(
                entity.getId(),
                entity.getPostingId(),
                entity.getCvId(),
                entity.getCreatedAt(),
                entity.getResult());
    }
}
