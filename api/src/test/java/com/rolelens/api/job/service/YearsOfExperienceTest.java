package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.service.YearsOfExperience.Finding;
import com.rolelens.api.job.utilities.CvText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.YearMonth;
import java.util.List;

import static com.rolelens.api.job.dto.MatchReading.Label.ABSENT;
import static com.rolelens.api.job.dto.MatchReading.Label.CLOSE;
import static com.rolelens.api.job.dto.MatchReading.Label.SHOWN;
import static com.rolelens.api.job.enums.MatchStatus.COVERED;
import static com.rolelens.api.job.enums.MatchStatus.KNOCK_OUT;
import static com.rolelens.api.job.enums.MatchStatus.MISSING;
import static com.rolelens.api.job.enums.MatchStatus.PARTIAL;
import static com.rolelens.api.job.enums.MatchStatus.TO_CHECK;
import static com.rolelens.api.job.enums.RequirementType.EXPERIENCE;
import static org.assertj.core.api.Assertions.assertThat;

/** Which jobs count and what they add up to. How a report shows it is in MatchGroundingTest. */
class YearsOfExperienceTest {

    private static final YearMonth NOW = YearMonth.of(2026, 12);

    private static final CvText CV = CvText.of("""
            Jane Doe
            Backend developer, Example Corp, January 2025 - Present
            Built a payment service with Java and Spring Boot
            Web developer (apprenticeship), Sample Shop, January 2024 - December 2024
            Online shop in PHP
            Cook, Sample Bistro, January 2020 - December 2022
            Prepared 80 meals a day
            Skills
            Java, PHP, Python, Docker
            """);

    private static final Experience BACKEND = job("Backend developer", "Example Corp", "2025-01", null);
    private static final Experience WEB = job("Web developer (apprenticeship)", "Sample Shop", "2024-01", "2024-12");
    private static final Experience COOK = job("Cook", "Sample Bistro", "2020-01", "2022-12");

    /** 24 months, 12 and 36 on NOW. */
    private static final CvProfile JANE = profile(BACKEND, WEB, COOK);

    private static CvProfile profile(Experience... jobs) {
        return new CvProfile(List.of(jobs), List.of(), List.of(), List.of());
    }

    private static Experience job(String title, String employer, String start, String end) {
        return new Experience(title, employer, CvDate.parse(start), end == null ? null : CvDate.parse(end));
    }

    private static YearsOfExperience years(String inAd, CvText cv, CvProfile profile) {
        return years(inAd, null, cv, profile);
    }

    private static YearsOfExperience years(String inAd, String adTitle, CvText cv, CvProfile profile) {
        return YearsOfExperience.of(new Requirement("R1", EXPERIENCE, inAd), adTitle, cv, profile).orElseThrow();
    }

    /** @param labels what the model says about each job, in the order of the CV. It quotes their titles */
    private static Finding compare(String inAd, CvText cv, CvProfile profile, Label... labels) {
        return years(inAd, cv, profile).compare(id -> {
            int job = Integer.parseInt(id.substring("R1-J".length())) - 1;
            return job >= labels.length ? null : new Answer(id, null, labels[job] == ABSENT ? null
                    : profile.experience().get(job).title(), "The model's reason.", labels[job]);
        }, NOW);
    }

    private static Finding compare(String inAd, Label... labels) {
        return compare(inAd, CV, JANE, labels);
    }

    // ----- the jobs that count ---------------------------------------------

    @ParameterizedTest(name = "{0} years are {1}")
    @CsvSource(nullValues = "null", value = {
            "3,  COVERED,   true",
            "4,  PARTIAL,   true",
            "6,  PARTIAL,   true",
            // under half, but with the years as a cook there would be enough: the model can be wrong about them
            "7,  MISSING,   null",
            "12, MISSING,   null",
            // under half whatever the jobs are
            "13, KNOCK_OUT, false",
    })
    void addsUpOnlyTheJobsOfTheKindThatTheAdAsksFor(int asked, MatchStatus status, Boolean isMet) {
        Finding found = compare(asked + " years in web development", SHOWN, SHOWN, ABSENT);

        assertThat(found.status()).isEqualTo(status);
        assertThat(found.isMet()).isEqualTo(isMet);
        assertThat(found.reason()).isEqualTo((status == KNOCK_OUT ? "The jobs in the CV add up to 6 years."
                : "The jobs of this kind in the CV add up to 3 years. Not counted: Cook.")
                + " The ad asks for " + asked + " years.");
    }

