package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.dto.MatchResult.Knockout;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.utilities.CvText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.YearMonth;
import java.util.Collections;
import java.util.List;

import static com.rolelens.api.job.dto.MatchReading.Label.ABSENT;
import static com.rolelens.api.job.dto.MatchReading.Label.CLOSE;
import static com.rolelens.api.job.dto.MatchReading.Label.SHOWN;
import static com.rolelens.api.job.enums.KnockoutRule.AUTHORIZATION;
import static com.rolelens.api.job.enums.KnockoutRule.LANGUAGES;
import static com.rolelens.api.job.enums.KnockoutRule.LOCATION;
import static com.rolelens.api.job.enums.KnockoutRule.YEARS;
import static com.rolelens.api.job.enums.MatchStatus.COVERED;
import static com.rolelens.api.job.enums.MatchStatus.KNOCK_OUT;
import static com.rolelens.api.job.enums.MatchStatus.MISSING;
import static com.rolelens.api.job.enums.MatchStatus.PARTIAL;
import static com.rolelens.api.job.enums.MatchStatus.TO_CHECK;
import static com.rolelens.api.job.enums.RequirementType.DEGREE;
import static com.rolelens.api.job.enums.RequirementType.EXPERIENCE;
import static com.rolelens.api.job.enums.RequirementType.KNOWLEDGE;
import static com.rolelens.api.job.enums.RequirementType.LANGUAGE;
import static com.rolelens.api.job.enums.RequirementType.TECHNOLOGY;
import static org.assertj.core.api.Assertions.assertThat;

class MatchGroundingTest {

    private static final YearMonth NOW = YearMonth.of(2026, 12);

    private static final CvText CV = CvText.of("""
            Jane Doe
            Backend developer, Example Corp, January 2025 - Present
            • Built a payment service with Spring Boot, Angular and Kafka
            Web developer (apprenticeship), Sample Shop, January 2024 - December 2024
            Degree in computer science, 2024
            Languages: French (native), English (B2)
            """);

    /** 24 months at Example Corp and 12 as an apprentice, on NOW. */
    private static final CvProfile JANE = profile(
            List.of(job("Backend developer", CvDate.of(2025, 1), null),
                    job("Web developer (apprenticeship)", CvDate.of(2024, 1), CvDate.of(2024, 12))),
            new Language("French", "native"), new Language("English", "B2"));

    private static final MatchReading NO_ANSWER = new MatchReading(List.of());

    private static CvProfile profile(List<Experience> jobs, Language... languages) {
        return new CvProfile(jobs, List.of(), List.of(), List.of(languages));
    }

    private static Experience job(String title, CvDate start, CvDate end) {
        return new Experience(title, "Example Corp", start, end);
    }

    private static ExtractedPosting posting(List<Requirement> mustHaves, List<Requirement> niceToHaves,
                                            String location, RemotePolicy remote) {
        return new ExtractedPosting("Backend developer", null, "en", location, remote,
                mustHaves, niceToHaves, null, List.of());
    }

    private static ExtractedPosting mustHave(RequirementType type, String text) {
        return posting(List.of(new Requirement("R1", type, text)), List.of(), null, null);
    }

    private static ExtractedPosting niceToHave(RequirementType type, String text) {
        return posting(List.of(), List.of(new Requirement("N1", type, text)), null, null);
    }

    private static MatchReading labelled(String id, Integer line, String words, Label label) {
        return new MatchReading(List.of(new Answer(id, line, words, "The model's reason.", label)));
    }

    private static MatchGrounding.Result ground(ExtractedPosting posting, MatchReading reading, CvProfile profile) {
        return MatchGrounding.ground(posting, reading, CV, profile, NOW);
    }

    private static MatchedRequirement only(MatchGrounding.Result result) {
        assertThat(result.match().requirements()).hasSize(1);
        return result.match().requirements().getFirst();
    }

