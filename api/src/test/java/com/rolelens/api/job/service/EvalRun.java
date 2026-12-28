package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.MatchResult.Knockout;
import com.rolelens.api.job.dto.MatchResult.MatchedRequirement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * All the ads of one run of the eval.
 *
 * @param notJudged how many ads were left out, because the person hasn't judged them yet
 */
record EvalRun(List<EvalResult> results, int notJudged) {

    private static final String ROW = "%-26s %-8s %-9s %5s  %-10s %-10s %s";

    /** For the terminal: a line for each ad, then the totals. Without accents: not every terminal shows them. */
    String summary() {
        List<String> lines = new ArrayList<>();
        lines.add(ROW.formatted("Ad", "You", "RoleLens", "Score", "Your gaps", "Other gaps", "").stripTrailing());
        results.stream().map(EvalRun::row).forEach(lines::add);
        lines.add("");
        lines.add("Same verdict: " + sameVerdicts(results));
        lines.add("  ads used to write the prompts: " + sameVerdicts(seen(true)));
        lines.add("  new ads: " + sameVerdicts(seen(false)));
        lines.add("Your gaps, found by RoleLens: " + withGaps().mapToInt(result -> result.gapsFound().size()).sum()
                + " of " + withGaps().mapToInt(result -> result.offer().missing().size()).sum());
        lines.add("Other gaps, that you didn't list: "
                + withGaps().mapToInt(result -> result.otherGaps().size()).sum());
        if (!failed().isEmpty()) {
            lines.add("Could not be compared: " + failed().size());
        }
        if (notJudged > 0) {
            lines.add("Not judged yet, so left out: " + notJudged);
        }
        return String.join("\n", lines) + "\n";
    }

    /** To read each difference: everything the reports say, the ads with another verdict first. */
    String details(String title) {
        List<String> lines = new ArrayList<>(List.of("# " + title, "", "```text", summary() + "```"));
        results.stream()
                .sorted(Comparator.comparing(EvalResult::hasSameVerdict))
                .map(EvalRun::details)
                .forEach(lines::addAll);
        return String.join("\n", lines) + "\n";
    }

    List<EvalResult> failed() {
        return results.stream().filter(result -> !result.isCompared()).toList();
    }

    private List<EvalResult> seen(boolean seen) {
        return results.stream().filter(result -> result.offer().seen() == seen).toList();
    }

    private Stream<EvalResult> withGaps() {
        return results.stream().filter(result -> result.isCompared() && result.offer().missing() != null);
    }

    private static String sameVerdicts(List<EvalResult> results) {
        long compared = results.stream().filter(EvalResult::isCompared).count();
        return compared == 0 ? "none"
                : results.stream().filter(EvalResult::hasSameVerdict).count() + " of " + compared;
    }

    private static String row(EvalResult result) {
        EvalOffer offer = result.offer();
        if (!result.isCompared()) {
            return "%-26s %-8s could not be compared: %s".formatted(offer.id(), name(offer.verdict()), result.error());
        }
        boolean listed = offer.missing() != null;
        return ROW.formatted(offer.id(), name(offer.verdict()), name(Verdict.of(result.report())), score(result),
                listed ? result.gapsFound().size() + " of " + offer.missing().size() : "not listed",
                listed ? result.otherGaps().size() : "",
                result.hasSameVerdict() ? "" : "<- another verdict").stripTrailing();
    }

    private static List<String> details(EvalResult result) {
        EvalOffer offer = result.offer();
        List<String> lines = new ArrayList<>(List.of("", "## " + offer.name(), ""));
        if (!result.isCompared()) {
            lines.add("Could not be compared: " + result.error());
            return lines;
        }
        lines.add("You: **" + name(offer.verdict()) + "**. RoleLens: **" + name(Verdict.of(result.report()))
                + "**, with a score of " + score(result) + ".");
        if (offer.missing() != null) {
            lines.addAll(list("Your gaps, and what the report says about them", offer.missing().stream()
                    .map(gap -> gap + ": " + result.statusOf(gap).map(EvalRun::name).orElse("not one of its must-haves"))));
            lines.addAll(list("Other gaps, that you didn't list", result.otherGaps().stream()
                    .map(MatchedRequirement::text)));
        }
        lines.addAll(list("The whole report. R is a must-have, N is a plus", Stream.concat(
                result.report().requirements().stream().map(EvalRun::line),
                result.report().knockouts().stream().map(EvalRun::line))));
        return lines;
    }

    private static List<String> list(String title, Stream<String> items) {
        List<String> lines = items.map(item -> "- " + item).toList();
        return lines.isEmpty() ? List.of("", title + ": none.")
                : Stream.concat(Stream.of("", title + ":", ""), lines.stream()).toList();
    }

    private static String line(MatchedRequirement requirement) {
        return requirement.id() + " **" + name(requirement.status()) + "** " + requirement.text() + ": "
                + requirement.reason()
                + (requirement.cvQuote() == null ? "" : " CV: \"" + requirement.cvQuote() + "\"");
    }

    private static String line(Knockout knockout) {
        String met = knockout.ok() == null ? "to check" : knockout.ok() ? "met" : "not met";
        return "Hard condition, " + name(knockout.rule()) + " **" + met + "**: " + knockout.note();
    }

    private static String score(EvalResult result) {
        Integer score = result.report().fitScore();
        return score == null ? "none" : score.toString();
    }

    /** "to check" for TO_CHECK. */
    private static String name(Enum<?> constant) {
        return constant == null ? "none" : constant.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
