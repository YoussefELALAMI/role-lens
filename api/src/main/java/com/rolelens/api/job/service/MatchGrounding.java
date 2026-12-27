package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.CvProfile.Language;
import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.MatchResult.Knockout;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;
import com.rolelens.api.job.enums.KnockoutRule;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.enums.RemotePolicy;
import com.rolelens.api.job.enums.RequirementType;
import com.rolelens.api.job.utilities.CvTechnologies;
import com.rolelens.api.job.utilities.CvTechnologies.Found;
import com.rolelens.api.job.utilities.CvText;
import com.rolelens.api.job.utilities.ExperienceMonths;
import com.rolelens.api.job.utilities.ExperienceMonths.Range;
import com.rolelens.api.job.utilities.FitScore;
import com.rolelens.api.job.utilities.LanguageLevel;
import com.rolelens.api.job.utilities.RequiredExperience;
import com.rolelens.api.job.utilities.SpokenLanguages;
import com.rolelens.api.job.utilities.Words;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * "The model reads, your code decides", for a match. What the code can compare by itself, it does: the
 * names of the technologies, the language levels, the years. The model answers the rest, and nothing is
 * kept without a line of the CV to prove it. The score is worked out from the statuses.
 * <p>
 * Logs counts only, never a requirement, a quote or the CV text.
 */
public final class MatchGrounding {

    private static final Logger log = LoggerFactory.getLogger(MatchGrounding.class);

    /** "RabbitMQ or an equivalent": another tool that does the same job is then enough. */
    private static final Pattern ACCEPTS_ANOTHER = Pattern.compile(
            "\\b(?:equivalente?s?|similar|similaires?|comparable"
                    + "|or (?:any )?other|or another|ou (?:un |une )?autre)\\b");

    /** "English or German", "English/German": one of them is enough. */
    private static final Pattern GIVES_A_CHOICE = Pattern.compile("\\b(?:or|ou)\\b|/");

    private static final String NOT_MENTIONED = "The CV doesn't mention it.";
    private static final String NOT_PROVEN = "No line of the CV could be found to prove it.";
    private static final String ONLY_A_PART = "The CV names only a part of what the ad asks for here.";

    private final MatchReading reading;
    private final CvText cv;
    private final CvProfile profile;
    private final YearMonth currentMonth;
    private final List<Knockout> knockouts = new ArrayList<>();
    private int unverified;

    private MatchGrounding(MatchReading reading, CvText cv, CvProfile profile, YearMonth currentMonth) {
        this.reading = reading;
        this.cv = cv;
        this.profile = profile;
        this.currentMonth = currentMonth;
    }

    /** The report to keep, and how many claims of the model had no proof in the CV. */
    public record Result(MatchResult match, int unverified) {
    }

    /** What is decided about one requirement. The quote is null when nothing in the CV shows it. */
    private record Finding(MatchStatus status, String cvQuote, String reason) {
    }

    /**
     * The requirements to ask the model about: what the code can't settle by itself. An authorization is
     * left out too, because no CV can show it.
     *
     * @param profile the structured CV, or null when the model could not read it at upload
     */
    public static List<Requirement> toAsk(ExtractedPosting posting, CvText cv, CvProfile profile) {
        return Stream.concat(posting.mustHaves().stream(), posting.niceToHaves().stream())
                .filter(requirement -> requirement.type() != RequirementType.AUTHORIZATION)
                .filter(requirement -> withoutTheModel(requirement, cv, profile).isEmpty())
                .toList();
    }

    /** @param profile the structured CV, or null when the model could not read it at upload */
    public static Result ground(ExtractedPosting posting, MatchReading reading, CvText cv, CvProfile profile,
                                YearMonth currentMonth) {
        return new MatchGrounding(reading, cv, profile, currentMonth).decide(posting);
    }

    private Result decide(ExtractedPosting posting) {
        List<MatchedRequirement> requirements = new ArrayList<>();
        posting.mustHaves().forEach(requirement -> requirements.add(decide(requirement, true)));
        posting.niceToHaves().forEach(requirement -> requirements.add(decide(requirement, false)));
        location(posting);

        log.info("GROUND_MATCH covered={} partial={} missing={} knockOuts={} toCheck={} unverified={}",
                count(requirements, MatchStatus.COVERED), count(requirements, MatchStatus.PARTIAL),
                count(requirements, MatchStatus.MISSING), count(requirements, MatchStatus.KNOCK_OUT),
                count(requirements, MatchStatus.TO_CHECK), unverified);

        MatchResult match = new MatchResult(
                List.copyOf(requirements), List.copyOf(knockouts), FitScore.of(requirements));
        return new Result(match, unverified);
    }

