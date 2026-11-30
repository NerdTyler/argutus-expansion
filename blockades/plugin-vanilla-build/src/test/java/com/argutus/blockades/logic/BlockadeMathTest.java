package com.argutus.blockades.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SPEC B13 tests 2-4 + the B6/B7 arithmetic. Effectiveness values
 * come from a STUB EffectivenessSource returning ArgutusNPCs
 * ShipMath's shipped outputs verbatim (1 ship/0 guards = 0.4,
 * 3 ships/4 guards = 0.659) - BlockadeMath applies them; it never
 * recomputes coverage (no coverage formula exists in this tree).
 */
class BlockadeMathTest {

    private static final List<Integer> CREW = List.of(4, 8, 14);
    private static final List<Integer> UPKEEP = List.of(10, 22, 40);
    private static final List<Double> TIER_BONUS = List.of(0.10, 0.0, -0.05);

    /** Stub of the NPCs seam: returns ShipMath values, records what it was asked. */
    private static final class StubSource implements BlockadeMath.EffectivenessSource {
        int lastShips = -1, lastGuards = -1;
        @Override public double effectiveness(int armedShips, int portGuards) {
            lastShips = armedShips; lastGuards = portGuards;
            if (armedShips <= 0) return 0.0;
            if (armedShips == 1 && portGuards == 0) return 0.4;
            if (armedShips == 3 && portGuards == 4) return 0.659;
            if (armedShips == 10 && portGuards == 4) return 0.90;
            return 0.5;
        }
    }

    // ---- bills (B2.4/B5/B3.1)

    @Test void crewAndUpkeepTotalsByTier() {
        assertEquals(26, BlockadeMath.crewFor(List.of(1, 2, 3), CREW));       // 4+8+14
        assertEquals(72.0, BlockadeMath.upkeepFor(List.of(1, 2, 3), UPKEEP), 0.001); // 10+22+40
        assertEquals(0, BlockadeMath.crewFor(List.of(), CREW));
    }

    @Test void transitDaysScaleWithHops() {
        assertEquals(3, BlockadeMath.transitDays(3, 1));
        assertEquals(0, BlockadeMath.transitDays(0, 1));
    }

    // ---- B13 test 2: effectiveness is cited, never recomputed

    @Test void chokeAppliesTheStubbedShipMathValue() {
        StubSource stub = new StubSource();
        double e = stub.effectiveness(3, 4);
        assertEquals(0.659, e, 0.001);
        // The worked example of B6: the port works at ~34% of itself.
        assertEquals(34.1, BlockadeMath.chokedCapacity(100, e), 0.2);
        assertEquals(3, stub.lastShips);
        assertEquals(4, stub.lastGuards);
    }

    @Test void zeroShipsMeansNoChoke() {
        StubSource stub = new StubSource();
        double e = stub.effectiveness(0, 0);
        assertEquals(0.0, e, 0.001);
        assertEquals(100.0, BlockadeMath.chokedCapacity(100, e), 0.001);
    }

    // ---- B13 test 3: strongest-single between separate blockades

    @Test void strongestSingleNeverSums() {
        assertEquals(0.66, BlockadeMath.strongestSingle(List.of(0.40, 0.66)), 0.001);
        assertEquals(0.0, BlockadeMath.strongestSingle(List.of()), 0.001);
        assertTrue(BlockadeMath.strongestSingle(List.of(0.5, 0.5)) < 1.0);
    }

    // ---- R69: pooling sums SHIPS into one input, not effectiveness values

    @Test void coalitionPoolingSumsHullsIntoOneCall() {
        int pooled = BlockadeMath.pooledShipCount(List.of(4, 3, 3));
        assertEquals(10, pooled);
        StubSource stub = new StubSource();
        double e = stub.effectiveness(pooled, 4);
        assertEquals(10, stub.lastShips);           // ONE call, on the pooled total
        assertEquals(0.90, e, 0.001);
        assertTrue(e > BlockadeMath.strongestSingle(List.of(0.5, 0.5, 0.5))); // pooling beats strongest-single
    }

    // ---- B13 test 4: insolvency ladder

    @Test void decayingLadderDropsLargestFirst() {
        // Bill for [1,2,3] = 72; balance 40 funds [1,2] = 32, tier-3 sails home.
        assertEquals(List.of(1, 2), BlockadeMath.fundedRemainder(List.of(1, 2, 3), UPKEEP, 40));
        // Balance 10 funds only the sloop.
        assertEquals(List.of(1), BlockadeMath.fundedRemainder(List.of(1, 2, 3), UPKEEP, 10));
        // Balance 0 funds nothing - the blockade lifts; no negative treasury is ever posted.
        assertEquals(List.of(), BlockadeMath.fundedRemainder(List.of(1, 2, 3), UPKEEP, 0));
        // Full balance changes nothing.
        assertEquals(List.of(1, 2, 3), BlockadeMath.fundedRemainder(List.of(1, 2, 3), UPKEEP, 72));
    }

    // ---- B6 bite

    @Test void exhaustionTermMatchesTheWorkedExample() {
        // Island faction: share 1.0, E 0.659 -> 0.8 x 1.0 x 0.659 = 0.527/day.
        assertEquals(0.527, BlockadeMath.exhaustionTerm(0.8, 1.0, 0.659), 0.002);
        assertEquals(1.0, BlockadeMath.seaTradeShare(7, 7), 0.001);
        assertEquals(0.5, BlockadeMath.seaTradeShare(3, 6), 0.001);
    }

