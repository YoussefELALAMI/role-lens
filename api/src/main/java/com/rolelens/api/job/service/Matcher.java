package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.utilities.CvText;

import java.util.List;

/**
 * Compares the requirements of a job ad with a CV. Hides the model provider (ADR-002): the rest of the
 * code depends on this interface, never on an SDK.
 * <p>
 * The result is schema-valid but raw: it can quote a line that the CV doesn't have. Checking the
 * quotes, the knock-outs and the score is the caller's job ("the model reads, your code decides").
 */
public interface Matcher {

    /** Identifies the prompts of the two methods below, stored in match_report.prompt_version. */
    String promptVersion();

    /** The model that answers, stored in match_report.model. */
    String model();

    /**
     * @param jobTitle     the job of the ad, for a requirement that doesn't say which kind of experience;
     *                     null when the ad doesn't give it
     * @param requirements at least one
     * @return one entry per requirement
     * @throws ModelProcessingException when the model is unreachable, times out, or still returns
     *                                  an invalid answer after the single retry
     */
    MatchReading match(String jobTitle, List<Requirement> requirements, CvText cv) throws ModelProcessingException;

    /**
     * Which jobs of the CV are of the kind that the ad asks for. In a call of its own: with the jobs in the
     * list of the requirements, the model became stricter about everything else.
     *
     * @param jobTitle  as above
     * @param questions a requirement and one job of the CV each, at least one
     * @return one entry per question
     * @throws ModelProcessingException as above
     */
    MatchReading compareJobs(String jobTitle, List<Requirement> questions, CvText cv) throws ModelProcessingException;
}
