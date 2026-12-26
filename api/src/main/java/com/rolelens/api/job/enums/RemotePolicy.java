package com.rolelens.api.job.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Where the work is done, when the ad says it. */
public enum RemotePolicy {
    @JsonProperty("onsite") ONSITE,
    @JsonProperty("hybrid") HYBRID,
    @JsonProperty("remote") REMOTE
}
