package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.exception.ModelProcessingException;

/**
 * Reads the text of a job ad. Hides the model provider (ADR-002): the rest of the code depends on
 * this interface, never on an SDK.
 * <p>
 * The result is schema-valid but raw: it can hold attitudes, or words the ad doesn't have. Deciding
 * what is kept is the caller's job ("the model reads, your code decides").
 */
public interface PostingExtractor {

    /** Identifies the prompt, stored in job_posting.prompt_version. */
    String promptVersion();

    /**
     * @param adText the text as pasted; it may not be a job ad at all
     * @throws ModelProcessingException when the model is unreachable, times out, or still returns
     *                                  an invalid answer after the single retry
     */
    PostingReading extract(String adText) throws ModelProcessingException;
}
