package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static com.rolelens.api.job.enums.MatchStatus.COVERED;
import static com.rolelens.api.job.enums.MatchStatus.KNOCK_OUT;
import static com.rolelens.api.job.enums.MatchStatus.MISSING;
import static com.rolelens.api.job.enums.MatchStatus.PARTIAL;
import static com.rolelens.api.job.enums.MatchStatus.TO_CHECK;
import static org.assertj.core.api.Assertions.assertThat;

class FitScoreTest {

    private static MatchedRequirement requirement(Double weight, MatchStatus status) {
        return new MatchedRequirement("R1", RequirementType.TECHNOLOGY, "Java", status, weight, null, "");
    }

    @ParameterizedTest(name = "a must-have of type {0} weighs {1}")
    @CsvSource({
            "EXPERIENCE, 2", "DEGREE, 2", "LANGUAGE, 2",
            "TECHNOLOGY, 1.5", "KNOWLEDGE, 1.5",
    })
    void weighsAMustHaveByItsType(RequirementType type, double weight) {
        assertThat(FitScore.weight(type, true)).isEqualTo(weight);
    }

    @ParameterizedTest
    @CsvSource({"EXPERIENCE", "LANGUAGE", "TECHNOLOGY"})
    void weighsEveryNiceToHaveTheSame(RequirementType type) {
        assertThat(FitScore.weight(type, false)).isEqualTo(1);
    }

    @Test
    void addsUpTheWeightOfWhatIsCovered() {
        // 2 + 1.5 / 2 + 0 = 2.75 out of 2 + 1.5 + 1 = 4.5
        assertThat(FitScore.of(List.of(
                requirement(2.0, COVERED), requirement(1.5, PARTIAL), requirement(1.0, MISSING)))).isEqualTo(61);
    }

    @Test
    void goesFromZeroToAHundred() {
        assertThat(FitScore.of(List.of(requirement(1.5, COVERED), requirement(2.0, COVERED)))).isEqualTo(100);
        assertThat(FitScore.of(List.of(requirement(1.5, PARTIAL)))).isEqualTo(50);
        assertThat(FitScore.of(List.of(requirement(1.5, MISSING)))).isZero();
    }

    @Test
    void leavesOutWhatHasNoWeight() {
        assertThat(FitScore.of(List.of(
                requirement(null, KNOCK_OUT), requirement(null, TO_CHECK), requirement(1.5, COVERED)))).isEqualTo(100);
    }

    @Test
    void hasNoScoreWhenNothingCanBeScored() {
        assertThat(FitScore.of(List.of())).isNull();
        assertThat(FitScore.of(List.of(requirement(null, TO_CHECK)))).isNull();
    }
}
