package com.argutus.artifacts.logic;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Audit sweep 1.0.1 (MED-14) — the ONE day boundary for this plugin.
 *
 * Before 1.0.1, ArtifactsManager.today() was the UTC epoch day
 * (currentTimeMillis / 86_400_000) while the daily cycle fires at
 * 04:00 America/Detroit — so fabrication, expiry and every other
 * day-counted fact rolled at 19:00/20:00 Detroit instead of at the
 * 04:00 reset. The service date below is the calendar date in the
 * configured zone, shifted back one day when the local time is
 * before the daily reset: the day that the 04:00 cycle most recently
 * opened (or is about to open). Its epoch-day is what today()
 * returns everywhere in this plugin, so day math and the scheduler
 * can never skew again.
 */
public final class DayBoundary {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("America/Detroit");
    public static final LocalTime DEFAULT_RESET = LocalTime.of(4, 0);

    private DayBoundary() {}

    /** The service date for an instant: local date, minus one day before the reset time. */
    public static LocalDate serviceDate(ZonedDateTime now, LocalTime reset) {
        LocalDate d = now.toLocalDate();
        if (reset != null && now.toLocalTime().isBefore(reset)) d = d.minusDays(1);
        return d;
    }

    /** Epoch-day of the service date — the drop-in replacement for the old UTC today(). */
    public static long epochDay(ZonedDateTime now, LocalTime reset) {
        return serviceDate(now, reset).toEpochDay();
    }

    /** Epoch-day of the service date at the current instant in the given zone. */
    public static long epochDayNow(ZoneId zone, LocalTime reset) {
        return epochDay(ZonedDateTime.now(zone), reset);
    }
}
