package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.utilities.ExperienceMonths.Range;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ExperienceMonthsTest {

    private static final YearMonth NOW = YearMonth.of(2026, 12);

    private static Experience role(String start, String end) {
        return new Experience("Engineer", "Acme", CvDate.parse(start),
                end == null ? null : CvDate.parse(end));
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

    // ----- dates given as a year only: never claim more than the CV proves ----

    @Test
    void readsAYearOnlyRangeConservatively() {
        // December 2019 to January 2021.
        assertThat(total(role("2019", "2021"))).isEqualTo(14);
    }

    @Test
    void countsARoleWithinOneYearAsOneMonth() {
        assertThat(total(role("2021", "2021"))).isEqualTo(1);
    }

    @Test
    void mixesAYearOnlyStartWithAPreciseEnd() {
        // December 2019 to March 2020.
        assertThat(total(role("2019", "2020-03"))).isEqualTo(4);
    }

    @Test
    void anOngoingRoleStartedThisYearCountsAtLeastTheCurrentMonth() {
        assertThat(total(role("2026", null))).isEqualTo(1);
    }

    @Test
    void anOngoingRoleWithAYearOnlyStartCountsFromDecemberOfThatYear() {
        // December 2024 to December 2026.
        assertThat(total(role("2024", null))).isEqualTo(25);
    }

    // ----- only dates that are really in the CV -------------------------------

    private static Optional<Range> proven(String cv, Experience... roles) {
        return ExperienceMonths.proven(List.of(roles), CvText.of(cv), NOW);
    }

    @Test
    void provesTheMonthsWhenTheCvHasTheYears() {
        assertThat(proven("Engineer, Jan 2024 - Dec 2024", role("2024-01", "2024-12"))).contains(new Range(12, 12));
        assertThat(proven("Engineer, 01/24 - 12/24", role("2024-01", "2024-12"))).contains(new Range(12, 12));
    }

    @Test
    void provesARangeWhenTheCvGivesYearsWithoutMonths() {
        // From December 2019 to January 2021, or from January 2019 to December 2021.
        assertThat(proven("Engineer, 2019 - 2021", role("2019", "2021"))).contains(new Range(14, 36));
        // The two jobs can touch or overlap: each month still counts once.
        assertThat(proven("Engineer, 2019 - 2021. Developer, 2021 - 2023", role("2019", "2021"), role("2021", "2023")))
                .contains(new Range(28, 60));
        // Never after the current month, December 2026.
        assertThat(proven("Engineer, 2026 - present", role("2026", null))).contains(new Range(1, 12));
        assertThat(proven("Engineer, 2025 - 2027", role("2025", "2027"))).contains(new Range(13, 24));
        assertThat(proven("Engineer, 2027 - 2028", role("2027", "2028"))).contains(new Range(0, 0));
    }

    @Test
    void provesNothingWhenAYearIsNotInTheCv() {
        assertThat(proven("Engineer, two years", role("2023-01", "2024-12"))).isEmpty();
        assertThat(proven("Engineer, 2024", role("2024-01", "2025-12"))).isEmpty();
        // Two digits are only a year next to their month.
        assertThat(proven("Engineer during COVID-19, 2024", role("2019-03", "2024-01"))).isEmpty();
        // One made-up job spoils the total.
        assertThat(proven("Engineer, 2024", role("2024-01", "2024-12"), role("2019-01", "2024-01"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Engineer, 2026 - Present", "Ingénieur, 2026 – aujourd’hui", "Ingénieur depuis 2026",
            "Engineer since 2026", "2026, en cours"})
    void provesAJobStillGoingOnWhenTheCvSaysSo(String cv) {
        assertThat(proven(cv, role("2026-01", null))).contains(new Range(12, 12));
    }

    @Test
    void provesNothingForAJobWithoutAnEnd() {
        assertThat(proven("Engineer, 2021. Cours du soir.", role("2021-01", null))).isEmpty();
    }

    @Test
    void provesZeroMonthsWhenNoJobCounts() {
        assertThat(proven("Engineer")).contains(new Range(0, 0));
    }
}
