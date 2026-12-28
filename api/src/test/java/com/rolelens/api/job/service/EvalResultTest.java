package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.rolelens.api.job.enums.MatchStatus.COVERED;
import static com.rolelens.api.job.enums.MatchStatus.KNOCK_OUT;
import static com.rolelens.api.job.enums.MatchStatus.MISSING;
import static com.rolelens.api.job.enums.MatchStatus.PARTIAL;
import static com.rolelens.api.job.enums.MatchStatus.TO_CHECK;
import static org.assertj.core.api.Assertions.assertThat;

class EvalResultTest {

    private static EvalResult result(List<String> gaps, MatchedRequirement... requirements) {
        return EvalResult.of(new EvalOffer("example", "Example", Verdict.STRONG, gaps, true),
                new MatchResult(List.of(requirements), List.of(), 80));
    }

    private static MatchedRequirement requirement(String id, String text, MatchStatus status) {
        return new MatchedRequirement(id, RequirementType.TECHNOLOGY, text, status, 1.5, null, "");
    }

    @Test
    void comparesTheVerdicts() {
        MatchResult weak = new MatchResult(List.of(), List.of(), 20);
        EvalOffer offer = new EvalOffer("example", "Example", Verdict.STRONG, null, true);

        assertThat(result(null).hasSameVerdict()).isTrue();
        assertThat(EvalResult.of(offer, weak).hasSameVerdict()).isFalse();
        assertThat(EvalResult.failed(offer, "the model is down").hasSameVerdict()).isFalse();
    }

    @ParameterizedTest(name = "\"{0}\" is in \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "Kubernetes           | Docker and Kubernetes",
            "kubernetes in the cloud | Kubernetes",
            "6 ans                | Vous avez passé 6 ans ou plus à créer des logiciels",
            "securite reseaux     | La sécurité des réseaux",
            "C#                   | C#/.NET",
    })
    void findsAGapFromAFewWordsOfTheAd(String gap, String mustHave) {
        assertThat(result(List.of(gap), requirement("R1", mustHave, MISSING)).gapsFound()).containsExactly(gap);
    }

    @ParameterizedTest
    @EnumSource(value = MatchStatus.class, names = {"PARTIAL", "MISSING", "KNOCK_OUT", "TO_CHECK"})
    void countsAGapAsFoundUnlessTheReportCoversIt(MatchStatus status) {
        assertThat(result(List.of("German"), requirement("R1", "Fluent German", status)).gapsFound())
                .containsExactly("German");
    }

    @Test
    void missesAGapThatTheReportCoversOrDoesNotHave() {
        EvalResult result = result(List.of("Kafka", "Redis", "Terraform", ""),
                requirement("R1", "Kafka", COVERED), requirement("N1", "Redis", MISSING));

        assertThat(result.gapsFound()).isEmpty();
        assertThat(result.statusOf("Kafka")).contains(COVERED);
        assertThat(result.statusOf("Redis")).as("only a plus").isEmpty();
        assertThat(result.statusOf("Terraform")).isEmpty();
        assertThat(result.statusOf("")).isEmpty();
    }

    @Test
    void looksAtTheMissingOneWhenTwoMustHavesNameTheGap() {
        assertThat(result(List.of("Java"), requirement("R1", "Java", COVERED), requirement("R2", "Java EE", MISSING))
                .statusOf("Java")).contains(MISSING);
    }

    @Test
    void listsWhatIsMissingOnlyForTheReport() {
        EvalResult result = result(List.of("Kafka"),
                requirement("R1", "Kafka or RabbitMQ", MISSING), requirement("R2", "Docker", MISSING),
                requirement("R3", "German", KNOCK_OUT), requirement("R4", "Angular", PARTIAL),
                requirement("R5", "a clearance", TO_CHECK), requirement("N1", "Redis", MISSING));

        assertThat(result.otherGaps()).extracting(MatchedRequirement::text).containsExactly("Docker", "German");
    }
}
