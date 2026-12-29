package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.exception.DailyLimitException;
import com.rolelens.api.job.repository.ModelUsageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What a refusal says. The counts themselves, in a real database, are in OnlineIT. */
@ExtendWith(MockitoExtension.class)
class OnlineDailyLimitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @Mock
    private ModelUsageRepository usage;

    /** A limit of 25 readings for each visitor and 100 for everyone, on that day at that time. */
    private DailyLimitException refusalAt(String time) {
        OnlineDailyLimit limit = new OnlineDailyLimit(usage, 25, 100,
                Clock.fixed(Instant.parse(TODAY + "T" + time + "Z"), ZoneOffset.UTC));
        return catchThrowableOfType(DailyLimitException.class, () -> limit.takeOne(new Visitor("jane")));
    }

    @Test
    void tellsVisitorsWhatCountsAndWhenToComeBack() {
        when(usage.addOne(TODAY, "jane", 25)).thenReturn(false);

        DailyLimitException refusal = refusalAt("18:00:00");

        assertThat(refusal.getStatusCode().value()).isEqualTo(429);
        assertThat(refusal.getReason()).isEqualTo("You have used your 25 readings of the day: "
                + "an ad, a CV and a report each count as one. Come back tomorrow.");
        verify(usage, never()).addOne(any(), eq(OnlineDailyLimit.EVERYONE), anyInt());
    }

    @Test
    void doesNotBlameTheVisitorWhenItIsTheLimitOfEveryone() {
        when(usage.addOne(TODAY, "jane", 25)).thenReturn(true);
        when(usage.addOne(TODAY, OnlineDailyLimit.EVERYONE, 100)).thenReturn(false);

        DailyLimitException refusal = refusalAt("18:00:00");

        assertThat(refusal.getStatusCode().value()).isEqualTo(503);
        assertThat(refusal.getReason())
                .isEqualTo("RoleLens has read all that it can read in one day. Come back tomorrow.");
    }

    @ParameterizedTest
    @CsvSource({"00:00:00, 86400", "18:00:00, 21600", "23:59:59, 1"})
    void givesTheSecondsUntilTheNextDay(String time, String seconds) {
        when(usage.addOne(any(), any(), anyInt())).thenReturn(false);

        assertThat(refusalAt(time).getHeaders().getFirst("Retry-After")).isEqualTo(seconds);
    }
}
