package com.rolelens.api.job.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The hard conditions of an ad that are checked apart from the score. */
public enum KnockoutRule {
    @JsonProperty("years") YEARS,
    @JsonProperty("languages") LANGUAGES,
    @JsonProperty("location") LOCATION,
    @JsonProperty("authorization") AUTHORIZATION
}