    private MatchedRequirement decide(Requirement requirement, boolean mustHave) {
        Finding finding = switch (requirement.type()) {
            case TECHNOLOGY -> technology(requirement);
            case KNOWLEDGE -> knowledge(requirement);
            case EXPERIENCE -> experience(requirement, mustHave);
            case LANGUAGE -> language(requirement, mustHave);
            case AUTHORIZATION -> authorization(requirement);
            default -> asLabelled(requirement);
        };
        boolean scored = finding.status() != MatchStatus.KNOCK_OUT && finding.status() != MatchStatus.TO_CHECK;
        return new MatchedRequirement(requirement.id(), requirement.type(), requirement.text(), finding.status(),
                scored ? FitScore.weight(requirement.type(), mustHave) : null,
                finding.cvQuote(), finding.reason());
    }

    // ----- what the code settles without the model -------------------------

    private static Optional<Finding> withoutTheModel(Requirement requirement, CvText cv, CvProfile profile) {
        return switch (requirement.type()) {
            case TECHNOLOGY -> byName(requirement.text(), cv);
            // "Scrum" or "unit tests": the reading of the ad files them under either type.
            case KNOWLEDGE -> CvTechnologies.isOnlyNames(requirement.text())
                    ? byName(requirement.text(), cv) : Optional.empty();
            case LANGUAGE -> notInTheCv(requirement.text(), cv, profile)
                    .or(() -> byLevel(requirement.text(), cv, profile));
            default -> Optional.empty();
        };
    }

    private static Optional<Finding> byName(String inAd, CvText cv) {
        return cv.technologies().find(inAd)
                .map(found -> named(found, found.tool() == null ? "it" : found.tool() + ", an example of it"));
    }

    private static Finding named(Found found, String name) {
        return found.everything()
                ? new Finding(MatchStatus.COVERED, found.line(), "The CV names " + name + ".")
                : new Finding(MatchStatus.PARTIAL, found.line(), ONLY_A_PART);
    }

    /**
     * A CV shows a language when it names it, or when it is written in it. The model found German in
     * "English (C1)", because C1 is "higher than fluent".
     */
    private static Optional<Finding> notInTheCv(String inAd, CvText cv, CvProfile profile) {
        List<String> asked = SpokenLanguages.namedIn(inAd);
        return asked.isEmpty() || !Collections.disjoint(cv.languages(), asked) ? Optional.empty()
                : Optional.of(new Finding(MatchStatus.MISSING, null, notShown(asked, listsLanguages(profile))));
    }

    /** @param isLeftOut whether the CV lists other languages. If not, it may only have forgotten this one */
    private static String notShown(List<String> languages, boolean isLeftOut) {
        String names = String.join(" or ", languages);
        return isLeftOut
                ? "The CV lists its languages, without " + names + "."
                : "The CV doesn't say enough about " + names + ".";
    }

    private static boolean listsLanguages(CvProfile profile) {
        return profile != null && !profile.languages().isEmpty();
    }

    /** Only when the ad and the CV both give a level. The model put B2 under "professional English". */
    private static Optional<Finding> byLevel(String inAd, CvText cv, CvProfile profile) {
        List<String> asked = SpokenLanguages.namedIn(inAd);
        LanguageLevel wanted = LanguageLevel.in(inAd).orElse(null);
        if (profile == null || wanted == null || asked.size() != 1) {
            return Optional.empty();
        }
        Language language = profile.languages().stream()
                .filter(one -> one.proficiency() != null && SpokenLanguages.namedIn(one.name()).equals(asked))
                .findFirst().orElse(null);
        LanguageLevel shown = language == null ? null : LanguageLevel.in(language.proficiency()).orElse(null);
        if (shown == null) {
            return Optional.empty();
        }
        MatchStatus status = shown.compareTo(wanted) >= 0 ? MatchStatus.COVERED : MatchStatus.PARTIAL;
        String reason = "The CV says " + language.proficiency() + ", and the ad asks for about " + wanted + ".";
        return lineWith(language, cv).map(line -> new Finding(status, line, reason));
    }

    /** The line of the CV that has the language and its level. */
    private static Optional<String> lineWith(Language language, CvText cv) {
        List<String> words = Words.of(language.name() + " " + language.proficiency());
        return cv.lines().stream().filter(line -> Words.of(line).containsAll(words)).findFirst();
    }

    // ----- one kind of requirement at a time -------------------------------

