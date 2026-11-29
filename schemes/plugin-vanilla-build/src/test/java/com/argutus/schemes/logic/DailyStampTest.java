package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import java.time.LocalTime;

/**
 * MED-7 (1.0.1): the daily-cycle watermark advances ONLY after the
 * cycle body fully succeeds — a failed body leaves the day un-done
 * so the next check retries it.
 */
class DailyStampTest {

    private static final LocalTime RESET = LocalTime.of(4, 0);

    @Test void dueAfterResetWhenUnstamped() {
        assertTrue(DailyStamp.due("", "2026-11-28", LocalTime.of(4, 0), RESET));
        assertTrue(DailyStamp.due("2026-11-27", "2026-11-28", LocalTime.of(9, 30), RESET));
    }

    @Test void notDueBeforeReset() {
        assertFalse(DailyStamp.due("2026-11-27", "2026-11-28", LocalTime.of(3, 59), RESET));
    }

    @Test void notDueWhenAlreadyStampedToday() {
        assertFalse(DailyStamp.due("2026-11-28", "2026-11-28", LocalTime.of(12, 0), RESET));
    }

    @Test void stampAdvancesOnlyOnSuccess() {
        assertEquals("2026-11-28", DailyStamp.stampAfterSuccess("2026-11-27", "2026-11-28", true));
        assertEquals("2026-11-27", DailyStamp.stampAfterSuccess("2026-11-27", "2026-11-28", false),
                "a failed cycle body must NOT mark the day done");
    }

    @Test void failedDayBecomesDueAgain() {
        String stamp = DailyStamp.stampAfterSuccess("2026-11-27", "2026-11-28", false);
        assertTrue(DailyStamp.due(stamp, "2026-11-28", LocalTime.of(4, 1), RESET),
                "after a failed body the same day is due again on the next check");
    }
}