    @Test void shareZeroMeansNoBiteAtAnyEffectiveness() {
        assertEquals(0.0, BlockadeMath.exhaustionTerm(0.8, 0.0, 0.95), 0.001);
        assertEquals(0.0, BlockadeMath.seaTradeShare(0, 0), 0.001);
        assertEquals(0.0, BlockadeMath.blockadePressure(0.0, 0.95), 0.001);
    }

    // ---- B7 runners

    @Test void premiumScalesWithEffectiveness() {
        assertEquals(1.0, BlockadeMath.premiumMultiplier(2.0, 0.0), 0.001);  // no choke, no premium
        assertEquals(1.95, BlockadeMath.premiumMultiplier(2.0, 1.0), 0.01);   // capped E=0.95 -> ~1.95
        assertEquals(165.9, BlockadeMath.premiumPayout(100, 2.0, 0.659), 0.2);
    }

    @Test void interceptionUsesTheSameEWithTierBonus() {
        // Tier-1 sloop is slipperier: catch odds drop by the +0.10 bonus.
        assertEquals(0.559, BlockadeMath.interceptionChance(0.659, 1, TIER_BONUS), 0.001);
        assertEquals(0.659, BlockadeMath.interceptionChance(0.659, 2, TIER_BONUS), 0.001);
        // The big tier-3 hull is easier to catch.
        assertEquals(0.709, BlockadeMath.interceptionChance(0.659, 3, TIER_BONUS), 0.001);
        assertTrue(BlockadeMath.runnerCaught(0.659, 2, TIER_BONUS, 0.5));
        assertFalse(BlockadeMath.runnerCaught(0.659, 2, TIER_BONUS, 0.9));
        assertFalse(BlockadeMath.runnerCaught(0.0, 1, TIER_BONUS, 0.0)); // no blockade, no catch
    }

    // ---- B8.1 break outcomes

    @Test void breakOutcomesByMargin() {
        assertEquals(BlockadeMath.BreakOutcome.BROKEN,
                BlockadeMath.breakOutcome(6, 4, 0.0));
        assertEquals(BlockadeMath.BreakOutcome.REPELLED,
                BlockadeMath.breakOutcome(2, 4, 0.0));
        assertEquals(BlockadeMath.BreakOutcome.COSTLY_DRAW,
                BlockadeMath.breakOutcome(4, 4, 0.0));
        // Presence tips a near-even fight: leader +8% / officer +4% / cap 12%.
        assertEquals(0.12, BlockadeMath.presenceBonus(true, true), 0.001);
        assertEquals(0.08, BlockadeMath.presenceBonus(true, false), 0.001);
        // Presence (max +12%) tips a NEAR-even fight: 9v8 is a draw bare
        // (margin 0.125) and a break with the full presence bonus (0.26).
        assertEquals(BlockadeMath.BreakOutcome.COSTLY_DRAW,
                BlockadeMath.breakOutcome(9, 8, 0.0));
        assertEquals(BlockadeMath.BreakOutcome.BROKEN,
                BlockadeMath.breakOutcome(9, 8, BlockadeMath.presenceBonus(true, true)));
    }

    // ---- amounts (1.0.10, shipped-code audit NEW-1)

    @Test void saneAmountsAreFiniteAndPositive() {
        assertTrue(BlockadeMath.amountSane(1));
        assertTrue(BlockadeMath.amountSane(0.01));
        assertTrue(BlockadeMath.amountSane(1_000_000));
        assertTrue(BlockadeMath.amountSane(Double.MAX_VALUE));
    }

    @Test void nonPositiveAmountsAreInsane() {
        assertFalse(BlockadeMath.amountSane(0));
        assertFalse(BlockadeMath.amountSane(-0.01));
        assertFalse(BlockadeMath.amountSane(-1_000_000));
    }

    @Test void nonFiniteAmountsAreInsane() {
        // The audit's hole: Double.parseDouble accepts all three of these,
        // and NaN passes both `amount <= 0` and `balance < amount` as false.
        assertFalse(BlockadeMath.amountSane(Double.NaN));
        assertFalse(BlockadeMath.amountSane(Double.POSITIVE_INFINITY));
        assertFalse(BlockadeMath.amountSane(Double.NEGATIVE_INFINITY));
        assertFalse(BlockadeMath.amountSane(Double.parseDouble("NaN")));
        assertFalse(BlockadeMath.amountSane(Double.parseDouble("Infinity")));
    }

    // ---- B9 grievance asymmetry (B13 test 6, pure half)

    @Test void grievanceAsymmetry() {
        assertEquals(0, BlockadeMath.belligerentGrievance());                       // belligerent loss: ZERO, always
        assertEquals(1, BlockadeMath.grievanceAccrual(true, false, 1));            // neutral affected: accrues
        assertEquals(0, BlockadeMath.grievanceAccrual(true, true, 1));             // neutral caught running: none
        assertEquals(0, BlockadeMath.grievanceAccrual(false, false, 1));           // unaffected: none
        assertTrue(BlockadeMath.casusReached(5, 5));
        assertFalse(BlockadeMath.casusReached(4, 5));
    }
}
