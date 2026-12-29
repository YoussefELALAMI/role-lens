package com.rolelens.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reads the real settings files, without starting the rest of the application. */
class OnlineSettingsTest {

    @Configuration(proxyBeanMethods = false)
    @Import(OnlineSettings.class)
    static class OnlyTheSettings {
    }

    private static ConfigurableApplicationContext start(String profile, String... settings) {
        return new SpringApplicationBuilder(OnlyTheSettings.class)
                .web(WebApplicationType.NONE)
                .profiles(profile)
                .run(settings);
    }

    @Test
    void doesNotGoOnlineWithTheSettingsOfAComputer() {
        assertThatThrownBy(() -> start("online",
                "--DATABASE_URL=", "--MISTRAL_API_KEY=", "--NOTICE_NAME=", "--NOTICE_EMAIL="))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("RoleLens can't go online without these environment variables: "
                        + "DATABASE_URL, MISTRAL_API_KEY, NOTICE_NAME, NOTICE_EMAIL");
    }

    @Test
    void namesOnlyWhatIsMissing() {
        assertThatThrownBy(() -> start("online", "--DATABASE_URL=postgresql://someone:something@db/x",
                "--MISTRAL_API_KEY= ", "--NOTICE_NAME=Jane Doe", "--NOTICE_EMAIL=jane@example.com"))
                .hasMessageEndingWith("variables: MISTRAL_API_KEY");
    }

    @Test
    void goesOnlineWithTheDatabaseOfTheHostAndWithLimits() {
        try (ConfigurableApplicationContext context = start("online",
                "--DATABASE_URL=postgresql://someone:something@db/x", "--MISTRAL_API_KEY=key",
                "--NOTICE_NAME=Jane Doe", "--NOTICE_EMAIL=jane@example.com")) {
            var settings = context.getEnvironment();
            assertThat(settings.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://db/x");
            assertThat(settings.getProperty("spring.datasource.username")).isEqualTo("someone");
            assertThat(settings.getProperty("spring.datasource.password")).isEqualTo("something");
            // Nobody reads a hundred texts by accident, and the bill stays bounded.
            assertThat(settings.getRequiredProperty("rolelens.daily-limit.visitor", Integer.class)).isBetween(1, 50);
            assertThat(settings.getRequiredProperty("rolelens.daily-limit.everyone", Integer.class)).isBetween(1, 500);
        }
    }

    @Test
    void asksForNothingOnYourOwnComputer() {
        try (ConfigurableApplicationContext context = start("default",
                "--DATABASE_URL=", "--MISTRAL_API_KEY=", "--NOTICE_NAME=", "--NOTICE_EMAIL=")) {
            assertThat(context.getEnvironment().getProperty("spring.datasource.url")).contains("localhost");
        }
    }
}
