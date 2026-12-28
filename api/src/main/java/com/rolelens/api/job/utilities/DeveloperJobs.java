package com.rolelens.api.job.utilities;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Years as a developer, whatever the software: "5 ans en développement logiciel". Every job as a developer
 * counts then. The model compared them with the title of the ad instead: for a full-stack job, years in
 * mobile apps were only close.
 */
public final class DeveloperJobs {

    private static final Pattern DEVELOPER = Pattern.compile(
            "\\b(?:developers?|developpeu(?:r|se)s?|devs?|programmers?|programmeu(?:r|se)s?|software engineers?"
                    + "|(?:web|mobile|android|ios|full[ -]?stack|front[ -]?end|back[ -]?end) engineers?"
                    + "|ingenieure?s? (?:web|mobile|full[ -]?stack|front[ -]?end|back[ -]?end|logiciel(?:le)?s?)"
                    + "|ingenieure?s? (?:d['’]|en )?(?:etudes? (?:et|&) (?:de )?)?developpement)\\b");

    /** "Data developer", "Software engineer in test", "Business developer". */
    private static final Pattern ANOTHER_TRADE = Pattern.compile(
            "\\b(?:data|bi|devops|sre|cloud|systems?|infrastructures?|tests?|testing|qa|support)\\b");
    private static final Pattern SALES = Pattern.compile("\\b(?:business|sales|commercia(?:l|le|ux)|affaires)\\b");

    /** They say that the years are about development. */
    private static final Set<String> DEVELOPMENT = Set.of(
            "development", "developing", "developer", "developers", "programming", "coding", "software",
            "developpement", "developpeur", "developpeurs", "developpeuse", "programmation",
            "logiciel", "logiciels", "logicielle");

    /** They say nothing about the kind of job. With any other word, "web" or "Big Data", the ad says more. */
    private static final Set<String> NEUTRAL = Set.of(
            "a", "an", "the", "of", "in", "with", "to", "on", "for", "as", "at", "or", "and", "you", "your", "have",
            "de", "du", "des", "d", "en", "dans", "sur", "un", "une", "le", "la", "les", "l", "et", "ou", "au", "que",
            "tant", "vous", "tu", "avez", "disposez", "justifiez", "possedez", "disposant", "justifiant",
            "minimum", "min", "mini", "minimale", "least", "more", "than", "over", "about", "between", "moins", "plus",
            "environ", "partir", "entre", "year", "years", "yrs", "month", "months", "ans", "annee", "annees",
            "mois", "experience", "experiences", "experienced", "professional", "relevant", "significant", "solid",
            "strong", "proven", "prior", "previous", "required", "professionnelle", "professionnelles",
            "significative", "solide", "confirmee", "reussie", "pertinente", "requise", "requis", "exigee",
            "souhaitee", "job", "position", "role", "roles", "project", "projects", "environment", "environments",
            "poste", "postes", "fonction", "mission", "missions", "projet", "projets", "environnement",
            "environnements", "contexte", "agile", "agiles", "engineer", "engineers", "engineering", "ingenieur",
            "ingenieure", "ingenierie", "application", "applications", "applicatif", "applicatifs", "applicative",
            "informatique", "it", "excluding", "internship", "internships", "apprenticeship", "apprenticeships",
            "hors", "stage", "stages", "alternance", "alternances", "apprentissage");

    /** What the title of an ad adds to "Développeur Java", when the job is about the usual web applications. */
    private static final Set<String> IN_A_TITLE = Set.of(
            "h", "f", "m", "x", "w", "d", "e", "se", "euse", "senior", "junior", "confirme", "confirmee", "experimente", "experimentee",
            "lead", "tech", "cdi", "etudes", "full", "stack", "fullstack", "front", "back", "end", "frontend",
            "backend", "web", "boot");

    private DeveloperJobs() {
    }

    /**
     * Whether an ad asks for years as a developer and says no more: "3 ans en développement", or "3 ans
     * d'expérience" for a "Développeur Java". Not for a "Développeur embarqué", who works on something else.
     *
     * @param title the title of the ad, or null
     */
    public static boolean areAskedFor(String inAd, String title) {
        List<String> words = wordsOf(inAd);
        String plainTitle = title == null ? "" : Words.plain(title);
        if (!words.stream().allMatch(word -> NEUTRAL.contains(word) || DEVELOPMENT.contains(word))
                || SALES.matcher(plainTitle).find()) {
            return false;
        }
        return words.stream().anyMatch(DEVELOPMENT::contains)
                || isOne(plainTitle) && wordsOf(plainTitle).stream().allMatch(word -> NEUTRAL.contains(word)
                || DEVELOPMENT.contains(word) || IN_A_TITLE.contains(word) || TechnologyNames.isStackWord(word));
    }

    /** Whether the title of a job says that it is one: "Développeuse web", "Embedded Software Engineer". */
    public static boolean isOne(String title) {
        String plain = Words.plain(title);
        return DEVELOPER.matcher(plain).find() && !ANOTHER_TRADE.matcher(plain).find()
                && !SALES.matcher(plain).find();
    }

    private static List<String> wordsOf(String text) {
        return Words.of(text).stream().filter(word -> !Character.isDigit(word.charAt(0))).toList();
    }
}
