package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FA-1 (1.0.5): the send target grammar. Before the fix the text leg
 * resolved player-first with no disambiguation, so a faction named
 * identically to an online player was unaddressable by text. The
 * faction: form is the fix — these tests pin its pure half: prefix
 * detection, remainder, and the longest-match name resolution the
 * command resolves the form through.
 */
class TargetParseTest {

    @Test
    void factionFormDetection() {
        assertTrue(TargetParse.isFactionForm("faction:Argutus"));
        assertTrue(TargetParse.isFactionForm("FACTION:Argutus"));
        assertTrue(TargetParse.isFactionForm("Faction:Collective Reach"));
        assertTrue(TargetParse.isFactionForm("faction:"));
        assertFalse(TargetParse.isFactionForm("faction"));
        assertFalse(TargetParse.isFactionForm("factions:Argutus"));
        assertFalse(TargetParse.isFactionForm("Argutus"));
        assertFalse(TargetParse.isFactionForm(""));
        assertFalse(TargetParse.isFactionForm(null));
    }

    @Test
    void prefixRemainderStripsOnlyThePrefix() {
        assertEquals("Collective Reach", TargetParse.prefixRemainder("faction:Collective Reach"));
        assertEquals("Argutus", TargetParse.prefixRemainder("FACTION:Argutus"));
        assertEquals("", TargetParse.prefixRemainder("faction:"));
        assertEquals("Argutus", TargetParse.prefixRemainder("Argutus"));
        assertEquals("", TargetParse.prefixRemainder(null));
    }

    @Test
    void longestMatchWins() {
        Set<String> factions = Set.of("Argutus", "Argutus Prime");
        assertEquals(2, TargetParse.matchWords(List.of("Argutus", "Prime", "2", "words"), factions::contains));
    }

    @Test
    void matchConsumesExactlyTheName() {
        Set<String> factions = Set.of("Collective Reach");
        assertEquals(2, TargetParse.matchWords(List.of("Collective", "Reach", "TREATY"), factions::contains));
        assertEquals(1, TargetParse.matchWords(List.of("Collective", "Reach", "TREATY"),
                n -> n.equals("Collective")));
    }

    @Test
    void singleWordMatchLeavesTheRest() {
        Set<String> factions = Set.of("Argutus");
        assertEquals(1, TargetParse.matchWords(List.of("Argutus", "hello", "world"), factions::contains));
    }

    @Test
    void noMatchIsZero() {
        assertEquals(0, TargetParse.matchWords(List.of("Nowhere", "Fast"), n -> false));
        assertEquals(0, TargetParse.matchWords(List.of(), n -> true));
        assertEquals(0, TargetParse.matchWords(null, n -> true));
        assertEquals(0, TargetParse.matchWords(List.of("Argutus"), null));
    }
}
