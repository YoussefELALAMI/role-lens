package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CreatePostingRequest;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.Source;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.support.FakePostingExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** What a real database can't be made to do on demand. The rest is in JobPostingControllerIT. */
@ExtendWith(MockitoExtension.class)
class JobPostingServiceTest {

    private static final String AD = "Backend Engineer\n" + "We build software for shops. ".repeat(12);
    private static final CreatePostingRequest REQUEST = new CreatePostingRequest(Source.PASTE, null, AD);
    private static final Visitor VISITOR = new Visitor("jane");

    @Mock
    private JobPostingRepository repository;

    private JobPostingService service;

    @BeforeEach
    void setUp() {
        service = new JobPostingService(repository, new PostingAnalysisService(
                new FakePostingExtractor(), repository, JsonMapper.builder().build()), new NoDailyLimit());
    }

    @Test
    void usesTheRowOfAnotherRequestThatSavedTheSameAdFirst() {
        JobPosting theirs = new JobPosting("jane", Source.PASTE, AD, null);
        theirs.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        // Not there when we look, there when we insert.
        when(repository.findByVisitorAndContentHash(eq("jane"), any()))
                .thenReturn(Optional.empty(), Optional.of(theirs));
        when(repository.save(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate content_hash"))
                .thenAnswer(call -> call.getArgument(0));

        assertThat(service.create(VISITOR, REQUEST).posting().id()).isEqualTo(theirs.getId());
    }

    @Test
    void doesNotHideAnotherDatabaseError() {
        when(repository.findByVisitorAndContentHash(eq("jane"), any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenThrow(new DataIntegrityViolationException("something else"));

        assertThatThrownBy(() -> service.create(VISITOR, REQUEST))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
