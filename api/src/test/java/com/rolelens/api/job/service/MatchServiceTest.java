package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.entity.Cv;
import com.rolelens.api.job.entity.CvProfileEntity;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.entity.MatchReport;
import com.rolelens.api.job.enums.ExtractionStatus;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.enums.Source;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.repository.MatchReportRepository;
import com.rolelens.api.support.FakeMatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What a real database and a real clock can't be made to do on demand. The rest is in MatchControllerIT. */
@ExtendWith(MockitoExtension.class)
class MatchServiceTest {

    private static final UUID POSTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CV_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final FakeMatcher matcher = new FakeMatcher();

    @Mock
    private JobPostingRepository postings;
    @Mock
    private CvRepository cvs;
    @Mock
    private CvProfileRepository profiles;
    @Mock
    private MatchReportRepository reports;

    /** An ad that asks for two years, and a CV with one job, started in January 2026 and still going on. */
    @BeforeEach
    void setUp() {
        Cv cv = new Cv("jane.pdf", new byte[32], 1, "Jane Doe\nBackend developer in Java, 2026 - Present");
        ReflectionTestUtils.setField(cv, "id", CV_ID);
        CvProfileEntity profile = new CvProfileEntity(CV_ID);
        profile.replace(mapper.valueToTree(new CvProfile(
                        List.of(new Experience("Backend developer", "Example Corp", CvDate.of(2026, 1), null)),
                        List.of(), List.of(), List.of())),
                12, "test", CvProfile.SCHEMA_VERSION, OffsetDateTime.now());

        theAdAsksFor(RequirementType.EXPERIENCE, "2 years of experience");
        when(cvs.findFirstByOrderByUploadedAtDesc()).thenReturn(Optional.of(cv));
        when(profiles.findById(CV_ID)).thenReturn(Optional.of(profile));
        matcher.willReturn(new MatchReading(
                List.of(new Answer("R1", 2, "Backend developer", "A backend job.", Label.SHOWN))));
    }

    private void theAdAsksFor(RequirementType type, String text) {
        JobPosting posting = new JobPosting(Source.PASTE, "Backend Engineer", null);
        posting.setId(POSTING_ID);
        posting.setTitle("Backend Engineer");
        posting.setExtractionStatus(ExtractionStatus.DONE);
        posting.setSchemaVersion(ExtractedPosting.SCHEMA_VERSION);
        posting.setExtracted(mapper.valueToTree(new ExtractedPosting("Backend Engineer", null, "en", null, null,
                List.of(new Requirement("R1", type, text)), List.of(), null, List.of())));
        when(postings.findById(POSTING_ID)).thenReturn(Optional.of(posting));
    }

    private MatchService serviceOn(String date) {
        Clock clock = Clock.fixed(Instant.parse(date + "T12:00:00Z"), ZoneOffset.UTC);
        return new MatchService(postings, cvs, profiles, reports, matcher, mapper, clock);
    }

    @Test
    void usesTheReportOfAnotherRequestThatMadeTheSameComparisonFirst() {
        MatchReport theirs = new MatchReport(POSTING_ID, CV_ID, new byte[32], 50, 0,
                mapper.createObjectNode(), "model", "prompt", "1", OffsetDateTime.now());
        ReflectionTestUtils.setField(theirs, "id", UUID.fromString("00000000-0000-0000-0000-000000000003"));
        // Not there when we look, there when we insert.
        when(reports.findByInputHash(any())).thenReturn(Optional.empty(), Optional.of(theirs));
        when(reports.save(any())).thenThrow(new DataIntegrityViolationException("duplicate input_hash"));

        MatchService.SavedMatch saved = serviceOn("2026-12-26").match(POSTING_ID);

        assertThat(saved.match().id()).isEqualTo(theirs.getId());
        assertThat(saved.isNew()).isFalse();
    }

    @Test
    void doesNotHideAnotherDatabaseError() {
        when(reports.findByInputHash(any())).thenReturn(Optional.empty());
        when(reports.save(any())).thenThrow(new DataIntegrityViolationException("something else"));
        when(postings.existsById(POSTING_ID)).thenReturn(true);

        assertThatThrownBy(() -> serviceOn("2026-12-26").match(POSTING_ID))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void doesNotCallTheModelWhenTheCodeSettlesEverything() {
        theAdAsksFor(RequirementType.TECHNOLOGY, "Java");
        when(reports.findByInputHash(any())).thenReturn(Optional.empty());
        when(reports.save(any())).thenAnswer(call -> call.getArgument(0));

        MatchService.SavedMatch saved = serviceOn("2026-12-26").match(POSTING_ID);

        assertThat(matcher.calls()).isZero();
        assertThat(saved.match().match().path("fitScore").asInt()).isEqualTo(100);
    }

    @Test
    void comparesAgainWhenTheMonthChanges() {
        when(reports.findByInputHash(any())).thenReturn(Optional.empty());
        when(reports.save(any())).thenAnswer(call -> call.getArgument(0));

        // Eleven months of work, then twelve: from a knock-out to half of the two years.
        serviceOn("2026-11-01").match(POSTING_ID);
        serviceOn("2026-11-30").match(POSTING_ID);
        serviceOn("2026-12-01").match(POSTING_ID);

        ArgumentCaptor<MatchReport> saved = ArgumentCaptor.forClass(MatchReport.class);
        verify(reports, times(3)).save(saved.capture());
        List<MatchReport> all = saved.getAllValues();
        assertThat(all.get(1).getInputHash()).isEqualTo(all.get(0).getInputHash());
        assertThat(all.get(2).getInputHash()).isNotEqualTo(all.get(0).getInputHash());
        assertThat(all).extracting(report -> report.getResult().path("requirements").path(0).path("status").asString())
                .containsExactly("knock_out", "knock_out", "partial");
    }
}
