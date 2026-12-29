package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A model that is slow, down, or answers nonsense: one more try, then an error that the services turn into a
 * sentence. With a real connection to a server of our own, because a fake one can't be slow.
 */
@Timeout(20)
class MistralClientTest {

    private static final String READING = """
            {"experience":[],"education":[],"languages":[],
             "skills":{"jobs":["Java"],"projects":[],"education":[],"skillsSection":[]}}""";

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final AtomicInteger requests = new AtomicInteger();
    private final Deque<HttpHandler> answers = new ArrayDeque<>();
    private final CountDownLatch testIsOver = new CountDownLatch(1);
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private HttpServer server;

    @BeforeEach
    void startTheServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(threads);
        server.createContext("/v1/chat/completions", exchange -> {
            requests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            // The last answer is given again to all the next requests.
            (answers.size() > 1 ? answers.poll() : answers.peek()).handle(exchange);
        });
        server.start();
    }

    @AfterEach
    void stopTheServer() {
        testIsOver.countDown();
        server.stop(0);
        threads.shutdownNow();
    }

    /** Asks the server to read a CV, with a timeout of 0.4 second instead of 30. */
    private CvReading read(HttpHandler... answersInOrder) {
        answers.addAll(List.of(answersInOrder));
        MistralClient client = new MistralClient(mapper, Validation.buildDefaultValidatorFactory().getValidator(),
                "key", "http://localhost:" + server.getAddress().getPort(), "mistral-small-2603",
                Duration.ofMillis(400), Duration.ofMillis(1));
        return client.read(ModelPrompt.load("TEST", List.of("cv"), "cv-profile", mapper), "Jane Doe", CvReading.class);
    }

    private void waitForever() {
        try {
            testIsOver.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", body.startsWith("<") ? "text/html" : "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private String chat(String content) {
        return "{\"choices\":[{\"message\":{\"content\":" + mapper.writeValueAsString(content) + "}}]}";
    }

    private final HttpHandler neverAnswers = exchange -> waitForever();
    private final HttpHandler stopsInTheMiddle = exchange -> {
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, 0);
        exchange.getResponseBody().write("{\"choices\":[".getBytes(StandardCharsets.UTF_8));
        exchange.getResponseBody().flush();
        waitForever();
    };
    private final HttpHandler hangsUp = HttpExchange::close;
    private final HttpHandler answersWell = exchange -> send(exchange, 200, chat(READING));

    // ----- slow ------------------------------------------------------------

    @Test
    void asksOnceMoreThenGivesUpWhenTheModelNeverAnswers() {
        long started = System.nanoTime();

        assertThatThrownBy(() -> read(neverAnswers))
                .isInstanceOf(ModelProcessingException.class)
                .hasMessage("Model call timed out or was unreachable");

        assertThat(requests).hasValue(2);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void doesNotWaitForTheEndOfAnAnswerThatStoppedInTheMiddle() {
        assertThatThrownBy(() -> read(stopsInTheMiddle)).isInstanceOf(ModelProcessingException.class);

        assertThat(requests).hasValue(2);
    }

    @Test
    void usesTheSecondAnswerWhenOnlyTheFirstOneIsTooSlow() {
        assertThat(read(neverAnswers, answersWell).skills().jobs()).containsExactly("Java");

        assertThat(requests).hasValue(2);
    }

    // ----- down ------------------------------------------------------------

    @Test
    void asksOnceMoreWhenTheConnectionIsCut() {
        assertThatThrownBy(() -> read(hangsUp)).isInstanceOf(ModelProcessingException.class);

        assertThat(requests).hasValue(2);
    }

    @Test
    void failsWhenThereIsNobodyAtThatAddress() {
        server.stop(0);

        assertThatThrownBy(() -> read(answersWell))
                .isInstanceOf(ModelProcessingException.class)
                .hasMessage("Model call timed out or was unreachable");
    }

    @Test
    void asksOnceMoreWhenTheModelHasTooManyCalls() {
        assertThat(read(exchange -> send(exchange, 429, "{}"), answersWell).skills().jobs()).containsExactly("Java");

        assertThat(requests).hasValue(2);
    }

    // ----- nonsense --------------------------------------------------------

    @Test
    void asksOnceMoreWhenTheAnswerIsAWebPage() {
        assertThatThrownBy(() -> read(exchange -> send(exchange, 200, "<html>Welcome</html>")))
                .isInstanceOf(ModelProcessingException.class);

        assertThat(requests).hasValue(2);
    }

    @Test
    void asksOnceMoreWhenTheAnswerHasNothingInside() {
        assertThat(read(exchange -> send(exchange, 200, "{\"choices\":[]}"), answersWell).skills().jobs())
                .containsExactly("Java");

        assertThat(requests).hasValue(2);
    }

    @Test
    void asksOnceMoreThenGivesUpWhenTheAnswerIsNeverTheOneAskedFor() {
        assertThatThrownBy(() -> read(exchange -> send(exchange, 200, chat("I like this CV!"))))
                .isInstanceOf(ModelProcessingException.class)
                .hasMessage("Model returned an invalid answer");

        assertThat(requests).hasValue(2);
    }
}
