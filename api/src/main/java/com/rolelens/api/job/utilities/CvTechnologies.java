package com.rolelens.api.job.utilities;

import com.rolelens.api.job.utilities.TechnologyNames.Tool;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

/** The technologies that a CV names, to look for the ones that an ad asks for. */
public final class CvTechnologies {

    private final List<String> lines;

    /** For each line, the names that it surely gives. */
    private final List<Set<String>> names;

    CvTechnologies(List<String> lines) {
        this.lines = lines;
        this.names = lines.stream().map(TechnologyNames::surelyIn).toList();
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
    private String bestLineWith(List<Tool> tools) {
        Comparator<Integer> mostTools = Comparator.comparingLong(line ->
                tools.stream().filter(tool -> names.get(line).contains(tool.name())).count());
        Comparator<Integer> mostOrdinaryWords = Comparator.comparingLong(line -> ordinaryWordsIn(lines.get(line)));
        return lines.get(IntStream.range(0, lines.size()).boxed()
                .max(mostTools.thenComparing(mostOrdinaryWords)).orElseThrow());
    }
}
