package com.rolelens.api.support;

import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.service.ProfileExtractor;

/**
 * A fake model: returns the profile it was given, or fails, and remembers the text it was asked to read.
 * Lets tests run the whole extract → ground → save path without the network.
 */
public class FakeProfileExtractor implements ProfileExtractor {

    public static final String PROMPT_VERSION = "fake-prompt-v1";

    private CvProfile next = new CvProfile(null, null, null, null);
    private boolean failing;
    private String lastCvText;
    private int calls;

    public void willReturn(CvProfile profile) {
        this.next = profile;
        this.failing = false;
    }

    public void willFail() {
        this.failing = true;
    }

    public String lastCvText() {
        return lastCvText;
    }

    public int calls() {
        return calls;
    }

    @Override
    public String promptVersion() {
        return PROMPT_VERSION;
    }

    @Override
    public CvProfile extract(String cvText) {
        calls++;
        lastCvText = cvText;
        if (failing) {
            throw new ModelProcessingException("fake model is down");
        }
        return next;
    }
}
