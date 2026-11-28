package com.argutus.tournaments.logic;

import com.argutus.tournaments.model.TournamentRec;

/**
 * Settlement idempotency gate (ArgutusTournaments 1.0.1 — audit
 * CRIT-2). Pure logic over the persisted record.
 *
 * The bug: completeFormat recomputed the purse (seed + fees +
 * artifact premium) from config/state on EVERY call and paid it in
 * full — a second /tournament admin settle minted a fresh
 * seed+premium per completed format and paid the same winners
 * again (fees/stakes were state-guarded; the seed+premium faucet
 * was not).
 *
 * The gate: a format's purse is computed ONCE from the actual
 * escrow, recorded on the tournament record, and the format is
 * marked settled at the same moment. The manager persists the
 * record BEFORE moving any money, so once the marker is saved, no
 * repeat call — admin command, bout re-resolution, or a reload
 * after a crash mid-payout — can ever pay that format twice.
 */
public final class SettlementMath {
    private SettlementMath() {}

    /** True when this format's purse has already been paid (marker on the persisted record). */
    public static boolean alreadySettled(TournamentRec t, String format) {
        return t.settledFormats.contains(format);
    }

    /**
     * Begins settlement of a format: records the purse computed from
     * the actual escrow and sets the settled marker. Returns the
     * recorded purse, or -1 when the format was already settled (the
     * caller must pay NOTHING). The caller MUST persist the record
     * before moving any money.
     */
    public static double beginSettlement(TournamentRec t, String format, double computedPurse) {
        if (t.settledFormats.contains(format)) return -1;
        double purse = t.formatPurses.getOrDefault(format, computedPurse);
        t.formatPurses.put(format, purse);
        t.settledFormats.add(format);
        return purse;
    }

    /** The purse recorded at first settlement (never recomputed), or the fallback when none was recorded. */
    public static double recordedPurse(TournamentRec t, String format, double fallback) {
        return t.formatPurses.getOrDefault(format, fallback);
    }
}