    /** With what the code finds by itself: the model had nothing to say. */
    private static MatchedRequirement technology(String inAd) {
        return only(ground(mustHave(TECHNOLOGY, inAd), NO_ANSWER, JANE));
    }

    /** With what the model answered about it. */
    private static MatchedRequirement technology(String inAd, String words, Label label) {
        return only(ground(mustHave(TECHNOLOGY, inAd), labelled("R1", 3, words, label), JANE));
    }

    // ----- a technology: the code looks for the name -----------------------

    @Test
    void findsATechnologyWithoutTheModelAndQuotesItsLine() {
        MatchedRequirement requirement = technology("Spring Boot 3");

        assertThat(requirement.status()).isEqualTo(COVERED);
        assertThat(requirement.cvQuote()).isEqualTo("Built a payment service with Spring Boot, Angular and Kafka");
        assertThat(requirement.reason()).isEqualTo("The CV names it.");
    }

    @Test
    void coversAKindOfToolWithOneOfThem() {
        MatchedRequirement requirement = technology("message brokers");

        assertThat(requirement.status()).isEqualTo(COVERED);
        assertThat(requirement.reason()).isEqualTo("The CV names Kafka, an example of it.");
    }

    @Test
    void givesHalfWhenTheAdAsksForTwoAndTheCvNamesOne() {
        assertThat(technology("Spring Boot and Kafka").status()).isEqualTo(COVERED);

        MatchedRequirement requirement = technology("Spring Boot and Kubernetes");
        assertThat(requirement.status()).isEqualTo(PARTIAL);
        assertThat(requirement.reason()).isEqualTo("The CV names only a part of what the ad asks for here.");
    }

    @Test
    void givesHalfForAnotherToolThatDoesTheSameJob() {
        MatchedRequirement requirement = technology("RabbitMQ");

        assertThat(requirement.status()).isEqualTo(PARTIAL);
        assertThat(requirement.cvQuote()).isEqualTo("Built a payment service with Spring Boot, Angular and Kafka");
        assertThat(requirement.reason())
                .isEqualTo("The CV doesn't name it, only Kafka, which does a similar job.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RabbitMQ or an equivalent", "RabbitMQ ou outil équivalent",
            "RabbitMQ or similar", "RabbitMQ ou un autre broker"})
    void coversAnotherToolWhenTheAdAcceptsOne(String inAd) {
        assertThat(technology(inAd).status()).isEqualTo(COVERED);
        assertThat(technology(inAd).reason()).isEqualTo("The ad accepts an equivalent, and the CV names Kafka.");
    }

    @Test
    void missesATechnologyThatTheCvDoesNotName() {
        MatchedRequirement requirement = technology("Docker", null, ABSENT);

        assertThat(requirement.status()).isEqualTo(MISSING);
        assertThat(requirement.cvQuote()).isNull();
        assertThat(requirement.reason()).isEqualTo("The CV doesn't mention it.");
    }

    // ----- a technology: the model's word is checked -----------------------

    @Test
    void takesANameThatOnlyTheModelCanUnderstand() {
        // "Go" is also a word: the code alone can't tell.
        CvText cv = CvText.of("Go-live of the new shop\nWrote small tools in Go");
        MatchReading reading = labelled("R1", 2, "Go", SHOWN);

        MatchedRequirement requirement =
                only(MatchGrounding.ground(mustHave(TECHNOLOGY, "Golang"), reading, cv, null, NOW));

        assertThat(requirement.status()).isEqualTo(COVERED);
        assertThat(requirement.cvQuote()).isEqualTo("Wrote small tools in Go");
        assertThat(requirement.reason()).isEqualTo("The CV names Go.");
    }

