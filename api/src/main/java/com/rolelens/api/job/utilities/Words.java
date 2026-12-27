package com.rolelens.api.job.utilities;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Cuts a text into words that can be compared: ads, CVs and the model don't write them the same way. */
public final class Words {

    /**
     * Letters and digits, with the ending of C++ and C#. "Node.js" is two words, "3+" is "3", and "C++17"
     * is "C++" and "17".
     */
    private static final Pattern WORD =
            Pattern.compile("\\p{L}+[+#]++(?!\\p{L})|\\p{L}[\\p{L}\\p{N}]*|\\p{N}+");

    /** What is left of "Développeur" once decomposed and stripped of these is "Developpeur". */
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    private Words() {
    }

    /** Every word of the text in order, in lower case and without accents. */
    public static List<String> of(String text) {
        return cut(plain(text));
    }

    /** Every word of the text in order, as it is written. */
    public static List<String> cut(String text) {
        return places(text).stream().map(MatchResult::group).toList();
    }

    /** Every word of the text in order, with its place. */
    static List<MatchResult> places(String text) {
        return WORD.matcher(text).results().toList();
    }

    /** The text in lower case and without accents. */
    public static String plain(String text) {
        return withoutAccents(text).toLowerCase(Locale.ROOT);
    }

    public static String withoutAccents(String text) {
        return ACCENTS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
    }
}
