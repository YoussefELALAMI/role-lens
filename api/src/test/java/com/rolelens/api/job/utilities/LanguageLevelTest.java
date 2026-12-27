package com.rolelens.api.job.utilities;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class LanguageLevelTest {

    @ParameterizedTest(name = "\"{0}\" is {1}")
    @CsvSource(delimiter = '|', value = {
            "B2                                        | B2",
            "C1+, Goethe                               | C1",
            "notions                                   | A2",
            "niveau scolaire                           | A2",
            "intermediate                              | B1",
            "upper intermediate                        | B2",
            "Anglais professionnel                     | B2",
            "used to working in German                 | B2",
            "bon niveau d'anglais                      | B2",
            "Limited working proficiency               | B1",
            "Full working proficiency, spoken English  | C1",
            "Full professional proficiency             | C1",
            "Anglais courant                           | C1",
            "fluent German                             | C1",
            "langue maternelle                         | C2",
            "bilingue                                  | C2",
            // several levels: the lowest one is enough
            "English (B2/C1)                           | B2",
            "native or fluent                          | C1",
    })
    void readsTheLevelOfALanguage(String text, LanguageLevel level) {
        assertThat(LanguageLevel.in(text)).contains(level);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"English", "Maîtrise de l'anglais", "anglais technique", "TOEIC 850", "B12"})
    void findsNoLevelWhenTheTextGivesNone(String text) {
        assertThat(LanguageLevel.in(text)).isEmpty();
    }
}
