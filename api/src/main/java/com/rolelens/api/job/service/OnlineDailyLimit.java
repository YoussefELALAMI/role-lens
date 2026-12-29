package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.exception.DailyLimitException;
import com.rolelens.api.job.repository.ModelUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Online, each reading costs money, and nobody has an account. So there are two limits: one for each visitor,
 * to share fairly, and one for everyone together, because a visitor who drops the cookie is a new one. The
 * second is the one that bounds the bill.
 */
@Component
@Profile("online")
class OnlineDailyLimit implements DailyLimit {

    private static final Logger log = LoggerFactory.getLogger(OnlineDailyLimit.class);

    /** The row of all the visitors together. No visitor can have this id: theirs are fingerprints. */
    static final String EVERYONE = "everyone";

    static final String VISITOR_REACHED = "You have used your %d readings of the day: an ad, a CV and a report each "
            + "count as one. Come back tomorrow.";
    static final String EVERYONE_REACHED = "RoleLens has read all that it can read in one day. Come back tomorrow.";

    private final ModelUsageRepository usage;
    private final int forEachVisitor;
    private final int forEveryone;
    private final Clock clock;

    @Autowired
    OnlineDailyLimit(ModelUsageRepository usage,
                     @Value("${rolelens.daily-limit.visitor}") int forEachVisitor,
                     @Value("${rolelens.daily-limit.everyone}") int forEveryone) {
        this(usage, forEachVisitor, forEveryone, Clock.systemUTC());
    }

    /** For tests: a fixed clock tells how long it is until tomorrow. */
    OnlineDailyLimit(ModelUsageRepository usage, int forEachVisitor, int forEveryone, Clock clock) {
        this.usage = usage;
        this.forEachVisitor = forEachVisitor;
        this.forEveryone = forEveryone;
        this.clock = clock;
    }

    /** In one transaction: when the second count is full, the first one doesn't move either. */
    @Override
    @Transactional
    public void takeOne(Visitor visitor) {
        LocalDate today = LocalDate.now(clock);
        if (!usage.addOne(today, visitor.id(), forEachVisitor)) {
            throw new DailyLimitException(HttpStatus.TOO_MANY_REQUESTS, VISITOR_REACHED.formatted(forEachVisitor),
                    untilTheDayAfter(today));
        }
        if (!usage.addOne(today, EVERYONE, forEveryone)) {
            log.error("The {} readings of the day are used: nobody can have a text read until tomorrow", forEveryone);
            throw new DailyLimitException(HttpStatus.SERVICE_UNAVAILABLE, EVERYONE_REACHED, untilTheDayAfter(today));
        }
    }

    private Duration untilTheDayAfter(LocalDate today) {
        Instant tomorrow = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return Duration.between(clock.instant(), tomorrow);
    }
}
