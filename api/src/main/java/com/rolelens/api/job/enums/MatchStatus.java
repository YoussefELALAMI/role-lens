package com.rolelens.api.job.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

/** What a CV shows about one requirement of an ad. */
public enum MatchStatus {
    /** The CV clearly shows it. */
    @JsonProperty("covered") COVERED,
    /** The CV shows a part of it, a lower level, or something close. */
    @JsonProperty("partial") PARTIAL,
    /** The CV doesn't show it. That doesn't mean the person can't do it. */
    @JsonProperty("missing") MISSING,
    /** A hard condition that the CV proves is not met. Left out of the score. */
    @JsonProperty("knock_out") KNOCK_OUT,
    /** A CV can't show it, or this one doesn't say enough. Left out of the score. */
    @JsonProperty("to_check") TO_CHECK
}
