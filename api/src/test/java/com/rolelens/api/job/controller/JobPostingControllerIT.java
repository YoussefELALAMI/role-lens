package com.rolelens.api.job.controller;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.ExtractionStatus;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.support.FakePostingExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Paste → fake model → grounding → job_posting row → the page's answer, against a real Postgres. */
@Import({TestcontainersConfiguration.class, JobPostingControllerIT.FakeModel.class})
@SpringBootTest
@AutoConfigureMockMvc
class JobPostingControllerIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeModel {
        @Bean
        @Primary
        FakePostingExtractor fakePostingExtractor() {
            return new FakePostingExtractor();
        }
    }

    /** Enough text for the first lines of a test to pass for a whole ad. */
    private static final String REST_OF_THE_AD =
            "\n\nYou know Java and speak fluent English. Docker is a plus. You are curious.\n"
                    + "We build software for shops, in a team of six people. ".repeat(6);

    private static final String ACME_AD = "Senior Backend Engineer\nAcme Corp, Lyon" + REST_OF_THE_AD;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JobPostingRepository repository;

    @Autowired
    private FakePostingExtractor model;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void startEmpty() {
        // The tests of this class share one database.
        repository.deleteAll();
        model.reset();
    }

    private ResultActions paste(String text) throws Exception {
        return send(objectMapper.writeValueAsString(Map.of("source", "PASTE", "text", text)));
    }

    private ResultActions send(String json) throws Exception {
        return mockMvc.perform(post("/api/postings").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static PostingReading acmeReading() {
        return new PostingReading(DocumentType.JOB_AD, "en", "Senior Backend Engineer", "Acme Corp", "Lyon",
                RemotePolicy.HYBRID,
                List.of(new LabelledRequirement(RequirementType.TECHNOLOGY, "Java", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.TECHNOLOGY, "COBOL", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.ATTITUDE, "curious", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.LANGUAGE, "fluent English", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.TECHNOLOGY, "Docker", Importance.OPTIONAL)),
                3);
    }

    private static PostingReading reading(DocumentType type) {
        return new PostingReading(type, null, null, null, null, null, List.of(), null);
    }

    // ----- saving and listing ----------------------------------------------

    @Test
    void savesAPostingAndListsIt() throws Exception {
        paste(ACME_AD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.title").value("Senior Backend Engineer"));

        mockMvc.perform(get("/api/postings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("Senior Backend Engineer"));
    }

    @Test
    void listsNothingWhenNothingIsSaved() throws Exception {
        mockMvc.perform(get("/api/postings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void listsEveryDifferentAdNewestFirst() throws Exception {
        paste("Backend Engineer at Acme" + REST_OF_THE_AD).andExpect(status().isCreated());
        paste("Frontend Engineer at Globex" + REST_OF_THE_AD).andExpect(status().isCreated());

        mockMvc.perform(get("/api/postings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title",
                        contains("Frontend Engineer at Globex", "Backend Engineer at Acme")));
    }

    @Test
    void returnsTheFieldsTheWebAppShows() throws Exception {
        model.willReturn(acmeReading());

        paste(ACME_AD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.title").value("Senior Backend Engineer"))
                .andExpect(jsonPath("$.company").value("Acme Corp"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.text").value(ACME_AD.trim()))
                .andExpect(jsonPath("$.posting.location").value("Lyon"))
                .andExpect(jsonPath("$.posting.remote").value("hybrid"))
                .andExpect(jsonPath("$.posting.yearsRequired").value(3))
                .andExpect(jsonPath("$.posting.languagesRequired", contains("English")));

        mockMvc.perform(get("/api/postings"))
                .andExpect(jsonPath("$[0].company").value("Acme Corp"));
    }

    @Test
    void returnsAndStoresOnlyWhatTheAdReallyAsksFor() throws Exception {
        model.willReturn(acmeReading());

        // COBOL is not in the ad, and "curious" is not something a CV can show.
        paste(ACME_AD)
                .andExpect(jsonPath("$.posting.mustHaves", hasSize(2)))
                .andExpect(jsonPath("$.posting.mustHaves[0].id").value("R1"))
                .andExpect(jsonPath("$.posting.mustHaves[0].type").value("technology"))
                .andExpect(jsonPath("$.posting.mustHaves[0].text").value("Java"))
                .andExpect(jsonPath("$.posting.mustHaves[1].text").value("fluent English"))
                .andExpect(jsonPath("$.posting.niceToHaves", hasSize(1)))
                .andExpect(jsonPath("$.posting.niceToHaves[0].id").value("N1"))
                .andExpect(jsonPath("$.posting.niceToHaves[0].text").value("Docker"));

        assertThat(model.lastAdText()).isEqualTo(ACME_AD.trim());
        assertThat(repository.findAll()).singleElement().satisfies(row -> {
            assertThat(row.getExtractionStatus()).isEqualTo(ExtractionStatus.DONE);
            assertThat(row.getExtracted().get("mustHaves")).hasSize(2);
            assertThat(row.getLanguage()).isEqualTo("en");
            assertThat(row.getLocation()).isEqualTo("Lyon");
            assertThat(row.getPromptVersion()).isEqualTo(FakePostingExtractor.PROMPT_VERSION);
            assertThat(row.getSchemaVersion()).isEqualTo(ExtractedPosting.SCHEMA_VERSION);
        });
    }

    @Test
    void usesTheFirstNonBlankLineAsTheTitle() throws Exception {
        // The fake model gives no title here.
        paste("\n\n   Staff Engineer  \nBuild things" + REST_OF_THE_AD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Staff Engineer"))
                .andExpect(jsonPath("$.company").value(nullValue()));
    }

    @Test
    void storesTheTrimmedTextAndTheSourceUrl() throws Exception {
        String text = "Data Engineer\nBerlin" + REST_OF_THE_AD.stripTrailing();

        send(objectMapper.writeValueAsString(Map.of(
                "source", "PAGE", "url", "https://example.com/jobs/42", "text", "  " + text + "  ")))
                .andExpect(status().isCreated());

        assertThat(repository.findAll()).singleElement().satisfies(posting -> {
            assertThat(posting.getRawText()).isEqualTo(text);
            assertThat(posting.getSourceUrl()).isEqualTo("https://example.com/jobs/42");
            assertThat(posting.getSource().name()).isEqualTo("PAGE");
        });
    }

    @Test
    void savesAnAdThatHoldsACharacterPostgresRefuses() throws Exception {
        char nul = 0;

        paste("Backend" + nul + " Engineer" + REST_OF_THE_AD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Backend Engineer"));
    }

    // ----- texts that are not an ad ----------------------------------------

    @Test
    void refusesATextTooShortToBeAnAd() throws Exception {
        paste("Backend Engineer at Acme")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message", containsString("too short to be a job ad")));

        assertThat(repository.count()).isZero();
        assertThat(model.calls()).isZero();
    }

    @Test
    void refusesATextTooLongToBeAnAd() throws Exception {
        paste("a".repeat(30_001))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.message", containsString("30,000 characters at most")));

        assertThat(repository.count()).isZero();
        assertThat(model.calls()).isZero();
    }

    @ParameterizedTest(name = "reads a text of {0} characters")
    @ValueSource(ints = {300, 30_000})
    void acceptsBothLimits(int length) throws Exception {
        paste("a".repeat(length)).andExpect(status().isCreated());

        assertThat(model.lastAdText()).hasSize(length);
    }

    @ParameterizedTest(name = "a text of type {0}")
    @MethodSource("notAds")
    void saysSoWhenTheTextIsNotAJobAd(DocumentType type) throws Exception {
        model.willReturn(reading(type));

        paste(ACME_AD)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message", containsString("doesn't look like a job ad")));

        mockMvc.perform(get("/api/postings")).andExpect(jsonPath("$", hasSize(0)));
        assertThat(repository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getExtractionStatus()).isEqualTo(ExtractionStatus.NOT_A_JOB_AD));
    }

    static Stream<DocumentType> notAds() {
        return Stream.of(DocumentType.values()).filter(type -> type != DocumentType.JOB_AD);
    }

    @Test
    void readsARefusedTextAgainBecauseTheModelCanBeWrong() throws Exception {
        model.willReturn(reading(DocumentType.JOB_LIST));
        paste(ACME_AD).andExpect(status().is(422));

        model.willReturn(acmeReading());
        paste(ACME_AD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posting.mustHaves[0].text").value("Java"));

        mockMvc.perform(get("/api/postings")).andExpect(jsonPath("$", hasSize(1)));
        assertThat(repository.count()).isEqualTo(1);
    }

    // ----- the same ad again -----------------------------------------------

    @Test
    void savingTheSameAdTwiceGivesTheSamePosting() throws Exception {
        model.willReturn(acmeReading());
        paste(ACME_AD).andExpect(status().isCreated());
        String id = repository.findAll().getFirst().getId().toString();

        // Same words, other spacing: still the same ad.
        paste(ACME_AD.replace("\n", "\n\n"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.posting.mustHaves", hasSize(2)));

        assertThat(repository.count()).isEqualTo(1);
        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void keepsTheAdWhenTheModelFailsAndReadsItOnTheNextTry() throws Exception {
        model.willFail();
        paste(ACME_AD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Senior Backend Engineer"))
                .andExpect(jsonPath("$.posting").value(nullValue()));
        assertThat(repository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getExtractionStatus()).isEqualTo(ExtractionStatus.PENDING));

        model.willReturn(acmeReading());
        paste(ACME_AD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posting.mustHaves[0].text").value("Java"));
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void readsAnAdAgainOnceThePromptHasChanged() throws Exception {
        model.willReturn(acmeReading());
        paste(ACME_AD).andExpect(status().isCreated());

        model.changePromptTo("fake-posting-v2");
        // The new prompt can't be tried right now: the old reading is better than none.
        model.willFail();
        paste(ACME_AD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posting.yearsRequired").value(3));

        model.willReturn(reading(DocumentType.JOB_AD));
        paste(ACME_AD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posting.yearsRequired").value(nullValue()));
        assertThat(repository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getPromptVersion()).isEqualTo("fake-posting-v2"));
    }

    // ----- opening a saved ad ----------------------------------------------

    private String idOfTheOnlyAd() {
        return repository.findAll().getFirst().getId().toString();
    }

    @Test
    void opensASavedAdAsItWasReadWithoutAskingTheModel() throws Exception {
        model.willReturn(acmeReading());
        ObjectNode saved = (ObjectNode) objectMapper.readTree(
                paste(ACME_AD).andReturn().getResponse().getContentAsString());
        // The same moment, but the database writes it in another way.
        saved.remove("createdAt");

        mockMvc.perform(get("/api/postings/{postingId}", idOfTheOnlyAd()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(content().json(saved.toString()));
        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void opensAnAdThatWasNotReadYet() throws Exception {
        model.willFail();
        paste(ACME_AD).andExpect(status().isCreated());

        mockMvc.perform(get("/api/postings/{postingId}", idOfTheOnlyAd()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(ACME_AD.trim()))
                .andExpect(jsonPath("$.posting").value(nullValue()));
    }

    @Test
    void doesNotGiveAReadingThatHasAnotherShape() throws Exception {
        model.willReturn(acmeReading());
        paste(ACME_AD).andExpect(status().isCreated());
        JobPosting posting = repository.findAll().getFirst();
        posting.setSchemaVersion("0");
        repository.save(posting);

        mockMvc.perform(get("/api/postings/{postingId}", posting.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posting").value(nullValue()));
    }

    @Test
    void saysSoWhenTheAdIsNotSaved() throws Exception {
        mockMvc.perform(get("/api/postings/{postingId}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("This job ad isn't saved here. Paste it again."));
        mockMvc.perform(get("/api/postings/not-an-id")).andExpect(status().isBadRequest());
    }

    @Test
    void doesNotOpenATextThatIsNotAJobAd() throws Exception {
        model.willReturn(reading(DocumentType.JOB_LIST));
        paste(ACME_AD).andExpect(status().is(422));

        mockMvc.perform(get("/api/postings/{postingId}", idOfTheOnlyAd())).andExpect(status().isNotFound());
    }

    // ----- deleting a saved ad ---------------------------------------------

    @Test
    void deletesAnAdAndLeavesTheOthers() throws Exception {
        paste(ACME_AD).andExpect(status().isCreated());
        String id = idOfTheOnlyAd();
        paste("Frontend Engineer at Globex" + REST_OF_THE_AD).andExpect(status().isCreated());

        mockMvc.perform(delete("/api/postings/{postingId}", id))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        mockMvc.perform(get("/api/postings"))
                .andExpect(jsonPath("$[*].title", contains("Frontend Engineer at Globex")));
    }

    @Test
    void isFineWithAnAdThatIsAlreadyGone() throws Exception {
        // Deleted in another tab, for example.
        mockMvc.perform(delete("/api/postings/{postingId}", UUID.randomUUID())).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/postings/not-an-id")).andExpect(status().isBadRequest());
    }

    @Test
    void readsADeletedAdAsANewOne() throws Exception {
        paste(ACME_AD).andExpect(status().isCreated());
        mockMvc.perform(delete("/api/postings/{postingId}", idOfTheOnlyAd())).andExpect(status().isNoContent());

        paste(ACME_AD).andExpect(status().isCreated());
        assertThat(model.calls()).isEqualTo(2);
    }

    // ----- invalid requests ------------------------------------------------

    static Stream<Arguments> malformedRequests() {
        return Stream.of(
                Arguments.of("a missing source", "{\"text\": \"Backend Engineer\"}"),
                Arguments.of("an unknown source", "{\"source\": \"FAX\", \"text\": \"Backend Engineer\"}"),
                Arguments.of("malformed JSON", "{\"source\": ")
        );
    }

    @ParameterizedTest(name = "rejects {0} with 400")
    @MethodSource("malformedRequests")
    void rejectsMalformedRequestsAndStoresNothing(String description, String json) throws Exception {
        send(json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty());

        assertThat(repository.count()).isZero();
    }

    static Stream<Arguments> adsWithoutText() {
        return Stream.of(
                Arguments.of("a missing text", "{\"source\": \"PASTE\"}"),
                Arguments.of("a blank text", "{\"source\": \"PASTE\", \"text\": \"   \"}")
        );
    }

    @ParameterizedTest(name = "rejects {0} with 400")
    @MethodSource("adsWithoutText")
    void rejectsAdsWithoutTextAndStoresNothing(String description, String json) throws Exception {
        send(json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Paste the text of the job ad."));

        assertThat(repository.count()).isZero();
    }

    @Test
    void doesNotAllowPut() throws Exception {
        mockMvc.perform(put("/api/postings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void rejectsABodyThatIsNotJson() throws Exception {
        mockMvc.perform(post("/api/postings").contentType(MediaType.TEXT_PLAIN).content("Backend Engineer"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
