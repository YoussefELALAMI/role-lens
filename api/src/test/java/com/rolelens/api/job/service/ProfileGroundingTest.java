package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Education;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import com.rolelens.api.job.dto.CvProfile.Skill;
import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.dto.CvReading.Skills;
import com.rolelens.api.job.utilities.CvText;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileGroundingTest {

    private static CvReading reading(String... skills) {
        return new CvReading(
                List.of(new Experience("Backend developer", "Example Corp", CvDate.of(2023, 9), null)),
                List.of(),
                new Skills(List.of(skills), List.of(), List.of(), List.of()),
                List.of(new Language("French", "native")));
    }

    private static ProfileGrounding.Result ground(String cv, String... skills) {
        return ProfileGrounding.ground(reading(skills), CvText.of(cv));
    }

    /** The same, when the model read the names in the skills section of the CV. */
    private static ProfileGrounding.Result groundListed(String cv, String... skills) {
        return ProfileGrounding.ground(new CvReading(List.of(), List.of(),
                new Skills(List.of(), List.of(), List.of(), List.of(skills)), List.of()), CvText.of(cv));
    }

    private static List<String> names(ProfileGrounding.Result result) {
        return result.profile().skills().stream().map(Skill::name).toList();
    }

    // ----- only what the CV has --------------------------------------------

    @Test
    void keepsASkillThatTheCvOnlyNamesInAList() {
        var result = ground("Skills\nElixir, Vitest, analyse numérique", "Elixir", "Vitest", "analyse numérique");

        assertThat(names(result)).containsExactly("Elixir", "Vitest", "analyse numérique");
        assertThat(result.dropped()).isZero();
    }

    @Test
    void dropsASkillThatTheCvDoesNotHave() {
        // "Spring, so surely Hibernate."
        var result = ground("Built a shop with Spring Boot", "Spring Boot", "Hibernate");

        assertThat(names(result)).containsExactly("Spring Boot");
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void doesNotTakeAPartOfAWordForASkill() {
        var result = ground("JavaScript, PostgreSQL", "Java", "SQL");

        assertThat(names(result)).containsExactly("JavaScript", "PostgreSQL");
        assertThat(result.dropped()).isEqualTo(2);
    }

    @Test
    void readsANameThatRunsOverALineBreak() {
        var result = ground("Courses in embedded\nsystems and maths", "embedded systems");

        assertThat(result.profile().skills()).containsExactly(
                new Skill("embedded systems", "Courses in embedded systems and maths"));
    }

    // ----- what the model missed -------------------------------------------

    @Test
    void addsTheTechnologiesThatTheModelMissed() {
        var result = ground("Built a shop with Java and Docker\nTools: Git, Maven", "Java");

        assertThat(names(result)).containsExactly("Java", "Docker", "Git", "Maven");
        assertThat(result.dropped()).isZero();
    }

    @Test
    void addsNoneThatTheCvDoesNotSurelyName() {
        assertThat(names(ground("Ready to go live and to react quickly"))).isEmpty();
    }

    @Test
    void doesNotTakeTheNameOfAnEmployerForASkill() {
        List<Experience> jobs = List.of(new Experience("Support engineer", "Datadog France", CvDate.of(2021), null),
                new Experience("Student job", null, CvDate.of(2019), CvDate.of(2020)));
        CvText cv = CvText.of("Support engineer, Datadog France, since 2021\nFixed Java agents");

        var readAsAnEmployer = ProfileGrounding.ground(new CvReading(jobs, List.of(),
                new Skills(List.of("Java"), List.of(), List.of(), List.of()), List.of()), cv);
        var readAsATool = ProfileGrounding.ground(new CvReading(jobs, List.of(),
                new Skills(List.of("Datadog", "Java"), List.of(), List.of(), List.of()), List.of()), cv);

        assertThat(names(readAsAnEmployer)).containsExactly("Java");
        assertThat(names(readAsATool)).containsExactly("Datadog", "Java");
    }

    // ----- once each -------------------------------------------------------

    @Test
    void keepsASkillOnceWhateverItsSpelling() {
        assertThat(names(ground("REST APIs, API REST, REST", "REST APIs", "API REST", "REST"))).containsExactly("REST");
        assertThat(names(ground("Node.js and NodeJS", "Node.js", "NodeJS"))).hasSize(1);
    }

    @Test
    void cutsAGroupOfSkills() {
        var result = ground("Angular (NgRx), HTML / CSS, XML (SVG, RSS)\nBuilt the RSS feeds of a news site",
                "Angular (NgRx)", "HTML / CSS", "XML (SVG, RSS)", "NgRx");

        assertThat(names(result)).containsExactly("Angular", "NgRx", "HTML", "CSS", "XML", "SVG", "RSS");
        assertThat(result.dropped()).isZero();
        // Each one has its own line.
        assertThat(result.profile().skills()).contains(new Skill("RSS", "Built the RSS feeds of a news site"));
    }

    @Test
    void takesTheWordsAroundANameForASkillOnlyInTheSkillsSection() {
        String cv = "Cleaned the Gradle files and the sql queries\nSkills: Java, Java multithreading, Consul (annuaire)";

        // Without a capital letter, only the model saw "sql": its words stay.
        assertThat(names(ground(cv, "Gradle files", "sql queries", "Java multithreading")))
                .containsExactly("Gradle", "Java", "sql queries");
        assertThat(names(groundListed(cv, "Java multithreading", "Consul", "Consul (annuaire)")))
                .containsExactly("Consul", "Gradle", "Java", "Java multithreading", "Consul (annuaire)");
    }

    @Test
    void readsEveryPartOfTheCv() {
        CvReading reading = new CvReading(List.of(),
                List.of(), new Skills(List.of("Java"), List.of("Elixir"), List.of("maths"), List.of("Vitest", "Java")),
                List.of());

        var result = ProfileGrounding.ground(reading, CvText.of("Java\nElixir\nmaths\nVitest, Java"));

        assertThat(names(result)).containsExactly("Java", "Elixir", "maths", "Vitest");
    }

    // ----- the dates -------------------------------------------------------

    @Test
    void takesAwayTheMonthsThatTheCvDoesNotGive() {
        CvReading reading = new CvReading(
                List.of(new Experience("Sales assistant", "Example Shop", CvDate.of(2021, 1), CvDate.of(2025, 12)),
                        new Experience("Waiter", null, CvDate.of(2019, 6), CvDate.of(2020, 8))),
                List.of(new Education("Bachelor", null, null, CvDate.of(2016, 9), null)),
                new Skills(List.of(), List.of(), List.of(), List.of()), List.of());

        var profile = ProfileGrounding.ground(reading, CvText.of("""
                Sales assistant, Example Shop, 2021 – 2025

                Waiter, June 2019 – 08/2020

                Bachelor, since 2016
                """)).profile();

        assertThat(profile.experience()).extracting(Experience::startDate)
                .containsExactly(CvDate.of(2021), CvDate.of(2019, 6));
        assertThat(profile.experience()).extracting(Experience::endDate)
                .containsExactly(CvDate.of(2025), CvDate.of(2020, 8));
        assertThat(profile.education()).extracting(Education::startDate).containsExactly(CvDate.of(2016));
    }

    // ----- the line that shows it ------------------------------------------

    @Test
    void givesTheWholeLineOfTheCvThatShowsTheSkill() {
        var result = ground("Skills: Java, Kafka\n• Moved the orders of   the shop to Kafka", "Kafka");

        assertThat(result.profile().skills()).contains(
                new Skill("Kafka", "Moved the orders of the shop to Kafka"),
                new Skill("Java", "Skills: Java, Kafka"));
    }

    @Test
    void leavesTheRestOfTheReadingAsItIs() {
        CvReading reading = reading("Hibernate");

        var profile = ProfileGrounding.ground(
                reading, CvText.of("Backend developer, Example Corp, Sept. 2023 – present")).profile();

        assertThat(profile.experience()).isEqualTo(reading.experience());
        assertThat(profile.education()).isEqualTo(reading.education());
        assertThat(profile.languages()).isEqualTo(reading.languages());
    }
}
