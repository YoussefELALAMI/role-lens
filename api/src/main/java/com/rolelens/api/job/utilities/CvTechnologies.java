package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.MatchReading.Label;
import com.rolelens.api.job.utilities.TechnologyNames.Tool;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;

/** The technologies that a CV names, to look for the ones that an ad asks for. */
public final class CvTechnologies {

    private final List<String> lines;

    /** For each line, the names that it surely gives. */
    private final List<Set<String>> names;

    CvTechnologies(List<String> lines) {
        this(lines, TechnologyNames::surelyIn);
    }

    private CvTechnologies(List<String> lines, Function<String, Set<String>> namesIn) {
        this.lines = lines;
        this.names = lines.stream().map(namesIn).toList();
    }

    /**
     * @param line       the line of the CV that shows it
     * @param tool       the tool that this line names, or null when it has the name that the ad gives
     * @param everything false when the ad puts several names together and the CV has only some of them
     */
    public record Found(String line, String tool, boolean everything) {
    }

    /** False for "databases" or "good tools": there is no name to look for. */
    public static boolean canCompare(String inAd) {
        return !TechnologyNames.askedIn(inAd).isEmpty();
    }

    /** True for "Scrum" or "tests unitaires": with the names, everything is compared. */
    public static boolean isOnlyNames(String inAd) {
        return TechnologyNames.isOnlyNames(inAd);
    }

    /** Whether the ad surely gives a name that the code knows: "Kanban", but not "a safe place". */
    public static boolean hasAKnownName(String inAd) {
        return TechnologyNames.surelyIn(inAd).stream().anyMatch(TechnologyNames::isKnown);
    }

    /** The names in what the model gives as one skill: "XML (SVG, RSS)" is three. */
    public static List<String> namesIn(String skill) {
        return TechnologyNames.namesIn(skill);
    }

    /**
     * What tells a skill from another one: "REST APIs" and "API REST" are the same, "HTML/CSS" is two.
     *
     * @param inASentence "Gradle files" is then only Gradle. In a list of skills, it is one of its own
     */
    public static Set<String> skillsIn(String name, boolean inASentence) {
        return TechnologyNames.skillsIn(name, inASentence);
    }

    /** The technologies that the code knows, as the CV writes them, in its order. */
    public List<String> names() {
        return lines.stream().flatMap(line -> TechnologyNames.writtenIn(line).stream()).distinct().toList();
    }

    /** The best line is one that surely names the skill, which "C'est" doesn't do for C, then a sentence. */
    static Comparator<String> showing(String skill) {
        List<String> asked = TechnologyNames.askedIn(skill);
        return Comparator.<String, Boolean>comparing(line -> TechnologyNames.surelyIn(line).containsAll(asked))
                .thenComparing(CvTechnologies::ordinaryWordsIn);
    }

    /** High for a sentence and low for a list: the names in it have a capital letter. */
    private static long ordinaryWordsIn(String line) {
        return Words.cut(line).stream().filter(word -> !TechnologyNames.hasCapital(word)).count();
    }

    /**
     * Looks for what the ad asks for: its name, or a tool of that kind. Empty when the CV has neither, or
     * when the word could mean something else there: then the model has to say.
     */
    public Optional<Found> find(String inAd) {
        List<String> asked = TechnologyNames.askedIn(inAd);
        List<Tool> shown = asked.stream()
                .flatMap(name -> firstNamed(TechnologyNames.thatShow(name)).stream())
                .toList();
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        boolean everything = shown.size() == asked.size() || TechnologyNames.oneIsEnough(inAd);
        return Optional.of(new Found(bestLineWith(shown), shown.getFirst().label(), everything));
    }

    /** Whether the years that an ad asks for are about a language or a framework: "3 years of Java". */
    public static boolean asksForAStack(String inAd) {
        return !TechnologyNames.stackIn(inAd).isEmpty();
    }

    /** What the lines show of the languages and the frameworks of an ad. The line is null when it is nothing. */
    public record Stack(Label label, String line) {
    }

    /**
     * Compares the languages and the frameworks that some lines name with the ones that the ad asks years of. A
     * part of them, or another framework that does the same job, comes close. Empty when the names don't settle
     * it: the ad or the lines give none, the ad accepts others, or a word could mean something else.
     *
     * @param lines the ones about a job, or the whole CV
     */
    public static Optional<Stack> compareStack(String inAd, List<String> lines) {
        List<String> asked = TechnologyNames.stackIn(inAd);
        if (asked.isEmpty()) {
            return Optional.empty();
        }
        return new CvTechnologies(lines, line -> TechnologyNames.inAJob(line, asked)).labelFor(asked, inAd);
    }

