package com.argutus.tournaments.logic;

/**
 * Purse math (ArgutusTournaments SPEC §T7). Pure logic. Transfers,
 * never faucets: the purse is exactly host seed + entry fees +
 * artifact premium, and the split sums to the purse EXACTLY —
 * rounding remainder goes to the winner. A cancelled tournament
 * refunds every escrowed coin to its source (§T16 invariant).
 *
 * Champion winnings split BOTH ways (ruling R29): the champion's
 * personal share (design default 0.25) goes to the champion's own
 * purse; the remainder pays their faction.
 */
public final class PurseMath {
    private PurseMath() {}

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** The purse (§T7): seed + fees + artifact premium. Nothing else ever enters it. */
    public static double purseTotal(double seed, double entryFees, double artifactPremium) {
        return round2(Math.max(0, seed) + Math.max(0, entryFees) + Math.max(0, artifactPremium));
    }

    /**
     * Placement split (§T7 design defaults [0.60, 0.25, 0.15]):
     * returns [winner, runnerUp, semifinalistsCombined]. The three
     * parts sum to the purse exactly; the rounding remainder lands
     * on the winner. With fewer placements than the split names
     * (e.g. no semifinalists), the unpaid shares fold into the
     * winner so no coin is stranded.
     */
    public static double[] split(double purse, double[] splitFractions, boolean hasRunnerUp, int semifinalistCount) {
        double w = splitFractions.length > 0 ? splitFractions[0] : 0.60;
        double r = splitFractions.length > 1 ? splitFractions[1] : 0.25;
        double s = splitFractions.length > 2 ? splitFractions[2] : 0.15;
        if (!hasRunnerUp) { w += r; r = 0; }
        if (semifinalistCount <= 0) { w += s; s = 0; }
        double runner = round2(purse * r);
        double semis = round2(purse * s);
        double winner = round2(purse - runner - semis); // remainder to the winner — exact sum
        return new double[]{winner, runner, semis};
    }

    /** Each semifinalist's equal share of the combined semifinalist slice. */
    public static double semifinalistEach(double semifinalistsCombined, int semifinalistCount) {
        if (semifinalistCount <= 0) return 0;
        return round2(semifinalistsCombined / semifinalistCount);
    }

    /**
     * R29 champion split: [personal, faction]. Personal = winnings x
     * champion-personal-share (design default 0.25); the faction
     * takes the exact remainder so the pair sums to the winnings.
     */
    public static double[] championSplit(double winnings, double personalShare) {
        double share = Math.max(0, Math.min(1, personalShare));
        double personal = round2(winnings * share);
        return new double[]{personal, round2(winnings - personal)};
    }

    /** Grand Melee (§T7): top 3 placements take the same 60/25/15 shape via split(). */
    public static double[] grandMeleeSplit(double purse, double[] splitFractions, int placedCount) {
        return split(purse, splitFractions, placedCount >= 2, placedCount >= 3 ? 1 : 0);
    }

    /** Cancellation (§T7): every escrowed coin returns to its source — seed to host, each fee to its entrant. */
    public static boolean cancellationRefundsAll(double seed, double[] fees,
                                                 double seedRefunded, double[] feesRefunded) {
        if (Math.abs(seed - seedRefunded) > 0.001) return false;
        if (fees.length != feesRefunded.length) return false;
        for (int i = 0; i < fees.length; i++) if (Math.abs(fees[i] - feesRefunded[i]) > 0.001) return false;
        return true;
    }
}
