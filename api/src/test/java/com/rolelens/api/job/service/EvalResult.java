package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.utilities.Words;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * One ad of the eval: what the person thinks, and what the report says.
 *
 * @param report null when the ad could not be compared
 * @param error  why it could not, or null
 */
record EvalResult(EvalOffer offer, MatchResult report, String error) {

    static EvalResult of(EvalOffer offer, MatchResult report) {
        return new EvalResult(offer, report, null);
    }

    static EvalResult failed(EvalOffer offer, String error) {
        return new EvalResult(offer, null, error);
    }

    boolean isCompared() {
        return report != null;
    }

    boolean hasSameVerdict() {
        return isCompared() && Verdict.of(report) == offer.verdict();
    }

    /**
     * What the report says about a gap of the person. Empty when it isn't among the must-haves of the report:
     * the ad was read without it, or with it as a plus.
     */
    Optional<MatchStatus> statusOf(String gap) {
        List<MatchStatus> statuses = mustHaves()
                .filter(mustHave -> isSame(gap, mustHave.text()))
                .map(MatchedRequirement::status)
                .toList();
        // Two must-haves can name Java, and only one of them be missing.
        return statuses.stream().filter(status -> status != MatchStatus.COVERED).findFirst()
                .or(() -> statuses.stream().findFirst());
    }

    /** The gaps of the person that the report points at too, even if it only says "partial" or "to check". */
    List<String> gapsFound() {
        return gaps().stream()
                .filter(gap -> statusOf(gap).filter(status -> status != MatchStatus.COVERED).isPresent())
                .toList();
    }

    /** What is missing for the report, and not for the person. */
    List<MatchedRequirement> otherGaps() {
        return mustHaves()
                .filter(mustHave -> mustHave.status() == MatchStatus.MISSING
                        || mustHave.status() == MatchStatus.KNOCK_OUT)
                .filter(mustHave -> gaps().stream().noneMatch(gap -> isSame(gap, mustHave.text())))
                .toList();
    }

    private List<String> gaps() {
        return offer.missing() == null ? List.of() : offer.missing();
    }

    private Stream<MatchedRequirement> mustHaves() {
        return report.requirements().stream().filter(requirement -> requirement.id().startsWith("R"));
    }

    /** One has all the words of the other: "Kubernetes" and "Docker and Kubernetes". */
    private static boolean isSame(String gap, String mustHave) {
        List<String> left = Words.of(gap);
        List<String> right = Words.of(mustHave);
        return !left.isEmpty() && !right.isEmpty() && (left.containsAll(right) || right.containsAll(left));
    }
}
