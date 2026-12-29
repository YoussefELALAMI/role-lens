package com.rolelens.api.job.service;

import com.rolelens.api.TestcontainersConfiguration;
import com.rolelens.api.job.dto.CreatePostingRequest;
import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.entity.Cv;
import com.rolelens.api.job.enums.Source;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.utilities.ContentHasher;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The eval: makes a report for each ad that a person has judged, and compares the two. It calls the real
 * model, which costs money, so it never runs with the other tests: {@code ./mvnw test -Peval}
 * <p>
 * It fails when an ad could not be compared, never because a verdict is another one: that is what it is
 * there to show.
 */
@Tag("eval")
@EnabledIfSystemProperty(named = "eval.data", matches = ".+")
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        // The key that Docker Compose uses, so that it never has to be set in a terminal.
        "spring.config.import=optional:file:../.env[.properties]",
        "mistral.retry-backoff=10s",
        "logging.level.root=warn",
        "spring.main.banner-mode=off"
})
class MatchEvalTest {

    /** Mistral refuses some of the calls when there are too many at once. */
    private static final int ADS_AT_ONCE = 4;

    private final Path data = Path.of(System.getProperty("eval.data"));

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private CvRepository cvs;
    @Autowired
    private CvAnalysisService cvAnalysis;
    @Autowired
    private JobPostingService postings;
    @Autowired
    private MatchService matches;

    @Autowired
    private PostingExtractor postingModel;
    @Autowired
    private ProfileExtractor cvModel;
    @Autowired
    private Matcher matcher;

    @Test
    void comparesTheReportsWithTheVerdictsOfAPerson() throws Exception {
        Path file = data.resolve("offers.json");
        List<EvalOffer> offers = EvalOffer.readAll(file, objectMapper);
        List<EvalOffer> judged = offers.stream().filter(offer -> offer.verdict() != null).toList();
        if (judged.isEmpty()) {
            System.out.printf("%nNo ad has a verdict yet, so there is nothing to compare. Nothing was sent to the model.%n"
                    + "Write a verdict in %s, then run this again.%n%n", file.toRealPath());
        }
        assumeFalse(judged.isEmpty(), "no ad has a verdict yet");

        System.out.printf("%nReading the CV, then comparing it with %d ads.%n", judged.size());
        saveCv(textOf("cv.txt"));
        EvalRun run = new EvalRun(compareAll(judged), offers.size() - judged.size());
        Path details = saveDetails(run);

        System.out.printf("%n%s%nEverything the reports say: %s%n%n", run.summary(), details.toRealPath());
        assertThat(run.failed()).as("ads that could not be compared").isEmpty();
    }

    /** The ad and the CV go through the same code as in the app, from their text on. */
    private void saveCv(String text) {
        Cv cv = cvs.save(new Cv(Visitor.LOCAL.id(), "cv.txt", ContentHasher.sha256(text).getBytes(), 1, text));
        cvAnalysis.analyze(cv.getId(), text);
    }

    private List<EvalResult> compareAll(List<EvalOffer> offers) throws InterruptedException, ExecutionException {
        List<Callable<EvalResult>> comparisons = new ArrayList<>();
        offers.forEach(offer -> comparisons.add(() -> compare(offer)));

        List<EvalResult> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(ADS_AT_ONCE)) {
            for (Future<EvalResult> comparison : executor.invokeAll(comparisons)) {
                results.add(comparison.get());
            }
        }
        return results;
    }

    private EvalResult compare(EvalOffer offer) {
        try {
            String ad = textOf("ads/" + offer.id() + ".txt");
            UUID posting = postings.create(Visitor.LOCAL, new CreatePostingRequest(Source.PASTE, null, ad))
                    .posting().id();
            return EvalResult.of(offer, objectMapper.treeToValue(
                    matches.match(Visitor.LOCAL, posting).match().match(), MatchResult.class));
        } catch (IOException | RuntimeException e) {
            // The other ads can still be compared.
            return EvalResult.failed(offer, e.toString());
        }
    }

    /** With the line endings of a browser: other ones can change what the model answers. */
    private String textOf(String file) throws IOException {
        return Files.readString(data.resolve(file)).replace("\r", "");
    }

    private Path saveDetails(EvalRun run) throws IOException {
        LocalDateTime now = LocalDateTime.now();
        String title = "Eval of %s with %s, %s, %s and %s".formatted(
                now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), matcher.model(),
                cvModel.promptVersion(), postingModel.promptVersion(), matcher.promptVersion());
        Path folder = Files.createDirectories(data.resolve("reports"));
        return Files.writeString(folder.resolve(now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".md"),
                run.details(title));
    }
}
