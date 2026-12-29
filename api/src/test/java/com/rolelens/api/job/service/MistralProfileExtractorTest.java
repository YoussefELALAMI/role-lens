package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Education;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.exception.ModelProcessingException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

import static com.rolelens.api.support.SchemaAssertions.assertSameFields;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MistralProfileExtractorTest {

    private static final String CV = "Backend developer\nJava, Spring Boot since 2021\nBuilt REST APIs";

    private static final String VALID = """
            {"experience":[{"title":"Backend developer","employer":"Acme","startDate":"2021-03",
             "endDate":null}],
             "education":[],
             "skills":{"jobs":["Java","REST APIs"],"projects":[],"education":[],"skillsSection":["Java"]},
             "languages":[{"name":"French","proficiency":"native"}]}""";

    // endDate before startDate: breaks the date-range rule
    private static final String INVALID = """
            {"experience":[{"title":"Dev","employer":null,"startDate":"2022-05",
             "endDate":"2021-01"}],
             "education":[],
             "skills":{"jobs":[],"projects":[],"education":[],"skillsSection":[]},"languages":[]}""";

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private MockRestServiceServer server;

    private MistralProfileExtractor extractor(String apiKey) {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://mistral.test");
        server = MockRestServiceServer.bindTo(builder).build();
        return new MistralProfileExtractor(
                builder.build(), mapper, validator, apiKey, "mistral-small-2603", Duration.ZERO);
    }

    private String chat(String contentJson) {
        return "{\"model\":\"mistral-small-2603\",\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5},"
                + "\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
                + mapper.writeValueAsString(contentJson) + "}}]}";
    }

    @BeforeEach
    void reset() {
        server = null;
    }

    @Test
    void returnsTheReadingAndSendsAStrictJsonSchemaRequest() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer key"))
                .andExpect(jsonPath("$.model").value("mistral-small-2603"))
                .andExpect(jsonPath("$.max_tokens").value(8000))
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[1].content").value(containsString("<cv>")))
                .andExpect(content().string(containsString("Spring Boot since 2021")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        CvReading reading = extractor.extract(CV);

        assertThat(reading.experience()).singleElement().satisfies(e -> {
            assertThat(e.startDate()).isEqualTo(CvDate.of(2021, 3));
            assertThat(e.isCurrent()).isTrue();
        });
        assertThat(reading.skills().all()).containsExactly("Java", "REST APIs");
        server.verify();
    }

    @Test
    void keepsAYearOnlyDateAsAYear() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(VALID.replace("\"2021-03\"", "\"2021\"")), MediaType.APPLICATION_JSON));

        CvReading reading = extractor.extract(CV);

        assertThat(reading.experience().getFirst().startDate()).isEqualTo(CvDate.of(2021));
        server.verify();
    }

    @Test
    void retriesWhenADateIsNotYearOrYearMonth() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(VALID.replace("\"2021-03\"", "\"March 2021\"")), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract(CV).experience().getFirst().startDate()).isEqualTo(CvDate.of(2021, 3));
        server.verify();
    }

    @Test
    void retriesOnceWithTheViolationsWhenTheOutputIsInvalid() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(INVALID), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andExpect(jsonPath("$.messages[3].role").value("user"))
                .andExpect(jsonPath("$.messages[3].content")
                        .value(containsString("endDate must not be before startDate")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract(CV).skills().all()).hasSize(2);
        server.verify();
    }

    @Test
    void failsAfterOneRetryWhenTheOutputStaysInvalid() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(INVALID), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat("not json"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> extractor.extract(CV)).isInstanceOf(ModelProcessingException.class);
        server.verify();
    }

    @Test
    void retriesWhenAPartOfTheSkillsIsMissing() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(VALID.replace("\"projects\":[],", "")), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andExpect(jsonPath("$.messages[3].content").value(containsString("projects")))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract(CV).skills().projects()).isEmpty();
        server.verify();
    }

    @Test
    void retriesOnceOnAServerError() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract(CV).experience()).hasSize(1);
        server.verify();
    }

    @Test
    void doesNotRetryOnAnAuthError() {
        MistralProfileExtractor extractor = extractor("key");
        server.expect(requestTo("https://mistral.test/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> extractor.extract(CV)).isInstanceOf(ModelProcessingException.class);
        server.verify();
    }

    @Test
    void failsWithoutCallingTheModelWhenTheKeyIsMissing() {
        MistralProfileExtractor extractor = extractor("");

        assertThatThrownBy(() -> extractor.extract(CV)).isInstanceOf(ModelProcessingException.class);
        server.verify();
    }

    @Test
    void asksForExactlyWhatTheReadingHolds() {
        JsonNode schema = ModelPrompt.load("TEST", List.of("cv"), "cv-profile", mapper).schema();
        JsonNode fields = schema.path("properties");

        assertSameFields(schema, CvReading.class);
        assertSameFields(fields.path("experience").path("items"), Experience.class);
        assertSameFields(fields.path("education").path("items"), Education.class);
        assertSameFields(fields.path("skills"), CvReading.Skills.class);
        assertSameFields(fields.path("languages").path("items"), Language.class);
    }
}
