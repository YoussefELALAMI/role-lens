package com.rolelens.api.support;

import com.rolelens.api.job.dto.CvReading;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.service.ProfileExtractor;

import java.util.List;

/**
 * A fake model: returns the reading it was given, or fails, and remembers the text it was asked to read.
 * Lets tests run the whole extract → ground → save path without the network.
 */
public class FakeProfileExtractor implements ProfileExtractor {

    public static final String PROMPT_VERSION = "fake-prompt-v1";

    private static final CvReading NOTHING = new CvReading(List.of(), List.of(), skills(), List.of());

    private CvReading next = NOTHING;
    private String promptVersion = PROMPT_VERSION;
    private boolean failing;
    private String lastCvText;
    private int calls;

    /** The names of some skills, all from the jobs. */
    public static CvReading.Skills skills(String... names) {
        return new CvReading.Skills(List.of(names), List.of(), List.of(), List.of());
    }

    /** The bean is shared by all the tests of a class: start each one from here. */
    public void reset() {
        willReturn(NOTHING);
        promptVersion = PROMPT_VERSION;
        lastCvText = null;
        calls = 0;
    }

    public void willReturn(CvReading reading) {
        this.next = reading;
        this.failing = false;
    }

    public void willFail() {
        this.failing = true;
    }

    public void changePromptTo(String promptVersion) {
        this.promptVersion = promptVersion;
    }

    public String lastCvText() {
        return lastCvText;
    }

    public int calls() {
        return calls;
    }

    @Override
    public String promptVersion() {
        return promptVersion;
    }

    @Override
    public CvReading extract(String cvText) {
        calls++;
        lastCvText = cvText;
        if (failing) {
            throw new ModelProcessingException("fake model is down");
        }
        return next;
    }
}
