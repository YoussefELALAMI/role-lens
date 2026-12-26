package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.PostingReading;
import com.rolelens.api.job.dto.PostingReading.Importance;
import com.rolelens.api.job.dto.PostingReading.LabelledRequirement;
import com.rolelens.api.job.enums.RequirementType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "The model reads, your code decides", for job ads. Takes the labelled reading and decides what the
 * ad really asks for: no attitude, nothing the ad says isn't needed, nothing said twice, and no
 * requirement with a word that isn't in the ad.
 * <p>
 * The check is word by word, not the exact quote asked of a CV: "Git, Docker and Kubernetes" gives
 * "Docker" and "experience with Kubernetes", and dropping one of them would hide a must-have.
 * <p>
 * Logs counts only, never a requirement or the ad text.
 */
public final class PostingGrounding {

    private static final Logger log = LoggerFactory.getLogger(PostingGrounding.class);

    /** Letters and digits, with the ending of C++ and C#. "Node.js" is two words, "3+" is "3". */
    private static final Pattern WORD =
            Pattern.compile("\\p{L}[\\p{L}\\p{N}]*(?:[+#]+(?![\\p{L}\\p{N}]))?|\\p{N}+");

    /** What is left of "Développeur" once decomposed and stripped of these is "Developpeur". */
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[\\s.,;:…]+$");

    /** The start of "aucun diplôme exigé" or "no experience needed", without accents. */
    private static final Pattern NOTHING_ASKED = Pattern.compile("(?:aucune?|pas|sans|no)\\b");

    private static final Pattern LANGUAGE_CODE = Pattern.compile("([a-z]{2})(?:[-_].*)?");

    /**
     * Words the model may add when it turns "you know Java" into "knowledge of Java". They ask for
     * nothing by themselves, so they don't have to be in the ad.
     */
    private static final Set<String> NEUTRAL_WORDS = Set.of(
            "a", "an", "the", "of", "in", "with", "to", "and",
            "knowledge", "experience", "ability", "proficiency", "skills",
            "de", "du", "des", "d", "l", "la", "le", "les", "en", "avec", "et",
            "connaissance", "connaissances", "maitrise", "capacite", "competences");

    /** "english", "anglais" and "anglaise" all give "English", for every language Java knows. */
    private static final Map<String, String> LANGUAGE_NAMES = languageNames();

    private PostingGrounding() {
    }

    /** The posting to keep, and how many requirements were dropped because the ad doesn't have them. */
    public record Result(ExtractedPosting posting, int dropped) {
    }

    public static Result ground(PostingReading reading, String adText) {
        Set<String> adWords = words(adText);
        List<Requirement> mustHaves = new ArrayList<>();
        List<Requirement> niceToHaves = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int notRequirements = 0;
        int dropped = 0;

        for (LabelledRequirement candidate : reading.requirements()) {
            String text = TRAILING_PUNCTUATION.matcher(candidate.text().strip()).replaceAll("");
            if (asksForNothing(candidate)) {
                notRequirements++;
            } else if (!isInAd(text, adWords)) {
                dropped++;
            } else if (seen.add(ProfileGrounding.normalize(text))) {
                boolean required = candidate.importance() == Importance.REQUIRED;
                List<Requirement> list = required ? mustHaves : niceToHaves;
                String id = (required ? "R" : "N") + (list.size() + 1);
                list.add(new Requirement(id, candidate.type(), text));
            }
        }

        log.info("GROUND_POSTING mustHaves={} niceToHaves={} notRequirements={} dropped={}",
                mustHaves.size(), niceToHaves.size(), notRequirements, dropped);

        ExtractedPosting posting = new ExtractedPosting(
                ifInAd(reading.title(), adWords),
                ifInAd(reading.company(), adWords),
                languageCode(reading.language()),
                ifInAd(reading.location(), adWords),
                reading.remote(),
                List.copyOf(mustHaves),
                List.copyOf(niceToHaves),
                reading.yearsRequired(),
                languagesNamedIn(mustHaves));
        return new Result(posting, dropped);
    }

    /** An attitude, a thing the ad says isn't needed, or "no degree required" taken for a degree. */
    private static boolean asksForNothing(LabelledRequirement candidate) {
        return switch (candidate.type()) {
            case ATTITUDE -> true;
            case DEGREE, EXPERIENCE -> candidate.importance() == Importance.NOT_NEEDED
                    || NOTHING_ASKED.matcher(plain(candidate.text().strip())).lookingAt();
            default -> candidate.importance() == Importance.NOT_NEEDED;
        };
    }

    private static boolean isInAd(String text, Set<String> adWords) {
        Set<String> said = words(text);
        said.removeAll(NEUTRAL_WORDS);
        return !said.isEmpty() && adWords.containsAll(said);
    }

    private static String ifInAd(String value, Set<String> adWords) {
        return value != null && isInAd(value, adWords) ? value.strip() : null;
    }

    /** Worked out here, because a separate list from the model sometimes missed a language it had just read. */
    private static List<String> languagesNamedIn(List<Requirement> mustHaves) {
        return mustHaves.stream()
                .filter(requirement -> requirement.type() == RequirementType.LANGUAGE)
                .flatMap(requirement -> words(requirement.text()).stream())
                .map(LANGUAGE_NAMES::get)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private static Map<String, String> languageNames() {
        Map<String, String> names = new HashMap<>();
        for (String code : Locale.getISOLanguages()) {
            String english = Locale.of(code).getDisplayLanguage(Locale.ENGLISH);
            String french = plain(Locale.of(code).getDisplayLanguage(Locale.FRENCH));
            // The last two are for "la langue anglaise" and "la langue italienne".
            for (String name : List.of(plain(english), french, french + "e", french + "ne")) {
                names.putIfAbsent(name, english);
            }
        }
        return names;
    }

    /** "en" for "en" and "en-US"; null for anything else. */
    private static String languageCode(String language) {
        Matcher matcher = LANGUAGE_CODE.matcher(language == null ? "" : language.strip().toLowerCase(Locale.ROOT));
        return matcher.matches() ? matcher.group(1) : null;
    }

    /** Every word once, in order. */
    private static Set<String> words(String text) {
        Set<String> words = new LinkedHashSet<>();
        Matcher matcher = WORD.matcher(plain(text));
        while (matcher.find()) {
            words.add(matcher.group());
        }
        return words;
    }

    /** In lower case and without accents: ads and the model don't always agree on them. */
    private static String plain(String text) {
        return ACCENTS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("")
                .toLowerCase(Locale.ROOT);
    }
}
