package com.rolelens.api.job.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The model's answer about a pasted text, in the shape of prompts/posting.schema.json: what the text
 * is, and every requirement it saw with a label on each. The model labels, it doesn't choose:
 * PostingGrounding turns this into the {@link ExtractedPosting} that is stored.
 * <p>
 * Nothing but documentType is required, because a text that isn't a job ad has nothing else to give.
 */
public record PostingReading(
        @NotNull DocumentType documentType,
        String language,
        @Size(max = 300) String title,
        @Size(max = 300) String company,
        @Size(max = 300) String location,
        RemotePolicy remote,
        @NotNull @Size(max = 100) List<@NotNull @Valid LabelledRequirement> requirements,
        @Min(0) @Max(50) Integer yearsRequired
) {

    public PostingReading {
        requirements = requirements == null ? List.of() : List.copyOf(requirements);
    }

    /** Naming the kind of text works better than a yes or no: the model refused real, vague ads. */
    public enum DocumentType {
        @JsonProperty("job_ad") JOB_AD,
        @JsonProperty("job_list") JOB_LIST,
        @JsonProperty("cv") CV,
        @JsonProperty("company_page") COMPANY_PAGE,
        @JsonProperty("other") OTHER
    }

    public enum Importance {
        @JsonProperty("required") REQUIRED,
        /** The ad's own words make it optional: "a plus", "un atout". */
        @JsonProperty("optional") OPTIONAL,
        /** The ad says it isn't needed: "you do not need to know our stack". */
        @JsonProperty("not_needed") NOT_NEEDED
    }

    public record LabelledRequirement(
            @NotNull RequirementType type,
            @NotBlank @Size(max = 500) String text,
            @NotNull Importance importance
    ) {
    }
}
