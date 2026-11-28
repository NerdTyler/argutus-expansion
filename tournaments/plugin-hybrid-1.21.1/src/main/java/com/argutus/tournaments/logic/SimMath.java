package com.argutus.tournaments.logic;

import java.util.Random;

/**
 * Simulated NPC bout resolution (ArgutusTournaments SPEC §T5,
 * npc-bouts: REAL_THEN_SIM). Pure logic. When a champion bout must
 * resolve with the grounds unloaded, it resolves by COMBAT RATING —
 * the citizen's place on the military rank ladder (ladder step +
 * promotion score + kit tier) — with bounded variance: NO result a
 * rating gap of sim-rating-gap-floor steps (design default 3) can
 * lose. The Annals mark simmed bouts as such: a simmed bout is a
 * result, not a spectacle, and the record says so.
 *
 * Citizens never fight deathmatch (EntryMath invariant), so the
 * sim has no lethal path for them at all.
 */
public final class SimMath {
    private SimMath() {}

    /** The eight-step military rank ladder (Factions Military Addendum): Recruit..General = steps 0..7. */
    public static final String[] LADDER = {
            "Recruit", "Private", "Corporal", "Sergeant", "Lieutenant", "Captain", "Commander", "General"};

    /** Ladder step for a rank name (case-insensitive); unknown/unenlisted = Recruit (0). */
    public static int ladderStep(String rankName) {
        if (rankName == null) return 0;
        for (int i = 0; i < LADDER.length; i++) if (LADDER[i].equalsIgnoreCase(rankName.trim())) return i;
        return 0;
    }

    /**
     * Combat rating (§T4/§T5): ladder step dominates; promotion score
     * (service, battles present, commendations — the inputs the
     * citizen already carries) and kit tier break the steps apart.
     * Scale: step x 100 + promotionScore (clamped 0..99) + kitTier x 5.
     */
    public static int combatRating(int ladderStep, double promotionScore, int kitTier) {
        int step = Math.max(0, Math.min(LADDER.length - 1, ladderStep));
        int promo = (int) Math.max(0, Math.min(99, promotionScore));
        return step * 100 + promo + Math.max(0, kitTier) * 5;
    }

    /** Rating gap expressed in ladder steps (100 rating = 1 step). */
    public static int stepGap(int ratingA, int ratingB) {
        return Math.abs(ratingA - ratingB) / 100;
    }

    /**
     * Resolve a simmed bout. Returns true when A wins. Bounded
     * variance: at or beyond the gap floor the higher rating ALWAYS
     * wins; inside the floor, win chance scales with the rating
     * difference (even ratings = a coin flip).
     */
    public static boolean aWins(int ratingA, int ratingB, int gapFloorSteps, Random random) {
        if (ratingA == ratingB) return random.nextBoolean();
        int hi = Math.max(ratingA, ratingB);
        boolean aHigher = ratingA > ratingB;
        if (stepGap(ratingA, ratingB) >= Math.max(1, gapFloorSteps)) return aHigher;
        double diff = Math.abs(ratingA - ratingB);
        double hiChance = 0.5 + Math.min(0.45, diff / 400.0); // up to 95% inside the floor
        boolean hiWins = random.nextDouble() < hiChance;
        return hiWins == aHigher;
    }

    /** Target-archery ring score (§T5): distance from the target face's centre, scored by config ring radii. */
    public static int ringScore(double distance, double[] ringRadii) {
        if (ringRadii == null || ringRadii.length == 0) return 0;
        for (int i = 0; i < ringRadii.length; i++) if (distance <= ringRadii[i]) return ringRadii.length - i;
        return 0;
    }

    /** Target-archery tiebreak (§T5): inside a ring, ties break by total distance across all arrows (lower wins). */
    public static int compareTargetTotals(int scoreA, double distanceA, int scoreB, double distanceB) {
        if (scoreA != scoreB) return Integer.compare(scoreB, scoreA); // higher score first
        return Double.compare(distanceA, distanceB);                 // lower total distance first
    }
}
