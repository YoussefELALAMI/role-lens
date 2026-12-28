package com.rolelens.api.job.utilities;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DeveloperJobsTest {

    @ParameterizedTest(name = "\"{0}\" for \"{1}\"")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            // the requirement says it
            "3 years in software development                      | null",
            "At least 5+ years as a developer                     | Data Engineer",
            "Minimum 4 ans en développement logiciel, hors stages | null",
            "2 ans en tant que développeur                        | null",
            // it says nothing, and the job of the ad is a developer's
            "3 years of experience                                | Java Developer",
            "3 years of experience                                | Senior Backend Engineer",
            "Minimum 3 ans d'expérience                           | Développeur(se) Back-end Kotlin / Symfony (F/H)",
            "3 ans d’expérience professionnelle                   | Ingénieur études et développement .NET",
    })
    void areAskedForWhenTheAdSaysNoMore(String inAd, String title) {
        assertThat(DeveloperJobs.areAskedFor(inAd, title)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\" for \"{1}\"")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            // the requirement says more
            "3 years in web development            | Java Developer",
            "3 years in Big Data development       | Java Developer",
            "3 years of development in Java        | Java Developer",
            "3 years in a similar position         | Java Developer",
            "3 years in business development       | Account manager",
            // it says nothing, and the job of the ad is another one, or a special kind of developer
            "3 years of experience                 | null",
            "3 years of experience                 | Data Engineer",
            "3 years of experience                 | Software Engineer in Test",
            "3 years of experience                 | Embedded Software Engineer",
            "3 years of experience                 | Business Developer",
            "3 ans en développement                | Développeur commercial",
    })
    void areNotAskedForWhenTheAdSaysMore(String inAd, String title) {
        assertThat(DeveloperJobs.areAskedFor(inAd, title)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Backend developer", "Full-Stack Developer", "Web Developer (Internship)", "Senior Software Engineer",
            "Embedded Software Engineer", "Mobile Engineer", "Développeuse web", "Ingénieure logiciel",
            "Ingénieur d'études et développement", "Concepteur développeur", "Programmeur C++",
    })
    void isADeveloper(String title) {
        assertThat(DeveloperJobs.isOne(title)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Cook", "Data Engineer", "Data developer", "DevOps Engineer", "Software Engineer in Test",
            "Business Developer", "Développeur commercial", "Ingénieur support logiciel", "Project manager",
            "Administrateur systèmes",
    })
    void isSomeoneElse(String title) {
        assertThat(DeveloperJobs.isOne(title)).isFalse();
    }
}
