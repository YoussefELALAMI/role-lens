package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CreatePostingRequest;
import com.rolelens.api.job.dto.PostingDetails;
import com.rolelens.api.job.dto.PostingResponse;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.ExtractionStatus;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.utilities.ContentHasher;
import com.rolelens.api.job.utilities.ControlCharacters;
import com.rolelens.api.job.utilities.PostingTitleExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class JobPostingService {

    private static final Logger log = LoggerFactory.getLogger(JobPostingService.class);

    /** A shorter text can't be a whole ad, a longer one is more than an ad. */
    static final int MIN_TEXT_LENGTH = 300;
    static final int MAX_TEXT_LENGTH = 30_000;

    static final String TOO_SHORT = "This text is too short to be a job ad. "
            + "Paste the whole ad, from the job title to the profile they are looking for.";
    static final String TOO_LONG = "This text is too long: 30,000 characters at most. "
            + "Paste the job ad only, without the rest of the page.";
    static final String NOT_A_JOB_AD = "This text doesn't look like a job ad. "
            + "Paste one whole ad, from the job title to the profile they are looking for.";
    static final String UNKNOWN_POSTING = "This job ad isn't saved here. Paste it again.";

    private final JobPostingRepository repository;
    private final PostingAnalysisService analysisService;
    private final DailyLimit dailyLimit;

    public JobPostingService(JobPostingRepository repository, PostingAnalysisService analysisService,
                             DailyLimit dailyLimit) {
        this.repository = repository;
        this.analysisService = analysisService;
        this.dailyLimit = dailyLimit;
    }

    /** The ad, and whether this request is the one that saved it. */
    public record SavedPosting(PostingDetails posting, boolean isNew) {
    }

    /**
     * Saves the ad, then has it read. The same ad from the same visitor always gives the same row, and is
     * read again only if the last reading failed, refused the text, or was made with an older prompt.
     * <p>
     * Not transactional on purpose: the model can take a minute, and a database connection must not
     * be held for that long.
     *
     * @throws ResponseStatusException 422 or 413 when the text can't be a job ad, 422 when the model
     *                                 says it isn't one, 429 or 503 when a daily limit is reached, each
     *                                 with a sentence for the user
     */
    public SavedPosting create(Visitor visitor, CreatePostingRequest request) {
        String text = ControlCharacters.remove(request.text()).trim();
        if (text.length() < MIN_TEXT_LENGTH) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, TOO_SHORT);
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, TOO_LONG);
        }

        byte[] contentHash = ContentHasher.sha256(text).getBytes();
        Optional<JobPosting> existing = repository.findByVisitorAndContentHash(visitor.id(), contentHash);
        if (existing.map(analysisService::needsReading).orElse(true)) {
            dailyLimit.takeOne(visitor);
        }
        JobPosting posting = existing.orElseGet(() -> insert(visitor, request, text, contentHash));

        if (analysisService.needsReading(posting)) {
            try {
                posting = analysisService.analyze(posting);
            } catch (ModelProcessingException e) {
                // The ad is saved, and an earlier reading is kept. Saving the ad again retries.
                log.warn("Posting {} could not be read: {}", posting.getId(), e.getMessage());
            }
        }

        if (posting.getExtractionStatus() == ExtractionStatus.NOT_A_JOB_AD) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, NOT_A_JOB_AD);
        }
        return new SavedPosting(PostingDetails.from(posting), existing.isEmpty());
    }

    private JobPosting insert(Visitor visitor, CreatePostingRequest request, String text, byte[] contentHash) {
        JobPosting jobPosting = new JobPosting(
                visitor.id(),
                request.source(),
                text,
                request.url()
        );
        jobPosting.setContentHash(contentHash);
        jobPosting.setTitle(PostingTitleExtractor.guessTitle(text));

        try {
            return repository.save(jobPosting);
        } catch (DataIntegrityViolationException e) {
            // Another request saved the same ad a moment ago: use its row.
            return repository.findByVisitorAndContentHash(visitor.id(), contentHash).orElseThrow(() -> e);
        }
    }

    /** The ads that this visitor saved, newest first, without the texts that turned out not to be ads. */
    @Transactional(readOnly = true)
    public List<PostingResponse> findAll(Visitor visitor) {
        return repository.findByVisitorAndExtractionStatusNotOrderByCreatedAtDesc(
                        visitor.id(), ExtractionStatus.NOT_A_JOB_AD)
                .stream()
                .map(PostingResponse::from)
                .toList();
    }

    /**
     * @throws ResponseStatusException 404 when the ad isn't in this visitor's list. The same answer when it
     *                                 is somebody else's, so that nobody learns that it exists
     */
    @Transactional(readOnly = true)
    public PostingDetails find(Visitor visitor, UUID id) {
        return repository.findByVisitorAndId(visitor.id(), id)
                .filter(posting -> posting.getExtractionStatus() != ExtractionStatus.NOT_A_JOB_AD)
                .map(PostingDetails::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, UNKNOWN_POSTING));
    }

    /**
     * Deletes the ad and its match reports. An ad that is already gone is fine: that is what was asked.
     * Somebody else's ad stays, with the same answer.
     */
    public void delete(Visitor visitor, UUID id) {
        repository.deleteByVisitorAndId(visitor.id(), id);
    }
}
