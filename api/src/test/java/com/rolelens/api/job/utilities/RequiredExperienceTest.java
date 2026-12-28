package com.rolelens.api.job.utilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class RequiredExperienceTest {

    private static RequiredExperience required(String text) {
        return RequiredExperience.in(text).orElseThrow();
    }

    @ParameterizedTest(name = "\"{0}\" asks for {1} months")
    @CsvSource(delimiter = '|', value = {
            "5+ years of experience                       | 60",
            "at least 6 years with Java                   | 72",
            "at least four years with Java                | 48",
            "au moins cinq années de pratique             | 60",
            "Expérience : 2 ans min.                      | 24",
            "une année d'expérience                       | 12",
            "un an minimum                                | 12",
            "10 ANS d'expérience                          | 120",
            "18 mois d'expérience                         | 18",
            "6 months in a similar job                    | 6",
            "5 ans et plus                                | 60",
            // the lower end of a range
            "3 to 5 years                                 | 36",
            "3 à 5 ans                                    | 36",
            "2-4 years                                    | 24",
            "Between 2 and 4 years                        | 24",
            "entre deux et cinq ans                       | 24",
            "3 à 5 ans maximum                            | 36",
            "3 ans minimum, 10 ans maximum                | 36",
    })
    void readsTheYearsAskedFor(String text, int months) {
        assertThat(required(text).months()).isEqualTo(months);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "significant experience in software",
            "première expérience réussie",
            "expérience sur Java 21",
            "a team of 4 developers",
            "1,5 an d'expérience",              // half a year isn't worth a rule
            "0 à 2 ans",
            // a limit, not a demand
            "moins de 2 ans d'expérience",
            "up to 3 years of experience",
            "maximum 3 ans d'expérience",
            "3 ans d'expérience maximum",
            "2 years max.",
    })
    void findsNoYearsWhenNoneAreAskedFor(String text) {
        assertThat(RequiredExperience.in(text)).isEmpty();
    }

    @Test
    void countsEveryJobByDefault() {
        RequiredExperience required = required("3 ans d'expérience, stages compris");

        assertThat(required.counts("Stage développeur")).isTrue();
        assertThat(required.counts("Web developer (apprenticeship)")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "5 ans requis, hors apprentissage et stages",
            "3 ans, stages et alternance non compris",
            "3 years, excluding internships and apprenticeships",
            "3 years of experience (not counting internships or apprenticeships)",
    })
    void leavesOutInternshipsAndApprenticeshipsWhenTheAdDoes(String text) {
        RequiredExperience required = required(text);

        assertThat(required.counts("Software Engineer Intern")).isFalse();
        assertThat(required.counts("Stage - Développement web")).isFalse();
        assertThat(required.counts("Web designer (Apprenticeship)")).isFalse();
        assertThat(required.counts("Développeur Java en alternance")).isFalse();
        assertThat(required.counts("Software Engineer")).isTrue();
        assertThat(required.counts("International Sales Engineer")).isTrue();
    }

    @Test
    void leavesOutOnlyTheKindTheAdNames() {
        RequiredExperience required = required("2 ans d'expérience hors stages");

        assertThat(required.counts("Développeur (stage)")).isFalse();
        assertThat(required.counts("Développeur (alternance)")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "3 ans post-études", "3 ans post-diplôme", "3 years post-graduation",
            "3 ans après vos études", "3 years of experience after graduating",
    })
    void leavesOutWhatWasDoneDuringTheStudies(String text) {
        assertThat(required(text).counts("Software Engineer Intern")).isFalse();
        assertThat(required(text).counts("Développeur (alternance)")).isFalse();
        assertThat(required(text).counts("Software Engineer")).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\" is about \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "3 ans en Java, idéalement avec Angular             | 3 ans en Java,",
            "3 years of Java, preferably with some Kotlin       | 3 years of Java,",
            "5 years in web development, including 2 with React | 5 years in web development,",
            "5 ans en développement dont 2 ans en Python        | 5 ans en développement",
            "5 years of experience with a good level of Python  | 5 years of experience",
            "Java (4 ans), Angular (2 ans)                      | Java (4 ans), Angular (",
            // the wish can come last
            "4 years in mobile development (in Kotlin ideally)  | 4 years in mobile development",
            "3 ans en développement, en Python de préférence.   | 3 ans en développement",
            "4 years of Java, Kotlin preferably, in a bank      | 4 years of Java",
            // all of it
            "Développement Java : 3 ans minimum                 | Développement Java : 3 ans minimum",
            "3 years with Java and Spring                       | 3 years with Java and Spring",
    })
    void knowsWhatTheYearsAreAbout(String text, String kind) {
        assertThat(required(text).kind()).startsWith(kind).hasSizeLessThanOrEqualTo(kind.length() + 1);
    }

    @ParameterizedTest(name = "\"{0}\" is sent as \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "at least 6 years in retail banking       | at least N years in retail banking",
            "5+ years of experience                   | N years of experience",
            "3 à 5 ans d'expérience en Java 21        | N ans d'expérience en Java 21",
            "au moins cinq années, stage exclu        | au moins N années, stage exclu",
            "significant experience                   | significant experience",
    })
    void hidesTheNumberFromTheModel(String text, String sent) {
        assertThat(RequiredExperience.withoutNumber(text)).isEqualTo(sent);
    }
}
