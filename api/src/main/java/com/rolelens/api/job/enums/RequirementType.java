package com.rolelens.api.job.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

/** What kind of thing a job ad asks for. */
public enum RequirementType {
    /** One technology, tool or product. */
    @JsonProperty("technology") TECHNOLOGY,
    /** A method, a field, a know-how. */
    @JsonProperty("knowledge") KNOWLEDGE,
    @JsonProperty("experience") EXPERIENCE,
    /** A degree or a certification. */
    @JsonProperty("degree") DEGREE,
    /** A spoken language. */
    @JsonProperty("language") LANGUAGE,
    /** A clearance, a permit, a right to work. */
    @JsonProperty("authorization") AUTHORIZATION,
    /** Personality, values, wishes. A CV can't show them, so they are never kept as requirements. */
    @JsonProperty("attitude") ATTITUDE
}
