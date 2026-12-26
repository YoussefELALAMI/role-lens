package com.rolelens.api.job.dto;

import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;

import java.util.List;

/**
 * What a job ad asks for, as stored in job_posting.extracted and sent to the web app. A field is null
 * when the ad doesn't say, never guessed.
 *
 * @param language          the language the ad is written in, "en" or "fr"
 * @param yearsRequired     the minimum number of years of experience
 * @param languagesRequired the spoken languages named in the must-haves, by their English names
 */
public record ExtractedPosting(
        String title,
        String company,
        String language,
        String location,
        RemotePolicy remote,
        List<Requirement> mustHaves,
        List<Requirement> niceToHaves,
        Integer yearsRequired,
        List<String> languagesRequired
) {

    /** Stored in job_posting.schema_version; bump when the shape of this record changes. */
    public static final String SCHEMA_VERSION = "1";

    /**
     * @param id   R1, R2… for a must-have, N1, N2… for a nice-to-have: what a match points at
     * @param text the ad's own words
     */
    public record Requirement(String id, RequirementType type, String text) {
    }
}
