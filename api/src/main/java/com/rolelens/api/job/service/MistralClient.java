package com.rolelens.api.job.service;

import com.rolelens.api.job.exception.ModelProcessingException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Asks Mistral (ADR-002) to read one text and to answer in JSON, through its chat completions API
 * with a JSON schema response format. The answer is parsed and validated here; one retry, either
 * with the violations fed back (invalid answer) or after a short backoff (timeout, 5xx, 429).
 * <p>
 * Logs ids-free technical facts only: task, attempt, outcome, model id, token counts, latency and
 * violation paths. Never the text, the model's answer or a field value.
 */
@Component
class MistralClient {

    private static final Logger log = LoggerFactory.getLogger(MistralClient.class);
    private static final int MAX_ATTEMPTS = 2;
    private static final int MAX_FEEDBACK_VIOLATIONS = 10;

    /** More than any answer that can arrive in time. It bounds the price of a call, whatever the text says. */
    private static final int MAX_ANSWER_TOKENS = 8_000;

    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final String apiKey;
    private final String model;
    private final Duration retryBackoff;

    @Autowired
    MistralClient(
            ObjectMapper objectMapper,
            Validator validator,
            @Value("${mistral.api-key:}") String apiKey,
            @Value("${mistral.base-url:https://api.mistral.ai}") String baseUrl,
            @Value("${mistral.model:mistral-small-2603}") String model,
            @Value("${mistral.timeout:30s}") Duration timeout,
            @Value("${mistral.retry-backoff:1s}") Duration retryBackoff
    ) {
        this(buildClient(baseUrl, timeout), objectMapper, validator, apiKey, model, retryBackoff);
    }

    /** For tests: bring your own RestClient (for example bound to a MockRestServiceServer). */
    MistralClient(
            RestClient client,
            ObjectMapper objectMapper,
            Validator validator,
            String apiKey,
            String model,
            Duration retryBackoff
    ) {
        this.client = client;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.apiKey = apiKey;
        this.model = model;
        this.retryBackoff = retryBackoff;
    }

    /** The model that answers, to store with what it says. */
    String model() {
        return model;
    }

    /** Reads one text. The answer is only checked against the constraints of its record. */
    <T> T read(ModelPrompt prompt, String text, Class<T> answerType) {
        return read(prompt, Collections.singletonList(text), answerType, answer -> List.of());
    }

    /**
     * @param texts      the texts to read, sent as data between the prompt's tags
     * @param answerType the record the answer must fit, constraints included
     * @param check      gives the problems that the constraints can't see. They are logged and sent back
     *                   to the model, so they must not hold a value of the answer
     * @throws ModelProcessingException when the model is unreachable, times out, or still gives an
     *                                  invalid answer after the single retry
     */
    <T> T read(ModelPrompt prompt, List<String> texts, Class<T> answerType, Function<T, List<String>> check) {
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("{} skipped: MISTRAL_API_KEY is not set", prompt.task());
            throw new ModelProcessingException("MISTRAL_API_KEY is not set");
        }
        if (texts.stream().anyMatch(text -> text == null || text.isBlank())) {
            throw new ModelProcessingException("No text to read");
        }

        ArrayNode messages = objectMapper.createArrayNode();
        messages.add(message("system", prompt.instructions()));
        messages.add(message("user", prompt.wrap(texts)));

