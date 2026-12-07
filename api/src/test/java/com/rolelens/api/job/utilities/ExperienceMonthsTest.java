package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvProfile.Experience;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExperienceMonthsTest {

    private static final YearMonth NOW = YearMonth.of(2026, 12);

    private static Experience role(String start, String end) {
        return new Experience("Engineer", "Acme", YearMonth.parse(start),
                end == null ? null : YearMonth.parse(end), null);
    }

    private static int total(Experience... roles) {
        return ExperienceMonths.total(List.of(roles), NOW);
    }

    @Test
    void noExperienceIsZeroMonths() {
        assertThat(total()).isZero();
    }

    @Test
    void countsBothTheFirstAndTheLastMonth() {
        assertThat(total(role("2021-01", "2021-03"))).isEqualTo(3);
    }

    @Test
    void aOneMonthRoleIsOneMonth() {
        assertThat(total(role("2021-05", "2021-05"))).isEqualTo(1);
    }

    @Test
    void anOngoingRoleRunsUntilTheCurrentMonth() {
        assertThat(total(role("2026-01", null))).isEqualTo(12);
    }

    @Test
    void addsSeparateRoles() {
        assertThat(total(role("2020-01", "2020-06"), role("2022-01", "2022-12"))).isEqualTo(18);
    }

    @Test
    void addsBackToBackRolesWithoutCountingTheSeamTwice() {
        assertThat(total(role("2020-01", "2020-06"), role("2020-07", "2020-12"))).isEqualTo(12);
    }

    @Test
    void countsOverlappingRolesOnce() {
        // A full-time job with a side contract in the middle of it.
        assertThat(total(role("2020-01", "2020-12"), role("2020-06", "2021-03"))).isEqualTo(15);
    }

    @Test
    void countsARoleInsideAnotherOnce() {
        assertThat(total(role("2020-01", "2020-12"), role("2020-03", "2020-04"))).isEqualTo(12);
    }

    @Test
    void mergesOverlapsWithAnOngoingRoleWhateverTheOrder() {
        assertThat(total(role("2026-06", null), role("2025-01", "2026-08"))).isEqualTo(24);
    }

    @Test
    void capsAFutureEndDateAtTheCurrentMonth() {
        assertThat(total(role("2026-10", "2027-06"))).isEqualTo(3);
    }

    @Test
    void ignoresARoleThatHasNotStartedYet() {
        assertThat(total(role("2027-02", null))).isZero();
    }
}
