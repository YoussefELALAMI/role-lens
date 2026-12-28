package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.enums.MatchStatus;
import com.rolelens.api.job.utilities.CvTechnologies;
import com.rolelens.api.job.utilities.CvText;
import com.rolelens.api.job.utilities.DeveloperJobs;
import com.rolelens.api.job.utilities.ExperienceMonths;
import com.rolelens.api.job.utilities.ExperienceMonths.Range;
import com.rolelens.api.job.utilities.JobLines;
import com.rolelens.api.job.utilities.RequiredExperience;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The years that an ad asks for: which jobs of the CV are of that kind, and how many months they add up to.
 * <p>
 * When the ad names a language or a framework, the code looks for it in the lines about each job. When it only
 * asks for a developer, the titles of the jobs are enough. The model says the rest, one job at a time: with a
 * single question about the whole CV, two years of Java counted as two years of Python.
 */
final class YearsOfExperience {

    private final Requirement requirement;
    private final RequiredExperience required;
    private final CvText cv;

    /** Without the internships or the apprenticeships, when the ad leaves them out. */
    private final List<Experience> jobs;
    private final JobLines places;

    /** The CV names other languages, and nothing that comes close to the ones that the ad asks for. */
    private final boolean isNowhereInTheCv;
    private final boolean isForAnyDeveloper;

    private YearsOfExperience(Requirement requirement, RequiredExperience required, String adTitle, CvText cv,
                              CvProfile profile) {
        this.requirement = requirement;
        this.required = required;
        this.cv = cv;
        // "Web developer (apprenticeship)", or "Example Corp (apprenticeship)".
        this.jobs = profile.experience().stream()
                .filter(job -> required.counts(job.title())
                        && (job.employer() == null || required.counts(job.employer())))
                .toList();
        this.places = JobLines.in(cv, profile.experience());
        this.isNowhereInTheCv = CvTechnologies.compareStack(required.kind(), cv.lines())
                .filter(stack -> stack.label() == Label.ABSENT).isPresent();
        this.isForAnyDeveloper = DeveloperJobs.areAskedFor(required.kind(), adTitle);
    }

    /**
     * Empty when the ad gives no number, or when the CV has no job.
     *
     * @param adTitle the job of the ad, or null. It says which kind of job when the requirement doesn't
     */
    static Optional<YearsOfExperience> of(Requirement requirement, String adTitle, CvText cv, CvProfile profile) {
        return profile == null || profile.experience().isEmpty() ? Optional.empty()
                : RequiredExperience.in(requirement.text())
                .map(required -> new YearsOfExperience(requirement, required, adTitle, cv, profile));
    }

    /**
     * What the CV shows.
     *
     * @param isMet      false when it surely isn't enough, null when the user has to check
     * @param cvQuote    a line about a job that counts, null when there is none
     * @param unverified how many claims of the model had no proof in the CV
     */
    record Finding(MatchStatus status, Boolean isMet, String cvQuote, String reason, int unverified) {
    }

    /**
     * A job of the CV, and whether it is of the kind that the ad asks for.
     *
     * @param line     the line that shows it, null when there is none
     * @param isProven false when the model claimed it with words that aren't in the CV
     */
    private record Judged(Experience job, Label label, String line, boolean isProven) {
    }

    // ----- which jobs count ------------------------------------------------

    /** One question for each job that the code can't settle: "R2-J1" is about the first one. */
    List<Requirement> toAsk() {
        return IntStream.range(0, jobs.size()).filter(i -> withoutTheModel(jobs.get(i)).isEmpty())
                .mapToObj(i -> new Requirement(idOf(i), requirement.type(),
                        requirement.text() + " | in this job: " + nameOf(jobs.get(i))))
                .toList();
    }

    private String idOf(int job) {
        return requirement.id() + "-J" + (job + 1);
    }

    /** "Web developer, Example Corp (lines 5 to 8)". */
    private String nameOf(Experience job) {
        return job.title() + (job.employer() == null ? "" : ", " + job.employer())
                + places.of(job).map(place -> " (lines " + place.first() + " to " + place.last() + ")").orElse("");
    }

    private Optional<Judged> withoutTheModel(Experience job) {
        if (isNowhereInTheCv) {
            return Optional.of(new Judged(job, Label.ABSENT, null, true));
        }
        if (isForAnyDeveloper && DeveloperJobs.isOne(job.title())) {
            Integer header = places.of(job).map(JobLines.Place::first).orElse(null);
            return cv.lineWith(job.title(), header).map(line -> new Judged(job, Label.SHOWN, line, true));
        }
        return places.of(job).flatMap(place -> CvTechnologies.compareStack(required.kind(), cv.lines(place)))
                .map(stack -> new Judged(job, stack.label(), stack.line(), true));
    }

    /**
     * What the model says, as long as its quote is in the lines about this job: it sometimes answers about another
     * one. "Java" must be in the quote when the ad asks for Java.
     */
    private Judged asLabelled(Experience job, Answer answer) {
        if (answer == null) {
            // The list was too long to ask about it.
            return new Judged(job, Label.CLOSE, null, true);
        }
        if (answer.label() == Label.ABSENT) {
            return new Judged(job, Label.ABSENT, null, true);
        }
        String line = Optional.ofNullable(answer.words())
                .flatMap(words -> places.of(job).map(place -> cv.lineWith(words, answer.line(), place))
                        .orElseGet(() -> cv.lineWith(words, answer.line())))
                .orElse(null);
        if (line == null) {
            return new Judged(job, Label.ABSENT, null, false);
        }
        boolean isUnnamed = CvTechnologies.asksForAStack(required.kind())
                && !CvTechnologies.showsTheStack(required.kind(), answer.words());
        return new Judged(job, isUnnamed ? Label.CLOSE : answer.label(), line, true);
    }

