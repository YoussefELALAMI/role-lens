package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The grounding check: "the model reads, your code decides". A skill survives only if its quote
 * is found in the CV text, ignoring case and extra whitespace, and is more than the skill's name:
 * "Java" proven by "Java" proves nothing. No quote, no skill.
 * <p>
 * Logs the kept and dropped counts only, never a quote or the CV text.
 */
public final class ProfileGrounding {

    private static final Logger log = LoggerFactory.getLogger(ProfileGrounding.class);

    /** Any run of whitespace, Unicode included: PDF text often holds non-breaking spaces. */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private ProfileGrounding() {
    }

    /** The profile without its ungrounded skills, and how many were dropped. */
    public record Result(CvProfile profile, int dropped) {
    }

    public static Result ground(CvProfile profile, String cvText) {
        String text = normalize(cvText);

        List<CvProfile.Skill> kept = profile.skills().stream()
                .filter(skill -> isGrounded(skill, text))
                .toList();
        int dropped = profile.skills().size() - kept.size();

        log.info("GROUND_CV skillsKept={} skillsDropped={}", kept.size(), dropped);

        CvProfile grounded = new CvProfile(profile.experience(), profile.education(), kept, profile.languages());
        return new Result(grounded, dropped);
    }

    private static boolean isGrounded(CvProfile.Skill skill, String normalizedCvText) {
        String quote = normalize(skill.quote());
        // An empty quote is "contained" in every text: treat it as no quote.
        if (quote.isEmpty() || quote.equals(normalize(skill.name()))) {
            return false;
        }
        return normalizedCvText.contains(quote);
    }

    /** Lower case, every whitespace run collapsed to one space, trimmed. Accents are kept. */
    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return WHITESPACE.matcher(s).replaceAll(" ").trim().toLowerCase(Locale.ROOT);
    }
}
