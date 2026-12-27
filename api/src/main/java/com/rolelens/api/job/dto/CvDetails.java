package com.rolelens.api.job.dto;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

/**
 * A CV with what was read in it.
 *
 * @param profile  a {@link CvProfile}, or null when the model could not read the CV
 * @param outdated true when this CV was read by an earlier version of RoleLens. It has to be uploaded again
 *                 to be read better, because the PDF isn't kept
 */
public record CvDetails(
        UUID id,
        String fileName,
        String rawText,
        JsonNode atsView,
        JsonNode atsFindings,
        JsonNode profile,
        boolean outdated
) {
}
