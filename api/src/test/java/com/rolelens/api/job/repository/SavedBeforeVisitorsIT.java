package com.rolelens.api.job.repository;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.utilities.ContentHasher;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A database filled before the private spaces, on somebody's own computer: nothing may disappear. */
@Import({TestcontainersConfiguration.class, SavedBeforeVisitorsIT.DatabaseOfTheLastVersion.class})
@SpringBootTest(properties = "mistral.api-key=")
@AutoConfigureMockMvc
class SavedBeforeVisitorsIT {

    private static final String AD = "Backend Engineer\n" + "We build software for shops. ".repeat(12).trim();
    private static final String AD_ID = "00000000-0000-0000-0000-000000000001";
    private static final String CV_ID = "00000000-0000-0000-0000-000000000002";

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseOfTheLastVersion {

        /** Stops at the version before, saves an ad, a CV and their report, then lets the new version start. */
        @Bean
        FlywayMigrationStrategy migrateADatabaseThatIsInUse() {
            return flyway -> {
                Flyway.configure().configuration(flyway.getConfiguration()).target("4").load().migrate();
                JdbcTemplate old = new JdbcTemplate(flyway.getConfiguration().getDataSource());
                old.update("INSERT INTO job_posting (id, source, raw_text, content_hash, extraction_status, title) "
                                + "VALUES (?::uuid, 'PASTE', ?, ?, 'DONE', 'Backend Engineer')",
                        AD_ID, AD, ContentHasher.sha256(AD).getBytes());
                old.update("INSERT INTO cv (id, file_name, file_sha256, page_count, raw_text, ats_findings) "
                        + "VALUES (?::uuid, 'jane.pdf', ?, 1, 'Jane Doe', '[]')", CV_ID, new byte[32]);
                old.update("INSERT INTO match_report (posting_id, cv_id, input_hash, unverified_quotes, result, model, "
                        + "prompt_version, schema_version) VALUES (?::uuid, ?::uuid, ?, 0, '{}', 'm', 'p', '1')",
                        AD_ID, CV_ID, new byte[32]);
                flyway.migrate();
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate database;
    @Autowired
    private ObjectProvider<ScheduledTaskHolder> scheduledTasks;

    @Test
    void stillShowsTheAdsAndTheCv() throws Exception {
        mockMvc.perform(get("/api/postings")).andExpect(jsonPath("$[*].id", contains(AD_ID)));
        mockMvc.perform(get("/api/postings/{id}", AD_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(AD));
        mockMvc.perform(get("/api/cv/current")).andExpect(jsonPath("$.id").value(CV_ID));
        assertThat(database.queryForObject("SELECT count(*) FROM match_report", Integer.class)).isEqualTo(1);
    }

    @Test
    void stillRecognisesTheSameAd() throws Exception {
        mockMvc.perform(post("/api/postings").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("source", "PASTE", "text", AD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(AD_ID));
    }

    @Test
    void needsNoCookieOnYourOwnComputer() throws Exception {
        mockMvc.perform(get("/api/postings"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void neverDeletesAnythingByItselfOnYourOwnComputer() {
        assertThat(scheduledTasks).isEmpty();
    }

    @Test
    void refusesARowThatBelongsToNobody() {
        assertThatThrownBy(() -> database.update(
                "INSERT INTO job_posting (source, raw_text, content_hash) VALUES ('PASTE', 'An ad', ?)", new byte[32]))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("visitor");
    }
}
