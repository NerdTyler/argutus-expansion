package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bracket math (SPEC §T5/§T6): seeding, byes, fold pairings, the yield rule, decisions, draws, placements. */
class BracketMathTest {

    @Test
    void seedingPutsRenownFirstAndFirstTimersInEntryOrderBelow() {
        var inputs = List.of(
                new BracketMath.SeedInput("new1", -1, 1),
                new BracketMath.SeedInput("vet", 40, 2),
                new BracketMath.SeedInput("mid", 10, 3),
                new BracketMath.SeedInput("new2", -1, 4));
        assertEquals(List.of("vet", "mid", "new1", "new2"), BracketMath.seedOrder(inputs));
    }

    @Test
    void bracketSizesAndByes() {
        assertEquals(8, BracketMath.bracketSize(5));
        assertEquals(3, BracketMath.byes(5));
        assertEquals(4, BracketMath.bracketSize(4));
        assertEquals(0, BracketMath.byes(4));
        assertEquals(2, BracketMath.bracketSize(2));
        assertEquals(3, BracketMath.rounds(8));
        assertEquals(2, BracketMath.rounds(3));
    }

    @Test
    void roundOneFoldPairingForFullBracket() {
        var pairs = BracketMath.roundOnePairings(List.of("s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8"));
        assertEquals(4, pairs.size());
        assertEquals("s1", pairs.get(0)[0]); assertEquals("s8", pairs.get(0)[1]);
        assertEquals("s4", pairs.get(1)[0]); assertEquals("s5", pairs.get(1)[1]);
        assertEquals("s2", pairs.get(2)[0]); assertEquals("s7", pairs.get(2)[1]);
        assertEquals("s3", pairs.get(3)[0]); assertEquals("s6", pairs.get(3)[1]);
    }

    @Test
    void byesGoToTopSeedsInOrder() {
        var pairs = BracketMath.roundOnePairings(List.of("s1", "s2", "s3", "s4", "s5"));
        long byeCount = pairs.stream().filter(p -> p[1] == null).count();
        assertEquals(3, byeCount);
        // The top seed's pairing is a bye.
        assertEquals("s1", pairs.get(0)[0]);
        assertNull(pairs.get(0)[1]);
    }

    @Test
    void yieldRuleAtTheFraction() {
        assertTrue(BracketMath.yielded(0.20, 0.20, false));
        assertTrue(BracketMath.yielded(0.19, 0.20, false));
        assertFalse(BracketMath.yielded(0.21, 0.20, false));
        // Deathmatch ignores the yield — only actual death ends it.
        assertFalse(BracketMath.yielded(0.10, 0.20, true));
        assertTrue(BracketMath.yielded(0.0, 0.20, true));
    }

    @Test
    void clockDecisionAndDrawAdvancement() {
        assertEquals("a", BracketMath.decisionWinner("a", 0.5, "b", 0.4));
        assertEquals("b", BracketMath.decisionWinner("a", 0.4, "b", 0.5));
        assertEquals("", BracketMath.decisionWinner("a", 0.5, "b", 0.5)); // exact tie = draw
        assertEquals("a", BracketMath.drawAdvances("a", 1, "b", 2));      // higher seed advances
        assertEquals("b", BracketMath.drawAdvances("a", 3, "b", 2));
    }

    @Test
    void ringOutAndDisconnectGraces() {
        assertFalse(BracketMath.ringOut(3, 3));
        assertTrue(BracketMath.ringOut(3.1, 3));
        assertFalse(BracketMath.disconnectForfeit(60, 60));
        assertTrue(BracketMath.disconnectForfeit(61, 60));
    }

    @Test
    void grandMeleePlacementsByEliminationOrder() {
        var places = BracketMath.grandMeleePlacements(List.of("first-out", "second-out"), "survivor");
        assertEquals(1, places.get("survivor"));
        assertEquals(2, places.get("second-out"));
        assertEquals(3, places.get("first-out"));
    }
}
