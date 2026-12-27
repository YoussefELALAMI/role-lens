package com.rolelens.api.job.dto;

import com.rolelens.api.job.dto.CvProfile.Education;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.stream.Stream;

/** What the model reads in a CV, before the code checks it and makes a {@link CvProfile} of it. */
public record CvReading(
        @NotNull @Size(max = 50) List<@NotNull @Valid Experience> experience,
        @NotNull @Size(max = 20) List<@NotNull @Valid Education> education,
        @NotNull @Valid Skills skills,
        @NotNull @Size(max = 20) List<@NotNull @Valid Language> languages
) {

    /**
     * The names of the skills, one part of the CV at a time. In the trials, a single list forgot up to a
     * quarter of them. The model sometimes puts a skill in the wrong part: nothing is lost when it does.
     */
    public record Skills(
            @NotNull @Size(max = 100) List<@NotBlank @Size(max = 100) String> jobs,
            @NotNull @Size(max = 100) List<@NotBlank @Size(max = 100) String> projects,
            @NotNull @Size(max = 100) List<@NotBlank @Size(max = 100) String> education,
            @NotNull @Size(max = 100) List<@NotBlank @Size(max = 100) String> skillsSection
    ) {

        /** Each name once, in the order of the parts. */
        public List<String> all() {
            return Stream.of(jobs, projects, education, skillsSection).flatMap(List::stream).distinct().toList();
        }
    }
}
