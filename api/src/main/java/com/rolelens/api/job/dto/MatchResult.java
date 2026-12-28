package com.rolelens.api.job.dto;

import com.rolelens.api.job.enums.KnockoutRule;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;

import java.util.List;

/**
 * What a CV shows about each requirement of an ad, as stored in match_report.result and sent to the
 * web app. Everything here was checked or worked out by the code.
 *
 * @param requirements the must-haves, then the nice-to-haves, in the order of the ad
 * @param knockouts    the hard conditions, each met, not met, or left for the user to check
 * @param fitScore     how much of the ad the CV documents, from 0 to 100. Not a chance of being hired.
 *                     Null when no requirement can be scored
 */
public record MatchResult(
        List<MatchedRequirement> requirements,
        List<Knockout> knockouts,
        Integer fitScore
) {

    /**
     * Stored in match_report.schema_version; bump when this shape or the rules behind it change.
     * 2: a language that the CV doesn't show is never covered, whatever the model says.
     * 3: only the jobs of the kind that the ad asks for count towards the years.
     */
    public static final String SCHEMA_VERSION = "3";

    /**
     * @param id      the id of the requirement in the {@link ExtractedPosting}
     * @param weight  what it counts for in the score, null when it is left out of it
     * @param cvQuote the line of the CV that shows it, null when there is none
     * @param reason  one sentence for the user
     */
    public record MatchedRequirement(
            String id,
            RequirementType type,
            String text,
            MatchStatus status,
            Double weight,
            String cvQuote,
            String reason
    ) {
    }

    /** @param ok false when it rules the CV out, true when it doesn't, null when the user has to check it */
    public record Knockout(KnockoutRule rule, Boolean ok, String note) {
    }
}
