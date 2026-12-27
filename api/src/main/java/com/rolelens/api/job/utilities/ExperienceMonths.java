package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Total months of experience from the dated entries of a profile.
 * <ul>
 *     <li>Months are counted inclusively: 2021-01 to 2021-03 is 3 months.</li>
 *     <li>An ongoing role (null endDate) runs until the current month; so does an end date in the future.</li>
 *     <li>Overlapping roles are merged, so two parallel jobs are not counted twice.</li>
 *     <li>A role that starts after the current month counts for nothing.</li>
 *     <li>A date given as a year only is read conservatively, never claiming more than the CV
 *     proves: a start "2019" counts from December 2019, an end "2021" until January 2021.
 *     So "2019 – 2021" is 14 months, and a role within one year ("2021 – 2021") is 1 month.</li>
 * </ul>
 */
public final class ExperienceMonths {

    /** How a CV says that a job is still going on. */
    private static final List<String> STILL_THERE = List.of(
            "present", "now", "today", "current", "currently", "ongoing", "since", "to date",
            "aujourd'hui", "actuel", "actuelle", "actuellement", "depuis", "en cours", "à ce jour");

    private ExperienceMonths() {
    }

    private record Interval(YearMonth start, YearMonth end) {
    }

    /** What the dates of a CV allow. The two are the same when every date has its month. */
    public record Range(int atLeast, int atMost) {
    }

    public static int total(List<CvProfile.Experience> experience, YearMonth currentMonth) {
        return sum(experience.stream()
                .map(job -> toInterval(job.startDate(), job.endDate(), currentMonth))
                .toList());
    }

    /** Adds up the months, once each. A role without an interval counts for nothing. */
    private static int sum(List<Interval> roles) {
        List<Interval> intervals = new ArrayList<>(roles);
        intervals.removeIf(Objects::isNull);
        intervals.sort(Comparator.comparing(Interval::start));

        int months = 0;
        Interval block = null;
        for (Interval next : intervals) {
            if (block != null && !next.start().isAfter(block.end())) {
                // Overlaps the current block: extend it.
                if (next.end().isAfter(block.end())) {
                    block = new Interval(block.start(), next.end());
                }
                continue;
            }
            if (block != null) {
                months += inclusiveMonths(block);
            }
            block = next;
        }
        if (block != null) {
            months += inclusiveMonths(block);
        }
        return months;
    }

    /**
     * The months that a CV proves, for jobs that the model read in it. Empty as soon as one of their
     * years isn't in the CV, or when a job has no end and the CV never says "present": someone must not
     * be ruled out, or let through, on a date that the model made up.
     */
    public static Optional<Range> proven(List<CvProfile.Experience> experience, CvText cv, YearMonth currentMonth) {
        boolean saysStillThere = STILL_THERE.stream().anyMatch(cv::says);
        boolean allInCv = experience.stream().allMatch(job -> isInCv(job.startDate(), cv)
                && (job.endDate() == null ? saysStillThere : isInCv(job.endDate(), cv)));
        if (!allInCv) {
            return Optional.empty();
        }
        int atMost = sum(experience.stream()
                .map(job -> widestInterval(job.startDate(), job.endDate(), currentMonth))
                .toList());
        return Optional.of(new Range(total(experience, currentMonth), atMost));
    }

    /** "2024", or "06/24" for a CV that writes its years with two digits. */
    private static boolean isInCv(CvDate date, CvText cv) {
        return cv.says(String.valueOf(date.year()))
                || date.hasMonth() && cv.says(String.format(Locale.ROOT, "%02d/%02d", date.month(), date.year() % 100));
    }

    /** The months a role can cover at most: "2019 – 2021" from January 2019 to December 2021. */
    private static Interval widestInterval(CvDate startDate, CvDate endDate, YearMonth currentMonth) {
        if (startDate.earliestMonth().isAfter(currentMonth)) {
            return null;
        }
        return new Interval(startDate.earliestMonth(),
                endDate == null ? currentMonth : min(endDate.latestMonth(), currentMonth));
    }

    /** The months a role surely covers, or null when it covers none yet. */
    private static Interval toInterval(CvDate startDate, CvDate endDate, YearMonth currentMonth) {
        if (startDate == null || startDate.earliestMonth().isAfter(currentMonth)) {
            return null;
        }
        YearMonth start = min(startDate.latestMonth(), currentMonth);
        YearMonth end = endDate == null ? currentMonth : min(endDate.earliestMonth(), currentMonth);
        if (end.isBefore(start)) {
            // Only possible with year-only dates: the role surely lasted at least one month.
            end = start;
        }
        return new Interval(start, end);
    }

    private static YearMonth min(YearMonth a, YearMonth b) {
        return a.isBefore(b) ? a : b;
    }

    private static int inclusiveMonths(Interval interval) {
        return (int) ChronoUnit.MONTHS.between(interval.start(), interval.end()) + 1;
    }
}
