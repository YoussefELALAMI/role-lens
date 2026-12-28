package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.MatchResult.Knockout;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.KnockoutRule;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.rolelens.api.job.enums.MatchStatus.COVERED;
import static com.rolelens.api.job.enums.MatchStatus.PARTIAL;
import static com.rolelens.api.job.enums.RequirementType.EXPERIENCE;
import static com.rolelens.api.job.enums.RequirementType.KNOWLEDGE;
import static org.assertj.core.api.Assertions.assertThat;

class VerdictTest {

    private static MatchResult report(Integer score, MatchedRequirement... requirements) {
        return new MatchResult(List.of(requirements), List.of(), score);
    }

    private static MatchResult report(Integer score, Boolean conditionIsMet) {
        return new MatchResult(List.of(), List.of(new Knockout(KnockoutRule.YEARS, conditionIsMet, "")), score);
    }

    private static MatchedRequirement requirement(String id, RequirementType type, String text, MatchStatus status) {
        return new MatchedRequirement(id, type, text, status, 2.0, null, "");
    }

    @ParameterizedTest(name = "a score of {0} is {1}")
    @CsvSource({"100, STRONG", "75, STRONG", "74, PARTIAL", "50, PARTIAL", "49, WEAK", "0, WEAK"})
    void followsTheScore(int score, Verdict verdict) {
        assertThat(Verdict.of(report(score))).isEqualTo(verdict);
    }

    @Test
    void isWeakWhenAHardConditionIsNotMet() {
        assertThat(Verdict.of(report(95, false))).isEqualTo(Verdict.WEAK);
        assertThat(Verdict.of(report(null, false))).isEqualTo(Verdict.WEAK);
    }

    @Test
    void ignoresAHardConditionThatIsMetOrLeftToCheck() {
        assertThat(Verdict.of(report(95, true))).isEqualTo(Verdict.STRONG);
        assertThat(Verdict.of(report(95, (Boolean) null))).isEqualTo(Verdict.STRONG);
    }

    @ParameterizedTest
    @EnumSource(value = MatchStatus.class, names = {"PARTIAL", "MISSING"})
    void isNotStrongWithoutTheYears(MatchStatus status) {
        assertThat(Verdict.of(report(90, requirement("R1", EXPERIENCE, "at least 3 years in backend", status))))
                .isEqualTo(Verdict.PARTIAL);
    }

    @Test
    void isStrongWhenTheRestIsOnlyPartial() {
        assertThat(Verdict.of(report(90,
                requirement("R1", EXPERIENCE, "at least 3 years in backend", COVERED),
                requirement("R2", EXPERIENCE, "experience of online payment", PARTIAL),
                requirement("R3", KNOWLEDGE, "10 years of our history", PARTIAL),
                requirement("N1", EXPERIENCE, "2 years with Kafka", PARTIAL)))).isEqualTo(Verdict.STRONG);
    }

    @Test
    void saysNothingWhenNothingCouldBeScored() {
        assertThat(Verdict.of(report(null))).isNull();
    }
}
