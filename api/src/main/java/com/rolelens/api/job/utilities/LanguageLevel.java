package com.rolelens.api.job.utilities;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/** The European scale of language levels, with the words that ads and CVs use instead, without accents. */
public enum LanguageLevel {

    A1("a1|beginner|debutant"),
    A2("a2|basic|elementary|school level|scolaire|notions"),
    B1("b1|(?<!upper )intermediate|intermediaire|conversational|limited working"),
    B2("b2|upper intermediate|good|bon|bonne|business|operationnel|(?<!full )professional|professionnel"
            + "|(?<!full |limited )working"),
    C1("c1|advanced|avance|fluent|fluency|courant|couramment|excellent|full professional|full working"),
    C2("c2|bilingual|bilingue|native|natif|mother tongue|maternelle");

    private final Pattern words;

    LanguageLevel(String words) {
        this.words = Pattern.compile("\\b(?:" + words + ")\\b");
    }

    /**
     * The level that a text gives, or the lowest one when it gives several: "B2/C1" asks for B2. Empty
     * when it gives none, such as "technical English".
     */
    public static Optional<LanguageLevel> in(String text) {
        String plain = Words.plain(text);
        return Arrays.stream(values()).filter(level -> level.words.matcher(plain).find()).findFirst();
    }
}
