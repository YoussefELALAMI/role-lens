package com.rolelens.api.job.utilities;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ControlCharactersTest {

    @Test
    void dropsControlCharactersButKeepsTabsAndLineBreaks() {
        char nul = 0;
        char bell = 7;
        char delete = 127;
        String extracted = "Jane" + nul + " Doe" + bell + "\tJava\r\nKafka" + delete;

        assertThat(ControlCharacters.remove(extracted)).isEqualTo("Jane Doe\tJava\r\nKafka");
    }

    @Test
    void keepsAccentsAndNonLatinText() {
        assertThat(ControlCharacters.remove("Développeur — Toulouse, 日本語"))
                .isEqualTo("Développeur — Toulouse, 日本語");
    }

    @Test
    void leavesNullAlone() {
        assertThat(ControlCharacters.remove(null)).isNull();
    }
}