    private Optional<Stack> labelFor(List<String> asked, String inAd) {
        Map<String, Tool> shown = new LinkedHashMap<>();
        asked.forEach(name -> firstNamed(TechnologyNames.thatShowInAJob(name))
                .ifPresent(tool -> shown.put(name, tool)));
        if (!shown.isEmpty()) {
            boolean isAll = TechnologyNames.isTheWholeStack(inAd, shown.keySet());
            return Optional.of(new Stack(isAll ? Label.SHOWN : Label.CLOSE, bestLineWith(shown.values())));
        }
        boolean isUnclear = lines.stream().map(TechnologyNames::anywhereIn)
                .anyMatch(words -> asked.stream().anyMatch(words::contains));
        if (isUnclear || TechnologyNames.acceptsOthers(inAd)) {
            return Optional.empty();
        }
        Tool close = asked.stream().flatMap(name -> firstNamed(TechnologyNames.closeToInAJob(name)).stream())
                .findFirst().orElse(null);
        if (close != null) {
            return Optional.of(new Stack(Label.CLOSE, bestLineWith(List.of(close))));
        }
        boolean namesOthers = names.stream().flatMap(Set::stream).anyMatch(TechnologyNames::isStack);
        return namesOthers ? Optional.of(new Stack(Label.ABSENT, null)) : Optional.empty();
    }

    /** The same for the few words that the model quotes, which can name it without a capital letter. */
    public static boolean showsTheStack(String inAd, String quoted) {
        Set<String> names = TechnologyNames.anywhereIn(quoted);
        return TechnologyNames.isTheWholeStack(inAd, TechnologyNames.stackIn(inAd).stream()
                .filter(name -> TechnologyNames.thatShowInAJob(name).stream().anyMatch(tool -> names.contains(tool.name())))
                .toList());
    }

    /** Looks for another tool that does the same job: Kafka when the ad asks for RabbitMQ. */
    public Optional<Found> findSimilar(String inAd) {
        return TechnologyNames.askedIn(inAd).stream()
                .flatMap(name -> firstNamed(TechnologyNames.sameJobAs(name)).stream())
                .findFirst()
                .map(tool -> new Found(bestLineWith(List.of(tool)), tool.label(), true));
    }

    /**
     * Checks the words that the model quotes from a line, for what {@link #find} wasn't sure of. They must
     * hold the name, or a tool of that kind. When the code doesn't know the name, it is enough that the ad
     * has the same words: "Talend" for "Talend Studio".
     */
    public static Optional<Found> check(String inAd, String quoted, String line) {
        List<String> asked = TechnologyNames.askedIn(inAd);
        Set<String> names = TechnologyNames.anywhereIn(quoted);
        boolean sameWords = Words.of(inAd).containsAll(Words.of(quoted));
        long shown = asked.stream()
                .filter(name -> sameWords && !TechnologyNames.isKnown(name)
                        || TechnologyNames.thatShow(name).stream().anyMatch(tool -> names.contains(tool.name())))
                .count();
        boolean everything = shown == asked.size() || TechnologyNames.oneIsEnough(inAd);
        return shown == 0 ? Optional.empty() : Optional.of(new Found(line, null, everything));
    }

    private Optional<Tool> firstNamed(List<Tool> tools) {
        return tools.stream().filter(tool -> names.stream().anyMatch(line -> line.contains(tool.name()))).findFirst();
    }

    /**
     * The line that names the most of these tools. Then a sentence rather than a list, because it shows
     * the tool in use.
     */
    private String bestLineWith(Collection<Tool> tools) {
        Comparator<Integer> mostTools = Comparator.comparingLong(line ->
                tools.stream().filter(tool -> names.get(line).contains(tool.name())).count());
        Comparator<Integer> mostOrdinaryWords = Comparator.comparingLong(line -> ordinaryWordsIn(lines.get(line)));
        return lines.get(IntStream.range(0, lines.size()).boxed()
                .max(mostTools.thenComparing(mostOrdinaryWords)).orElseThrow());
    }
}
