package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.utilities.CvText;
import com.rolelens.api.job.utilities.RequiredExperience;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Matcher on Mistral (ADR-002). The call, the retry and the logs are in {@link MistralClient}. */
@Service
public class MistralMatcher implements Matcher {

    public static final String PROMPT_VERSION = "match-v1";

    private final MistralClient client;
    private final ModelPrompt prompt;

    MistralMatcher(MistralClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.prompt = ModelPrompt.load("MATCH", List.of("requirements", "cv"), "match", objectMapper);
    }

    @Override
    public String promptVersion() {
        return PROMPT_VERSION;
    }

    @Override
    public String model() {
        return client.model();
    }

    @Override
    public MatchReading match(String jobTitle, List<Requirement> requirements, CvText cv) {
        return client.read(prompt, List.of(list(jobTitle, requirements), cv.numbered()), MatchReading.class,
                answer -> missingOrUnknownIds(answer, requirements));
    }

    /** "Job: Backend Engineer", then "R1 | technology | Java", one requirement per line. */
    private static String list(String jobTitle, List<Requirement> requirements) {
        return "Job: " + (jobTitle == null ? "not given" : oneLine(jobTitle)) + "\n"
                + requirements.stream().map(MistralMatcher::line).collect(Collectors.joining("\n"));
    }

    private static String line(Requirement requirement) {
        String text = requirement.type() == RequirementType.EXPERIENCE
                ? RequiredExperience.withoutNumber(requirement.text())
                : requirement.text();
        return String.join(" | ", requirement.id(),
                requirement.type().name().toLowerCase(Locale.ROOT), oneLine(text));
    }

    private static String oneLine(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    /** Every requirement must come back once, and nothing else. */
    private static List<String> missingOrUnknownIds(MatchReading answer, List<Requirement> requirements) {
        List<String> answered = answer.requirements().stream().map(Answer::id).sorted().toList();
        List<String> asked = requirements.stream().map(Requirement::id).toList();
        return answered.equals(asked.stream().sorted().toList()) ? List.of()
                : List.of("requirements must have one entry for each of these ids and no other: "
                        + String.join(", ", asked));
    }
}
