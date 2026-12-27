package com.rolelens.api.job.service;

import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * One reading task for the model.
 *
 * @param task         its name in the logs
 * @param tags         the tags that mark the texts to read as data, one per text: "cv" for {@code <cv>…</cv>}
 * @param schemaName   the name of the answer's schema, sent with the request
 * @param instructions the system prompt
 * @param schema       the JSON schema of the answer
 */
record ModelPrompt(String task, List<String> tags, String schemaName, String instructions, JsonNode schema) {

    /** Reads prompts/{name}.system.txt and prompts/{name}.schema.json. */
    static ModelPrompt load(String task, List<String> tags, String name, ObjectMapper objectMapper) {
        return new ModelPrompt(task, tags, name.replace('-', '_'),
                readResource("prompts/" + name + ".system.txt"),
                objectMapper.readTree(readResource("prompts/" + name + ".schema.json")));
    }

    /**
     * Each text between its tags, in order. Every tag of this prompt is blanked inside every text, so
     * that a text can't close its data block early and go on with instructions of its own.
     */
    String wrap(List<String> texts) {
        String anyTag = "(?i)<\\s*/?\\s*(?:" + String.join("|", tags) + ")\\s*>";
        return IntStream.range(0, tags.size())
                .mapToObj(i -> "<" + tags.get(i) + ">\n" + texts.get(i).replaceAll(anyTag, " ")
                        + "\n</" + tags.get(i) + ">")
                .collect(Collectors.joining("\n"));
    }

    private static String readResource(String path) {
        try {
            return new String(new ClassPathResource(path).getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing resource " + path, e);
        }
    }
}
