package com.rolelens.api.job.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.time.Month;
import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A date as precise as the CV states it: a year and a month ("2021-03"), or a year only ("2021").
 * Nothing is made up: a CV that says "2020 – 2022" stays "2020" and "2022".
 * <p>
 * When a month is needed (date order, experience months), callers choose which month of the year
 * stands for it with {@link #earliestMonth()} or {@link #latestMonth()}.
 */
public record CvDate(int year, Integer month) {

    private static final Pattern FORMAT = Pattern.compile("(\\d{4})(?:-(\\d{2}))?");

    public CvDate {
        if (year < 1900 || year > 2100) {
            throw new IllegalArgumentException("year out of range: " + year);
        }
        if (month != null && (month < 1 || month > 12)) {
            throw new IllegalArgumentException("month out of range: " + month);
        }
    }

    public static CvDate of(int year) {
        return new CvDate(year, null);
    }

    public static CvDate of(int year, int month) {
        return new CvDate(year, month);
    }

    /** Reads "YYYY" or "YYYY-MM"; anything else is rejected, so the model gets a retry. */
    @JsonCreator
    public static CvDate parse(String text) {
        Matcher m = FORMAT.matcher(text == null ? "" : text.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException("a date must be YYYY or YYYY-MM");
        }
        int year = Integer.parseInt(m.group(1));
        return m.group(2) == null ? of(year) : of(year, Integer.parseInt(m.group(2)));
    }

    public boolean hasMonth() {
        return month != null;
    }

    /** The first month this date can mean: itself, or January for a year only. */
    public YearMonth earliestMonth() {
        return YearMonth.of(year, hasMonth() ? month : Month.JANUARY.getValue());
    }

    /** The last month this date can mean: itself, or December for a year only. */
    public YearMonth latestMonth() {
        return YearMonth.of(year, hasMonth() ? month : Month.DECEMBER.getValue());
    }

    @JsonValue
    @Override
    public String toString() {
        return hasMonth() ? String.format("%04d-%02d", year, month) : String.format("%04d", year);
    }
}
