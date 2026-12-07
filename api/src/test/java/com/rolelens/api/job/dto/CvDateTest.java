package com.rolelens.api.job.dto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvDateTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void readsAYearAndAMonth() {
        assertThat(CvDate.parse("2021-03")).isEqualTo(CvDate.of(2021, 3));
    }

    @Test
    void readsAYearOnly() {
        CvDate date = CvDate.parse("2021");

        assertThat(date.hasMonth()).isFalse();
        assertThat(date.earliestMonth()).isEqualTo(YearMonth.of(2021, 1));
        assertThat(date.latestMonth()).isEqualTo(YearMonth.of(2021, 12));
    }

    @Test
    void aPreciseDateIsItsOwnEarliestAndLatestMonth() {
        CvDate date = CvDate.of(2021, 3);

        assertThat(date.earliestMonth()).isEqualTo(YearMonth.of(2021, 3));
        assertThat(date.latestMonth()).isEqualTo(YearMonth.of(2021, 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"March 2021", "2021-3", "21", "2021-13", "2021-00", "03/2021", ""})
    void rejectsAnythingElse(String text) {
        assertThatThrownBy(() -> CvDate.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void writesAndReadsJsonAsItWasGiven() {
        assertThat(mapper.writeValueAsString(CvDate.of(2021))).isEqualTo("\"2021\"");
        assertThat(mapper.writeValueAsString(CvDate.of(2021, 3))).isEqualTo("\"2021-03\"");
        assertThat(mapper.readValue("\"2021\"", CvDate.class)).isEqualTo(CvDate.of(2021));
        assertThat(mapper.readValue("\"2021-03\"", CvDate.class)).isEqualTo(CvDate.of(2021, 3));
    }

    @Test
    void anEndInTheSameYearAsAYearOnlyStartIsValid() {
        var role = new CvProfile.Experience("Dev", null, CvDate.of(2021), CvDate.of(2021, 2), null);

        assertThat(role.isDateRangeValid()).isTrue();
    }

    @Test
    void anEndBeforeTheStartIsInvalid() {
        var role = new CvProfile.Experience("Dev", null, CvDate.of(2022), CvDate.of(2021, 12), null);

        assertThat(role.isDateRangeValid()).isFalse();
    }
}
