package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

    private ExperienceMonths() {
    }

    private record Interval(YearMonth start, YearMonth end) {
    }

    public static int total(List<CvProfile.Experience> experience, YearMonth currentMonth) {
        List<Interval> intervals = new ArrayList<>();
        for (CvProfile.Experience e : experience) {
            Interval interval = toInterval(e.startDate(), e.endDate(), currentMonth);
            if (interval != null) {
                intervals.add(interval);
            }
        }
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
