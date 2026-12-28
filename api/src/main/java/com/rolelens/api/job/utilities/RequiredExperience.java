package com.rolelens.api.job.utilities;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The experience that a sentence of an ad asks for, when it gives a number.
 *
 * @param months          36 for "3 ans", "3+ years" and "3 to 5 years"
 * @param kind            the words that say years of what: "3 years of Java" in "3 years of Java, ideally with
 *                        Angular", and "5 years in web development" in "5 years in web development, including
 *                        2 years of Python"
 * @param internships     whether internships count
 * @param apprenticeships whether apprenticeships count
 */
public record RequiredExperience(int months, String kind, boolean internships, boolean apprenticeships) {

    private static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
            Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
            Map.entry("nine", 9), Map.entry("ten", 10),
            Map.entry("un", 1), Map.entry("une", 1), Map.entry("deux", 2), Map.entry("trois", 3),
            Map.entry("quatre", 4), Map.entry("cinq", 5), Map.entry("sept", 7), Map.entry("huit", 8),
            Map.entry("neuf", 9), Map.entry("dix", 10));

    private static final String NUMBER = "\\d{1,2}|" + String.join("|", NUMBER_WORDS.keySet());

    /** "3 ans", "3+ years", "3 to 5 years", "entre 2 et 4 ans", "18 mois". The first number is the minimum. */
    private static final Pattern DURATION = Pattern.compile(
            "(?<![\\p{L}\\p{N}.,])(?<number>" + NUMBER + ")\\s*\\+?"
                    + "(?:\\s*(?:-|–|/|to|or|and|à|a|ou|et)\\s*(?<upTo>" + NUMBER + ")\\s*\\+?)?"
                    + "\\s*(?<unit>years?|yrs?|ans?|ann[ée]es?|months?|mois)(?!\\p{L})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** "less than 2 years" and "2 years maximum" set a limit: they ask for nothing. */
    private static final Pattern LIMIT_BEFORE =
            Pattern.compile("(?:less than|under|up to|at most|moins de|jusqu.?a|au plus"
                    + "|max(?:imum)?(?: de| of)?)\\s*$");
    private static final Pattern LIMIT_AFTER = Pattern.compile("^[^,;.\\d]*\\b(?:maxi?|maximum|at most|au plus)\\b");

    private static final Pattern EXCLUSION = Pattern.compile(
            "\\b(?:hors|exclu\\w*|excepte|sans compter|non compris\\w*"
                    + "|not (?:counting|including|included)|other than|outside)\\b");

    /** "2 ans après les études": what was done during the studies doesn't count, an apprenticeship either. */
    private static final Pattern AFTER_THE_STUDIES = Pattern.compile(
            "\\bpost[ -]?(?:etudes?|diplom\\w*|graduation)\\b"
                    + "|\\b(?:apres|after|since) (?:\\w+ )?(?:etudes|diplome|studies|degree|graduati\\w+)\\b");

    private static final String WISH =
            "(?:id[ée]alement|de pr[ée]f[ée]rence|si possible|ideally|preferably)";

    /**
     * What comes after these words is a wish, or something else to know: the years aren't about it. "Ideally" can
     * also come last: "(in Java ideally)".
     */
    private static final Pattern ASIDE = Pattern.compile(
            "[(,][^(),]*\\b" + WISH + "(?=\\s*(?:[),.;]|$))|\\b(?:" + WISH + "|dont|y compris|including"
                    + "|(?:avec|with) (?:une?|des?|an?|good|strong|solid))\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Set<String> INTERNSHIP = Set.of(
            "stage", "stages", "stagiaire", "intern", "interns", "internship", "internships", "trainee", "traineeship");
    private static final Set<String> APPRENTICESHIP = Set.of(
            "alternance", "alternances", "alternant", "alternante", "apprenti", "apprentie", "apprentissage",
            "apprentice", "apprenticeship", "apprenticeships");

    /** Empty when the sentence asks for no number: "significant experience", "0 to 2 years", "2 years maximum". */
    public static Optional<RequiredExperience> in(String text) {
        Matcher duration = DURATION.matcher(text);
        if (!duration.find() || isLimit(text, duration)) {
            return Optional.empty();
        }
        String number = duration.group("number").toLowerCase(Locale.ROOT);
        int count = NUMBER_WORDS.containsKey(number) ? NUMBER_WORDS.get(number) : Integer.parseInt(number);
        if (count == 0) {
            return Optional.empty();
        }
        boolean inMonths = duration.group("unit").toLowerCase(Locale.ROOT).startsWith("mo");

        String plain = Words.plain(text);
        boolean excludes = EXCLUSION.matcher(plain).find();
        boolean afterTheStudies = AFTER_THE_STUDIES.matcher(plain).find();
        return Optional.of(new RequiredExperience(
                inMonths ? count : count * 12, kindIn(text, duration.end()),
                !(afterTheStudies || excludes && names(text, INTERNSHIP)),
                !(afterTheStudies || excludes && names(text, APPRENTICESHIP))));
    }

    /** Everything up to an aside, or to another number of years. */
    private static String kindIn(String text, int endOfTheNumber) {
        int end = Stream.of(ASIDE, DURATION).map(pattern -> pattern.matcher(text))
                .filter(next -> next.find(endOfTheNumber)).mapToInt(Matcher::start).min().orElse(text.length());
        return text.substring(0, end);
    }

    /** In "3 to 5 years maximum", the limit is the 5: the ad still asks for 3. */
    private static boolean isLimit(String text, Matcher duration) {
        return LIMIT_BEFORE.matcher(Words.plain(text.substring(0, duration.start()))).find()
                || duration.group("upTo") == null
                && LIMIT_AFTER.matcher(Words.plain(text.substring(duration.end()))).find();
    }

    /**
     * "at least 6 years of Java" becomes "at least N years of Java". The model is asked about the kind
     * of experience: with the number in sight it counts the years too, and gets them wrong.
     */
    public static String withoutNumber(String text) {
        return DURATION.matcher(text).replaceAll("N ${unit}");
    }

    /** Whether a job counts, from its name: "Web developer (apprenticeship)" doesn't when apprenticeships don't. */
    public boolean counts(String job) {
        return (internships || !names(job, INTERNSHIP))
                && (apprenticeships || !names(job, APPRENTICESHIP));
    }

    private static boolean names(String text, Set<String> kind) {
        return Words.of(text).stream().anyMatch(kind::contains);
    }
}
