package com.rolelens.api.job.controller;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Skill;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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

    @BeforeEach
    void cleanDatabase() {
        profileRepository.deleteAll();
        cvRepository.deleteAll();
    }

    // Built once: each TestPdfs call gives different bytes, and re-upload tests need the same file.
    private static final byte[] JANES_CV =
            TestPdfs.withLines("Jane Doe", "Backend Engineer at Acme since 2024-01", "Java, Spring Boot, Kafka");

    private static MockMultipartFile janesCv() {
        return new MockMultipartFile("file", "jane.pdf", "application/pdf", JANES_CV);
    }

    private static CvProfile profile(Skill... skills) {
        return new CvProfile(
                List.of(new Experience("Backend Engineer", "Acme", CvDate.of(2024, 1), null, null)),
                List.of(), List.of(skills), List.of());
    }

    @Test
    void returnsAndStoresOnlyTheGroundedSkills() throws Exception {
        model.willReturn(profile(
                new Skill("Kafka", "java, spring boot, KAFKA"),
                new Skill("Hibernate", "Hibernate ORM")));

        mockMvc.perform(multipart("/api/cv").file(janesCv()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile.skills", hasSize(1)))
                .andExpect(jsonPath("$.profile.skills[0].name").value("Kafka"))
                .andExpect(jsonPath("$.profile.skills[0].quote").value("java, spring boot, KAFKA"))
                .andExpect(jsonPath("$.profile.experience[0].startDate").value("2024-01"));

        assertThat(profileRepository.findAll()).singleElement().satisfies(row -> {
            assertThat(row.getCvId()).isEqualTo(cvRepository.findAll().getFirst().getId());
            assertThat(row.getProfile().get("skills")).hasSize(1);
            assertThat(row.getPromptVersion()).isEqualTo(FakeProfileExtractor.PROMPT_VERSION);
            assertThat(row.getSchemaVersion()).isEqualTo(CvProfile.SCHEMA_VERSION);
            assertThat(row.getExperienceMonths()).isPositive();
        });
    }

    @Test
    void reUploadingTheSameCvReplacesItsProfile() throws Exception {
        model.willReturn(profile(new Skill("Java", "Java, Spring Boot")));
        mockMvc.perform(multipart("/api/cv").file(janesCv())).andExpect(status().isCreated());

        model.willReturn(profile(new Skill("Java", "Java, Spring Boot"), new Skill("Kafka", "Spring Boot, Kafka")));
        mockMvc.perform(multipart("/api/cv").file(janesCv())).andExpect(status().isCreated());

        assertThat(cvRepository.count()).isEqualTo(1);
        assertThat(profileRepository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getProfile().get("skills")).hasSize(2));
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
}
