package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.MatchResult.Knockout;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.KnockoutRule;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RequirementType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvalRunTest {

    private static final MatchedRequirement JAVA = new MatchedRequirement("R1", RequirementType.TECHNOLOGY, "Java",
            MatchStatus.COVERED, 1.5, "Built the order service with Java", "The CV names it.");
    private static final MatchedRequirement DOCKER = new MatchedRequirement("R2", RequirementType.TECHNOLOGY, "Docker",
            MatchStatus.MISSING, 1.5, null, "The CV doesn't mention it.");

    private static final EvalResult SAME = EvalResult.of(
            new EvalOffer("acme-parcels", "Backend Developer at Acme Parcels", Verdict.PARTIAL, List.of("Docker"), true),
            new MatchResult(List.of(JAVA, DOCKER), List.of(), 50));
    private static final EvalResult ANOTHER = EvalResult.of(
            new EvalOffer("example-trucks", "Data Engineer at Example Trucks", Verdict.WEAK, List.of("Java", "Spark"), false),
            new MatchResult(List.of(JAVA, DOCKER),
                    List.of(new Knockout(KnockoutRule.LOCATION, null, "The job is in Strasbourg.")), 50));
    private static final EvalResult WITHOUT_GAPS = EvalResult.of(
            new EvalOffer("sample-shop", "Developer at Sample Shop", Verdict.PARTIAL, null, false),
            new MatchResult(List.of(), List.of(), null));
    private static final EvalResult FAILED = EvalResult.failed(
            new EvalOffer("example-corp", "Developer at Example Corp", Verdict.STRONG, List.of(), true), "no answer");

    @Test
    void printsALineForEachAdThenTheTotals() {
        assertThat(new EvalRun(List.of(SAME, ANOTHER, WITHOUT_GAPS, FAILED), 6).summary()).isEqualTo("""
                Ad                         You      RoleLens  Score  Your gaps  Other gaps
                acme-parcels               partial  partial      50  1 of 1     0
                example-trucks             weak     partial      50  0 of 2     1          <- another verdict
                sample-shop                partial  none       none  not listed            <- another verdict
                example-corp               strong   could not be compared: no answer

                Same verdict: 1 of 3
                  ads used to write the prompts: 1 of 1
                  new ads: 0 of 2
                Your gaps, found by RoleLens: 1 of 3
                Other gaps, that you didn't list: 1
                Could not be compared: 1
                Not judged yet, so left out: 6
                """);
    }

    @Test
    void leavesOutTheTotalsThatAreZero() {
        assertThat(new EvalRun(List.of(SAME), 0).summary())
                .contains("new ads: none")
                .doesNotContain("Could not be compared", "Not judged yet");
    }

    @Test
    void saysNoneInsteadOfAnEmptyList() {
        EvalOffer offer = new EvalOffer("acme-parcels", "Backend Developer", Verdict.PARTIAL, List.of(), true);
        MatchResult report = new MatchResult(List.of(JAVA), List.of(), 100);

        assertThat(new EvalRun(List.of(EvalResult.of(offer, report)), 0).details("Eval of today"))
                .contains("Your gaps, and what the report says about them: none.\n")
                .contains("Other gaps, that you didn't list: none.\n");
    }

    @Test
    void explainsEachAdStartingWithTheDifferences() {
        String details = new EvalRun(List.of(SAME, ANOTHER), 0).details("Eval of today");

        assertThat(details).startsWith("# Eval of today\n");
        assertThat(details.indexOf("## Data Engineer at Example Trucks"))
                .isLessThan(details.indexOf("## Backend Developer at Acme Parcels"));
        assertThat(details).contains("""
                You: **weak**. RoleLens: **partial**, with a score of 50.

                Your gaps, and what the report says about them:

                - Java: covered
                - Spark: not one of its must-haves

                Other gaps, that you didn't list:

                - Docker

                The whole report. R is a must-have, N is a plus:

                - R1 **covered** Java: The CV names it. CV: "Built the order service with Java"
                - R2 **missing** Docker: The CV doesn't mention it.
                - Hard condition, location **to check**: The job is in Strasbourg.
                """);
    }

    /** Nothing else reads the example in the normal build, so it could break without anybody seeing it. */
    @Test
    void hasAnExampleThatCanBeRead() {
        Path example = Path.of("src/test/resources/eval-example");

        assertThat(example.resolve("cv.txt")).content().contains("Java");
        assertThat(EvalOffer.readAll(example.resolve("offers.json"), JsonMapper.builder().build()))
                .isNotEmpty()
                .allSatisfy(offer -> {
                    assertThat(offer.verdict()).isNotNull();
                    assertThat(offer.missing()).isNotEmpty();
                    assertThat(example.resolve("ads/" + offer.id() + ".txt")).content()
                            .hasSizeGreaterThan(JobPostingService.MIN_TEXT_LENGTH);
                });
    }
}
