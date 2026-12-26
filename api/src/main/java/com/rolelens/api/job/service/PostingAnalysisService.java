package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.enums.ExtractionStatus;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.JobPostingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** Reads a saved job ad with the model: extract, ground, save. */
@Service
public class PostingAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(PostingAnalysisService.class);

    private final PostingExtractor extractor;
    private final JobPostingRepository repository;
    private final ObjectMapper objectMapper;

    public PostingAnalysisService(PostingExtractor extractor, JobPostingRepository repository,
                                  ObjectMapper objectMapper) {
        this.extractor = extractor;
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * True until the row says what the ad asks for, read with the current prompt and in the current
     * shape. A refused text is read again too: the model can be wrong, and saving the text again is
     * the user's only way to insist.
     */
    boolean needsReading(JobPosting posting) {
        return posting.getExtractionStatus() != ExtractionStatus.DONE
                || !extractor.promptVersion().equals(posting.getPromptVersion())
                || !ExtractedPosting.SCHEMA_VERSION.equals(posting.getSchemaVersion());
    }

    /**
     * Has the ad read and saves the result in its row, replacing any earlier reading. A text that
     * isn't a job ad is a result too: the row says NOT_A_JOB_AD.
     *
     * @throws ModelProcessingException when the model gives no valid answer; the row is unchanged then
     */
    JobPosting analyze(JobPosting posting) throws ModelProcessingException {
        PostingReading reading = extractor.extract(posting.getRawText());

        if (reading.documentType() == DocumentType.JOB_AD) {
            ExtractedPosting extracted = PostingGrounding.ground(reading, posting.getRawText()).posting();
            posting.setExtractionStatus(ExtractionStatus.DONE);
            posting.setExtracted(objectMapper.valueToTree(extracted));
            if (extracted.title() != null) {
                // Otherwise the first line of the ad stays the title.
                posting.setTitle(extracted.title());
            }
            posting.setCompany(extracted.company());
            posting.setLanguage(extracted.language());
            posting.setLocation(extracted.location());
        } else {
            log.info("Posting {} is not a job ad: {}", posting.getId(), reading.documentType());
            posting.setExtractionStatus(ExtractionStatus.NOT_A_JOB_AD);
            posting.setExtracted(null);
        }
        posting.setPromptVersion(extractor.promptVersion());
        posting.setSchemaVersion(ExtractedPosting.SCHEMA_VERSION);
        return repository.save(posting);
    }
}
