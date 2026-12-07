package com.rolelens.api.job.utilities;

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
            if (e.startDate() == null || e.startDate().isAfter(currentMonth)) {
                continue;
            }
            YearMonth end = e.endDate() == null || e.endDate().isAfter(currentMonth)
                    ? currentMonth
                    : e.endDate();
            if (end.isBefore(e.startDate())) {
                continue;
            }
            intervals.add(new Interval(e.startDate(), end));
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

    private static int inclusiveMonths(Interval interval) {
        return (int) ChronoUnit.MONTHS.between(interval.start(), interval.end()) + 1;
    }
}
