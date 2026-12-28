package com.rolelens.api.job.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The model's answer about an ad and a CV, in the shape of prompts/match.schema.json. The model labels,
 * it doesn't judge: MatchGrounding checks every quote and turns this into the {@link MatchResult}.
 *
 * @param requirements one entry for each requirement that the model was asked about. One list for all of
 *                     them: with a second one for the technologies, the model mixed the two up 6 times
 *                     out of 10. The questions about the jobs of the CV get their answers in the same shape,
 *                     from a call of their own
 */
public record MatchReading(
        @NotNull @Size(max = 100) List<@NotNull @Valid Answer> requirements
) {

    public MatchReading {
        requirements = requirements == null ? List.of() : List.copyOf(requirements);
    }

    public enum Label {
        @JsonProperty("shown") SHOWN,
        /** Only a part of it, or a lower level. */
        @JsonProperty("close") CLOSE,
        @JsonProperty("absent") ABSENT
    }

    /**
     * @param line   the number of the line in {@code CvText.numbered()}, null when no line shows it
     * @param words  the few words of that line that show it; for a technology, the name that the CV has
     * @param reason one sentence, in English
     */
    public record Answer(
            @NotBlank String id,
            Integer line,
            @Size(max = 500) String words,
            @NotBlank @Size(max = 500) String reason,
            @NotNull Label label
    ) {
    }
}
