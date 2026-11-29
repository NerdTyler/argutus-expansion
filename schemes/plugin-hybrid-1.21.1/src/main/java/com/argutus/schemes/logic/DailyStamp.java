package com.argutus.schemes.logic;

import java.time.LocalTime;

/**
 * Audit fix 1.0.1 (MED-7) — daily-cycle watermark discipline, pure
 * logic so the rule is unit-tested. The house bug was stamping
 * lastDailyDate BEFORE running the cycle (and persisting it via
 * intermediate saves), so a partial or failed cycle was recorded
 * as done. The discipline here:
 *
 *   - a cycle is DUE when today differs from the stamped date and
 *     the reset time has been reached;
 *   - the stamp ADVANCES ONLY on a fully successful body —
 *     stampAfterSuccess returns the old stamp untouched when the
 *     body failed, so the day is retried on the next check instead
 *     of being silently skipped.
 */
public final class DailyStamp {

    private DailyStamp() {}

    /** True when the daily cycle should run now. */
    public static boolean due(String lastStampedDate, String today, LocalTime now, LocalTime reset) {
        if (today == null || now == null || reset == null) return false;
        if (today.equals(lastStampedDate)) return false;
        return !now.isBefore(reset);
    }

    /**
     * The stamp to persist after a cycle attempt: {@code today}
     * only when the body fully succeeded, otherwise the previous
     * stamp (the day is NOT marked done).
     */
    public static String stampAfterSuccess(String lastStampedDate, String today, boolean bodySucceeded) {
        return bodySucceeded ? today : lastStampedDate;
    }
}
