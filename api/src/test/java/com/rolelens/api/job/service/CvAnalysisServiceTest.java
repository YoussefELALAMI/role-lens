package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvAnalysisResult;
import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Skill;
import com.rolelens.api.job.entity.CvProfileEntity;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.support.FakeProfileExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CvAnalysisServiceTest {

    private static final UUID CV_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Clock DEC_2026 = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
    private static final String CV_TEXT = """
            Software Engineer, Sopra Steria, since 2025-01
            Test automation in Java and Kafka.
            """;

    @Mock
    private CvProfileRepository repository;

    private final FakeProfileExtractor model = new FakeProfileExtractor();
    private CvAnalysisService service;

    @BeforeEach
    void setUp() {
        service = new CvAnalysisService(model, repository, JsonMapper.builder().build(), DEC_2026);
        lenient().when(repository.findById(any())).thenReturn(Optional.empty());
    }

    private static CvProfile profile(Skill... skills) {
        return new CvProfile(
                List.of(new Experience("Software Engineer", "Sopra Steria", CvDate.of(2025, 1), null, null)),
                List.of(),
                List.of(skills),
                List.of());
    }

    private CvProfileEntity savedRow() {
        ArgumentCaptor<CvProfileEntity> saved = ArgumentCaptor.forClass(CvProfileEntity.class);
        verify(repository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void sendsTheCvTextToTheModel() {
        service.analyze(CV_ID, CV_TEXT);

        assertThat(model.lastCvText()).isEqualTo(CV_TEXT);
    }

    @Test
    void dropsTheSkillTheCvDoesNotShow() {
        model.willReturn(profile(
                new Skill("Java", "Test automation in Java"),
                new Skill("Hibernate", "Spring Data JPA with Hibernate")));

        CvAnalysisResult result = service.analyze(CV_ID, CV_TEXT);

        assertThat(result.profile().get("skills")).hasSize(1);
        assertThat(result.profile().get("skills").get(0).get("name").asString()).isEqualTo("Java");
        assertThat(savedRow().getProfile()).isEqualTo(result.profile());
    }

    @Test
    void savesTheProfileWithItsVersionsAndExperienceMonths() {
        model.willReturn(profile(new Skill("Kafka", "in Java and Kafka")));

        service.analyze(CV_ID, CV_TEXT);

        CvProfileEntity row = savedRow();
        assertThat(row.getCvId()).isEqualTo(CV_ID);
        assertThat(row.getPromptVersion()).isEqualTo(FakeProfileExtractor.PROMPT_VERSION);
        assertThat(row.getSchemaVersion()).isEqualTo(CvProfile.SCHEMA_VERSION);
        // 2025-01 to 2026-12, ongoing.
        assertThat(row.getExperienceMonths()).isEqualTo(24);
        assertThat(row.getCreatedAt().toInstant()).isEqualTo(Instant.parse("2026-12-07T10:00:00Z"));
    }

    @Test
    void writesDatesAsYearAndMonth() {
        model.willReturn(profile());

        CvAnalysisResult result = service.analyze(CV_ID, CV_TEXT);

        assertThat(result.profile().get("experience").get(0).get("startDate").asString()).isEqualTo("2025-01");
    }

    @Test
    void replacesTheExistingRowOfARe_uploadedCv() {
        CvProfileEntity existing = new CvProfileEntity(CV_ID);
        when(repository.findById(CV_ID)).thenReturn(Optional.of(existing));
        model.willReturn(profile(new Skill("Java", "automation in Java")));

        service.analyze(CV_ID, CV_TEXT);

        assertThat(savedRow()).isSameAs(existing);
        assertThat(existing.getProfile().get("skills")).hasSize(1);
    }

    @Test
    void leavesTheAtsFieldsToM1_1() {
        CvAnalysisResult result = service.analyze(CV_ID, CV_TEXT);

        assertThat(result.atsView()).isNull();
        assertThat(result.atsFindings()).isNull();
    }

    @Test
    void savesNothingWhenTheModelFails() {
        model.willFail();

        assertThatThrownBy(() -> service.analyze(CV_ID, CV_TEXT)).isInstanceOf(ModelProcessingException.class);
        verify(repository, never()).save(any());
    }
}
