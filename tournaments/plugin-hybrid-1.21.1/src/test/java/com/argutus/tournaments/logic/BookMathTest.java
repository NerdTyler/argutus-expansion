package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The book (SPEC §T9, R30) — the §T16 invariant: paid out + cut = pool, always; a pool never pays money it did not take in. */
class BookMathTest {

    @Test
    void pariMutuelProRataWithBurnedCut() {
        var all = Map.of("alice", 100.0, "bob", 100.0, "carol", 200.0);
        var winning = Map.of("alice", 100.0, "carol", 200.0); // bob backed the loser
        var s = BookMath.settle(all, winning, 0.10);
        assertEquals(400, s.poolTotal(), 0.001);
        assertEquals(40, s.houseCut(), 0.001);
        assertEquals(360, s.paidOut(), 0.001);
        assertEquals(s.poolTotal(), s.paidOut() + s.houseCut(), 0.001); // no money created
        assertEquals(120, s.payouts().get("alice"), 0.001);  // 1/3 of 360
        assertEquals(240, s.payouts().get("carol"), 0.001);  // 2/3 of 360
        assertTrue(!s.payouts().containsKey("bob"));
    }

    @Test
    void roundingRemainderKeepsTheSumExact() {
        var all = Map.of("a", 10.0, "b", 10.0, "c", 10.0, "d", 70.0);
        var winning = Map.of("a", 10.0, "b", 10.0, "c", 10.0);
        var s = BookMath.settle(all, winning, 0.10);
        assertEquals(s.poolTotal(), s.paidOut() + s.houseCut(), 0.001);
        double paid = s.payouts().values().stream().mapToDouble(Double::doubleValue).sum();
        assertEquals(s.paidOut(), paid, 0.001);
    }

    @Test
    void nobodyBackedTheWinnerRefundsEveryoneWhole() {
        var all = Map.of("alice", 50.0, "bob", 50.0);
        var s = BookMath.settle(all, Map.of(), 0.10);
        assertEquals(0, s.houseCut(), 0.001); // no winner = no cut
        assertEquals(100, s.paidOut(), 0.001);
        assertEquals(50, s.payouts().get("alice"), 0.001);
        assertEquals(50, s.payouts().get("bob"), 0.001);
    }

    @Test
    void emptyPoolSettlesToNothing() {
        var s = BookMath.settle(Map.of(), Map.of(), 0.10);
        assertEquals(0, s.poolTotal(), 0.001);
        assertEquals(0, s.paidOut(), 0.001);
    }

    @Test
    void citizenStakeCap() {
        assertEquals(50, BookMath.citizenStakeAllowed(500, 50), 0.001);
        assertEquals(30, BookMath.citizenStakeAllowed(30, 50), 0.001);
        assertEquals(0, BookMath.citizenStakeAllowed(-5, 50), 0.001);
    }

    @Test
    void cancellationRefundsAllStakes() {
        var stakes = Map.of("alice", 25.0, "bob", 75.0);
        var refunds = BookMath.refundAll(stakes);
        assertEquals(stakes, refunds);
    }

    @Test
    void zeroCutPaysTheWholePool() {
        var all = Map.of("alice", 100.0, "bob", 100.0);
        var s = BookMath.settle(all, Map.of("alice", 100.0), 0.0);
        assertEquals(0, s.houseCut(), 0.001);
        assertEquals(200, s.payouts().get("alice"), 0.001);
    }

    @Test
    void boutPoolNeedsTwoFightersAndAPendingBout() {
        // 1.0.6 (full-audit FA-T3): the grand-melee FIELD bout (bKey
        // blank) has no two-fighter pool and no settlement path —
        // every offering/accepting surface shares this refusal.
        assertTrue(BookMath.boutPoolBettable("PENDING", "npc:citizen-1"));
        assertFalse(BookMath.boutPoolBettable("PENDING", ""));
        assertFalse(BookMath.boutPoolBettable("PENDING", null));
        assertFalse(BookMath.boutPoolBettable("LIVE", "npc:citizen-1"));
        assertFalse(BookMath.boutPoolBettable("DONE", "npc:citizen-1"));
    }
}
