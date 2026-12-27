package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.exception.ModelProcessingException;

/**
 * Reads the text of a CV: its jobs, its education, its languages and the names of its skills. Hides the
 * model provider (ADR-002): the rest of the code depends on this interface, never on an SDK.
 * <p>
 * The answer is valid but not yet checked: it can name a skill that the CV doesn't have, or miss one.
 * That is the caller's job ("the model reads, your code decides").
 */
public interface ProfileExtractor {

    /** Identifies the prompt, stored in cv_profile.prompt_version. */
    String promptVersion();

    /**
     * @param cvText the text extracted from the PDF, as is
     * @throws ModelProcessingException when the model is unreachable, times out, or still returns
     *                                  an invalid answer after the single retry
     */
    CvReading extract(String cvText) throws ModelProcessingException;
}
