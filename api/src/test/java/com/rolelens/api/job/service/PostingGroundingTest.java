package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static com.rolelens.api.job.dto.PostingReading.Importance.NOT_NEEDED;
import static com.rolelens.api.job.dto.PostingReading.Importance.OPTIONAL;
import static com.rolelens.api.job.dto.PostingReading.Importance.REQUIRED;
import static com.rolelens.api.job.enums.RequirementType.ATTITUDE;
import static com.rolelens.api.job.enums.RequirementType.AUTHORIZATION;
import static com.rolelens.api.job.enums.RequirementType.DEGREE;
import static com.rolelens.api.job.enums.RequirementType.EXPERIENCE;
import static com.rolelens.api.job.enums.RequirementType.LANGUAGE;
import static com.rolelens.api.job.enums.RequirementType.TECHNOLOGY;
import static org.assertj.core.api.Assertions.assertThat;

class PostingGroundingTest {

    private static final String AD = """
            Développeur Back-End H/F
            Example Corp · Lyon

            Vous justifiez d'au moins 3 ans d'expérience, hors stage.
            You know Java and JavaScript, with hands-on experience of Git, Docker and
            Kubernetes. We also use C#.NET and Node.js. You are curious.
            Kafka is a plus. You do not need to know Terraform.
            """;

    private static LabelledRequirement label(RequirementType type, String text, Importance importance) {
        return new LabelledRequirement(type, text, importance);
    }

    private static PostingReading reading(LabelledRequirement... requirements) {
        return new PostingReading(DocumentType.JOB_AD, "fr", "Développeur Back-End H/F", "Example Corp", "Lyon",
                RemotePolicy.HYBRID, List.of(requirements), 3);
    }

    private static List<String> mustHaves(String... texts) {
        LabelledRequirement[] labelled = List.of(texts).stream()
                .map(text -> label(TECHNOLOGY, text, REQUIRED))
                .toArray(LabelledRequirement[]::new);
        return PostingGrounding.ground(reading(labelled), AD).posting().mustHaves().stream()
                .map(Requirement::text)
                .toList();
    }

    // ----- what counts as a requirement ------------------------------------

    @Test
    void separatesWhatIsRequiredFromWhatIsAPlusAndNumbersBoth() {
        ExtractedPosting posting = PostingGrounding.ground(reading(
                label(EXPERIENCE, "au moins 3 ans d'expérience, hors stage", REQUIRED),
                label(TECHNOLOGY, "Kafka", OPTIONAL),
                label(TECHNOLOGY, "Java", REQUIRED)), AD).posting();

        assertThat(posting.mustHaves()).containsExactly(
                new Requirement("R1", EXPERIENCE, "au moins 3 ans d'expérience, hors stage"),
                new Requirement("R2", TECHNOLOGY, "Java"));
        assertThat(posting.niceToHaves()).containsExactly(new Requirement("N1", TECHNOLOGY, "Kafka"));
    }

    @Test
    void leavesOutAttitudesAndWhatTheAdSaysIsNotNeeded() {
        var result = PostingGrounding.ground(reading(
                label(ATTITUDE, "curious", REQUIRED),
                label(TECHNOLOGY, "Terraform", NOT_NEEDED)), AD);

        assertThat(result.posting().mustHaves()).isEmpty();
        assertThat(result.posting().niceToHaves()).isEmpty();
        assertThat(result.dropped()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "DEGREE, Aucun diplôme exigé",
            "DEGREE, No degree required",
            "EXPERIENCE, Pas d'expérience requise",
            "EXPERIENCE, sans expérience",
    })
    void leavesOutWhatTheAdSaysItDoesNotAskFor(RequirementType type, String text) {
        var result = PostingGrounding.ground(reading(label(type, text, REQUIRED)), text);

        assertThat(result.posting().mustHaves()).isEmpty();
        assertThat(result.dropped()).isZero();
    }

    @Test
    void keepsARealConditionThatStartsWithNo() {
        String ad = "No visa sponsorship. A degree in nothing but physics. Notary experience.";

        assertThat(PostingGrounding.ground(reading(
                label(AUTHORIZATION, "No visa sponsorship", REQUIRED),
                label(DEGREE, "degree in nothing but physics", REQUIRED),
                label(EXPERIENCE, "Notary experience", REQUIRED)), ad).posting().mustHaves()).hasSize(3);
    }

    @Test
    void keepsARepeatedRequirementOnce() {
        assertThat(mustHaves("Java", "Docker", "java ", "JAVA.")).containsExactly("Java", "Docker");
    }

    @Test
    void trimsTheEndOfASentence() {
        assertThat(mustHaves("  Kubernetes. ", "Node.js, ...")).containsExactly("Kubernetes", "Node.js");
    }

