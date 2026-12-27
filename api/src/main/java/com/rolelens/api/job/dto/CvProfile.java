package com.rolelens.api.job.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** What a CV says, as stored in cv_profile.profile. The code found each of its skills in the CV. */
public record CvProfile(
        List<Experience> experience,
        List<Education> education,
        List<Skill> skills,
        List<Language> languages
) {

    /**
     * Stored in cv_profile.schema_version; bump when a stored profile can't be read as this record any more.
     * 2: dates are CvDate ("YYYY" or "YYYY-MM") instead of YearMonth.
     */
    public static final String SCHEMA_VERSION = "2";

    public CvProfile {
        experience = experience == null ? List.of() : List.copyOf(experience);
        education = education == null ? List.of() : List.copyOf(education);
        skills = skills == null ? List.of() : List.copyOf(skills);
        languages = languages == null ? List.of() : List.copyOf(languages);
    }

    public record Experience(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 200) String employer,
            @NotNull CvDate startDate,
            CvDate endDate
    ) {

        @JsonIgnore
        @AssertTrue(message = "endDate must not be before startDate")
        public boolean isDateRangeValid() {
            return endDate == null || startDate == null || !endDate.latestMonth().isBefore(startDate.earliestMonth());
        }

        @JsonIgnore
        public boolean isCurrent() {
            return endDate == null;
        }
    }

    public record Education(
            @NotBlank @Size(max = 200) String degree,
            @Size(max = 200) String institution,
            @Size(max = 200) String fieldOfStudy,
            CvDate startDate,
            CvDate endDate
    ) {

        @JsonIgnore
        @AssertTrue(message = "endDate must not be before startDate")
        public boolean isDateRangeValid() {
            return endDate == null || startDate == null || !endDate.latestMonth().isBefore(startDate.earliestMonth());
        }
    }

    /** A skill as the CV writes it, and the line of the CV that shows it best. */
    public record Skill(String name, String quote) {
    }

    public record Language(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 50) String proficiency
    ) {
    }
}
