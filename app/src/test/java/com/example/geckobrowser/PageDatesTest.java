package com.example.geckobrowser;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt.Type;

public class PageDatesTest {
    private static void same(int type, String... values) {
        for (String value : values) {
            assertEquals(value, PageDates.format(type, PageDates.parse(type, value)));
        }
    }

    @Test
    public void readsWhatItWrites() {
        same(Type.DATE, "2027-01-31", "2028-02-29", "1999-12-31");
        same(Type.MONTH, "2027-02", "2027-12");
        same(Type.TIME, "00:00", "18:05");
        same(Type.DATETIME_LOCAL, "2027-01-31T18:30");
        // 2026 has 53 weeks; 1 January 2027 is still in the last one.
        same(Type.WEEK, "2026-W53", "2027-W01", "2027-W52", "2020-W53", "2021-W01");
    }

    @Test
    public void weekBelongsToTheYearOfItsThursday() {
        assertEquals("2026-W53", PageDates.format(Type.WEEK,
                PageDates.parse(Type.DATE, "2027-01-01")));
        assertEquals("2025-W01", PageDates.format(Type.WEEK,
                PageDates.parse(Type.DATE, "2024-12-30")));
    }

    @Test
    public void emptyValueStartsToday() {
        assertEquals(PageDates.format(Type.DATE, new java.util.GregorianCalendar()),
                PageDates.format(Type.DATE, PageDates.parse(Type.DATE, "")));
    }
}
