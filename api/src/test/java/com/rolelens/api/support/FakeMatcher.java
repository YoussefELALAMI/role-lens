package com.rolelens.api.support;

import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.service.Matcher;
import com.rolelens.api.job.utilities.CvText;

import java.util.List;

/**
 * A fake model for matches: returns the reading it was given, or fails, and remembers what it was asked.
 * Lets tests run the whole load → match → ground → save path without the network.
 */
public class FakeMatcher implements Matcher {

    public static final String PROMPT_VERSION = "fake-match-v1";
    public static final String MODEL = "fake-model";

    private static final MatchReading NOTHING = new MatchReading(List.of());

    private MatchReading next = NOTHING;
    private MatchReading nextForTheJobs = NOTHING;
    private boolean failing;
    private String promptVersion = PROMPT_VERSION;
    private String lastJobTitle;
    private List<Requirement> lastRequirements;
    private List<Requirement> lastJobs;
    private CvText lastCv;
    private int calls;
    private Runnable meanwhile = () -> { };

    /** The bean is shared by all the tests of a class: start each one from here. */
    public void reset() {
        next = NOTHING;
        nextForTheJobs = NOTHING;
        failing = false;
        promptVersion = PROMPT_VERSION;
        lastJobTitle = null;
        lastRequirements = null;
        lastJobs = null;
        lastCv = null;
        calls = 0;
        meanwhile = () -> { };
    }

    public void willReturn(MatchReading reading) {
        this.next = reading;
        this.failing = false;
    }

    public void willReturnForTheJobs(MatchReading reading) {
        this.nextForTheJobs = reading;
    }

    public void willFail() {
        this.failing = true;
    }

    /** What happens elsewhere while the model answers. */
    public void meanwhile(Runnable action) {
        this.meanwhile = action;
    }

    public void changePromptTo(String version) {
        this.promptVersion = version;
    }

    public String lastJobTitle() {
        return lastJobTitle;
    }

    public List<Requirement> lastRequirements() {
        return lastRequirements;
    }

    /** The questions about the jobs of the CV, null when there was none. */
    public List<Requirement> lastJobs() {
        return lastJobs;
    }

    public CvText lastCv() {
        return lastCv;
    }

    public int calls() {
        return calls;
    }

    @Override
    public String promptVersion() {
        return promptVersion;
    }

    @Override
    public String model() {
        return MODEL;
    }

    @Override
    public MatchReading match(String jobTitle, List<Requirement> requirements, CvText cv) {
        calls++;
        lastJobTitle = jobTitle;
        lastRequirements = requirements;
        lastCv = cv;
        meanwhile.run();
        if (failing) {
            throw new ModelProcessingException("fake model is down");
        }
        return next;
    }

    @Override
    public MatchReading compareJobs(String jobTitle, List<Requirement> questions, CvText cv) {
        calls++;
        lastJobs = questions;
        if (failing) {
            throw new ModelProcessingException("fake model is down");
        }
        return nextForTheJobs;
    }
}