    @ParameterizedTest(name = "the CV names Kafka, the ad asks for {0}")
    @CsvSource({"Elasticsearch, SHOWN", "Hibernate, CLOSE", "Node.js, CLOSE", "NoSQL, SHOWN",
            "Intelligence artificielle, SHOWN"})
    void neverTakesTheModelsWordForAnotherTechnology(String inAd, Label label) {
        MatchedRequirement requirement = technology(inAd, "Kafka", label);

        assertThat(requirement.status()).isEqualTo(MISSING);
        assertThat(requirement.cvQuote()).isNull();
        assertThat(requirement.reason()).isEqualTo("The CV doesn't mention it.");
    }

    @Test
    void neverCoversATechnologyUnderAnotherName() {
        // The model says it is the same one. It isn't, but the code knows that they do the same job.
        MatchedRequirement requirement = technology("AngularJS", "Angular", SHOWN);

        assertThat(requirement.status()).isEqualTo(PARTIAL);
        assertThat(requirement.reason())
                .isEqualTo("The CV doesn't name it, only Angular, which does a similar job.");
    }

    @Test
    void leavesAnEquivalentThatOnlyTheModelSeesToTheUser() {
        MatchedRequirement requirement = technology("Sage or an equivalent", "payment service", SHOWN);

        assertThat(requirement.status()).isEqualTo(TO_CHECK);
        assertThat(requirement.weight()).isNull();
        assertThat(requirement.reason())
                .isEqualTo("The ad accepts an equivalent. Check whether payment service is one.");
    }

    @Test
    void missesATechnologyWhoseNameIsNotInTheCv() {
        var result = ground(mustHave(TECHNOLOGY, "Kubernetes"), labelled("R1", 3, "Kubernetes", SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).cvQuote()).isNull();
        assertThat(result.unverified()).isEqualTo(1);
    }

    @Test
    void keepsTheModelsLabelWhenTheAdGivesNoName() {
        // There is nothing to look for, so nothing to compare.
        MatchedRequirement requirement = technology("databases", "payment service", CLOSE);

        assertThat(requirement.status()).isEqualTo(PARTIAL);
        assertThat(requirement.reason()).isEqualTo("The model's reason.");
    }

    // ----- the other requirements: no proof, no claim ----------------------

    @Test
    void keepsTheModelsLabelAndShowsTheLineOfTheCv() {
        var covered = only(ground(mustHave(KNOWLEDGE, "payment systems"),
                labelled("R1", 3, "Built a payment service", SHOWN), JANE));
        var partial = only(ground(mustHave(DEGREE, "degree in finance"),
                labelled("R1", 5, "Degree in computer science", CLOSE), JANE));

        assertThat(covered.status()).isEqualTo(COVERED);
        assertThat(covered.cvQuote()).isEqualTo("Built a payment service with Spring Boot, Angular and Kafka");
        assertThat(covered.reason()).isEqualTo("The model's reason.");
        assertThat(partial.status()).isEqualTo(PARTIAL);
    }

    @Test
    void findsAKnowHowThatIsOnlyANameWithoutTheModel() {
        var requirement = only(ground(mustHave(KNOWLEDGE, "message brokers"), NO_ANSWER, JANE));

        assertThat(requirement.status()).isEqualTo(COVERED);
        assertThat(requirement.reason()).isEqualTo("The CV names Kafka, an example of it.");
    }

    @ParameterizedTest(name = "{0} \"{1}\"")
    @CsvSource({"KNOWLEDGE, Kanban", "KNOWLEDGE, software practices (TDD and Clean Code)",
            "EXPERIENCE, experience of Kubernetes in production"})
    void givesHalfAtMostWhenTheCvDoesNotHaveTheNameThatTheAdGives(RequirementType type, String inAd) {
        var requirement = only(ground(mustHave(type, inAd), labelled("R1", 3, "Built a payment service", SHOWN), JANE));

        assertThat(requirement.status()).isEqualTo(PARTIAL);
        assertThat(requirement.cvQuote()).isEqualTo("Built a payment service with Spring Boot, Angular and Kafka");
        assertThat(requirement.reason()).isEqualTo("The CV doesn't name it. The model's reason.");
    }

