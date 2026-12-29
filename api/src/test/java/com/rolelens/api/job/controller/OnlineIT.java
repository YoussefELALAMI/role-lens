package com.rolelens.api.job.controller;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.repository.MatchReportRepository;
import com.rolelens.api.job.repository.ModelUsageRepository;
import com.rolelens.api.support.FakeMatcher;
import com.rolelens.api.support.FakePostingExtractor;
import com.rolelens.api.support.FakeProfileExtractor;
import com.rolelens.api.support.TestPdfs;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RoleLens as it runs online, with a fake model: strangers use it at the same time, without an account.
 * The limits are smaller than the real ones: 4 readings for each visitor, 7 for everyone.
 */
@Import({TestcontainersConfiguration.class, MatchControllerIT.FakeModels.class})
@SpringBootTest(properties = {"rolelens.daily-limit.visitor=4", "rolelens.daily-limit.everyone=7",
        // The host gives these. Here, the database comes from Testcontainers and the models are fake.
        "DATABASE_URL=postgresql://unused:unused@unused/unused", "MISTRAL_API_KEY=unused",
        "NOTICE_NAME=Zoé Martin", "NOTICE_EMAIL=zoe@example.com"})
@AutoConfigureMockMvc
@ActiveProfiles("online")
class OnlineIT {

    // Built once: each TestPdfs call gives different bytes, and two visitors must send the same file.
    private static final byte[] CV = TestPdfs.withLines("Jane Doe", "Built a payment service with Spring Boot");

    private static final String AD = "Backend Engineer\nExample Corp, Lyon\n\nYou know Spring Boot and Kubernetes.\n"
            + "We build software for shops, in a team of six people. ".repeat(6);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate database;
    @Autowired
    private ScheduledTaskHolder scheduledTasks;
    @Autowired
    private JobPostingRepository postings;
    @Autowired
    private CvRepository cvs;
    @Autowired
    private CvProfileRepository profiles;
    @Autowired
    private MatchReportRepository reports;
    @Autowired
    private ModelUsageRepository usage;
    @Autowired
    private FakePostingExtractor postingModel;
    @Autowired
    private FakeProfileExtractor profileModel;
    @Autowired
    private FakeMatcher matcher;

    private Browser jane;
    private Browser omar;

    @BeforeEach
    void startEmpty() throws Exception {
        postings.deleteAll();
        cvs.deleteAll();
        database.update("DELETE FROM model_usage");

        postingModel.reset();
        postingModel.willReturn(new PostingReading(DocumentType.JOB_AD, "en", "Backend Engineer", "Example Corp",
                "Lyon", null,
                List.of(new LabelledRequirement(RequirementType.TECHNOLOGY, "Spring Boot", Importance.REQUIRED),
                        new LabelledRequirement(RequirementType.KNOWLEDGE, "Kubernetes", Importance.REQUIRED)),
                null));
        profileModel.reset();
        matcher.reset();
        matcher.willReturn(new MatchReading(List.of(
                new Answer("R2", null, null, "It does not show it.", Label.ABSENT))));

        jane = new Browser();
        omar = new Browser();
    }

    /** A person who opens RoleLens: keeps the cookie of the page, and sends it with each request. */
    private final class Browser {

        private Cookie cookie;

        Browser() throws Exception {
            // The page itself isn't there in the tests, but its cookie is.
            cookie = mockMvc.perform(get("/")).andReturn().getResponse().getCookie(OnlineVisitorFilter.COOKIE);
        }

        ResultActions send(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
            ResultActions answer = mockMvc.perform(request.cookie(cookie));
            cookie = answer.andReturn().getResponse().getCookie(OnlineVisitorFilter.COOKIE);
            return answer;
        }

        ResultActions upload(byte[] cv) throws Exception {
            return send(multipart("/api/cv").file(new MockMultipartFile("file", "jane.pdf", "application/pdf", cv)));
        }

