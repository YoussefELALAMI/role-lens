package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Skill;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileGroundingTest {

    private static final String CV = """
            Software Engineer — Sopra Steria
            Built test automation in Java, Spring Boot
            and Kafka   for the national e-invoicing platform.
            Langues : français, anglais. Développement d'outils internes.
            """;

    private static CvProfile profileWith(Skill... skills) {
        return new CvProfile(
                List.of(new CvProfile.Experience("Software Engineer", "Sopra Steria",
                        CvDate.of(2023, 9), null, null)),
                List.of(),
                List.of(skills),
                List.of(new CvProfile.Language("French", "native")));
    }

    private static List<String> names(ProfileGrounding.Result result) {
        return result.profile().skills().stream().map(Skill::name).toList();
    }

    @Test
    void keepsASkillWhoseQuoteIsInTheCv() {
        var result = ProfileGrounding.ground(profileWith(new Skill("Java", "test automation in Java")), CV);

        assertThat(names(result)).containsExactly("Java");
        assertThat(result.dropped()).isZero();
    }

    @Test
    void ignoresCase() {
        var result = ProfileGrounding.ground(profileWith(new Skill("Java", "TEST AUTOMATION IN JAVA")), CV);

        assertThat(names(result)).containsExactly("Java");
    }

    @Test
    void ignoresExtraSpacesAndLineBreaks() {
        // In the CV, "Spring Boot" ends a line and "Kafka" is followed by three spaces.
        var result = ProfileGrounding.ground(
                profileWith(new Skill("Kafka", "  Java,  Spring Boot and Kafka for the  ")), CV);

        assertThat(names(result)).containsExactly("Kafka");
    }

    @Test
    void ignoresNonBreakingSpaces() {
        var result = ProfileGrounding.ground(
                profileWith(new Skill("Spring Boot", "Java," + (char) 0xA0 + "Spring" + (char) 0xA0 + "Boot")), CV);

        assertThat(names(result)).containsExactly("Spring Boot");
    }

    @Test
    void keepsFrenchAccents() {
        var result = ProfileGrounding.ground(profileWith(
                new Skill("Tooling", "Développement d'outils internes"),
                new Skill("Tooling, unaccented", "Developpement d'outils internes")), CV);

        assertThat(names(result)).containsExactly("Tooling");
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void dropsASkillWhoseQuoteIsNotInTheCv() {
        // The card's warning: "Spring, so surely Hibernate".
        var result = ProfileGrounding.ground(profileWith(
                new Skill("Java", "test automation in Java"),
                new Skill("Hibernate", "Hibernate ORM"),
                new Skill("Kafka", "and Kafka for")), CV);

        assertThat(names(result)).containsExactly("Java", "Kafka");
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void dropsAQuoteThatIsOnlyTheSkillName() {
        // "Java" is in the CV, but a bare name proves nothing about where or how it was used.
        var result = ProfileGrounding.ground(profileWith(
                new Skill("Java", "java"),
                new Skill("Spring Boot", "  Spring   Boot "),
                new Skill("Kafka", "Spring Boot and Kafka")), CV);

        assertThat(names(result)).containsExactly("Kafka");
        assertThat(result.dropped()).isEqualTo(2);
    }

    @Test
    void dropsABlankQuote() {
        var result = ProfileGrounding.ground(profileWith(new Skill("Java", "   ")), CV);

        assertThat(result.profile().skills()).isEmpty();
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void dropsEverySkillWhenThereIsNoCvText() {
        var result = ProfileGrounding.ground(profileWith(new Skill("Java", "test automation in Java")), null);

        assertThat(result.profile().skills()).isEmpty();
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void leavesTheOtherSectionsUntouched() {
        CvProfile profile = profileWith(new Skill("Hibernate", "Hibernate ORM"));

        var result = ProfileGrounding.ground(profile, CV);

        assertThat(result.profile().experience()).isEqualTo(profile.experience());
        assertThat(result.profile().education()).isEqualTo(profile.education());
        assertThat(result.profile().languages()).isEqualTo(profile.languages());
    }
}
