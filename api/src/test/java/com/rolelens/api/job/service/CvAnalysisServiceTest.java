package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvAnalysisResult;
import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvReading;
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
import java.time.OffsetDateTime;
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
            Backend developer, Example Corp, since 2025-01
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

    private static CvReading reading(String... skills) {
        return new CvReading(
                List.of(new Experience("Backend developer", "Example Corp", CvDate.of(2025, 1), null)),
                List.of(),
                FakeProfileExtractor.skills(skills),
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
    void keepsTheSkillsThatTheCvHas() {
        model.willReturn(reading("Java", "Hibernate"));

        CvAnalysisResult result = service.analyze(CV_ID, CV_TEXT);

        // The model forgot Kafka, which the CV names.
        assertThat(result.profile().get("skills").findValuesAsString("name")).containsExactly("Java", "Kafka");
        assertThat(savedRow().getProfile()).isEqualTo(result.profile());
    }

    @Test
    void savesTheProfileWithItsVersionsAndExperienceMonths() {
        model.willReturn(reading("Kafka"));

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
        model.willReturn(reading());

        CvAnalysisResult result = service.analyze(CV_ID, CV_TEXT);

        assertThat(result.profile().get("experience").get(0).get("startDate").asString()).isEqualTo("2025-01");
    }

    @Test
    void replacesTheExistingRowOfARe_uploadedCv() {
        CvProfileEntity existing = new CvProfileEntity(CV_ID);
        when(repository.findById(CV_ID)).thenReturn(Optional.of(existing));
        model.willReturn(reading("Java"));

        service.analyze(CV_ID, CV_TEXT);

        assertThat(savedRow()).isSameAs(existing);
        assertThat(existing.getProfile().get("skills")).hasSize(2);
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

    // ----- what was read before --------------------------------------------

    private CvProfileEntity storedRow(String promptVersion, String schemaVersion) {
        CvProfileEntity row = new CvProfileEntity(CV_ID);
        row.replace(JsonMapper.builder().build().createObjectNode(), 0, promptVersion, schemaVersion, OffsetDateTime.now());
        when(repository.findById(CV_ID)).thenReturn(Optional.of(row));
        return row;
    }

    @Test
    void givesTheLastReadingAndSaysWhenItIsOutdated() {
        CvProfileEntity row = storedRow(FakeProfileExtractor.PROMPT_VERSION, CvProfile.SCHEMA_VERSION);

        assertThat(service.lastReadingOf(CV_ID)).contains(row);
        assertThat(service.isOutdated(row)).isFalse();

        model.changePromptTo("fake-prompt-v2");
        assertThat(service.isOutdated(row)).isTrue();
    }

    @Test
    void leavesOutAReadingThatThisVersionCannotRead() {
        storedRow(FakeProfileExtractor.PROMPT_VERSION, "0");

        assertThat(service.lastReadingOf(CV_ID)).isEmpty();
    }
}
