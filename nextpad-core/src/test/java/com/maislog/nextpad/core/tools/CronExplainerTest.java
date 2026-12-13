package com.maislog.nextpad.core.tools;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CronExplainerTest {

    // Thursday 2026-01-01 10:07:30 UTC
    private final CronExplainer explainer =
            new CronExplainer(Clock.fixed(Instant.parse("2026-01-01T10:07:30Z"), ZoneId.of("UTC")));

    private String explain(String line) {
        return explainer.explain(line);
    }

    private static void assertContains(String report, String expected) {
        assertTrue(report.contains(expected), () -> "Expected <" + expected + "> in:\n" + report);
    }

    @Test
    void everyMinute() {
        String r = explain("* * * * *");
        assertContains(r, "\"At every minute.\"");
        assertContains(r, "2026-01-01 10:08:00  Thu");
        assertContains(r, "2026-01-01 10:17:00  Thu");
    }

    @Test
    void fixedTimeOnWeekdays() {
        String r = explain("30 9 * * 1-5");
        assertContains(r, "\"At 09:30 on Monday through Friday.\"");
        assertContains(r, "2026-01-02 09:30:00  Fri");
        assertContains(r, "2026-01-05 09:30:00  Mon"); // skips the weekend
    }

    @Test
    void stepsAndRanges() {
        String r = explain("*/15 9-17 * * MON-FRI");
        assertContains(r, "\"At every 15th minute past every hour from 9 through 17 on Monday through Friday.\"");
        assertContains(r, "2026-01-01 10:15:00  Thu");
    }

    @Test
    void severalTimesAndMonths() {
        assertContains(explain("0 9,17 * * *"), "\"At 09:00 and 17:00.\"");
        assertContains(explain("0 0 1 JAN,JUL *"), "\"At 00:00 on day-of-month 1 in January and July.\"");
        assertContains(explain("5 * * * *"), "\"At minute 5.\"");
    }

    @Test
    void dayOfMonthOrDayOfWeek() {
        String r = explain("0 12 13 * FRI");
        assertContains(r, "on day-of-month 13 or on Friday");
        assertContains(r, "EITHER matches");
        assertContains(r, "2026-01-02 12:00:00  Fri");
        assertContains(r, "2026-01-13 12:00:00  Tue");
    }

    @Test
    void crontabLineWithCommand() {
        String r = explain("0 2 * * 0 /usr/local/bin/backup.sh --full");
        assertContains(r, "Command:         /usr/local/bin/backup.sh --full");
        assertContains(r, "\"At 02:00 on Sunday.\"");
        assertContains(r, "2026-01-04 02:00:00  Sun");
    }

    @Test
    void sundayAsSeven() {
        assertContains(explain("0 2 * * 7"), "2026-01-04 02:00:00  Sun");
    }

    @Test
    void macros() {
        assertContains(explain("@daily /bin/job"), "Cron expression: 0 0 * * * (@daily)");
        assertContains(explain("@reboot /bin/job"), "At system startup");
    }

    @Test
    void springStyleWithSeconds() {
        String r = explain("0 0 12 * * ?");
        assertContains(r, "\"At 12:00.\"");
        assertContains(r, "2026-01-01 12:00:00  Thu");
        assertContains(explain("*/10 * * * * *"), "\"At every 10th second past every minute.\"");
    }

    @Test
    void leapDayIsFound() {
        assertContains(explain("0 0 29 2 *"), "2028-02-29 00:00:00  Tue");
    }

    @Test
    void impossibleDate() {
        assertContains(explain("0 0 30 2 *"), "Never");
    }

    @Test
    void rejectsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> explain("# a comment"));
        assertThrows(IllegalArgumentException.class, () -> explain("* * *"));
        assertThrows(IllegalArgumentException.class, () -> explain("61 * * * *"));
        assertThrows(IllegalArgumentException.class, () -> explain("5-1 * * * *"));
        assertThrows(IllegalArgumentException.class, () -> explain("0 0 L * *"));
        assertThrows(IllegalArgumentException.class, () -> explain("@sometimes"));
    }
}
