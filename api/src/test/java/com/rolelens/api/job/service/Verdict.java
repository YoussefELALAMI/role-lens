package com.rolelens.api.job.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.utilities.RequiredExperience;

/**
 * A whole match report in one word, to compare it with what a person thinks of the ad. The app doesn't show
 * it: the eval tries the rule out first.
 * <p>
 * The limits were chosen before the first run. Don't move them to agree with the ads of an eval: its result
 * would then say nothing about the next ad.
 */
enum Verdict {

    /** The CV shows at least three quarters of what the ad asks for, and all the years. */
    @JsonProperty("strong") STRONG,
    /** Everything in between. */
    @JsonProperty("partial") PARTIAL,
    /** A hard condition isn't met, or the CV shows less than half of what the ad asks for. */
    @JsonProperty("weak") WEAK;

    private static final int HALF = 50;
    private static final int THREE_QUARTERS = 75;

    /** Null when the report has nothing to judge: no score, and no hard condition that isn't met. */
    static Verdict of(MatchResult report) {
        if (report.knockouts().stream().anyMatch(knockout -> Boolean.FALSE.equals(knockout.ok()))) {
            return WEAK;
        }
        if (report.fitScore() == null) {
            return null;
        }
        if (report.fitScore() < HALF) {
            return WEAK;
        }
        return report.fitScore() < THREE_QUARTERS || lacksYears(report) ? PARTIAL : STRONG;
    }

    /** One requirement among ten hardly moves the score, but an ad that says "5 years" means it. */
    private static boolean lacksYears(MatchResult report) {
        return report.requirements().stream()
                .filter(requirement -> requirement.id().startsWith("R"))
                .filter(requirement -> requirement.type() == RequirementType.EXPERIENCE)
                .filter(requirement -> requirement.status() == MatchStatus.PARTIAL
                        || requirement.status() == MatchStatus.MISSING)
                .anyMatch(requirement -> RequiredExperience.in(requirement.text()).isPresent());
    }
}