        ModelProcessingException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            long started = System.nanoTime();
            try {
                JsonNode response = call(prompt, messages);
                String content = content(response);
                logCall(prompt, attempt, "RESPONDED", response, started);

                List<String> problems = new ArrayList<>();
                T answer = parseAndValidate(content, answerType, check, problems);
                if (answer != null) {
                    return answer;
                }

                log.warn("{} answer invalid, attempt {}: {}", prompt.task(), attempt, problems);
                last = new ModelProcessingException("Model returned an invalid answer");
                // Feed the violations back, not the values.
                messages.add(message("assistant", content));
                messages.add(message("user",
                        "Your answer was invalid. Fix these problems and return the full corrected JSON: "
                                + String.join("; ", problems)));
            } catch (HttpStatusCodeException e) {
                logCall(prompt, attempt, "HTTP_" + e.getStatusCode().value(), null, started);
                last = new ModelProcessingException(
                        "Model call failed with status " + e.getStatusCode().value(), e);
                if (!isTransient(e.getStatusCode())) {
                    throw last;
                }
                backoff();
            } catch (ResourceAccessException e) {
                logCall(prompt, attempt, "TIMEOUT_OR_IO", null, started);
                last = new ModelProcessingException("Model call timed out or was unreachable", e);
                backoff();
            } catch (RestClientException e) {
                // A 200 without an answer in it, for example the page of a proxy.
                logCall(prompt, attempt, "UNREADABLE", null, started);
                last = new ModelProcessingException("Model sent an unreadable response", e);
                backoff();
            }
        }
        throw last;
    }

    private JsonNode call(ModelPrompt prompt, ArrayNode messages) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        body.put("temperature", 0);
        body.put("max_tokens", MAX_ANSWER_TOKENS);
        body.set("messages", messages);

        ObjectNode jsonSchema = objectMapper.createObjectNode();
        jsonSchema.put("name", prompt.schemaName());
        jsonSchema.put("strict", true);
        jsonSchema.set("schema", prompt.schema());
        ObjectNode responseFormat = objectMapper.createObjectNode();
        responseFormat.put("type", "json_schema");
        responseFormat.set("json_schema", jsonSchema);
        body.set("response_format", responseFormat);

        JsonNode response = client.post()
                .uri("/v1/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
        if (response == null) {
            throw new RestClientException("Model returned an empty response");
        }
        return response;
    }

    private String content(JsonNode response) {
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        if (!content.isString() || content.asString().isBlank()) {
            throw new RestClientException("Model returned no content");
        }
        return content.asString();
    }

    /** Returns the answer when valid; otherwise null, with the problems (paths and rules only). */
    private <T> T parseAndValidate(String content, Class<T> answerType, Function<T, List<String>> check,
                                   List<String> problems) {
        T answer;
        try {
            answer = objectMapper.readValue(content, answerType);
        } catch (JacksonException e) {
            problems.add("the output is not valid JSON for the schema ("
                    + e.getClass().getSimpleName() + ")");
            return null;
        }
        Set<ConstraintViolation<T>> violations = validator.validate(answer);
        if (violations.isEmpty()) {
            problems.addAll(check.apply(answer));
            return problems.isEmpty() ? answer : null;
        }
        violations.stream()
                .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .limit(MAX_FEEDBACK_VIOLATIONS)
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .forEach(problems::add);
        return null;
    }

    private void logCall(ModelPrompt prompt, int attempt, String outcome, JsonNode response, long startedNanos) {
        long ms = (System.nanoTime() - startedNanos) / 1_000_000;
        if (response == null) {
            log.info("{} attempt={} outcome={} latencyMs={}", prompt.task(), attempt, outcome, ms);
            return;
        }
        log.info("{} attempt={} outcome={} model={} inputTokens={} outputTokens={} latencyMs={}",
                prompt.task(), attempt, outcome, response.path("model").asString(""),
                response.path("usage").path("prompt_tokens").asInt(0),
                response.path("usage").path("completion_tokens").asInt(0), ms);
    }

    private boolean isTransient(HttpStatusCode status) {
        return status.is5xxServerError() || status.value() == 429;
    }

    private void backoff() {
        if (retryBackoff.isZero()) {
            return;
        }
        try {
            Thread.sleep(retryBackoff.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelProcessingException("Interrupted while waiting to retry", e);
        }
    }

    private ObjectNode message(String role, String content) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("role", role);
        node.put("content", content);
        return node;
    }

    private static RestClient buildClient(String baseUrl, Duration timeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(timeout);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
