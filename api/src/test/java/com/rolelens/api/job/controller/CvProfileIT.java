package com.rolelens.api.job.controller;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.repository.CvRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Upload → fake model → grounding → cv_profile row, against a real Postgres. */
@Import({TestcontainersConfiguration.class, CvProfileIT.FakeModel.class})
@SpringBootTest
@AutoConfigureMockMvc
class CvProfileIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeModel {
        @Bean
        @Primary
        FakeProfileExtractor fakeProfileExtractor() {
            return new FakeProfileExtractor();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CvRepository cvRepository;

    @Autowired
    private CvProfileRepository profileRepository;

    @Autowired
    private FakeProfileExtractor model;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void startEmpty() {
        profileRepository.deleteAll();
        cvRepository.deleteAll();
        model.reset();
    }

    // Built once: each TestPdfs call gives different bytes, and re-upload tests need the same file.
    private static final byte[] JANES_CV =
            TestPdfs.withLines("Jane Doe", "Backend Engineer at Acme since 2024-01", "Java, Spring Boot, Kafka");

    private static MockMultipartFile janesCv() {
        return new MockMultipartFile("file", "jane.pdf", "application/pdf", JANES_CV);
    }

    private static CvReading reading(String... skills) {
        return new CvReading(
                List.of(new Experience("Backend Engineer", "Acme", CvDate.of(2024, 1), null)),
                List.of(), FakeProfileExtractor.skills(skills), List.of());
    }

    private String upload(MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart("/api/cv").file(file))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void returnsAndStoresTheSkillsThatTheCvReallyHas() throws Exception {
        model.willReturn(reading("Kafka", "Hibernate"));

        // No Hibernate in the CV. The model forgot the two others.
        mockMvc.perform(multipart("/api/cv").file(janesCv()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("jane.pdf"))
                .andExpect(jsonPath("$.profile.skills[*].name", contains("Kafka", "Java", "Spring Boot")))
                .andExpect(jsonPath("$.profile.skills[0].quote").value("Java, Spring Boot, Kafka"))
                .andExpect(jsonPath("$.profile.experience[0].startDate").value("2024-01"))
                .andExpect(jsonPath("$.outdated").value(false));

        assertThat(profileRepository.findAll()).singleElement().satisfies(row -> {
            assertThat(row.getCvId()).isEqualTo(cvRepository.findAll().getFirst().getId());
            assertThat(row.getProfile().get("skills")).hasSize(3);
            assertThat(row.getPromptVersion()).isEqualTo(FakeProfileExtractor.PROMPT_VERSION);
            assertThat(row.getSchemaVersion()).isEqualTo(CvProfile.SCHEMA_VERSION);
            assertThat(row.getExperienceMonths()).isPositive();
        });
    }

    @Test
    void reUploadingTheSameCvReplacesItsProfile() throws Exception {
        model.willReturn(reading());
        upload(janesCv());

        model.willReturn(reading("Backend"));
        upload(janesCv());

        assertThat(cvRepository.count()).isEqualTo(1);
        assertThat(profileRepository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getProfile().get("skills").findValuesAsString("name"))
                        .containsExactly("Backend", "Java", "Kafka", "Spring Boot"));
    }

    @Test
    void stillReturnsTheCvWhenTheModelFails() throws Exception {
        model.willFail();

        mockMvc.perform(multipart("/api/cv").file(janesCv()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rawText").exists())
                .andExpect(jsonPath("$.profile").value(nullValue()));

        assertThat(cvRepository.count()).isEqualTo(1);
        assertThat(profileRepository.count()).isZero();
    }

    // ----- the CV is kept for the next visit -------------------------------

    @Test
    void hasNothingToGiveBeforeTheFirstUpload() throws Exception {
        mockMvc.perform(get("/api/cv/current")).andExpect(status().isNoContent()).andExpect(content().string(""));
    }

    @Test
    void givesTheLastCvUploadedAsTheUploadDid() throws Exception {
        model.willReturn(reading("Kafka"));
        upload(janesCv());
        String last = upload(new MockMultipartFile("file", "jane-2.pdf", "application/pdf",
                TestPdfs.withLines("Jane Doe", "Python")));

        mockMvc.perform(get("/api/cv/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("jane-2.pdf"))
                .andExpect(content().json(last));
        assertThat(model.calls()).isEqualTo(2);
    }

    @Test
    void uploadingAnEarlierCvMakesItTheCurrentOneAgain() throws Exception {
        upload(janesCv());
        upload(new MockMultipartFile("file", "jane-2.pdf", "application/pdf", TestPdfs.withLines("Jane Doe")));
        upload(janesCv());

        mockMvc.perform(get("/api/cv/current")).andExpect(jsonPath("$.fileName").value("jane.pdf"));
    }

    @Test
    void keepsTheLastReadingWhenTheModelFailsOnTheSameCv() throws Exception {
        model.willReturn(reading("Kafka"));
        upload(janesCv());

        model.willFail();
        mockMvc.perform(multipart("/api/cv").file(janesCv()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile.skills", hasSize(3)));
    }

    @Test
    void givesTheReadingOfAnEarlierVersionAndSaysThatItIsOutdated() throws Exception {
        upload(janesCv());
        // As it was stored before: the jobs had a description, and the model chose the quote.
        ObjectNode before = (ObjectNode) objectMapper.readTree("""
                {"experience":[{"title":"Backend Engineer","employer":"Acme","startDate":"2024-01","endDate":null,
                                "description":"Built things."}],
                 "education":[],"skills":[{"name":"Java","quote":"Java, Spring"}],"languages":[]}""");
        profileRepository.findAll().forEach(row -> {
            row.replace(before, 36, "cv-profile-v3", CvProfile.SCHEMA_VERSION, OffsetDateTime.now());
            profileRepository.save(row);
        });

        mockMvc.perform(get("/api/cv/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rawText", containsString("Jane Doe")))
                .andExpect(jsonPath("$.profile.skills[*].name", contains("Java")))
                .andExpect(jsonPath("$.outdated").value(true));
        // The match reads it too.
        assertThat(objectMapper.treeToValue(before, CvProfile.class).experience()).containsExactly(
                new Experience("Backend Engineer", "Acme", CvDate.of(2024, 1), null));

        // Uploading it again brings it up to date.
        upload(janesCv());
        mockMvc.perform(get("/api/cv/current")).andExpect(jsonPath("$.outdated").value(false));
    }
}
