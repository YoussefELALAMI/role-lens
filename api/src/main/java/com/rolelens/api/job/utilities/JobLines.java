package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Experience;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Which lines of a CV are about each of its jobs. A job starts where its title or its employer stands near
 * its first year. It ends before the next job, or before the next section, such as "Skills".
 * <p>
 * Every CV has its own layout, and the lines come from a PDF. A job that can't be told apart has no place
 * here: nothing can be concluded from what its lines don't say.
 */
public final class JobLines {

    /** How far its dates can be from its title: "Web developer", "Example Corp", "Lyon", "2021 – 2023". */
    private static final int HEADER_LINES = 3;

    /** What the titles of the other sections are about. */
    private static final Set<String> SECTIONS = Set.of(
            "skill", "skills", "competence", "competences", "project", "projects", "projet", "projets",
            "education", "formation", "formations", "diplome", "diplomes", "etudes", "studies", "scolarite", "cursus",
            "language", "languages", "langue", "langues", "certification", "certifications", "certificates",
            "interests", "interets", "interet", "hobbies", "loisirs", "publications", "awards", "references",
            "volunteering", "benevolat");

    /** The other words of these titles: "Technical skills", "Projets personnels", "Centres d'intérêt". */
    private static final Set<String> AROUND_SECTIONS = Set.of(
            "and", "et", "my", "mes", "key", "main", "core", "other", "autres", "side", "soft", "academic",
            "academique", "academiques", "personal", "personnel", "personnels", "professional", "professionnelles",
            "technical", "technique", "techniques", "informatiques", "linguistiques", "centre", "centres", "d");

    /** The first and the last line of a job, numbered from 1 as in {@link CvText#numbered()}. */
    public record Place(int first, int last) {
    }

    /** A place where a job could start: how many clues are there, and how far they are from the dates. */
    private record Header(int line, int clues, int distance) {

        private static final Comparator<Header> BEST_FIRST =
                Comparator.comparingInt(Header::clues).reversed().thenComparingInt(Header::distance);
    }

    private final Map<Experience, Place> places = new HashMap<>();

    private JobLines() {
    }

    /** @param jobs all the jobs of the CV: the start of one is the end of another */
    public static JobLines in(CvText cv, List<Experience> jobs) {
        Map<Experience, Integer> starts = new HashMap<>();
        jobs.forEach(job -> startOf(job, cv).ifPresent(line -> starts.put(job, line)));

        List<String> lines = cv.lines();
        List<Integer> ends = new ArrayList<>(starts.values());
        IntStream.range(0, lines.size()).filter(line -> isSection(lines.get(line))).forEach(ends::add);

        JobLines found = new JobLines();
        starts.forEach((job, start) -> {
            boolean isShared = starts.values().stream().filter(start::equals).count() > 1;
            // Without an end, the last job would take in the skills, and every one of them would be its own.
            ends.stream().filter(line -> line > start).min(Comparator.naturalOrder()).filter(end -> !isShared)
                    .ifPresent(end -> found.places.put(job, new Place(start + 1, end)));
        });
        return found;
    }

    /** Empty when the CV doesn't show clearly where this job starts and ends. */
    public Optional<Place> of(Experience job) {
        return Optional.ofNullable(places.get(job));
    }

    /**
     * A title can also stand in the summary, and a year at the end of the job before: the place with the
     * most clues wins, then the one where they are the closest. Empty when two places are as good.
     */
    private static Optional<Integer> startOf(Experience job, CvText cv) {
        List<Integer> titles = cv.linesWith(job.title());
        List<Integer> employers = job.employer() == null ? List.of() : cv.linesWith(job.employer());
        List<Integer> endDates = job.endDate() == null ? List.of() : linesWith(job.endDate(), cv);

        List<Header> headers = new ArrayList<>();
        for (int dates : linesWith(job.startDate(), cv)) {
            Optional<Integer> title = nearest(titles, dates);
            Optional<Integer> employer = nearest(employers, dates);
            Optional<Integer> name = title.or(() -> employer);
            if (name.isPresent()) {
                List<Integer> names = Stream.of(title, employer).flatMap(Optional::stream).toList();
                headers.add(new Header(Math.min(name.get(), dates),
                        names.size() + (endDates.contains(dates) ? 1 : 0),
                        names.stream().mapToInt(line -> Math.abs(line - dates)).sum()));
            }
        }
        headers.sort(Header.BEST_FIRST);
        boolean isClear = headers.size() == 1 || headers.size() > 1
                && Header.BEST_FIRST.compare(headers.get(0), headers.get(1)) != 0;
        return isClear ? Optional.of(headers.getFirst().line()) : Optional.empty();
    }

    /** "2024", or "06/24" for a CV that writes its years with two digits. */
    private static List<Integer> linesWith(CvDate date, CvText cv) {
        List<Integer> lines = new ArrayList<>(cv.linesWith(String.valueOf(date.year())));
        if (date.hasMonth()) {
            lines.addAll(cv.linesWith(String.format(Locale.ROOT, "%02d/%02d", date.month(), date.year() % 100)));
        }
        return lines;
    }

    private static Optional<Integer> nearest(List<Integer> lines, int to) {
        return lines.stream().filter(line -> Math.abs(line - to) <= HEADER_LINES)
                .min(Comparator.comparingInt(line -> Math.abs(line - to)));
    }

    private static boolean isSection(String line) {
        List<String> words = Words.of(line);
        return words.stream().anyMatch(SECTIONS::contains)
                && words.stream().allMatch(word -> SECTIONS.contains(word) || AROUND_SECTIONS.contains(word));
    }
}
