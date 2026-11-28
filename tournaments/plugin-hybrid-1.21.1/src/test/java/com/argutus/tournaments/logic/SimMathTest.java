package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Simmed NPC bouts (SPEC §T5): the ladder IS the stat block, and the rating-gap floor cannot be upset. */
class SimMathTest {

    @Test
    void ladderSteps() {
        assertEquals(0, SimMath.ladderStep("Recruit"));
        assertEquals(3, SimMath.ladderStep("sergeant"));
        assertEquals(7, SimMath.ladderStep("General"));
        assertEquals(0, SimMath.ladderStep("Wizard")); // unknown = unenlisted = Recruit
        assertEquals(0, SimMath.ladderStep(null));
    }

    @Test
    void combatRatingComposition() {
        assertEquals(300 + 50 + 10, SimMath.combatRating(3, 50, 2));
        assertEquals(0, SimMath.combatRating(0, 0, 0));
        assertEquals(700 + 99, SimMath.combatRating(99, 500, 0)); // clamped to the ladder top + promo cap
    }

    @Test
    void gapFloorCannotBeUpset() {
        // A 3-step gap (300 rating) always resolves for the higher rating, any dice.
        for (long seed = 0; seed < 200; seed++) {
            assertTrue(SimMath.aWins(400, 100, 3, new Random(seed)));
            assertFalse(SimMath.aWins(100, 400, 3, new Random(seed)));
        }
    }

    @Test
    void evenRatingsAreACoinFlipOverManyDice() {
        int aWins = 0;
        Random r = new Random(42);
        for (int i = 0; i < 1000; i++) if (SimMath.aWins(200, 200, 3, r)) aWins++;
        assertTrue(aWins > 350 && aWins < 650, "coin flip expected, got " + aWins);
    }

    @Test
    void smallGapFavoursTheHigherRating() {
        int aWins = 0;
        Random r = new Random(7);
        for (int i = 0; i < 1000; i++) if (SimMath.aWins(250, 150, 3, r)) aWins++;
        assertTrue(aWins > 600, "higher rating should usually win inside the floor, got " + aWins);
    }

    @Test
    void targetArcheryRingsAndTiebreak() {
        double[] radii = {0.5, 1.0, 1.5, 2.5};
        assertEquals(4, SimMath.ringScore(0.3, radii));
        assertEquals(2, SimMath.ringScore(1.4, radii));
        assertEquals(0, SimMath.ringScore(3.0, radii));
        // Equal ring totals: lower total distance wins.
        assertTrue(SimMath.compareTargetTotals(20, 5.0, 20, 6.0) < 0);
        assertTrue(SimMath.compareTargetTotals(21, 9.0, 20, 1.0) < 0);
    }
}
