package com.rolelens.api.job.service;

import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * One reading task for the model.
 *
 * @param task         its name in the logs
 * @param tag          the tag that marks the text to read as data, "cv" for {@code <cv>…</cv>}
 * @param schemaName   the name of the answer's schema, sent with the request
 * @param instructions the system prompt
 * @param schema       the JSON schema of the answer
 */
record ModelPrompt(String task, String tag, String schemaName, String instructions, JsonNode schema) {

    /** Reads prompts/{name}.system.txt and prompts/{name}.schema.json. */
    static ModelPrompt load(String task, String tag, String name, ObjectMapper objectMapper) {
        return new ModelPrompt(task, tag, name.replace('-', '_'),
                readResource("prompts/" + name + ".system.txt"),
                objectMapper.readTree(readResource("prompts/" + name + ".schema.json")));
    }

    /**
     * The text between this prompt's tags. The same tags inside the text are blanked, so that a text
     * can't close the data block early and go on with instructions of its own.
     */
    String wrap(String text) {
        String data = text.replaceAll("(?i)<\\s*/?\\s*" + tag + "\\s*>", " ");
        return "<" + tag + ">\n" + data + "\n</" + tag + ">";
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
