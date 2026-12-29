package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.exception.DailyLimitException;

/** How much the model may still read today. An ad, a CV and a report each count as one reading. */
public interface DailyLimit {

    /**
     * Takes one of today's readings. Call it just before the model is needed, and before anything is saved: a
     * refusal must leave nothing half done.
     *
     * @throws DailyLimitException 429 when this visitor has used all of theirs, 503 when all the visitors
     *                             together have, each with a sentence for the user
     */
    void takeOne(Visitor visitor);
}
