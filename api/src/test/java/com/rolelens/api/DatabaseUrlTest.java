package com.rolelens.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlTest {

    @Test
    void separatesTheLoginFromTheAddress() {
        assertThat(DatabaseUrl.toSettings("postgresql://fly-user:s3cret@direct.abc123.flympg.net/fly-db")).isEqualTo(Map.of(
                "spring.datasource.url", "jdbc:postgresql://direct.abc123.flympg.net/fly-db",
                "spring.datasource.username", "fly-user",
                "spring.datasource.password", "s3cret"));
    }

    @Test
    void keepsThePortAndTheOptions() {
        assertThat(DatabaseUrl.toSettings("postgres://someone:s3cret@db.example.com:6432/jobs?sslmode=require&connectTimeout=20"))
                .containsEntry("spring.datasource.url",
                        "jdbc:postgresql://db.example.com:6432/jobs?sslmode=require&connectTimeout=20");
    }

    @Test
    void readsAnAddressMadeOfNumbers() {
        assertThat(DatabaseUrl.toSettings("postgres://someone:s3cret@[fdaa:0:1::3]:5432/jobs"))
                .containsEntry("spring.datasource.url", "jdbc:postgresql://[fdaa:0:1::3]:5432/jobs");
    }

    @Test
    void givesBackTheSignsThatAnAddressHasToEncode() {
        assertThat(DatabaseUrl.toSettings("postgres://some%40one:p%40ss%3Aw%2Frd+%25@db/jobs"))
                .containsEntry("spring.datasource.username", "some@one")
                .containsEntry("spring.datasource.password", "p@ss:w/rd+%");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://db/jobs?user=someone&password=s3cret",
            "mysql://someone:s3cret@db/jobs",
            "postgres://someone:s3cret@db",
            "postgres://someone:s3cret@db/",
            "postgres://s3cret@db/jobs",
            "postgres://someone:s3cret%zz@db/jobs",
            "postgres://someone:s3/cret@db/jobs",
            "s3cret"
    })
    void refusesAnythingElseWithoutRepeatingThePassword(String address) {
        assertThatThrownBy(() -> DatabaseUrl.toSettings(address))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("DATABASE_URL must look like postgresql://user:password@host/name")
                .hasNoCause();
    }
}
