package com.rolelens.api.job.controller;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.repository.MatchReportRepository;
import com.rolelens.api.support.FakeMatcher;
import com.rolelens.api.support.FakePostingExtractor;
import com.rolelens.api.support.FakeProfileExtractor;
import com.rolelens.api.support.TestPdfs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Upload a CV, save an ad, compare them with a fake model: the match_report row and the answer. */
@Import({TestcontainersConfiguration.class, MatchControllerIT.FakeModels.class})
@SpringBootTest
@AutoConfigureMockMvc
class MatchControllerIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeModels {
        @Bean
        @Primary
        FakePostingExtractor fakePostingExtractor() {
            return new FakePostingExtractor();
        }

        @Bean
        @Primary
        FakeProfileExtractor fakeProfileExtractor() {
            return new FakeProfileExtractor();
        }

        @Bean
        @Primary
        FakeMatcher fakeMatcher() {
            return new FakeMatcher();
        }
    }

    // Built once: each TestPdfs call gives different bytes, and some tests need the same file twice.
    private static final byte[] JANES_CV = TestPdfs.withLines("Jane Doe",
            "Backend developer, Example Corp, January 2022 - December 2023",
            "Built a payment service with Spring Boot and Kafka",
            "Languages: French, English (C1)");
    private static final byte[] HER_OTHER_CV = TestPdfs.withLines("Jane Doe",
            "Backend developer, Example Corp, January 2022 - December 2023",
            "Spring Boot, Kafka, Kubernetes",
            "Languages: French, English (C1)");

    private static final Experience TWO_YEARS =
            new Experience("Backend developer", "Example Corp", CvDate.of(2022, 1), CvDate.of(2023, 12));

    private static final String AD = "Backend Engineer\nExample Corp, Lyon\n\n"
            + "You know Spring Boot and Kubernetes. The job asks for at least 3 years in web development. "
            + "RabbitMQ is a plus.\n"
            + "We build software for shops, in a team of six people. ".repeat(6);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JobPostingRepository postings;
    @Autowired
    private CvRepository cvs;
    @Autowired
    private CvProfileRepository profiles;
    @Autowired
    private MatchReportRepository reports;

    @Autowired
    private FakePostingExtractor postingModel;
    @Autowired
    private FakeProfileExtractor profileModel;
    @Autowired
    private FakeMatcher matcher;

    @BeforeEach
    void startEmpty() {
        // The tests of this class share one database. The reports go with the ads and the CVs they compare.
        postings.deleteAll();
        profiles.deleteAll();
        cvs.deleteAll();
        assertThat(reports.count()).isZero();

        postingModel.reset();
        postingModel.willReturn(new PostingReading(DocumentType.JOB_AD, "en", "Backend Engineer", "Example Corp",
                "Lyon", RemotePolicy.HYBRID,
                List.of(new LabelledRequirement(RequirementType.TECHNOLOGY, "Spring Boot", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.TECHNOLOGY, "Kubernetes", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.EXPERIENCE, "at least 3 years in web development",
                                Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.TECHNOLOGY, "RabbitMQ", Importance.OPTIONAL)),
                3));

        // One job of two years, and it is over: the test gives the same report in any month.
        profileModel.reset();
        profileModel.willReturn(new CvReading(List.of(TWO_YEARS), List.of(), FakeProfileExtractor.skills(),
                List.of(new Language("French", null), new Language("English", "C1"))));

        matcher.reset();
        matcher.willReturn(new MatchReading(List.of(
                new Answer("R2", 3, "Kubernetes", "It names Kubernetes.", Label.SHOWN),
                // Not used: the years come from the answers about the jobs.
                new Answer("R3", null, null, "It does not show it.", Label.ABSENT),
                new Answer("N1", null, null, "It does not mention RabbitMQ.", Label.ABSENT))));
        matcher.willReturnForTheJobs(new MatchReading(List.of(
                new Answer("R3-J1", 2, "Backend developer", "A backend job.", Label.SHOWN))));
    }

    private void upload(byte[] cv) throws Exception {
        mockMvc.perform(multipart("/api/cv").file(new MockMultipartFile("file", "jane.pdf", "application/pdf", cv)))
                .andExpect(status().isCreated());
    }

    /** Saves the ad and gives its id. */
    private String save(String ad) throws Exception {
        return read(mockMvc.perform(post("/api/postings").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("source", "PASTE", "text", ad))))
                .andExpect(status().isCreated()), "id");
    }

    private ResultActions match(String postingId) throws Exception {
        return mockMvc.perform(post("/api/postings/{postingId}/match", postingId));
    }

    private String read(ResultActions response, String field) throws Exception {
        return objectMapper.readTree(response.andReturn().getResponse().getContentAsString()).path(field).asString();
    }

    // ----- the report ------------------------------------------------------

    @Test
    void comparesTheAdWithTheCv() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);

        match(posting)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.postingId").value(posting))
                .andExpect(jsonPath("$.cvId").value(cvs.findAll().getFirst().getId().toString()))
                .andExpect(jsonPath("$.match.requirements[*].id", contains("R1", "R2", "R3", "N1")))
                // The model says that the CV names Kubernetes. It doesn't.
                .andExpect(jsonPath("$.match.requirements[*].status",
                        contains("covered", "missing", "partial", "partial")))
                .andExpect(jsonPath("$.match.requirements[0].cvQuote")
                        .value("Built a payment service with Spring Boot and Kafka"))
                .andExpect(jsonPath("$.match.requirements[1].cvQuote").value(nullValue()))
                .andExpect(jsonPath("$.match.requirements[2].reason")
                        .value("The jobs in the CV add up to 2 years. The ad asks for 3 years."))
                .andExpect(jsonPath("$.match.knockouts[*].rule", contains("years", "location")))
                .andExpect(jsonPath("$.match.knockouts[0].ok").value(true))
                .andExpect(jsonPath("$.match.knockouts[1].ok").value(nullValue()))
                // 1.5 + 0 + 2 / 2 + 1 / 2 = 3 out of 6
                .andExpect(jsonPath("$.match.fitScore").value(50));
    }

    @Test
    void savesTheReportWithTheScoreAndWhatMadeIt() throws Exception {
        upload(JANES_CV);
        match(save(AD)).andExpect(status().isCreated());

        assertThat(reports.findAll()).singleElement().satisfies(row -> {
            assertThat(row.getFitScore()).isEqualTo((short) 50);
            assertThat(row.getUnverifiedQuotes()).isEqualTo((short) 1);
            assertThat(row.getResult().path("requirements")).hasSize(4);
            assertThat(row.getModel()).isEqualTo(FakeMatcher.MODEL);
            assertThat(row.getPromptVersion()).isEqualTo(FakeMatcher.PROMPT_VERSION);
            assertThat(row.getSchemaVersion()).isEqualTo(MatchResult.SCHEMA_VERSION);
        });
    }

    @Test
    void asksTheModelAboutTheSavedAdAndTheTextOfTheCv() throws Exception {
        upload(JANES_CV);
        match(save(AD)).andExpect(status().isCreated());

        assertThat(matcher.lastJobTitle()).isEqualTo("Backend Engineer");
        // The CV names Spring Boot: no need to ask.
        assertThat(matcher.lastRequirements()).extracting(Requirement::text)
                .containsExactly("Kubernetes", "at least 3 years in web development", "RabbitMQ");
        // The years are asked again, one job at a time.
        assertThat(matcher.lastJobs()).extracting(Requirement::text).containsExactly(
                "at least 3 years in web development | in this job: Backend developer, Example Corp");
        assertThat(matcher.lastCv().numbered()).contains("3: Built a payment service with Spring Boot and Kafka");
    }

    @Test
    void doesNotAskTheModelAboutAnAdThatAsksForNothing() throws Exception {
        postingModel.reset();
        upload(JANES_CV);

        match(save(AD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.match.requirements", hasSize(0)))
                .andExpect(jsonPath("$.match.fitScore").value(nullValue()));
        assertThat(matcher.calls()).isZero();
        assertThat(reports.findAll()).singleElement().satisfies(row -> assertThat(row.getFitScore()).isNull());
    }

    // ----- once, unless something changed ----------------------------------

    @Test
    void givesTheSameReportWithoutAskingTheModelAgain() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        String first = read(match(posting).andExpect(status().isCreated()), "id");

        match(posting)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(first))
                .andExpect(jsonPath("$.match.fitScore").value(50));
        // One about the requirements, and one about the jobs.
        assertThat(matcher.calls()).isEqualTo(2);
        assertThat(reports.count()).isEqualTo(1);
    }

    @Test
    void comparesAgainWithANewPrompt() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        match(posting).andExpect(status().isCreated());

        matcher.changePromptTo("fake-match-v2");

        match(posting).andExpect(status().isCreated());
        assertThat(reports.findAll()).extracting(row -> row.getPromptVersion())
                .containsExactlyInAnyOrder(FakeMatcher.PROMPT_VERSION, "fake-match-v2");
    }

    @Test
    void comparesWithTheLastCvUploaded() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        String first = read(match(posting).andExpect(status().isCreated()), "id");

        // The other CV does name Kubernetes: 4.5 out of 6.
        upload(HER_OTHER_CV);
        match(posting).andExpect(status().isCreated()).andExpect(jsonPath("$.match.fitScore").value(75));

        // Back to the first one: its report is still there.
        upload(JANES_CV);
        match(posting).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(first));
        assertThat(matcher.calls()).isEqualTo(4);
    }

    @Test
    void countsTheYearsOnceTheCvCouldBeRead() throws Exception {
        profileModel.willFail();
        upload(JANES_CV);
        String posting = save(AD);
        // Without a list of jobs, the years are one requirement like the others.
        matcher.willReturn(new MatchReading(List.of(
                new Answer("R3", 2, "Backend developer", "A backend job.", Label.SHOWN))));
        match(posting).andExpect(status().isCreated())
                .andExpect(jsonPath("$.match.requirements[2].status").value("to_check"));
        assertThat(matcher.lastJobs()).isNull();

        profileModel.willReturn(new CvReading(
                List.of(TWO_YEARS), List.of(), FakeProfileExtractor.skills(), List.of()));
        upload(JANES_CV);
        match(posting).andExpect(status().isCreated())
                .andExpect(jsonPath("$.match.requirements[2].status").value("partial"));
    }

    @Test
    void comparesAgainWhenTheTextOfTheSameCvIsReadBetter() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        match(posting).andExpect(status().isCreated());

        // What an earlier version of RoleLens had stored for this PDF.
        cvs.findAll().forEach(cv -> {
            cv.uploadAgain("jane.pdf", "Jane Doe\nBackend developer,Kubernetes");
            cvs.save(cv);
        });

        match(posting).andExpect(status().isCreated());
        assertThat(reports.count()).isEqualTo(2);
    }

    @Test
    void doesNotCompareAgainWhenOnlyTheListOfSkillsChanges() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        match(posting).andExpect(status().isCreated());

        // The same PDF, read again by a model that names one more skill.
        profileModel.willReturn(new CvReading(List.of(TWO_YEARS), List.of(), FakeProfileExtractor.skills("payment"),
                List.of(new Language("French", null), new Language("English", "C1"))));
        upload(JANES_CV);

        match(posting).andExpect(status().isOk());
        assertThat(matcher.calls()).isEqualTo(2);
    }

    // ----- a deleted ad ----------------------------------------------------

    @Test
    void deletesTheReportsOfAnAdWithIt() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        match(posting).andExpect(status().isCreated());

        mockMvc.perform(delete("/api/postings/{postingId}", posting)).andExpect(status().isNoContent());

        assertThat(reports.count()).isZero();
        assertThat(cvs.count()).isEqualTo(1);
        match(posting).andExpect(status().isNotFound());
    }

    @Test
    void saysThatTheAdIsGoneWhenItIsDeletedDuringTheComparison() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        matcher.meanwhile(() -> postings.deleteById(UUID.fromString(posting)));

        match(posting)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("isn't saved")));
        assertThat(reports.count()).isZero();
    }

    // ----- what stops a comparison -----------------------------------------

    @Test
    void asksForTheCvFirst() throws Exception {
        match(save(AD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Upload your CV first")));
    }

    @Test
    void refusesAnAdThatIsNotSaved() throws Exception {
        upload(JANES_CV);

        match(UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("isn't saved")));
        match("not-an-id").andExpect(status().isBadRequest());
    }

    @Test
    void refusesAnAdThatWasNotRead() throws Exception {
        upload(JANES_CV);
        postingModel.willFail();

        match(save(AD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("hasn't been read yet")));
        assertThat(matcher.calls()).isZero();
    }

    @Test
    void savesNothingWhenTheModelFailsAndWorksTheNextTime() throws Exception {
        upload(JANES_CV);
        String posting = save(AD);
        matcher.willFail();

        match(posting)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(containsString("Try again in a minute")));
        assertThat(reports.count()).isZero();

        matcher.willReturn(new MatchReading(List.of()));
        match(posting).andExpect(status().isCreated());
    }
}