    /**
     * When the code doesn't find the name, it checks the one that the model found. The model's word is
     * never enough: it called Kafka close to Elasticsearch. A table says which tools do the same job.
     */
    private Finding technology(Requirement requirement) {
        String inAd = requirement.text();
        Finding settled = withoutTheModel(requirement, cv, profile).orElse(null);
        if (settled != null) {
            return settled;
        }
        Finding labelled = asLabelled(requirement);
        if (!CvTechnologies.canCompare(inAd)) {
            return labelled;
        }
        String name = labelled.cvQuote() == null ? null : answerTo(requirement).words().strip();
        Found checked = name == null ? null : CvTechnologies.check(inAd, name, labelled.cvQuote()).orElse(null);
        if (checked != null) {
            return named(checked, name);
        }
        boolean acceptsAnother = ACCEPTS_ANOTHER.matcher(Words.plain(inAd)).find();
        Found similar = cv.technologies().findSimilar(inAd).orElse(null);
        if (similar != null) {
            return acceptsAnother
                    ? new Finding(MatchStatus.COVERED, similar.line(),
                            "The ad accepts an equivalent, and the CV names " + similar.tool() + ".")
                    : new Finding(MatchStatus.PARTIAL, similar.line(),
                            "The CV doesn't name it, only " + similar.tool() + ", which does a similar job.");
        }
        if (acceptsAnother && name != null) {
            return new Finding(MatchStatus.TO_CHECK, labelled.cvQuote(),
                    "The ad accepts an equivalent. Check whether " + name + " is one.");
        }
        return new Finding(MatchStatus.MISSING, null, NOT_MENTIONED);
    }

    private Finding knowledge(Requirement requirement) {
        return withoutTheModel(requirement, cv, profile).orElseGet(() -> halfWithoutTheName(requirement));
    }

    /** The model says if the kind of job fits. The years are counted here, from the dates of the CV. */
    private Finding experience(Requirement requirement, boolean mustHave) {
        Finding kind = halfWithoutTheName(requirement);
        RequiredExperience required = RequiredExperience.in(requirement.text()).orElse(null);
        if (required == null) {
            return kind;
        }
        Range proven = provenMonths(required).orElse(null);
        boolean underHalf = proven != null && proven.atMost() * 2 < required.months();
        boolean atLeastHalf = proven != null && proven.atLeast() * 2 >= required.months();
        String asked = " The ad asks for " + duration(required.months()) + ".";
        if (!underHalf && !atLeastHalf) {
            // No date to trust, or years without months, which leave room for both.
            String note = "The dates of the CV aren't clear enough to count the years." + asked;
            if (mustHave) {
                knockouts.add(new Knockout(KnockoutRule.YEARS, null, note));
            }
            return kind.status() == MatchStatus.MISSING ? kind
                    : new Finding(MatchStatus.TO_CHECK, kind.cvQuote(), note);
        }

        String note = "The jobs in the CV add up to " + total(proven, underHalf) + leftOut(required) + "." + asked;
        if (mustHave && !underHalf && kind.status() == MatchStatus.MISSING) {
            // Years of another job: enough of them, but they say nothing about this one.
            knockouts.add(new Knockout(KnockoutRule.YEARS, null, kind.reason()));
        } else if (mustHave) {
            knockouts.add(new Knockout(KnockoutRule.YEARS, !underHalf, note));
        }
        if (underHalf) {
            return new Finding(mustHave ? MatchStatus.KNOCK_OUT : MatchStatus.MISSING, null, note);
        }
        if (kind.status() != MatchStatus.COVERED) {
            return kind;
        }
        boolean enough = proven.atLeast() >= required.months();
        return new Finding(enough ? MatchStatus.COVERED : MatchStatus.PARTIAL, kind.cvQuote(), note);
    }

    private Finding language(Requirement requirement, boolean mustHave) {
        Finding found = withoutTheModel(requirement, cv, profile).orElseGet(() -> asLabelled(requirement));
        List<String> asked = SpokenLanguages.namedIn(requirement.text());
        if (asked.isEmpty()) {
            return found;
        }
        List<String> notInCv = asked.stream().filter(language -> !cv.languages().contains(language)).toList();
        if (found.status() == MatchStatus.MISSING) {
            boolean isLeftOut = notInCv.equals(asked) && listsLanguages(profile);
            String note = notShown(asked, isLeftOut);
            if (!mustHave) {
                return new Finding(MatchStatus.MISSING, null, note);
            }
            knockouts.add(new Knockout(KnockoutRule.LANGUAGES, isLeftOut ? false : null, note));
            return new Finding(isLeftOut ? MatchStatus.KNOCK_OUT : MatchStatus.TO_CHECK, null, note);
        }
        // "German and English": one of them isn't enough.
        boolean isHalf = !notInCv.isEmpty() && !GIVES_A_CHOICE.matcher(Words.plain(requirement.text())).find();
        if (isHalf) {
            found = new Finding(MatchStatus.PARTIAL, found.cvQuote(), notShown(notInCv, listsLanguages(profile)));
        }
        if (mustHave) {
            knockouts.add(new Knockout(KnockoutRule.LANGUAGES, isHalf ? null : true, found.reason()));
        }
        return found;
    }

