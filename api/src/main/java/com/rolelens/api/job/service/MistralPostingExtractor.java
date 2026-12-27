package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.PostingReading;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/** PostingExtractor on Mistral (ADR-002). The call, the retry and the logs are in {@link MistralClient}. */
@Service
public class MistralPostingExtractor implements PostingExtractor {

    public static final String PROMPT_VERSION = "posting-v1";

    private final MistralClient client;
    private final ModelPrompt prompt;

    MistralPostingExtractor(MistralClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.prompt = ModelPrompt.load("EXTRACT_POSTING", List.of("ad"), "posting", objectMapper);
    }

    @Override
    public String promptVersion() {
        return PROMPT_VERSION;
    }

    @Override
    public PostingReading extract(String adText) {
        return client.read(prompt, adText, PostingReading.class);
    }
}
