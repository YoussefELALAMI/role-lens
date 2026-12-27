package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Education;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Skill;
import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.utilities.CvTechnologies;
import com.rolelens.api.job.utilities.CvText;
import com.rolelens.api.job.utilities.Words;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The grounding check: "the model reads, your code decides". The model only names the skills. The code
 * drops the ones that the CV doesn't have, adds the technologies that the model missed, and finds the line
 * that shows each skill. It also takes away the months that the CV doesn't give.
 * <p>
 * Logs counts only, never a skill, a line or the CV text.
 */
public final class ProfileGrounding {

    private static final Logger log = LoggerFactory.getLogger(ProfileGrounding.class);

    private ProfileGrounding() {
    }

    /** The profile with the skills that the CV really has, and how many names were dropped. */
    public record Result(CvProfile profile, int dropped) {
    }

    public static Result ground(CvReading reading, CvText cv) {
        Set<String> read = namesIn(reading.skills().all());
        Set<String> listed = namesIn(reading.skills().skillsSection());
        List<String> found = read.stream().filter(cv::says).toList();
        int dropped = read.size() - found.size();

        // "REST" before "REST APIs": the shorter name of a skill is found in more places.
        List<String> missed = cv.technologies().names().stream().filter(name -> !isAnEmployer(name, reading)).toList();
        List<String> names = Stream.concat(found.stream(), missed.stream())
                .sorted(Comparator.comparingInt(name -> Words.of(name).size()))
                .toList();

        List<Skill> skills = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String name : names) {
            if (seen.addAll(CvTechnologies.skillsIn(name, !listed.contains(name)))) {
                skills.add(new Skill(name, cv.bestLineWith(name)));
            }
        }

        log.info("GROUND_CV skillsRead={} skillsDropped={} skillsKept={}", read.size(), dropped, skills.size());
        CvProfile profile = new CvProfile(
                reading.experience().stream().map(job -> new Experience(job.title(), job.employer(),
                        asWritten(job.startDate(), cv), asWritten(job.endDate(), cv))).toList(),
                reading.education().stream().map(study -> new Education(study.degree(), study.institution(),
                        study.fieldOfStudy(), asWritten(study.startDate(), cv), asWritten(study.endDate(), cv))).toList(),
                skills, reading.languages());
        return new Result(profile, dropped);
    }

    /** "Support engineer, Datadog": there, it isn't a tool. */
    private static boolean isAnEmployer(String name, CvReading reading) {
        return reading.experience().stream().map(Experience::employer).filter(Objects::nonNull)
                .anyMatch(employer -> Words.of(employer).containsAll(Words.of(name)));
    }

    /** "2021 – 2025" has no month. The model is told so, and still answers January and December at times. */
    private static CvDate asWritten(CvDate date, CvText cv) {
        boolean isMadeUp = date != null && date.hasMonth() && !cv.says(date.earliestMonth());
        return isMadeUp ? CvDate.of(date.year()) : date;
    }

    private static Set<String> namesIn(List<String> skills) {
        return skills.stream().flatMap(skill -> CvTechnologies.namesIn(skill).stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
