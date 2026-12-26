package com.rolelens.api.support;

import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.DocumentType;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.service.PostingExtractor;

import java.util.List;

/**
 * A fake model for job ads: returns the reading it was given, or fails, and remembers what it was asked.
 * Lets tests run the whole save → extract → ground → save path without the network.
 */
public class FakePostingExtractor implements PostingExtractor {

    public static final String PROMPT_VERSION = "fake-posting-v1";

    /** A job ad that asks for nothing. */
    private static final PostingReading EMPTY_AD = new PostingReading(
            DocumentType.JOB_AD, null, null, null, null, null, List.of(), null);

    private PostingReading next = EMPTY_AD;
    private boolean failing;
    private String promptVersion = PROMPT_VERSION;
    private String lastAdText;
    private int calls;

    /** The bean is shared by all the tests of a class: start each one from here. */
    public void reset() {
        next = EMPTY_AD;
        failing = false;
        promptVersion = PROMPT_VERSION;
        lastAdText = null;
        calls = 0;
    }

    public void willReturn(PostingReading reading) {
        this.next = reading;
        this.failing = false;
    }

    public void willFail() {
        this.failing = true;
    }

    public void changePromptTo(String version) {
        this.promptVersion = version;
    }

    public String lastAdText() {
        return lastAdText;
    }

    public int calls() {
        return calls;
    }

    @Override
    public String promptVersion() {
        return promptVersion;
    }

    @Override
    public PostingReading extract(String adText) {
        calls++;
        lastAdText = adText;
        if (failing) {
            throw new ModelProcessingException("fake model is down");
        }
        return next;
    }
}