    // ----- how many months they make ---------------------------------------

    /** @param answers what the model says to a question, by its id, or null */
    Finding compare(Function<String, Answer> answers, YearMonth currentMonth) {
        List<Judged> judged = IntStream.range(0, jobs.size())
                .mapToObj(i -> withoutTheModel(jobs.get(i))
                        .orElseGet(() -> asLabelled(jobs.get(i), answers.apply(idOf(i)))))
                .toList();
        int unverified = (int) judged.stream().filter(job -> !job.isProven()).count();
        String quote = Stream.of(Label.SHOWN, Label.CLOSE)
                .flatMap(label -> judged.stream().filter(job -> job.label() == label).map(Judged::line))
                .filter(Objects::nonNull).findFirst().orElse(null);

        Range all = months(judged, EnumSet.allOf(Label.class), currentMonth);
        Range sure = months(judged, EnumSet.of(Label.SHOWN), currentMonth);
        Range withClose = months(judged, EnumSet.of(Label.SHOWN, Label.CLOSE), currentMonth);

        // The user reads a knock-out as "don't apply". The model can be wrong about a job, and a job can leave out
        // a language that it used. So a knock-out takes all the jobs together.
        if (isUnderHalf(all)) {
            return new Finding(MatchStatus.KNOCK_OUT, false, null,
                    "The jobs in the CV add up to " + atMost(all) + leftOut() + "." + asked(required), unverified);
        }
        if (isEnough(sure)) {
            return new Finding(MatchStatus.COVERED, true, quote,
                    sentence(judged, sure, null, YearsOfExperience::atLeast), unverified);
        }
        if (isHalf(sure) || isHalf(withClose)) {
            return new Finding(MatchStatus.PARTIAL, isHalf(sure) ? true : null, quote,
                    sentence(judged, sure, withClose, YearsOfExperience::atLeast), unverified);
        }
        if (isUnderHalf(withClose)) {
            return new Finding(MatchStatus.MISSING, null, null,
                    sentence(judged, sure, withClose, YearsOfExperience::atMost), unverified);
        }
        // No date to trust, or years without months, which leave room for both.
        return new Finding(MatchStatus.TO_CHECK, null, quote, unclear(required), unverified);
    }

    /** The months of the jobs with these labels, or null when one of their dates can't be trusted. */
    private Range months(List<Judged> judged, Set<Label> labels, YearMonth currentMonth) {
        List<Experience> counted = judged.stream().filter(job -> labels.contains(job.label())).map(Judged::job).toList();
        return ExperienceMonths.proven(counted, cv, currentMonth).orElse(null);
    }

    private boolean isEnough(Range months) {
        return months != null && months.atLeast() >= required.months();
    }

    private boolean isHalf(Range months) {
        return months != null && months.atLeast() * 2 >= required.months();
    }

    /** Even in the most generous reading of the dates. */
    private boolean isUnderHalf(Range months) {
        return months != null && months.atMost() * 2 < required.months();
    }

    // ----- the sentences ---------------------------------------------------

    static String unclear(RequiredExperience required) {
        return "The dates of the CV aren't clear enough to count the years." + asked(required);
    }

    private static String asked(RequiredExperience required) {
        return " The ad asks for " + duration(required.months()) + ".";
    }

    /**
     * "The jobs of this kind in the CV add up to 2 years. Not counted: Cook. The ad asks for 3 years."
     *
     * @param withClose null when it doesn't matter
     * @param inWords   how to say months that are only known from the years
     */
    private String sentence(List<Judged> judged, Range sure, Range withClose, Function<Range, String> inWords) {
        Set<Label> labels = judged.stream().map(Judged::label).collect(Collectors.toSet());
        if (labels.equals(Set.of(Label.ABSENT))) {
            return "No job in the CV is of this kind." + asked(required);
        }
        String jobs;
        if (!labels.contains(Label.SHOWN)) {
            jobs = "The jobs in the CV that come close add up to " + inWords.apply(withClose);
        } else {
            jobs = "The jobs " + (labels.size() == 1 ? "" : "of this kind ") + "in the CV add up to "
                    + inWords.apply(sure);
            if (withClose != null && !withClose.equals(sure)) {
                jobs += ", or " + inWords.apply(withClose) + " with the ones that come close";
            }
        }
        // The user can then see a job that was left out by mistake.
        String notCounted = judged.stream().filter(job -> job.label() == Label.ABSENT)
                .map(job -> job.job().title()).distinct().collect(Collectors.joining(", "));
        return jobs + leftOut() + "." + (notCounted.isEmpty() ? "" : " Not counted: " + notCounted + ".")
                + asked(required);
    }

    /** "3 years", or "at least 1 year 2 months" when the CV gives years without months. */
    private static String atLeast(Range months) {
        return (months.atLeast() == months.atMost() ? "" : "at least ") + duration(months.atLeast());
    }

    private static String atMost(Range months) {
        return (months.atLeast() == months.atMost() ? "" : "at most ") + duration(months.atMost());
    }

    private String leftOut() {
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
}
