package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.Visitor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** On your own computer, with your own key, nothing is counted. */
@Component
@Profile("!online")
class NoDailyLimit implements DailyLimit {

    @Override
    public void takeOne(Visitor visitor) {
        // There is always one more.
    }
}