    @Test
    void neverCoversTheYearsWithAJobThatOnlyComesClose() {
        Finding found = compare("3 years as a backend developer", SHOWN, CLOSE, ABSENT);

        assertThat(found.status()).isEqualTo(PARTIAL);
        assertThat(found.isMet()).isTrue();
        assertThat(found.cvQuote()).startsWith("Backend developer, Example Corp");
        assertThat(found.reason()).isEqualTo("The jobs of this kind in the CV add up to 2 years, or 3 years "
                + "with the ones that come close. Not counted: Cook. The ad asks for 3 years.");
    }

    @Test
    void leavesTheConditionToTheUserWhenItTakesTheCloseJobs() {
        Finding onlyClose = compare("3 years as a backend developer", CLOSE, CLOSE, ABSENT);
        Finding mostlyClose = compare("3 years as a backend developer", CLOSE, SHOWN, ABSENT);

        assertThat(onlyClose.status()).isEqualTo(PARTIAL);
        assertThat(onlyClose.isMet()).isNull();
        assertThat(onlyClose.reason()).isEqualTo("The jobs in the CV that come close add up to 3 years. "
                + "Not counted: Cook. The ad asks for 3 years.");
        assertThat(mostlyClose.status()).isEqualTo(PARTIAL);
        assertThat(mostlyClose.isMet()).isNull();
    }

    @Test
    void saysWhenNoJobIsOfThisKind() {
        Finding found = compare("2 years in accounting", ABSENT, ABSENT, ABSENT);

        assertThat(found.status()).isEqualTo(MISSING);
        assertThat(found.isMet()).isNull();
        assertThat(found.cvQuote()).isNull();
        assertThat(found.reason()).isEqualTo("No job in the CV is of this kind. The ad asks for 2 years.");
    }

    @Test
    void doesNotCountAJobWithoutProof() {
        Finding found = years("3 years in web development", CV, JANE).compare(id ->
                new Answer(id, 2, "Webmaster", "It is one.", SHOWN), NOW);

        assertThat(found.status()).isEqualTo(MISSING);
        assertThat(found.unverified()).isEqualTo(3);
    }

    @Test
    void doesNotTakeALineAboutAnotherJobAsProof() {
        // Asked about the cook, the model answers about the developer.
        Finding found = years("6 years in web development", CV, JANE).compare(id ->
                new Answer(id, 2, "Backend developer", "A developer.", SHOWN), NOW);

        assertThat(found.reason()).isEqualTo("The jobs of this kind in the CV add up to 2 years. "
                + "Not counted: Web developer (apprenticeship), Cook. The ad asks for 6 years.");
        assertThat(found.unverified()).isEqualTo(2);
    }

    // ----- the languages: the code looks for them in the lines of a job ----

