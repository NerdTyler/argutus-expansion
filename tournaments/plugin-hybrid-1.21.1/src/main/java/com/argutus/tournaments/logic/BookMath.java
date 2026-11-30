package com.argutus.tournaments.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The book (ArgutusTournaments SPEC §T9). Pure logic. PARI-MUTUEL
 * pools only: winners split the pool pro rata to stake; a pool can
 * never pay out money it did not take in. The house cut (default
 * 10%) is taken from each settled pool — BURNED on the system book,
 * KEPT by a licensed company book (ruling R30: both books exist;
 * the pool math binds both identically). Cancellation refunds every
 * stake whole. No odds-making, no house risk, no credit.
 */
public final class BookMath {
    private BookMath() {}

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** One settled pool: what was burned/kept, and each winning bettor's payout. */
    public record Settlement(double poolTotal, double houseCut, double paidOut,
                             Map<String, Double> payouts) {}

    /**
     * Settle a pool on a winning target. stakes: bettorKey -> total
     * stake on ANY target; winningStakes: bettorKey -> stake on the
     * winning target. Payouts are pro rata over the post-cut pool;
     * rounding remainder goes to the largest winning stake so that
     * paidOut + houseCut == poolTotal exactly (§T16: no path creates
     * money). If nobody backed the winner, the whole post-cut pool
     * is refunded pro rata to ALL bettors (a pool pays its bettors,
     * never the plugin) — payouts then equal refunds and houseCut
     * still applies only if config says so: here, no winner = no
     * cut, full refund (the honest book rule).
     */
    public static Settlement settle(Map<String, Double> allStakes, Map<String, Double> winningStakes,
                                    double houseCutFraction) {
        double pool = 0;
        for (double v : allStakes.values()) pool += Math.max(0, v);
        pool = round2(pool);
        double winTotal = 0;
        for (double v : winningStakes.values()) winTotal += Math.max(0, v);
        Map<String, Double> payouts = new LinkedHashMap<>();
        if (pool <= 0) return new Settlement(0, 0, 0, payouts);
        if (winTotal <= 0) {
            // No winning stakes: refund everyone whole, no cut taken.
            for (var e : allStakes.entrySet()) payouts.put(e.getKey(), round2(Math.max(0, e.getValue())));
            double paid = 0; for (double v : payouts.values()) paid += v;
            return new Settlement(pool, 0, round2(paid), payouts);
        }
        double cut = round2(pool * Math.max(0, Math.min(1, houseCutFraction)));
        double distributable = round2(pool - cut);
        String largestKey = null; double largest = -1;
        double assigned = 0;
        for (var e : winningStakes.entrySet()) {
            double stake = Math.max(0, e.getValue());
            if (stake <= 0) continue;
            double pay = round2(distributable * stake / winTotal);
            payouts.put(e.getKey(), pay);
            assigned += pay;
            if (stake > largest) { largest = stake; largestKey = e.getKey(); }
        }
        double remainder = round2(distributable - assigned);
        if (largestKey != null && remainder != 0) payouts.merge(largestKey, remainder, Double::sum);
        double paid = 0; for (double v : payouts.values()) paid += v;
        return new Settlement(pool, cut, round2(paid), payouts);
    }

    /**
     * A bout carries a bettable two-fighter pool only while it is
     * PENDING and names TWO fighters (1.0.6, full-audit FA-T3). The
     * grand-melee card is a single FIELD bout — bKey blank — whose
     * eliminations never pass through bout settlement: its stakes
     * ride the OUTRIGHT pool only, and a "bout pool" stake there
     * could never be paid, only refunded on cancellation. One rule
     * for every surface that offers or accepts a bout stake: the
     * GUI Book's filter, the text completer's bout ids, and the
     * manager's execution gate in placeBet.
     */
    public static boolean boutPoolBettable(String state, String bKey) {
        return "PENDING".equals(state) && bKey != null && !bKey.isBlank();
    }

    /** A citizen's stake is capped (citizen money loop, §T9): the stake that may actually be taken. */
    public static double citizenStakeAllowed(double requested, double citizenBetCap) {
        return round2(Math.max(0, Math.min(requested, Math.max(0, citizenBetCap))));
    }

    /** Cancellation (§T9): stakes refund whole — the refund map is the stake map, untouched. */
    public static Map<String, Double> refundAll(Map<String, Double> stakes) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (var e : stakes.entrySet()) out.put(e.getKey(), round2(Math.max(0, e.getValue())));
        return out;
    }
}