    // ----- only what the ad says -------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
            "COBOL",
            "5 ans d'expérience",           // the ad says 3
            "experience with Ansible",
            "C++",                          // the ad says C#
            "C",
    })
    void dropsARequirementWithAWordTheAdDoesNotHave(String invented) {
        var result = PostingGrounding.ground(reading(label(TECHNOLOGY, invented, REQUIRED)), AD);

        assertThat(result.posting().mustHaves()).isEmpty();
        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void doesNotTakeJavaScriptForJava() {
        var result = PostingGrounding.ground(
                reading(label(TECHNOLOGY, "Java", REQUIRED)), "Frontend developer. You know JavaScript.");

        assertThat(result.dropped()).isEqualTo(1);
    }

    @Test
    void keepsARequirementRebuiltFromAList() {
        // Not a quote of the ad, but each word is: dropping it would hide a must-have.
        assertThat(mustHaves("hands-on experience of Kubernetes")).containsExactly("hands-on experience of Kubernetes");
    }

    @Test
    void keepsARequirementReworded() {
        assertThat(mustHaves("knowledge of Java", "maîtrise de Docker"))
                .containsExactly("knowledge of Java", "maîtrise de Docker");
    }

    @Test
    void doesNotKeepWordsThatAskForNothing() {
        assertThat(mustHaves("knowledge", "experience with the", "...")).isEmpty();
    }

    @Test
    void ignoresCaseAccentsAndLineBreaks() {
        assertThat(mustHaves("DEVELOPPEUR BACK-END", "Docker and Kubernetes", "C#.net"))
                .containsExactly("DEVELOPPEUR BACK-END", "Docker and Kubernetes", "C#.net");
    }

    // ----- the other fields ------------------------------------------------

    @Test
    void keepsTheOtherFields() {
        ExtractedPosting posting = PostingGrounding.ground(reading(), AD).posting();

        assertThat(posting.title()).isEqualTo("Développeur Back-End H/F");
        assertThat(posting.company()).isEqualTo("Example Corp");
        assertThat(posting.location()).isEqualTo("Lyon");
        assertThat(posting.remote()).isEqualTo(RemotePolicy.HYBRID);
        assertThat(posting.yearsRequired()).isEqualTo(3);
        assertThat(posting.languagesRequired()).isEmpty();
    }

    @ParameterizedTest(name = "{0} gives {1}")
    @CsvSource({
            "Full working proficiency in English, English",
            "Maîtrise de l'anglais, English",
            "pratique de la langue anglaise, English",
            "Français courant, French",
            "fluent German (C1), German",
            "bases de la langue italienne, Italian",
    })
    void namesTheLanguageThatARequirementAsksFor(String requirement, String language) {
        PostingReading reading = reading(label(LANGUAGE, requirement, REQUIRED));

        assertThat(PostingGrounding.ground(reading, requirement).posting().languagesRequired())
                .containsExactly(language);
    }

    @Test
    void namesEachRequiredLanguageOnceAndNoOther() {
        String ad = "Fluent French, professional English, written English. German is a plus. "
                + "You know the Italian market.";

        ExtractedPosting posting = PostingGrounding.ground(reading(
                label(LANGUAGE, "Fluent French", REQUIRED),
                label(LANGUAGE, "professional English", REQUIRED),
                label(LANGUAGE, "written English", REQUIRED),
                label(LANGUAGE, "German", OPTIONAL),
                label(EXPERIENCE, "the Italian market", REQUIRED)), ad).posting();

        assertThat(posting.languagesRequired()).containsExactly("French", "English");
    }

    @Test
    void filesASpokenLanguageUnderLanguagesWhateverTheModelSays() {
        ExtractedPosting posting = PostingGrounding.ground(reading(
                label(TECHNOLOGY, "fluent in English", REQUIRED),
                label(TECHNOLOGY, "Java", REQUIRED)), "You are fluent in English and you know Java.").posting();

        assertThat(posting.mustHaves()).extracting(Requirement::type).containsExactly(LANGUAGE, TECHNOLOGY);
        assertThat(posting.languagesRequired()).containsExactly("English");
    }

    @Test
    void dropsATitleACompanyOrAPlaceTheAdDoesNotGive() {
        PostingReading invented = new PostingReading(DocumentType.JOB_AD, null, "Tech Lead", "Globex", "Paris",
                null, List.of(), null);

        ExtractedPosting posting = PostingGrounding.ground(invented, AD).posting();

        assertThat(posting.title()).isNull();
        assertThat(posting.company()).isNull();
        assertThat(posting.location()).isNull();
    }

    @ParameterizedTest(name = "{0} gives {1}")
    @CsvSource(value = {"en,en", "FR,fr", "en-US,en", "fr_FR,fr", "French,null", "'',null", "null,null"},
            nullValues = "null")
    void keepsATwoLetterLanguageCode(String answered, String kept) {
        PostingReading reading = new PostingReading(DocumentType.JOB_AD, answered, null, null, null, null,
                List.of(), null);

        assertThat(PostingGrounding.ground(reading, AD).posting().language()).isEqualTo(kept);
    }
}