        ResultActions paste(String ad) throws Exception {
            return send(post("/api/postings").contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("source", "PASTE", "text", ad))));
        }

        /** Saves an ad and gives its id. */
        String save(String ad) throws Exception {
            return idOf(paste(ad).andExpect(status().isCreated()));
        }

        ResultActions open(String ad) throws Exception {
            return send(get("/api/postings/{id}", ad));
        }

        ResultActions match(String ad) throws Exception {
            return send(post("/api/postings/{id}/match", ad));
        }

        ResultActions savedAds() throws Exception {
            return send(get("/api/postings"));
        }

        ResultActions currentCv() throws Exception {
            return send(get("/api/cv/current"));
        }
    }

    private String idOf(ResultActions answer) throws Exception {
        return objectMapper.readTree(answer.andReturn().getResponse().getContentAsString()).path("id").asString();
    }

    /** The same ad in another town: another text, so another reading. */
    private static String adIn(String town) {
        return AD.replace("Lyon", town);
    }

    // ----- each visitor has a space of their own ---------------------------

    @Test
    void keepsApartTwoVisitorsWhoSendTheSameAdAndTheSameFile() throws Exception {
        String janesCv = idOf(jane.upload(CV).andExpect(status().isCreated()));
        String omarsCv = idOf(omar.upload(CV).andExpect(status().isCreated()));
        String janesAd = jane.save(AD);
        String omarsAd = omar.save(AD);
        String janesReport = idOf(jane.match(janesAd).andExpect(status().isCreated()));
        String omarsReport = idOf(omar.match(omarsAd).andExpect(status().isCreated()));

        assertThat(omarsCv).isNotEqualTo(janesCv);
        assertThat(omarsAd).isNotEqualTo(janesAd);
        assertThat(omarsReport).isNotEqualTo(janesReport);
        assertThat(postings.count()).isEqualTo(2);
        assertThat(cvs.count()).isEqualTo(2);
        assertThat(reports.count()).isEqualTo(2);
        // And each of them still finds their own again.
        assertThat(idOf(jane.paste(AD).andExpect(status().isOk()))).isEqualTo(janesAd);
        assertThat(idOf(omar.match(omarsAd).andExpect(status().isOk()))).isEqualTo(omarsReport);
    }

    @Test
    void showsNobodyTheAdsNorTheCvOfAnotherVisitor() throws Exception {
        jane.upload(CV);
        String janesAd = jane.save(AD);

        omar.savedAds().andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
        omar.currentCv().andExpect(status().isNoContent());

        jane.savedAds().andExpect(jsonPath("$[*].id", contains(janesAd)));
        jane.currentCv().andExpect(status().isOk()).andExpect(jsonPath("$.fileName").value("jane.pdf"));
    }

    @Test
    void answersThatSomebodyElsesAdDoesNotExist() throws Exception {
        String janesAd = jane.save(AD);
        omar.upload(CV);

        // The same answer as for an id that was never given: nobody learns that this ad exists.
        for (String id : List.of(janesAd, "00000000-0000-0000-0000-000000000001")) {
            omar.open(id).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("This job ad isn't saved here. Paste it again."));
            omar.match(id).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("This job ad isn't saved here. Paste it again."));
        }
        assertThat(matcher.calls()).isZero();
    }

    @Test
    void deletesOnlyWhatBelongsToTheVisitor() throws Exception {
        jane.upload(CV);
        omar.upload(CV);
        String janesAd = jane.save(AD);
        String omarsAd = omar.save(AD);
        jane.match(janesAd);
        omar.match(omarsAd);

        omar.send(delete("/api/postings/{id}", janesAd)).andExpect(status().isNoContent());
        jane.open(janesAd).andExpect(status().isOk());

        omar.send(delete("/api/postings/{id}", omarsAd)).andExpect(status().isNoContent());
        omar.open(omarsAd).andExpect(status().isNotFound());
        jane.open(janesAd).andExpect(status().isOk());
        jane.match(janesAd).andExpect(status().isOk());
        assertThat(reports.count()).isEqualTo(1);
    }

    @Test
    void comparesAnAdWithTheCvOfTheSameVisitorOnly() throws Exception {
        jane.upload(CV);

        omar.match(omar.save(AD)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Upload your CV first: the job ad is compared with it."));
    }

    @Test
    void opensAnEmptySpaceForABrowserWithoutACookie() throws Exception {
        jane.save(AD);

        mockMvc.perform(get("/api/postings")).andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
    }

    @Test
    void storesNothingThatOpensASpace() throws Exception {
        jane.save(AD);
        jane.upload(CV);

        assertThat(postings.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getVisitor()).isNotEqualTo(jane.cookie.getValue()).hasSize(64));
        assertThat(cvs.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getVisitor()).isNotEqualTo(jane.cookie.getValue()).hasSize(64));
    }

    // ----- the legal notice ------------------------------------------------

    /** The real page comes from the build of the web application. Here, a short one takes its place. */
    @Test
    void saysWhoRunsItToAnyoneAndGivesNoCookieForThat() throws Exception {
        mockMvc.perform(get("/legal.html")).andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().string(containsString("Zoé Martin")))
                .andExpect(content().string(containsString("mailto:zoe@example.com")))
                .andExpect(content().string(not(containsString("{{"))))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    // ----- the model reads only so much each day ---------------------------

    /** Uses the four readings of a visitor, and gives the id of the ad of Lyon. */
    private String useAllReadings(Browser visitor) throws Exception {
        visitor.upload(CV).andExpect(status().isCreated());
        String ad = visitor.save(AD);
        visitor.match(ad).andExpect(status().isCreated());
        visitor.save(adIn("Nantes"));
        return ad;
    }

    private static void assertRefusedForToday(ResultActions answer) throws Exception {
        answer.andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message").value("You have used your 4 readings of the day: an ad, a CV and a "
                        + "report each count as one. Come back tomorrow."));
    }

    private int readingsOfToday(String visitor) {
        return database.queryForObject("SELECT coalesce(sum(readings), 0) FROM model_usage WHERE visitor = ?",
                Integer.class, visitor);
    }

    @Test
    void refusesOneMoreReadingAndSavesNothingOfIt() throws Exception {
        useAllReadings(jane);
        byte[] herNextCv = TestPdfs.withLines("Jane Doe", "Kubernetes");

        assertRefusedForToday(jane.paste(adIn("Paris")));
        assertRefusedForToday(jane.upload(herNextCv));

        assertThat(postings.count()).isEqualTo(2);
        assertThat(cvs.count()).isEqualTo(1);
        assertThat(postingModel.calls()).isEqualTo(2);
        assertThat(profileModel.calls()).isEqualTo(1);
        // The others are not concerned.
        omar.save(adIn("Paris"));
    }

    @Test
    void refusesAReportWithoutLosingTheAdNorTheCv() throws Exception {
        useAllReadings(jane);
        String otherAd = idOf(jane.paste(adIn("Nantes")).andExpect(status().isOk()));

        assertRefusedForToday(jane.match(otherAd));

        assertThat(matcher.calls()).isEqualTo(1);
        assertThat(reports.count()).isEqualTo(1);
        jane.open(otherAd).andExpect(status().isOk());
        jane.currentCv().andExpect(status().isOk());
    }

    @Test
    void stillGivesWhatIsAlreadyReadOnceTheLimitIsReached() throws Exception {
        String ad = useAllReadings(jane);

        jane.paste(AD).andExpect(status().isOk());
        jane.open(ad).andExpect(status().isOk());
        jane.match(ad).andExpect(status().isOk());
        jane.savedAds().andExpect(status().isOk());
    }

    @Test
    void countsOnlyWhatTheModelReads() throws Exception {
        jane.paste("Too short").andExpect(status().isUnprocessableContent());
        jane.upload("not a PDF".getBytes()).andExpect(status().isBadRequest());
        jane.match("00000000-0000-0000-0000-000000000001").andExpect(status().isNotFound());

        assertThat(readingsOfToday("everyone")).isZero();
    }

    @Test
    void doesNotEvenReadABodyThatIsFarTooBigForAnAd() throws Exception {
        jane.paste("a".repeat(2_000_000)).andExpect(status().isBadRequest());

        assertThat(postings.count()).isZero();
    }

    @Test
    void stillCountsAnAdThatWasDeletedAndAReadingThatFailed() throws Exception {
        postingModel.willFail();
        String unread = jane.save(AD);
        jane.send(delete("/api/postings/{id}", unread)).andExpect(status().isNoContent());

        assertThat(postings.count()).isZero();
        assertThat(readingsOfToday("everyone")).isEqualTo(1);
    }

    @Test
    void stopsEverybodyWhenAllTheReadingsOfTheDayAreUsed() throws Exception {
        // Without the cookie of the last request, each one is a new visitor: only the second limit can stop this.
        for (int i = 0; i < 7; i++) {
            new Browser().save(adIn("Town " + i));
        }

        jane.paste(AD).andExpect(status().isServiceUnavailable())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message")
                        .value("RoleLens has read all that it can read in one day. Come back tomorrow."));
        assertThat(postings.count()).isEqualTo(7);
        // Seven visitors with one reading each, and "everyone": this refusal didn't count for Jane.
        assertThat(database.queryForObject("SELECT count(*) FROM model_usage", Integer.class)).isEqualTo(8);
        assertThat(readingsOfToday("everyone")).isEqualTo(7);
    }

    @Test
    void neverGivesTheLastReadingToTwoRequestsAtOnce() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 29);
        List<Callable<Boolean>> requests = Collections.nCopies(20, () -> usage.addOne(today, "jane", 4));

        int accepted = 0;
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (Future<Boolean> request : executor.invokeAll(requests)) {
                accepted += request.get() ? 1 : 0;
            }
        }

        assertThat(accepted).isEqualTo(4);
        assertThat(readingsOfToday("jane")).isEqualTo(4);
    }

    @Test
    void readsNothingWhenTheLimitIsZero() {
        assertThat(usage.addOne(LocalDate.of(2026, 12, 29), "everyone", 0)).isFalse();
    }

    // ----- everything is deleted after a day -------------------------------

    /** What the clock starts by itself, now. */
    private void runTheScheduledTasks() {
        scheduledTasks.getScheduledTasks().forEach(task -> task.getTask().getRunnable().run());
    }

    private void makeOlder(String table, String column, String hours) {
        database.update("UPDATE " + table + " SET " + column + " = now() - ?::interval", hours + " hours");
    }

    @Test
    void deletesTheAdsTheCvsAndEverythingMadeFromThemAfterADay() throws Exception {
        jane.upload(CV);
        jane.match(jane.save(AD)).andExpect(status().isCreated());
        makeOlder("job_posting", "created_at", "24.1");
        makeOlder("cv", "uploaded_at", "24.1");
        // Omar comes later: his are not a day old.
        omar.upload(CV);
        String omarsAd = omar.save(AD);
        omar.match(omarsAd).andExpect(status().isCreated());

        runTheScheduledTasks();

        jane.savedAds().andExpect(jsonPath("$", empty()));
        jane.currentCv().andExpect(status().isNoContent());
        omar.match(omarsAd).andExpect(status().isOk());
        assertThat(postings.count()).isEqualTo(1);
        assertThat(cvs.count()).isEqualTo(1);
        assertThat(profiles.count()).isEqualTo(1);
        assertThat(reports.count()).isEqualTo(1);
    }

    @Test
    void keepsEverythingForAWholeDay() throws Exception {
        jane.upload(CV);
        jane.save(AD);
        makeOlder("job_posting", "created_at", "23.9");
        makeOlder("cv", "uploaded_at", "23.9");

        runTheScheduledTasks();

        assertThat(postings.count()).isEqualTo(1);
        assertThat(cvs.count()).isEqualTo(1);
    }

    @Test
    void startsANewDayForACvThatIsSentAgain() throws Exception {
        jane.upload(CV);
        makeOlder("cv", "uploaded_at", "24.1");
        jane.upload(CV);

        runTheScheduledTasks();

        jane.currentCv().andExpect(status().isOk());
    }

    @Test
    void forgetsWhoReadHowMuchOnceTheDayIsOver() throws Exception {
        usage.addOne(LocalDate.now(ZoneOffset.UTC).minusDays(1), "yesterday", 4);
        jane.save(AD);

        runTheScheduledTasks();

        assertThat(readingsOfToday("yesterday")).isZero();
        assertThat(readingsOfToday("everyone")).isEqualTo(1);
    }

    @Test
    void looksForWhatIsTooOldAtTheStartThenEveryTenMinutes() {
        assertThat(scheduledTasks.getScheduledTasks()).singleElement()
                .extracting(ScheduledTask::getTask)
                .isInstanceOfSatisfying(FixedDelayTask.class, task -> {
                    assertThat(task.getInitialDelayDuration()).isZero();
                    assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofMinutes(10));
                });
    }

    @Test
    void isPatientWithTheSmallDatabaseOfAHost() throws Exception {
        // Spring says nothing when the name of one of these settings has a mistake in it.
        HikariDataSource connections = database.getDataSource().unwrap(HikariDataSource.class);

        assertThat(connections.getMaximumPoolSize()).as("connections, when the host gives 20 for everything").isEqualTo(5);
        assertThat(connections.getMaxLifetime()).as("life of a connection, when the host closes it after 10 minutes")
                .isEqualTo(Duration.ofMinutes(9).toMillis());
        assertThat(connections.getInitializationFailTimeout()).as("wait at the start, when the host needs 25 seconds")
                .isEqualTo(Duration.ofMinutes(1).toMillis());
    }
}
