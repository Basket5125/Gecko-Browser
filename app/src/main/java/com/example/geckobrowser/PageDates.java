package com.example.geckobrowser;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt.Type;

/** Dates as pages write them: 2027-01-31, 2027-01, 2027-W04, 18:30, 2027-01-31T18:30. */
final class PageDates {
    private static final Pattern WEEK = Pattern.compile("(\\d{4,})-W(\\d\\d)");
    private static final Pattern DATE = Pattern.compile("(\\d{4,})-(\\d\\d)(?:-(\\d\\d))?.*");
    private static final Pattern TIME = Pattern.compile("(?:.*T)?(\\d\\d):(\\d\\d).*");

    private PageDates() {
    }

    /** The value of the field; what it does not say is taken from the present moment. */
    static Calendar parse(int type, String value) {
        GregorianCalendar when = new GregorianCalendar();
        // Weeks as in the standard (ISO 8601): from Monday, the first has at least four days.
        when.setFirstDayOfWeek(Calendar.MONDAY);
        when.setMinimalDaysInFirstWeek(4);
        String text = value == null ? "" : value;
        Matcher week = WEEK.matcher(text);
        Matcher date = DATE.matcher(text);
        Matcher time = TIME.matcher(text);
        if (type == Type.WEEK) {
            if (week.matches()) {
                when.clear();
                // 4 January is always in the first week.
                when.set(Integer.parseInt(week.group(1)), Calendar.JANUARY, 4);
                when.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
                when.add(Calendar.DAY_OF_MONTH, 7 * (Integer.parseInt(week.group(2)) - 1));
            }
            return when;
        }
        if (type != Type.TIME && date.matches()) {
            when.set(Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)) - 1,
                    date.group(3) == null ? 1 : Integer.parseInt(date.group(3)));
        }
        if ((type == Type.TIME || type == Type.DATETIME_LOCAL) && time.matches()) {
            when.set(Calendar.HOUR_OF_DAY, Integer.parseInt(time.group(1)));
            when.set(Calendar.MINUTE, Integer.parseInt(time.group(2)));
        }
        return when;
    }

    static String format(int type, Calendar when) {
        String month = String.format(Locale.ROOT, "%04d-%02d", when.get(Calendar.YEAR),
                when.get(Calendar.MONTH) + 1);
        String day = String.format(Locale.ROOT, "%s-%02d", month,
                when.get(Calendar.DAY_OF_MONTH));
        String time = String.format(Locale.ROOT, "%02d:%02d", when.get(Calendar.HOUR_OF_DAY),
                when.get(Calendar.MINUTE));
        switch (type) {
            case Type.MONTH:
                return month;
            case Type.TIME:
                return time;
            case Type.DATETIME_LOCAL:
                return day + "T" + time;
            case Type.WEEK:
                // The year of a week is the year of its Thursday.
                Calendar thursday = (Calendar) when.clone();
                thursday.add(Calendar.DAY_OF_MONTH,
                        3 - (when.get(Calendar.DAY_OF_WEEK) + 5) % 7);
                return String.format(Locale.ROOT, "%04d-W%02d", thursday.get(Calendar.YEAR),
                        (thursday.get(Calendar.DAY_OF_YEAR) + 6) / 7);
            default:
                return day;
        }
    }
}
