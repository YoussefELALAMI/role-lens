package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.exception.ModelProcessingException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** The call itself (retries, errors, missing key) is covered by MistralProfileExtractorTest. */
class MistralPostingExtractorTest {

    private static final String URL = "https://mistral.test/v1/chat/completions";
    private static final String AD = "Backend Engineer\nExample Corp, Lyon\nYou know Java. Docker is a plus.";

    private static final String VALID = """
            {"documentType":"job_ad","language":"en","title":"Backend Engineer","company":"Example Corp",
             "location":"Lyon","remote":"hybrid",
             "requirements":[{"type":"technology","text":"Java","importance":"required"},
                             {"type":"technology","text":"Docker","importance":"optional"}],
             "yearsRequired":3}""";

    private static final String NOT_AN_AD = """
            {"documentType":"other","language":"fr","title":null,"company":null,"location":null,"remote":null,
             "requirements":[],"yearsRequired":null}""";

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private MockRestServiceServer server;
    private MistralPostingExtractor extractor;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://mistral.test");
        server = MockRestServiceServer.bindTo(builder).build();
        extractor = new MistralPostingExtractor(
                new MistralClient(builder.build(), mapper, validator, "key", "mistral-small-2603", Duration.ZERO),
                mapper);
    }

    private String chat(String contentJson) {
        return "{\"model\":\"mistral-small-2603\",\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5},"
                + "\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
                + mapper.writeValueAsString(contentJson) + "}}]}";
    }

    @Test
    void sendsTheAdAsDataAndReadsTheLabels() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[0].content").value(containsString("job_ad")))
                .andExpect(jsonPath("$.messages[1].content").value(allOf(
                        startsWith("<ad>\n"), containsString("You know Java."), endsWith("\n</ad>"))))
                .andExpect(jsonPath("$.response_format.json_schema.name").value("posting"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        PostingReading reading = extractor.extract(AD);

        assertThat(reading.documentType()).isEqualTo(DocumentType.JOB_AD);
        assertThat(reading.remote()).isEqualTo(RemotePolicy.HYBRID);
        assertThat(reading.yearsRequired()).isEqualTo(3);
        assertThat(reading.requirements()).containsExactly(
                new LabelledRequirement(RequirementType.TECHNOLOGY, "Java", Importance.REQUIRED),
                new LabelledRequirement(RequirementType.TECHNOLOGY, "Docker", Importance.OPTIONAL));
        server.verify();
    }

    @Test
    void acceptsATextThatIsNotAnAdWithoutASecondCall() {
        server.expect(requestTo(URL)).andRespond(withSuccess(chat(NOT_AN_AD), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract("Un article.").documentType()).isEqualTo(DocumentType.OTHER);
        server.verify();
    }

    @Test
    void asksAgainWhenALabelIsUnknown() {
        server.expect(requestTo(URL)).andRespond(withSuccess(
                chat(VALID.replace("\"optional\"", "\"maybe\"")), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(chat(VALID), MediaType.APPLICATION_JSON));

        assertThat(extractor.extract(AD).requirements()).hasSize(2);
        server.verify();
    }

    @Test
    void failsWhenTheAnswerStaysOutOfBounds() {
        String sixtyYears = chat(VALID.replace("\"yearsRequired\":3", "\"yearsRequired\":60"));
        server.expect(requestTo(URL)).andRespond(withSuccess(sixtyYears, MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[3].content").value(containsString("yearsRequired")))
                .andRespond(withSuccess(sixtyYears, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> extractor.extract(AD)).isInstanceOf(ModelProcessingException.class);
        server.verify();
    }

    // ----- the schema file and the Java records say the same thing ---------

    @Test
    void theSchemaMatchesTheRecords() {
        JsonNode schema = ModelPrompt.load("TEST", "ad", "posting", mapper).schema();
        JsonNode requirement = schema.path("properties").path("requirements").path("items");

        assertSameFields(schema, PostingReading.class);
        assertSameFields(requirement, LabelledRequirement.class);
        assertSameValues(schema.path("properties").path("documentType").path("enum"), DocumentType.values());
        assertSameValues(schema.path("properties").path("remote").path("anyOf").path(0).path("enum"),
                RemotePolicy.values());
        assertSameValues(requirement.path("properties").path("type").path("enum"), RequirementType.values());
        assertSameValues(requirement.path("properties").path("importance").path("enum"), Importance.values());
    }

    private void assertSameFields(JsonNode objectSchema, Class<? extends Record> type) {
        List<String> fields = Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
        assertThat(objectSchema.path("properties").propertyNames()).containsExactlyInAnyOrderElementsOf(fields);
        assertThat(strings(objectSchema.path("required"))).containsExactlyInAnyOrderElementsOf(fields);
    }

    private void assertSameValues(JsonNode schemaValues, Enum<?>[] constants) {
        List<String> values = Arrays.stream(constants).map(c -> mapper.valueToTree(c).asString()).toList();
        assertThat(strings(schemaValues)).containsExactlyInAnyOrderElementsOf(values);
    }

    private static List<String> strings(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }
}
