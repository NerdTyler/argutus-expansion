package com.argutus.artifacts.logic;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** MED-14 (1.0.1): today() follows the Detroit 04:00 service day, not UTC. */
class DayBoundaryTest {
    private static final ZoneId DETROIT = ZoneId.of("America/Detroit");
    private static final LocalTime RESET = LocalTime.of(4, 0);

    private static long epochDay(int y, int mo, int d, int h, int mi) {
        return DayBoundary.epochDay(ZonedDateTime.of(y, mo, d, h, mi, 0, 0, DETROIT), RESET);
    }

    @Test void eveningDetroitIsNotNextUtcDay() {
        // 19:30 Detroit in winter = 00:30 UTC next day; the old UTC math rolled here.
        assertEquals(java.time.LocalDate.of(2026, 11, 28).toEpochDay(), epochDay(2026, 11, 28, 19, 30));
        assertEquals(java.time.LocalDate.of(2026, 7, 4).toEpochDay(), epochDay(2026, 7, 4, 20, 30)); // summer 20:30 EDT = 00:30 UTC
    }

    @Test void beforeResetBelongsToPreviousServiceDay() {
        assertEquals(java.time.LocalDate.of(2026, 11, 27).toEpochDay(), epochDay(2026, 11, 28, 2, 0));
        assertEquals(java.time.LocalDate.of(2026, 11, 27).toEpochDay(), epochDay(2026, 11, 28, 3, 59));
    }

    @Test void atAndAfterResetIsTheNewServiceDay() {
        assertEquals(java.time.LocalDate.of(2026, 11, 28).toEpochDay(), epochDay(2026, 11, 28, 4, 0));
        assertEquals(java.time.LocalDate.of(2026, 11, 28).toEpochDay(), epochDay(2026, 11, 28, 23, 59));
    }

    @Test void consecutiveServiceDaysDifferByOne() {
        assertEquals(epochDay(2026, 11, 28, 4, 0) + 1, epochDay(2026, 11, 29, 4, 0));
    }
}
