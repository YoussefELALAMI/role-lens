package com.rolelens.api.job.utilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class CvTextTest {

    private static final CvText CV = CvText.of("""
            Jane Doe
            • Built a payment service with Spring Boot and Kafka, then took over the manage-
            ment of its releases.

            Frontend: JavaScript, AngularJS, HTML/CSS
            Training: testing in Java (two days), secure coding, data modelling,
            cloud basics, public speaking
            Langues : français, anglais (C1)
            Java
            """);

    // ----- the lines -------------------------------------------------------

    @Test
    void looksForAQuoteInTheLinesOfOneJobOnly() {
        CvText cv = CvText.of("Backend developer\nExample Corp\nJava, Kafka\nCook\nSample Bistro\nPrepared 80 meals a day");
        JobLines.Place cook = new JobLines.Place(4, 6);

        assertThat(cv.lineWith("80 meals", 6, cook)).contains("Prepared 80 meals a day");
        // The number of the line can be wrong, not the words.
        assertThat(cv.lineWith("Cook", 1, cook)).contains("Cook");
        assertThat(cv.lineWith("80 meals", null, cook)).contains("Prepared 80 meals a day");
        assertThat(cv.lineWith("Backend developer", 1, cook)).isEmpty();
        assertThat(cv.lineWith("Java ... Kafka", 3, cook)).isEmpty();
    }

    @Test
    void numbersTheLinesAndLeavesOutTheEmptyOnes() {
        assertThat(CvText.of("Jane Doe\n\n  Backend   developer \r\nLyon").numbered())
                .isEqualTo("1: Jane Doe\n2: Backend developer\n3: Lyon");
    }

    @Test
    void joinsAWordCutAtTheEndOfALine() {
        assertThat(CV.numbered())
                .contains("2: • Built a payment service with Spring Boot and Kafka, then took over the management\n"
                        + "3: of its releases.");
    }

    @Test
    void doesNotJoinWhatIsNotACutWord() {
        assertThat(CvText.of("Lyon -\nparis\n2019-\n2021\nFull-\nStack").numbered())
                .isEqualTo("1: Lyon -\n2: paris\n3: 2019-\n4: 2021\n5: Full-\n6: Stack");
    }

    @Test
    void readsTheSingleCharacterThatSomePdfsUseForTwoLetters() {
        assertThat(CvText.of("Con\uFB01guration of build tools").lineWith("Configuration", null))
                .contains("Configuration of build tools");
    }

    @Test
    void givesEveryLineWithoutItsBullet() {
        assertThat(CvText.of("Jane Doe\n• Built a shop\n\n- Lyon").lines())
                .containsExactly("Jane Doe", "Built a shop", "Lyon");
    }

    // ----- a quote that is in the CV ---------------------------------------

    @Test
    void givesTheWholeLineWithoutItsBullet() {
        assertThat(CV.lineWith("Spring Boot", null))
                .contains("Built a payment service with Spring Boot and Kafka, then took over the management");
    }

    @ParameterizedTest
    @ValueSource(strings = {"secure coding", "SECURE CODING,", "  secure   coding "})
    void ignoresCaseSpacesAndPunctuation(String quote) {
        assertThat(CV.lineWith(quote, null)).hasValueSatisfying(line -> assertThat(line).startsWith("Training:"));
    }

    @Test
    void ignoresAccents() {
        assertThat(CV.lineWith("Francais, anglais", null)).contains("Langues : français, anglais (C1)");
    }

    @Test
    void givesBothLinesWhenTheQuoteRunsOverALineBreak() {
        assertThat(CV.lineWith("data modelling, cloud basics", null))
                .contains("Training: testing in Java (two days), secure coding, data modelling, "
                        + "cloud basics, public speaking");
    }

    @Test
    void prefersTheLineTheModelPointsTo() {
        assertThat(CV.lineWith("Java", null)).hasValueSatisfying(line -> assertThat(line).startsWith("Training:"));
        assertThat(CV.lineWith("Java", 8)).contains("Java");
    }

    @Test
    void findsTheQuoteWhenTheModelPointsToTheWrongLine() {
        assertThat(CV.lineWith("payment service", 7)).hasValueSatisfying(line -> assertThat(line).contains("Kafka"));
        assertThat(CV.lineWith("payment service", 99)).isPresent();
    }

    // ----- a quote that isn't ----------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
            "Kubernetes",
            "five years with Kafka",
            "Angular",              // the CV says AngularJS
            "Script",               // a part of a word
            "Kafka and Spring Boot", // the right words in another order
            "",
            "...",
    })
    void findsNothingForAQuoteTheCvDoesNotHave(String quote) {
        assertThat(CV.lineWith(quote, null)).isEmpty();
    }

    @Test
    void doesNotTakeJavaScriptForJava() {
        assertThat(CvText.of("JavaScript, TypeScript").lineWith("Java", 1)).isEmpty();
    }

    @Test
    void acceptsSkippedWordsOnlyOnTheLineTheModelPointsTo() {
        assertThat(CV.lineWith("Training: ... secure coding, data modelling", 5)).isPresent();
        assertThat(CV.lineWith("Training: cloud basics", 5)).isPresent();

        assertThat(CV.lineWith("Training: ... secure coding, data modelling", 2)).isEmpty();
        assertThat(CV.lineWith("Training: ... secure coding, data modelling", null)).isEmpty();
    }

    @Test
    void refusesALineThatHasOnlySomeOfTheWords() {
        assertThat(CV.lineWith("Training: secure coding, security", 5)).isEmpty();
    }

    // ----- the line that shows a skill -------------------------------------

    @Test
    void showsASkillWithASentenceRatherThanAList() {
        CvText cv = CvText.of("Java, Kafka, Docker\n• Moved the orders of the shop to Kafka\nKafka");

        assertThat(cv.bestLineWith("Kafka")).isEqualTo("Moved the orders of the shop to Kafka");
        assertThat(cv.bestLineWith("Docker")).isEqualTo("Java, Kafka, Docker");
    }

    @Test
    void takesTheFirstOfTwoLinesThatShowASkillAsWell() {
        assertThat(CvText.of("Built a shop in Java\nWrote a game in Java").bestLineWith("Java"))
                .isEqualTo("Built a shop in Java");
    }

    @Test
    void doesNotShowASkillWithAWordThatOnlyLooksLikeIt() {
        CvText cv = CvText.of("""
                C'est une équipe de six personnes, prête à réagir et à go live chaque semaine
                We react quickly to what the users say, and spring into action
                Languages: Java, C, Go
                React, Spring""");

        assertThat(cv.bestLineWith("C")).isEqualTo("Languages: Java, C, Go");
        assertThat(cv.bestLineWith("Go")).isEqualTo("Languages: Java, C, Go");
        assertThat(cv.bestLineWith("React")).isEqualTo("React, Spring");
        assertThat(cv.bestLineWith("Spring")).isEqualTo("React, Spring");
    }

    @Test
    void showsASkillThatRunsOverALineBreak() {
        assertThat(CvText.of("Cours de gestion\nfinancière et de maths").bestLineWith("gestion financière"))
                .isEqualTo("Cours de gestion financière et de maths");
    }

    // ----- what the CV says ------------------------------------------------

    @Test
    void saysOnlyWholeWords() {
        CvText cv = CvText.of("Developer, 06/2024 - aujourd'hui, en cours");

        assertThat(cv.says("2024")).isTrue();
        assertThat(cv.says("aujourd’hui")).isTrue();
        assertThat(cv.says("en cours")).isTrue();
        assertThat(cv.says("202")).isFalse();
        assertThat(cv.says("cours en")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "March 2023 – present", "Développeuse, mars – août 2023", "Mar. 2023", "MARS 2023", "03/2023", "3/2023",
            "2023-03", "15.03.2023", "03/23", "From March\n2023 to June 2024"})
    void saysAMonthHoweverItIsWritten(String cv) {
        assertThat(CvText.of(cv).says(YearMonth.of(2023, 3))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "2023 – 2025", "May 2023", "03 shops, 2023", "March 2022", "Ma 2023", "Market study, 2023",
            "March: a course\nLyon\n2023"})
    void doesNotSayAMonthThatIsNotThere(String cv) {
        assertThat(CvText.of(cv).says(YearMonth.of(2023, 3))).isFalse();
    }

    @Test
    void namesTheLanguagesOfTheCv() {
        assertThat(CV.languages()).containsExactly("French", "English");
    }

    @Test
    void addsTheLanguageTheCvIsWrittenIn() {
        CvText inFrench = CvText.of(
                "Développement d'une application pour la gestion des stocks\nLangues : anglais, espagnol");
        CvText inEnglish = CvText.of("Built the stock application of a chain of shops\nLanguages: French");

        assertThat(inFrench.languages()).containsExactly("English", "Spanish", "French");
        assertThat(inEnglish.languages()).containsExactly("French", "English");
    }

    @Test
    void guessesNoLanguageForAFewNames() {
        assertThat(CvText.of("Java, Spring Boot").languages()).isEmpty();
    }
}