    @ParameterizedTest(name = "\"{0}\" is {1}")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "2 years of Java              | COVERED   | true  | Built a payment service with Java and Spring Boot",
            "3 years of Java              | PARTIAL   | true  | Built a payment service with Java and Spring Boot",
            "2 years of PHP               | PARTIAL   | true  | Online shop in PHP",
            "3 years of PHP               | MISSING   | null  | null",
            "3 years of Java or PHP       | COVERED   | true  | Built a payment service with Java and Spring Boot",
            "3 years of Java and PHP      | PARTIAL   | null  | Built a payment service with Java and Spring Boot",
            // only in the skills: a job can have left it out
            "2 years of Python            | MISSING   | null  | null",
            // nowhere in the CV: not a knock-out, the ad could have been misread
            "2 years of Ruby              | MISSING   | null  | null",
    })
    void looksForALanguageInTheLinesOfEachJob(String inAd, MatchStatus status, Boolean isMet, String quote) {
        // The model would count everything, but it is only asked about the cook.
        Finding found = compare(inAd, SHOWN, SHOWN, ABSENT);

        assertThat(found.status()).isEqualTo(status);
        assertThat(found.isMet()).isEqualTo(isMet);
        assertThat(found.cvQuote()).isEqualTo(quote);
    }

    @Test
    void needsTheNameInWhatTheModelQuotesWhenTheAdGivesOne() {
        // Nothing shows where this job ends, so the skills could be taken for its own.
        CvText cv = CvText.of("Web developer, Example Corp, January 2024 - December 2025\nOnline shop\nPHP, Java");
        CvProfile profile = profile(job("Web developer", "Example Corp", "2024-01", "2025-12"));

        assertThat(compare("2 years in web development", cv, profile, SHOWN).status()).isEqualTo(COVERED);
        assertThat(compare("2 years in web development with PHP", cv, profile, SHOWN).status()).isEqualTo(PARTIAL);
        assertThat(years("2 years in web development with PHP", cv, profile).compare(id ->
                new Answer(id, 3, "PHP", "It names it.", SHOWN), NOW).status()).isEqualTo(COVERED);
    }

    // ----- any developer: the title of a job is enough ---------------------

    @ParameterizedTest(name = "\"{0}\" for \"{1}\"")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "3 years in software development | null",
            "3 years of experience           | Java Developer",
    })
    void countsEveryJobAsADeveloperWithoutTheModel(String inAd, String adTitle) {
        YearsOfExperience years = years(inAd, adTitle, CV, JANE);

        assertThat(years.toAsk()).extracting(Requirement::id).containsExactly("R1-J3");

        Finding found = years.compare(id -> new Answer(id, null, null, "A cook.", ABSENT), NOW);
        assertThat(found.status()).isEqualTo(COVERED);
        assertThat(found.cvQuote()).startsWith("Backend developer, Example Corp");
        assertThat(found.reason()).isEqualTo("The jobs of this kind in the CV add up to 3 years. "
                + "Not counted: Cook. The ad asks for 3 years.");
    }

    @Test
    void asksTheModelAboutADeveloperWhoseTitleIsNotInTheCv() {
        CvProfile profile = profile(job("Software engineer", "Example Corp", "2025-01", null));

        assertThat(years("2 years in software development", CV, profile).toAsk()).hasSize(1);
    }

    // ----- what the model is asked -----------------------------------------

    @Test
    void asksOneQuestionForEachJobWithItsLines() {
        assertThat(years("3 years in web development", CV, JANE).toAsk()).containsExactly(
                new Requirement("R1-J1", EXPERIENCE,
                        "3 years in web development | in this job: Backend developer, Example Corp (lines 2 to 3)"),
                new Requirement("R1-J2", EXPERIENCE, "3 years in web development "
                        + "| in this job: Web developer (apprenticeship), Sample Shop (lines 4 to 5)"),
                new Requirement("R1-J3", EXPERIENCE,
                        "3 years in web development | in this job: Cook, Sample Bistro (lines 6 to 7)"));
    }

    @Test
    void asksOnlyAboutTheJobsThatTheNamesDoNotSettle() {
        assertThat(years("3 years of Java", CV, JANE).toAsk()).extracting(Requirement::id).containsExactly("R1-J3");
        assertThat(years("3 years of Ruby", CV, JANE).toAsk()).isEmpty();
        assertThat(years("3 years, excluding apprenticeships", CV, JANE).toAsk()).extracting(Requirement::text)
                .noneMatch(question -> question.contains("Web developer"));
    }

    @Test
    void givesTheJobWithoutItsLinesWhenTheyAreNotClear() {
        CvProfile profile = profile(job("Webmaster", null, "2020-01", "2022-12"));

        assertThat(years("3 years in web development", CV, profile).toAsk()).extracting(Requirement::text)
                .containsExactly("3 years in web development | in this job: Webmaster");
    }

    @Test
    void countsAJobAsCloseWhenTheModelWasNotAskedAboutIt() {
        assertThat(compare("3 years in web development", SHOWN, SHOWN).reason()).startsWith("The jobs of this kind "
                + "in the CV add up to 3 years. ");
        assertThat(compare("5 years in web development", SHOWN, SHOWN).reason()).startsWith("The jobs of this kind "
                + "in the CV add up to 3 years, or 6 years with the ones that come close. ");
    }

    // ----- the dates -------------------------------------------------------

    @ParameterizedTest(name = "\"{0}\" is {1}")
    @CsvSource(delimiter = '|', value = {
            "2 years, excluding apprenticeships    | COVERED",
            "3 years, excluding apprenticeships    | PARTIAL",
            "2 ans post-diplôme                    | COVERED",
            "3 ans post-diplôme                    | PARTIAL",
            "3 ans hors stage                      | COVERED",
    })
    void leavesOutTheJobsThatTheAdDoesNotCount(String inAd, MatchStatus status) {
        assertThat(compare(inAd, CV, profile(BACKEND, WEB), SHOWN, SHOWN).status()).isEqualTo(status);
    }

    @Test
    void saysWhatItLeftOut() {
        assertThat(compare("30 months, excluding internships and apprenticeships", SHOWN, ABSENT).reason())
                .isEqualTo("The jobs of this kind in the CV add up to 2 years, without internships and "
                        + "apprenticeships. Not counted: Cook. The ad asks for 2 years 6 months.");
    }

    @Test
    void findsAnApprenticeshipInTheNameOfTheEmployerToo() {
        CvProfile profile = profile(job("Web developer", "Sample Shop (apprenticeship)", "2024-01", "2024-12"));

        assertThat(compare("1 year, excluding apprenticeships", CV, profile).status()).isEqualTo(KNOCK_OUT);
    }

    @ParameterizedTest(name = "\"2019 - 2021\" for {0} is {1}")
    @CsvSource(delimiter = '|', value = {
            // from 14 to 36 months
            "1 year   | COVERED   | The jobs in the CV add up to at least 1 year 2 months.",
            "2 years  | PARTIAL   | The jobs in the CV add up to at least 1 year 2 months.",
            "5 years  | TO_CHECK  | The dates of the CV aren't clear enough to count the years.",
            "7 years  | KNOCK_OUT | The jobs in the CV add up to at most 3 years.",
    })
    void neverKnocksOutOnYearsThatTheCvLeavesOpen(String asked, MatchStatus status, String reason) {
        CvText cv = CvText.of("Backend developer, Example Corp, 2019 - 2021");
        CvProfile profile = profile(job("Backend developer", "Example Corp", "2019", "2021"));

        Finding found = compare(asked + " of experience", cv, profile, SHOWN);

        assertThat(found.status()).isEqualTo(status);
        assertThat(found.reason()).isEqualTo(reason + " The ad asks for " + asked + ".");
    }

    @Test
    void onlyNeedsTheDatesOfTheJobsThatCount() {
        // 2015 isn't in the CV: the model made it up.
        CvProfile profile = profile(BACKEND, job("Cook", "Sample Bistro", "2015-01", "2022-12"));

        assertThat(compare("2 years in web development", CV, profile, SHOWN, ABSENT).status()).isEqualTo(COVERED);
        assertThat(compare("3 years in web development", CV, profile, SHOWN, CLOSE).status()).isEqualTo(PARTIAL);
        assertThat(compare("3 years in catering", CV, profile, ABSENT, SHOWN).status()).isEqualTo(TO_CHECK);
        // Under half as far as the CV tells, but it doesn't tell everything.
        assertThat(compare("9 years in web development", CV, profile, SHOWN, ABSENT).status()).isEqualTo(MISSING);
    }
}
