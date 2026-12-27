package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;

import java.util.List;

/**
 * How much of an ad a CV documents, from 0 to 100: the weight of what is covered, over the weight of
 * everything that can be scored. A partly covered requirement counts for half.
 * <p>
 * Never asked of the model, and never a chance of being hired.
 */
public final class FitScore {

    private static final double HARD = 2;
    private static final double IMPORTANT = 1.5;
    private static final double NICE_TO_HAVE = 1;

    private FitScore() {
    }

    /** Experience, a degree or a language takes years to get, a technology doesn't: they count more. */
    public static double weight(RequirementType type, boolean mustHave) {
        if (!mustHave) {
            return NICE_TO_HAVE;
        }
        return switch (type) {
            case EXPERIENCE, DEGREE, LANGUAGE -> HARD;
            default -> IMPORTANT;
        };
    }

    /** Null when no requirement has a weight: a score of 0 would say that nothing fits. */
    public static Integer of(List<MatchedRequirement> requirements) {
        double covered = 0;
        double total = 0;
        for (MatchedRequirement requirement : requirements) {
            if (requirement.weight() != null) {
                covered += requirement.weight() * share(requirement.status());
                total += requirement.weight();
            }
        }
        return total == 0 ? null : (int) Math.round(100 * covered / total);
    }

    private static double share(MatchStatus status) {
        return switch (status) {
            case COVERED -> 1;
            case PARTIAL -> 0.5;
            case MISSING, KNOCK_OUT, TO_CHECK -> 0;
        };
    }
}
