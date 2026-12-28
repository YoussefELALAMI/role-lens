package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.utilities.CvText;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rolelens.api.support.SchemaAssertions.assertSameFields;
import static com.rolelens.api.support.SchemaAssertions.assertSameValues;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** The call itself (retries, errors, missing key) is covered by MistralProfileExtractorTest. */
class MistralMatcherTest {

    private static final String URL = "https://mistral.test/v1/chat/completions";

    private static final Requirement SPRING = new Requirement("R1", RequirementType.TECHNOLOGY, "Spring Boot");
    private static final Requirement YEARS =
            new Requirement("R2", RequirementType.EXPERIENCE, "at least 6 years of\n  experience");
    private static final Requirement DOCKER = new Requirement("N1", RequirementType.TECHNOLOGY, "Docker");
    private static final List<Requirement> REQUIREMENTS = List.of(SPRING, YEARS, DOCKER);

    private static final CvText CV =
            CvText.of("Jane Doe\n\nBackend developer, Example Corp\nSpring Boot, Kafka");

    private static final String VALID = answers("R1", "R2", "N1");

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private MockRestServiceServer server;
    private MistralMatcher matcher;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://mistral.test");
        server = MockRestServiceServer.bindTo(builder).build();
        matcher = new MistralMatcher(
                new MistralClient(builder.build(), mapper, validator, "key", "mistral-small-2603", Duration.ZERO),
                mapper);
    }

    /** An answer with one entry for each of these ids. */
    private static String answers(String... ids) {
        return Stream.of(ids).map(id -> """
                        {"id":"%s","line":2,"words":"Backend developer","reason":"It shows %s.","label":"shown"}"""
                        .formatted(id, id))
                .collect(Collectors.joining(",", "{\"requirements\":[", "]}"));
    }

    private String chat(String contentJson) {
        return "{\"model\":\"mistral-small-2603\",\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5},"
                + "\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
                + mapper.writeValueAsString(contentJson) + "}}]}";
    }

    @Test
    void sendsTheRequirementsAndTheNumberedCvAsData() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[1].content").value("""
                        <requirements>
                        Job: Backend Engineer
                        R1 | technology | Spring Boot
                        R2 | experience | at least N years of experience
                        N1 | technology | Docker
                        </requirements>
                        <cv>
                        1: Jane Doe
                        2: Backend developer, Example Corp
                        3: Spring Boot, Kafka
                        </cv>"""))
                .andExpect(jsonPath("$.response_format.json_schema.name").value("match"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        MatchReading reading = matcher.match("Backend Engineer", REQUIREMENTS, CV);

        assertThat(reading.requirements()).hasSize(3)
                .contains(new Answer("R2", 2, "Backend developer", "It shows R2.", Label.SHOWN));
        server.verify();
    }

    @Test
    void saysWhenTheAdGivesNoTitle() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[1].content").value(containsString("\nJob: not given\n")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        matcher.match(null, REQUIREMENTS, CV);
        server.verify();
    }

    @Test
    void asksAboutTheJobsInACallOfTheirOwn() {
        // The code settled the first job.
        List<Requirement> questions = List.of(
                new Requirement("R2-J2", RequirementType.EXPERIENCE,
                        "at least 6 years of\n  experience | in this job: Backend developer, Example Corp (lines 2 to 3)"),
                new Requirement("N1-J2", RequirementType.EXPERIENCE,
                        "2 ans en Java | in this job: Backend developer, Example Corp (lines 2 to 3)"));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[1].content").value("""
                        <questions>
                        Job: Backend Engineer
                        Q1 | at least N years of experience | in this job: Backend developer, Example Corp (lines 2 to 3)
                        Q2 | N ans en Java | in this job: Backend developer, Example Corp (lines 2 to 3)
                        </questions>
                        <cv>
                        1: Jane Doe
                        2: Backend developer, Example Corp
                        3: Spring Boot, Kafka
                        </cv>"""))
                .andExpect(jsonPath("$.response_format.json_schema.name").value("match_jobs"))
                .andRespond(withSuccess(chat(answers("Q1", "Q2")), MediaType.APPLICATION_JSON));

        assertThat(matcher.compareJobs("Backend Engineer", questions, CV).requirements()).containsExactly(
                new Answer("R2-J2", 2, "Backend developer", "It shows Q1.", Label.SHOWN),
                new Answer("N1-J2", 2, "Backend developer", "It shows Q2.", Label.SHOWN));
        server.verify();
    }

    @ParameterizedTest(name = "answers about {0}")
    @ValueSource(strings = {
            "R1 N1",        // one is missing
            "R1 R2 R2 N1",  // one comes twice
            "R1 R2 N1 N9",  // one doesn't exist
    })
    void asksAgainWhenTheAnswerDoesNotCoverEveryRequirementOnce(String ids) {
        server.expect(requestTo(URL))
                .andRespond(withSuccess(chat(answers(ids.split(" "))), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[3].content").value(containsString(
                        "requirements must have one entry for each of these ids and no other: R1, R2, N1")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(matcher.match("Backend Engineer", REQUIREMENTS, CV).requirements()).hasSize(3);
        server.verify();
    }

    @Test
    void failsWhenARequirementStaysUnanswered() {
        // The answer is about R1, R2 and N1, but only R1 was asked.
        server.expect(requestTo(URL)).andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[3].content").value(containsString(
                        "requirements must have one entry for each of these ids and no other: R1")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> matcher.match("Backend Engineer", List.of(SPRING), CV))
                .isInstanceOf(ModelProcessingException.class);
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"match", "match-jobs"})
    void theSchemasMatchTheRecords(String prompt) {
        JsonNode schema = ModelPrompt.load("TEST", List.of("requirements", "cv"), prompt, mapper).schema();
        JsonNode answer = schema.path("properties").path("requirements").path("items");

        assertSameFields(schema, MatchReading.class);
        assertSameFields(answer, Answer.class);
        assertSameValues(answer.path("properties").path("label").path("enum"), Label.values());
    }
}
