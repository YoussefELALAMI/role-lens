package com.rolelens.api.job.utilities;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Finds the spoken languages that a text names, and the one it is written in. */
public final class SpokenLanguages {

    /** "english", "anglais" and "anglaise" all give "English", for every language Java knows. */
    private static final Map<String, String> ENGLISH_NAMES = englishNames();

    /** Small words that any text in English or in French is full of. */
    private static final Set<String> ENGLISH_WORDS = Set.of("the", "and", "of", "with", "for", "to", "in", "a");
    private static final Set<String> FRENCH_WORDS =
            Set.of("le", "la", "les", "de", "du", "des", "et", "avec", "pour", "en", "un", "une");

    private SpokenLanguages() {
    }

    /** The English name of each language named in the text, once, in order. */
    public static List<String> namedIn(String text) {
        return Words.of(text).stream()
                .map(ENGLISH_NAMES::get)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** "English" or "French", the two languages RoleLens reads. Empty when the text is too short to tell. */
    public static Optional<String> writtenIn(String text) {
        List<String> words = Words.of(text);
        long english = words.stream().filter(ENGLISH_WORDS::contains).count();
        long french = words.stream().filter(FRENCH_WORDS::contains).count();
        if (english == french) {
            return Optional.empty();
        }
        return Optional.of(english > french ? "English" : "French");
    }

    private static Map<String, String> englishNames() {
        Map<String, String> names = new HashMap<>();
        for (String code : Locale.getISOLanguages()) {
            String english = Locale.of(code).getDisplayLanguage(Locale.ENGLISH);
            String french = Words.plain(Locale.of(code).getDisplayLanguage(Locale.FRENCH));
            // The last two are for "la langue anglaise" and "la langue italienne".
            for (String name : List.of(Words.plain(english), french, french + "e", french + "ne")) {
                names.putIfAbsent(name, english);
            }
        }
        return names;
    }
}
