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
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Matcher on Mistral (ADR-002). The call, the retry and the logs are in {@link MistralClient}. */
@Service
public class MistralMatcher implements Matcher {

    /** For both prompts. v2: the jobs have one of their own. The one for the requirements is still the first. */
    public static final String PROMPT_VERSION = "match-v2";

    private final MistralClient client;
    private final ModelPrompt prompt;
    private final ModelPrompt jobsPrompt;

    MistralMatcher(MistralClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.prompt = ModelPrompt.load("MATCH", List.of("requirements", "cv"), "match", objectMapper);
        this.jobsPrompt = ModelPrompt.load("MATCH_JOBS", List.of("questions", "cv"), "match-jobs", objectMapper);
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
        List<String> ids = requirements.stream().map(Requirement::id).toList();
        return client.read(prompt,
                List.of(list(jobTitle, requirements.stream().map(MistralMatcher::line)), cv.numbered()),
                MatchReading.class, answer -> missingOrUnknownIds(answer, ids));
    }

    @Override
    public MatchReading compareJobs(String jobTitle, List<Requirement> questions, CvText cv) {
        // "Q1" and not "R2-J1": the code settles some jobs by itself, and the model filled the gaps in the ids.
        List<String> ids = IntStream.rangeClosed(1, questions.size()).mapToObj(i -> "Q" + i).toList();
        Stream<String> lines = IntStream.range(0, questions.size())
                .mapToObj(i -> ids.get(i) + " | " + textOf(questions.get(i)));
        MatchReading reading = client.read(jobsPrompt, List.of(list(jobTitle, lines), cv.numbered()),
                MatchReading.class, answer -> missingOrUnknownIds(answer, ids));
        return new MatchReading(reading.requirements().stream()
                .map(answer -> withId(questions.get(ids.indexOf(answer.id())).id(), answer))
                .toList());
    }

    private static Answer withId(String id, Answer answer) {
        return new Answer(id, answer.line(), answer.words(), answer.reason(), answer.label());
    }

    /** "Job: Backend Engineer", then the lines: "R1 | technology | Java". */
    private static String list(String jobTitle, Stream<String> lines) {
        return "Job: " + (jobTitle == null ? "not given" : oneLine(jobTitle)) + "\n"
                + lines.collect(Collectors.joining("\n"));
    }

    private static String line(Requirement requirement) {
        return String.join(" | ", requirement.id(),
                requirement.type().name().toLowerCase(Locale.ROOT), textOf(requirement));
    }

    private static String textOf(Requirement requirement) {
        return oneLine(requirement.type() == RequirementType.EXPERIENCE
                ? RequiredExperience.withoutNumber(requirement.text())
                : requirement.text());
    }

    private static String oneLine(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    /** Every id must come back once, and nothing else. */
    private static List<String> missingOrUnknownIds(MatchReading answer, List<String> asked) {
        List<String> answered = answer.requirements().stream().map(Answer::id).sorted().toList();
        return answered.equals(asked.stream().sorted().toList()) ? List.of()
                : List.of("requirements must have one entry for each of these ids and no other: "
                        + String.join(", ", asked));
    }
}
