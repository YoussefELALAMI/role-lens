package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvReading;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;

/** ProfileExtractor on Mistral (ADR-002). The call, the retry and the logs are in {@link MistralClient}. */
@Service
public class MistralProfileExtractor implements ProfileExtractor {

    public static final String PROMPT_VERSION = "cv-profile-v4";

    private final MistralClient client;
    private final ModelPrompt prompt;

    @Autowired
    MistralProfileExtractor(MistralClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.prompt = ModelPrompt.load("STRUCTURE_CV", List.of("cv"), "cv-profile", objectMapper);
    }

    /** For tests: bring your own RestClient (for example bound to a MockRestServiceServer). */
    MistralProfileExtractor(
            RestClient client,
            ObjectMapper objectMapper,
            Validator validator,
            String apiKey,
            String model,
            Duration retryBackoff
    ) {
        this(new MistralClient(client, objectMapper, validator, apiKey, model, retryBackoff), objectMapper);
    }

    @Override
    public String promptVersion() {
        return PROMPT_VERSION;
    }

    @Override
    public CvReading extract(String cvText) {
        return client.read(prompt, cvText, CvReading.class);
    }
}
