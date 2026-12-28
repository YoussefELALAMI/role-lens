package com.rolelens.api.job.utilities;

import java.text.Normalizer;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The text of a CV as the code uses it: clean lines, searched to check that the skills and the quotes of
 * the model are really there. For a match, the lines are also numbered for the model.
 */
public final class CvText {

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");

    /** "manage-" at the end of a line and "ment," at the start of the next: one word, cut by the layout. */
    private static final Pattern CUT_WORD =
            Pattern.compile("(?<=\\p{L})[-\\u2010\\u00AD]\\h*\\R\\h*(\\p{Ll}\\S*)");

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    /** The bullet of a list, or whatever the PDF made of it. */
    private static final Pattern BULLET = Pattern.compile("^[^\\p{L}\\p{N}\"'«“‘(\\[+.#]+");

    /** @param line the index of its line, from 0 */
    private record Word(String text, int line) {
    }

    private final List<String> lines;
    private final List<Word> words;
    private final CvTechnologies technologies;

    private CvText(List<String> lines) {
        this.lines = lines;
        this.words = IntStream.range(0, lines.size()).boxed()
                .flatMap(line -> Words.of(lines.get(line)).stream().map(word -> new Word(word, line)))
                .toList();
        this.technologies = new CvTechnologies(lines());
    }

    /** Joins the words cut at the end of a line and leaves out the empty lines. */
    public static CvText of(String rawText) {
        // NFKC turns the single "fi" character of some PDFs into two letters, and odd spaces into spaces.
        String text = Normalizer.normalize(rawText, Normalizer.Form.NFKC);
        return new CvText(LINE_BREAK.splitAsStream(CUT_WORD.matcher(text).replaceAll("$1\n"))
                .map(line -> SPACES.matcher(line).replaceAll(" ").strip())
                .filter(line -> !line.isEmpty())
                .toList());
    }

    /** Every line with its number in front: "1: Jane Doe". */
    public String numbered() {
        return IntStream.range(0, lines.size())
                .mapToObj(line -> (line + 1) + ": " + lines.get(line))
                .collect(Collectors.joining("\n"));
    }

    /**
     * The whole line of the CV that holds a quote, or its two lines when the quote runs over a line
     * break. Always the CV's own text, never the model's.
     * <p>
     * The words of the quote must follow each other in the CV, each one entire: "Java" isn't in
     * "JavaScript". The model sometimes skips words in the middle of a long line: then every word it
     * gives must be on the line it points to, or on the next one.
     *
     * @param lineNumber where the model saw the quote, from 1, or null when it didn't say
     */
    public Optional<String> lineWith(String quote, Integer lineNumber) {
        List<String> wanted = Words.of(quote);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        List<Integer> places = placesOf(wanted);
        int pointed = lineNumber == null ? -1 : lineNumber - 1;
        if (places.isEmpty()) {
            return holdsEveryWord(pointed, wanted);
        }
        int place = places.stream()
                .filter(i -> words.get(i).line() == pointed)
                .findFirst()
                .orElse(places.getFirst());
        return Optional.of(text(words.get(place).line(), words.get(place + wanted.size() - 1).line()));
    }

    /** The same, but only in the lines about one job: a line about another job proves nothing about this one. */
    public Optional<String> lineWith(String quote, Integer lineNumber, JobLines.Place job) {
        CvText itsLines = new CvText(lines.subList(job.first() - 1, job.last()));
        return itsLines.lineWith(quote, lineNumber == null ? null : lineNumber - job.first() + 1);
    }

    /**
     * The line that shows a skill best: a sentence rather than a list, because it shows the skill in use.
     *
     * @param skill its name, which the CV must have
     */
    public String bestLineWith(String skill) {
        List<String> wanted = Words.of(skill);
        return placesOf(wanted).stream()
                .map(place -> text(words.get(place).line(), words.get(place + wanted.size() - 1).line()))
                .max(CvTechnologies.showing(skill)).orElseThrow();
    }

    /** Whether these words follow each other somewhere in the CV: a year, or "en cours". */
    public boolean says(String text) {
        return lineWith(text, null).isPresent();
    }

    /**
     * Whether the CV gives this month with its year: "March 2023", "mars – août 2023", "03/2023". The
     * layout sometimes puts the name of the month on the line before or after its year.
     */
    public boolean says(YearMonth date) {
        int year = date.getYear();
        int month = date.getMonthValue();
        List<String> inNumbers = List.of(
                String.format(Locale.ROOT, "%02d/%d", month, year),
                String.format(Locale.ROOT, "%d/%d", month, year),
                String.format(Locale.ROOT, "%d-%02d", year, month),
                String.format(Locale.ROOT, "%02d/%02d", month, year % 100));
        return inNumbers.stream().anyMatch(this::says)
                || words.stream().filter(word -> isNameOf(date.getMonth(), word.text()))
                .anyMatch(name -> words.stream().anyMatch(word -> word.text().equals(String.valueOf(year))
                        && Math.abs(word.line() - name.line()) <= 1));
    }

    /** "mar", "mars" and "march" are all the start of its name, in French or in English. */
    private static boolean isNameOf(Month month, String word) {
        return word.length() >= 3 && Stream.of(Locale.FRENCH, Locale.ENGLISH)
                .map(language -> Words.plain(month.getDisplayName(TextStyle.FULL, language)))
                .anyMatch(name -> name.startsWith(word));
    }

    /** Every line as it is quoted, without its bullet. */
    public List<String> lines() {
        return IntStream.range(0, lines.size()).mapToObj(line -> text(line, line)).toList();
    }

    /** The technologies that the lines name. */
    public CvTechnologies technologies() {
        return technologies;
    }

    /** The lines about one job. */
    public List<String> lines(JobLines.Place job) {
        return lines().subList(job.first() - 1, job.last());
    }

    /** The lines, from 0, where these words start to follow each other. */
    List<Integer> linesWith(String text) {
        List<String> wanted = Words.of(text);
        return wanted.isEmpty() ? List.of()
                : placesOf(wanted).stream().map(place -> words.get(place).line()).distinct().toList();
    }

    /** The clean text, one line of the CV per line. */
    public String text() {
        return String.join("\n", lines);
    }

    /**
     * The spoken languages that the CV shows, by their English names: the ones it names, and the one it
     * is written in. A CV in French often doesn't say that its author speaks French.
     */
    public List<String> languages() {
        return Stream.concat(SpokenLanguages.namedIn(text()).stream(), SpokenLanguages.writtenIn(text()).stream())
                .distinct()
                .toList();
    }

    /** Where the words follow each other in the CV: the index of the first one, each time. */
    private List<Integer> placesOf(List<String> wanted) {
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i + wanted.size() <= words.size(); i++) {
            int start = i;
            if (IntStream.range(0, wanted.size()).allMatch(k -> words.get(start + k).text().equals(wanted.get(k)))) {
                places.add(i);
            }
        }
        return places;
    }

    private Optional<String> holdsEveryWord(int line, List<String> wanted) {
        if (line < 0 || line >= lines.size()) {
            return Optional.empty();
        }
        for (int last = line; last <= line + 1 && last < lines.size(); last++) {
            String text = text(line, last);
            if (Words.of(text).containsAll(wanted)) {
                return Optional.of(text);
            }
        }
        return Optional.empty();
    }

    private String text(int firstLine, int lastLine) {
        String text = String.join(" ", lines.subList(firstLine, lastLine + 1));
        return BULLET.matcher(text).replaceFirst("");
    }
}