    private Finding authorization(Requirement requirement) {
        knockouts.add(new Knockout(KnockoutRule.AUTHORIZATION, null, requirement.text()));
        return new Finding(MatchStatus.TO_CHECK, null, "A CV can't show this. Check it before you apply.");
    }

    /** A CV says where someone lives, not where they would work: the place is always left to the user. */
    private void location(ExtractedPosting posting) {
        if (posting.location() != null && posting.remote() != RemotePolicy.REMOTE) {
            knockouts.add(new Knockout(KnockoutRule.LOCATION, null, "The job is in " + posting.location()
                    + (posting.remote() == RemotePolicy.HYBRID ? ", partly remote." : ".")));
        }
    }

    // ----- the checks ------------------------------------------------------

    /** What the model says, as long as the line it quotes is in the CV. */
    private Finding asLabelled(Requirement requirement) {
        Answer answer = answerTo(requirement);
        if (answer == null) {
            return new Finding(MatchStatus.MISSING, null, NOT_MENTIONED);
        }
        if (answer.label() == Label.ABSENT) {
            return new Finding(MatchStatus.MISSING, null, answer.reason());
        }
        MatchStatus status = answer.label() == Label.SHOWN ? MatchStatus.COVERED : MatchStatus.PARTIAL;
        return Optional.ofNullable(answer.words())
                .flatMap(words -> cv.lineWith(words, answer.line()))
                .map(line -> new Finding(status, line, answer.reason()))
                .orElseGet(this::unproven);
    }

    /**
     * What the model says, for half of the points at most when the ad gives a name and the CV doesn't have
     * it: the model took SAFe for Kanban, and refactoring for Clean Code.
     */
    private Finding halfWithoutTheName(Requirement requirement) {
        Finding labelled = asLabelled(requirement);
        String inAd = requirement.text();
        if (labelled.status() != MatchStatus.COVERED || !CvTechnologies.hasAKnownName(inAd)
                || cv.technologies().find(inAd).isPresent()
                || CvTechnologies.check(inAd, answerTo(requirement).words(), labelled.cvQuote()).isPresent()) {
            return labelled;
        }
        return new Finding(MatchStatus.PARTIAL, labelled.cvQuote(), "The CV doesn't name it. " + labelled.reason());
    }

    /** Null when the model wasn't asked, or forgot it. */
    private Answer answerTo(Requirement requirement) {
        return reading.requirements().stream()
                .filter(answer -> answer.id().equals(requirement.id()))
                .findFirst().orElse(null);
    }

    /** No proof, no claim. The model's reason goes too: it argues for the claim. */
    private Finding unproven() {
        unverified++;
        return new Finding(MatchStatus.MISSING, null, NOT_PROVEN);
    }

    /** Empty when the CV has no dated job, or when one of the dates can't be trusted. */
    private Optional<Range> provenMonths(RequiredExperience required) {
        if (profile == null || profile.experience().isEmpty()) {
            return Optional.empty();
        }
        // "Web developer (apprenticeship)", or "Example Corp (apprenticeship)".
        List<Experience> jobs = profile.experience().stream()
                .filter(job -> required.counts(job.title())
                        && (job.employer() == null || required.counts(job.employer())))
                .toList();
        return ExperienceMonths.proven(jobs, cv, currentMonth);
    }

    // ----- the sentences ---------------------------------------------------

    /** "3 years", or "at least 1 year 2 months" when the CV gives years without months. */
    private static String total(Range months, boolean underHalf) {
        if (months.atLeast() == months.atMost()) {
            return duration(months.atLeast());
        }
        return underHalf ? "at most " + duration(months.atMost()) : "at least " + duration(months.atLeast());
    }

    private static String leftOut(RequiredExperience required) {
        List<String> kinds = new ArrayList<>();
        if (!required.internships()) {
            kinds.add("internships");
        }
        if (!required.apprenticeships()) {
            kinds.add("apprenticeships");
        }
        return kinds.isEmpty() ? "" : ", without " + String.join(" and ", kinds);
    }

    /** "2 years 5 months", "3 years", "1 month". */
    private static String duration(int months) {
        int years = months / 12;
        int rest = months % 12;
        if (years == 0) {
            return plural(rest, "month");
        }
        return plural(years, "year") + (rest == 0 ? "" : " " + plural(rest, "month"));
    }

    private static String plural(int count, String unit) {
        return count + " " + unit + (count == 1 ? "" : "s");
    }

    private static long count(List<MatchedRequirement> requirements, MatchStatus status) {
        return requirements.stream().filter(requirement -> requirement.status() == status).count();
    }
}