    @ParameterizedTest(name = "\"{0}\", shown by \"{1}\"")
    @CsvSource({"design of Kafka topics, payment service", "Spring Boot in production, Spring Boot",
            "a safe place to go further, payment service"})
    void keepsTheModelsLabelWhenTheCvHasTheNameOrTheAdGivesNone(String inAd, String words) {
        var requirement = only(ground(mustHave(KNOWLEDGE, inAd), labelled("R1", 3, words, SHOWN), JANE));

        assertThat(requirement.status()).isEqualTo(COVERED);
        assertThat(requirement.reason()).isEqualTo("The model's reason.");
    }

    @Test
    void takesTheNameThatTheModelQuotesInAKnowHowToo() {
        // The code alone isn't sure of "Office" in a sentence.
        CvText cv = CvText.of("Trained the team on Office");
        var requirement = only(MatchGrounding.ground(mustHave(KNOWLEDGE, "advanced use of MS Office"),
                labelled("R1", 1, "Office", SHOWN), cv, null, NOW));

        assertThat(requirement.status()).isEqualTo(COVERED);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"Led a team of ten people", "null", "''"})
    void turnsAClaimWithoutProofIntoMissingAndCountsIt(String words) {
        var result = ground(mustHave(KNOWLEDGE, "team management"), labelled("R1", 3, words, SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).cvQuote()).isNull();
        // The model's sentence argued for the claim: it must not stay.
        assertThat(only(result).reason()).isEqualTo("No line of the CV could be found to prove it.");
        assertThat(result.unverified()).isEqualTo(1);
    }

    @Test
    void doesNotCountAnHonestMissingAsUnverified() {
        var result = ground(mustHave(KNOWLEDGE, "team management"), labelled("R1", null, null, ABSENT), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).reason()).isEqualTo("The model's reason.");
        assertThat(result.unverified()).isZero();
    }

    @Test
    void missesARequirementThatTheModelForgot() {
        assertThat(only(ground(mustHave(DEGREE, "a degree"), NO_ANSWER, JANE)).status()).isEqualTo(MISSING);
    }

    // ----- the years: 24 months, or 36 with the apprenticeship -------------

    /** What the model says about the two jobs. */
    private static MatchReading jobs(String id, Label label) {
        boolean none = label == ABSENT;
        return new MatchReading(List.of(
                new Answer(id + "-J1", none ? null : 2, none ? null : "Backend developer", "The first job.", label),
                new Answer(id + "-J2", none ? null : 4, none ? null : "Web developer", "The second job.", label)));
    }

    private static MatchGrounding.Result years(String inAd) {
        return ground(mustHave(EXPERIENCE, inAd), jobs("R1", SHOWN), JANE);
    }

    @ParameterizedTest(name = "\"{0}\" is {1}")
    @CsvSource(delimiter = '|', value = {
            "3 years of experience                 | COVERED",
            "5 years of experience                 | PARTIAL",
            "7 years of experience                 | KNOCK_OUT",
            "5 ans d'expérience hors apprentissage | KNOCK_OUT",
    })
    void comparesTheYearsWithTheDatesOfTheCv(String inAd, String status) {
        assertThat(only(years(inAd)).status()).hasToString(status);
    }

    @Test
    void explainsTheYearsAndQuotesAJob() {
        MatchedRequirement requirement = only(years("5 years of experience"));

        assertThat(requirement.reason()).isEqualTo("The jobs in the CV add up to 3 years. The ad asks for 5 years.");
        assertThat(requirement.cvQuote()).isEqualTo("Backend developer, Example Corp, January 2025 - Present");
    }

    @Test
    void listsTheYearsWithTheKnockOuts() {
        assertThat(years("7 years of experience").match().knockouts()).containsExactly(new Knockout(
                YEARS, false, "The jobs in the CV add up to 3 years. The ad asks for 7 years."));
        assertThat(years("5 years of experience").match().knockouts()).singleElement()
                .satisfies(knockout -> assertThat(knockout.ok()).isTrue());
    }

    @Test
    void doesNotTurnTheWrongKindOfExperienceIntoTheRightOne() {
        var result = ground(mustHave(EXPERIENCE, "2 years in accounting"), jobs("R1", ABSENT), JANE);
        String reason = "No job in the CV is of this kind. The ad asks for 2 years.";

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).reason()).isEqualTo(reason);
        // The model can be wrong about them, so it isn't a knock-out.
        assertThat(result.match().knockouts()).containsExactly(new Knockout(YEARS, null, reason));
    }

    @Test
    void trustsTheModelWhenTheAdGivesNoNumber() {
        var result = ground(mustHave(EXPERIENCE, "significant experience"),
                labelled("R1", 2, "Backend developer", SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(COVERED);
        assertThat(result.match().knockouts()).isEmpty();
    }

    @Test
    void doesNotKnockOutOnANiceToHave() {
        var result = ground(niceToHave(EXPERIENCE, "10 years of experience"), jobs("N1", SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(result.match().knockouts()).isEmpty();
    }

    @Test
    void countsTheJobsWithoutProof() {
        var result = ground(mustHave(EXPERIENCE, "3 years in web development"), new MatchReading(List.of(
                new Answer("R1-J1", 2, "Backend developer", "It is one.", SHOWN),
                new Answer("R1-J2", 4, "Webmaster", "It is one.", SHOWN))), JANE);

        assertThat(only(result).status()).isEqualTo(PARTIAL);
        assertThat(result.unverified()).isEqualTo(1);
    }

    @Test
    void onlyUsesTheAnswersAboutTheJobs() {
        var result = ground(mustHave(EXPERIENCE, "2 years in accounting"), new MatchReading(List.of(
                new Answer("R1", 2, "An accountant", "It is one.", SHOWN),
                new Answer("R1-J1", null, null, "A developer.", ABSENT),
                new Answer("R1-J2", null, null, "A developer.", ABSENT))), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(result.unverified()).isZero();
    }

    @Test
    void leavesTheYearsToCheckWhenTheCvGivesNoDateToTrust() {
        CvProfile madeUpYear = profile(List.of(job("Backend developer", CvDate.of(2019, 1), null)));
        CvProfile noJob = profile(List.of());

        // Without a job to count, there is only one question.
        MatchReading one = labelled("R1", 2, "Backend developer", SHOWN);
        for (var result : List.of(
                ground(mustHave(EXPERIENCE, "3 years of experience"), jobs("R1", SHOWN), madeUpYear),
                ground(mustHave(EXPERIENCE, "3 years of experience"), one, noJob),
                ground(mustHave(EXPERIENCE, "3 years of experience"), one, null))) {
            assertThat(only(result).status()).isEqualTo(TO_CHECK);
            assertThat(only(result).cvQuote()).startsWith("Backend developer");
            assertThat(result.match().knockouts()).singleElement()
                    .satisfies(knockout -> assertThat(knockout.ok()).isNull());
        }
    }

    // ----- the languages ---------------------------------------------------

    @ParameterizedTest(name = "\"{0}\" with B2 in the CV: {1}")
    @CsvSource(delimiter = '|', value = {
            "professional English | COVERED | The CV says B2, and the ad asks for about B2.",
            "Anglais courant      | PARTIAL | The CV says B2, and the ad asks for about C1.",
    })
    void comparesTheTwoLevelsWithoutTheModel(String inAd, MatchStatus status, String reason) {
        var result = ground(mustHave(LANGUAGE, inAd), NO_ANSWER, JANE);

        assertThat(only(result).status()).isEqualTo(status);
        assertThat(only(result).cvQuote()).isEqualTo("Languages: French (native), English (B2)");
        // A lower level costs half of the points. It isn't a knock-out.
        assertThat(result.match().knockouts()).containsExactly(new Knockout(LANGUAGES, true, reason));
    }

    @Test
    void keepsTheModelsLabelWhenALevelIsMissing() {
        CvProfile noLevel = profile(List.of(), new Language("English", null));
        // The model misread the level at upload: the CV says B2.
        CvProfile wrongLevel = profile(List.of(), new Language("English", "C2"));
        MatchReading reading = labelled("R1", 6, "English (B2)", SHOWN);

        assertThat(only(ground(mustHave(LANGUAGE, "technical English"), reading, JANE)).reason())
                .isEqualTo("The model's reason.");
        for (CvProfile profile : new CvProfile[] {null, noLevel, wrongLevel}) {
            assertThat(only(ground(mustHave(LANGUAGE, "fluent English"), reading, profile)).reason())
                    .isEqualTo("The model's reason.");
        }
    }

    @Test
    void knocksOutWhenTheCvListsItsLanguagesWithoutTheOneAskedFor() {
        var result = ground(mustHave(LANGUAGE, "Allemand courant"), labelled("R1", null, null, ABSENT), JANE);

        assertThat(only(result).status()).isEqualTo(KNOCK_OUT);
        assertThat(result.match().knockouts()).containsExactly(
                new Knockout(LANGUAGES, false, "The CV lists its languages, without German."));
    }

    @Test
    void neverTakesOneLanguageForAnother() {
        // What the model said of a CV without German: "C1 in English is higher than fluent".
        Answer[] claims = {
                new Answer("R1", 6, "English (B2)", "Higher than fluent.", SHOWN),
                new Answer("N1", 6, "English (B2)", "Higher than fluent.", CLOSE)};

        var match = ground(posting(
                List.of(new Requirement("R1", LANGUAGE, "Allemand courant")),
                List.of(new Requirement("N1", LANGUAGE, "Spanish")), null, null),
                new MatchReading(List.of(claims)), JANE).match();

        assertThat(match.requirements()).extracting(MatchedRequirement::status).containsExactly(KNOCK_OUT, MISSING);
        assertThat(match.requirements()).extracting(MatchedRequirement::cvQuote).containsOnlyNulls();
        assertThat(match.requirements()).extracting(MatchedRequirement::reason).containsExactly(
                "The CV lists its languages, without German.", "The CV lists its languages, without Spanish.");
    }

    @Test
    void coversHalfOfTwoLanguagesWhenTheCvShowsOneOfThem() {
        var result = ground(mustHave(LANGUAGE, "Fluent German and good English"),
                labelled("R1", 6, "English (B2)", SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(PARTIAL);
        assertThat(only(result).cvQuote()).isEqualTo("Languages: French (native), English (B2)");
        // Not a knock-out by itself: "English, German appreciated" is written like this too.
        assertThat(result.match().knockouts()).containsExactly(
                new Knockout(LANGUAGES, null, "The CV lists its languages, without German."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"German or English", "Allemand ou anglais", "German/English"})
    void acceptsOneLanguageWhenTheAdGivesAChoice(String inAd) {
        var result = ground(mustHave(LANGUAGE, inAd), labelled("R1", 6, "English (B2)", SHOWN), JANE);

        assertThat(only(result).status()).isEqualTo(COVERED);
        assertThat(result.match().knockouts()).containsExactly(new Knockout(LANGUAGES, true, "The model's reason."));
    }

    @Test
    void leavesALanguageToCheckWhenTheCvListsNone() {
        var result = ground(mustHave(LANGUAGE, "Allemand courant"), labelled("R1", null, null, ABSENT), null);

        assertThat(only(result).status()).isEqualTo(TO_CHECK);
        assertThat(result.match().knockouts()).singleElement().satisfies(k -> assertThat(k.ok()).isNull());
    }

    @Test
    void doesNotKnockOutOnALanguageThatTheCvNames() {
        // The model missed the line. Java sees that the CV talks about English.
        var result = ground(mustHave(LANGUAGE, "good technical English"), labelled("R1", null, null, ABSENT),
                profile(List.of(), new Language("English", null)));

        assertThat(only(result).status()).isEqualTo(TO_CHECK);
    }

    @Test
    void doesNotKnockOutOnTheLanguageTheCvIsWrittenIn() {
        CvText inFrench = CvText.of("Développeuse, avec un an de projets pour des boutiques\nLangues : anglais (C1)");
        CvProfile profile = profile(List.of(), new Language("anglais", "C1"));

        var result = MatchGrounding.ground(mustHave(LANGUAGE, "Français courant"),
                labelled("R1", null, null, ABSENT), inFrench, profile, NOW);

        assertThat(only(result).status()).isEqualTo(TO_CHECK);
        assertThat(only(result).reason()).isEqualTo("The CV doesn't say enough about French.");
    }

    @Test
    void missesALanguageThatIsOnlyAPlusAndSaysWhyItself() {
        var result = ground(niceToHave(LANGUAGE, "German"), labelled("N1", null, null, ABSENT), JANE);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).reason()).isEqualTo("The CV lists its languages, without German.");
        assertThat(result.match().knockouts()).isEmpty();
    }

    @Test
    void missesALanguageThatIsOnlyAPlusWhenTheCvListsNone() {
        var result = ground(niceToHave(LANGUAGE, "German"), labelled("N1", null, null, ABSENT), null);

        assertThat(only(result).status()).isEqualTo(MISSING);
        assertThat(only(result).reason()).isEqualTo("The CV doesn't say enough about German.");
        assertThat(result.match().knockouts()).isEmpty();
    }

    // ----- what the model is asked -----------------------------------------

    @Test
    void asksTheModelOnlyWhatTheCodeCannotSettle() {
        ExtractedPosting posting = posting(
                List.of(new Requirement("R1", RequirementType.AUTHORIZATION, "security clearance"),
                        new Requirement("R2", TECHNOLOGY, "Kafka"),
                        new Requirement("R3", TECHNOLOGY, "Docker"),
                        new Requirement("R4", LANGUAGE, "professional English"),
                        new Requirement("R5", LANGUAGE, "Italian")),
                List.of(new Requirement("N1", KNOWLEDGE, "payments"), new Requirement("N2", KNOWLEDGE, "Kafka")),
                null, null);

        assertThat(MatchGrounding.toAsk(posting, CV, JANE)).extracting(Requirement::id)
                .containsExactly("R3", "N1");
        // The CV could not be read at upload: its levels aren't known.
        assertThat(MatchGrounding.toAsk(posting, CV, null)).extracting(Requirement::id)
                .containsExactly("R3", "R4", "N1");
    }

    @Test
    void asksAboutEachJobWhenTheAdGivesANumberOfYears() {
        // The title of the ad is "Backend developer": the titles of the jobs settle R3.
        var posting = posting(List.of(new Requirement("R1", EXPERIENCE, "3 years in web development"),
                new Requirement("R2", EXPERIENCE, "significant experience"),
                new Requirement("R3", EXPERIENCE, "3 years of experience")), List.of(), null, null);

        assertThat(MatchGrounding.jobsToAsk(posting, CV, JANE)).extracting(Requirement::id)
                .containsExactly("R1-J1", "R1-J2");
        // Their lines stay in the first list too: without them, the other answers changed.
        assertThat(MatchGrounding.toAsk(posting, CV, JANE)).extracting(Requirement::id)
                .containsExactly("R1", "R2", "R3");

        // Without a job to count, they are requirements like the others.
        assertThat(MatchGrounding.jobsToAsk(posting, CV, null)).isEmpty();
        assertThat(MatchGrounding.toAsk(posting, CV, null)).extracting(Requirement::id)
                .containsExactly("R1", "R2", "R3");
    }

    @Test
    void asksOnlyAboutTheJobsWhenNothingElseIsLeft() {
        var posting = posting(List.of(new Requirement("R1", EXPERIENCE, "3 years in web development"),
                new Requirement("R2", TECHNOLOGY, "Kafka")), List.of(), null, null);

        assertThat(MatchGrounding.toAsk(posting, CV, JANE)).isEmpty();
        assertThat(MatchGrounding.jobsToAsk(posting, CV, JANE)).hasSize(2);
    }

    @Test
    void keepsTheListOfTheJobsShort() {
        CvProfile manyJobs = profile(Collections.nCopies(20,
                job("Web developer", CvDate.of(2024, 1), CvDate.of(2024, 12))));
        var posting = posting(List.of(new Requirement("R1", EXPERIENCE, "3 years in web development")),
                List.of(new Requirement("N1", EXPERIENCE, "2 years in online sales")), null, null);

        assertThat(MatchGrounding.jobsToAsk(posting, CV, manyJobs)).hasSize(30);
    }

    // ----- what a CV can't show --------------------------------------------

    @Test
    void leavesAnAuthorizationToCheck() {
        var result = ground(mustHave(RequirementType.AUTHORIZATION, "security clearance"), NO_ANSWER, JANE);

        assertThat(only(result).status()).isEqualTo(TO_CHECK);
        assertThat(result.match().knockouts()).containsExactly(new Knockout(AUTHORIZATION, null, "security clearance"));
    }

    private static List<Knockout> knockoutsInLyon(RemotePolicy remote) {
        return ground(posting(List.of(), List.of(), "Lyon", remote), NO_ANSWER, JANE).match().knockouts();
    }

    @Test
    void leavesThePlaceToCheckUnlessTheJobIsRemote() {
        assertThat(knockoutsInLyon(RemotePolicy.HYBRID))
                .containsExactly(new Knockout(LOCATION, null, "The job is in Lyon, partly remote."));
        assertThat(knockoutsInLyon(null))
                .containsExactly(new Knockout(LOCATION, null, "The job is in Lyon."));
        assertThat(knockoutsInLyon(RemotePolicy.REMOTE)).isEmpty();
    }

    // ----- the whole report ------------------------------------------------

    @Test
    void scoresTheRequirementsAndLeavesOutTheKnockOutsAndWhatIsLeftToCheck() {
        ExtractedPosting posting = posting(
                List.of(new Requirement("R1", TECHNOLOGY, "Spring Boot"),
                        new Requirement("R2", TECHNOLOGY, "RabbitMQ"),
                        new Requirement("R3", LANGUAGE, "fluent German"),
                        new Requirement("R4", RequirementType.AUTHORIZATION, "security clearance"),
                        new Requirement("R5", DEGREE, "a degree in computer science")),
                List.of(new Requirement("N1", TECHNOLOGY, "Docker")), null, null);
        MatchReading reading = new MatchReading(List.of(
                new Answer("R2", null, null, "No RabbitMQ.", ABSENT),
                new Answer("R3", null, null, "No German.", ABSENT),
                new Answer("R5", 5, "Degree in computer science", "It has one.", SHOWN),
                new Answer("N1", null, null, "No Docker.", ABSENT)));

        var match = ground(posting, reading, JANE).match();

        assertThat(match.requirements()).extracting(MatchedRequirement::id)
                .containsExactly("R1", "R2", "R3", "R4", "R5", "N1");
        assertThat(match.requirements()).extracting(MatchedRequirement::status)
                .containsExactly(COVERED, PARTIAL, KNOCK_OUT, TO_CHECK, COVERED, MISSING);
        assertThat(match.requirements()).extracting(MatchedRequirement::weight)
                .containsExactly(1.5, 1.5, null, null, 2.0, 1.0);
        // 1.5 + 0.75 + 2 = 4.25 out of 6
        assertThat(match.fitScore()).isEqualTo(71);
    }

    @Test
    void hasNoScoreForAnAdThatAsksForNothing() {
        var match = ground(posting(List.of(), List.of(), null, null), NO_ANSWER, JANE).match();

        assertThat(match.requirements()).isEmpty();
        assertThat(match.fitScore()).isNull();
    }
}
