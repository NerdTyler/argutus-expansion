package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Purse math (SPEC §T7, R29) — the §T16 invariant: purse in = purse out, exactly, on every path. */
class PurseMathTest {

    private static final double[] SPLIT = {0.60, 0.25, 0.15};

    @Test
    void purseIsSeedPlusFeesPlusPremium() {
        assertEquals(1000.0, PurseMath.purseTotal(500, 300, 200), 0.001);
        assertEquals(0.0, PurseMath.purseTotal(-5, 0, 0), 0.001); // never negative, never a faucet
    }

    @Test
    void splitSumsExactlyWithRemainderToWinner() {
        double[] parts = PurseMath.split(333.33, SPLIT, true, 2);
        assertEquals(333.33, parts[0] + parts[1] + parts[2], 0.001);
        assertEquals(83.33, parts[1], 0.001);  // 25% rounded
        assertEquals(50.0, parts[2], 0.001);   // 15% rounded
        assertEquals(200.0, parts[0], 0.001);  // winner absorbs the remainder
    }

    @Test
    void missingPlacementsFoldIntoTheWinner() {
        double[] noRunner = PurseMath.split(1000, SPLIT, false, 0);
        assertEquals(1000, noRunner[0], 0.001);
        assertEquals(0, noRunner[1], 0.001);
        assertEquals(0, noRunner[2], 0.001);
        double[] noSemis = PurseMath.split(1000, SPLIT, true, 0);
        assertEquals(750, noSemis[0], 0.001);
        assertEquals(250, noSemis[1], 0.001);
    }

    @Test
    void semifinalistsSplitEvenly() {
        assertEquals(25.0, PurseMath.semifinalistEach(50, 2), 0.001);
        assertEquals(0.0, PurseMath.semifinalistEach(50, 0), 0.001);
    }

    @Test
    void championSplitBothWaysR29() {
        double[] parts = PurseMath.championSplit(1000, 0.25);
        assertEquals(250, parts[0], 0.001);  // personal share (design default 0.25)
        assertEquals(750, parts[1], 0.001);  // faction remainder
        assertEquals(1000, parts[0] + parts[1], 0.001);
        // Odd amounts still sum exactly.
        double[] odd = PurseMath.championSplit(333.33, 0.25);
        assertEquals(333.33, odd[0] + odd[1], 0.001);
    }

    @Test
    void grandMeleeTopThree() {
        double[] parts = PurseMath.grandMeleeSplit(1000, SPLIT, 8);
        assertEquals(1000, parts[0] + parts[1] + parts[2], 0.001);
        double[] solo = PurseMath.grandMeleeSplit(1000, SPLIT, 1);
        assertEquals(1000, solo[0], 0.001);
    }

    @Test
    void cancellationRefundsEveryCoin() {
        assertTrue(PurseMath.cancellationRefundsAll(500, new double[]{25, 25, 50}, 500, new double[]{25, 25, 50}));
    }
}
