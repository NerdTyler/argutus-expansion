package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.0.3 parity pins (audit V10/V11): the kit-mode and book-operator
 * rules the GUI and text call legs now share at execution time.
 * 1.0.4 adds the re-audit V10 pin: the operator set is the caller's
 * own companies, not every company that exists.
 */
class CallMathTest {

    @Test
    void kitModeAcceptsOnlyHostAndOpen() {
        assertEquals("HOST", CallMath.kitMode("HOST"));
        assertEquals("HOST", CallMath.kitMode("host"));
        assertEquals("OPEN", CallMath.kitMode("OPEN"));
        assertEquals("OPEN", CallMath.kitMode(" open "));
    }

    @Test
    void kitModeRejectsNonsenseModes() {
        // The pre-1.0.3 text leg stored any of these verbatim; downstream
        // kit issue checks "HOST" and the renown multiplier checks "OPEN",
        // so each silently meant no kit at full renown.
        assertNull(CallMath.kitMode("CHAOS"));
        assertNull(CallMath.kitMode("H0ST"));
        assertNull(CallMath.kitMode(""));
        assertNull(CallMath.kitMode(null));
    }

    @Test
    void systemBookAlwaysValid() {
        assertTrue(CallMath.bookOperatorValid("SYSTEM", false, Set.of()));
        assertTrue(CallMath.bookOperatorValid("SYSTEM", true, Set.of("abc")));
    }

    @Test
    void companyBookMustNameAnExistingCompany() {
        assertTrue(CallMath.bookOperatorValid("abc", true, Set.of("abc", "def")));
        assertFalse(CallMath.bookOperatorValid("zzz", true, Set.of("abc", "def")));
        // Companies absent: no company book can run (the text leg's rule).
        assertFalse(CallMath.bookOperatorValid("abc", false, Set.of("abc")));
        assertFalse(CallMath.bookOperatorValid(null, true, Set.of("abc")));
        assertFalse(CallMath.bookOperatorValid("", true, Set.of("abc")));
    }

    @Test
    void groundsSpanReadsUpToTheFirstFormatOrFlag() {
        // 1.0.5 (pre-deploy audit PD-05): multi-word grounds names, the
        // GUI wizard's whole-string value, are readable by the text call.
        java.util.Set<String> formats = java.util.Set.of("melee", "archery");
        assertEquals(3, CallMath.groundsTokenCount(
                java.util.List.of("Pit", "of", "Doom", "melee"), formats));
        assertEquals(1, CallMath.groundsTokenCount(
                java.util.List.of("Arena", "melee", "--fee"), formats));
        assertEquals(2, CallMath.groundsTokenCount(
                java.util.List.of("Kings", "Pit", "--seed", "300"), formats));
        // Formats match case-insensitively, as the call parser lowercases.
        assertEquals(1, CallMath.groundsTokenCount(
                java.util.List.of("Arena", "MELEE"), formats));
    }

    @Test
    void groundsSpanKeepsTheLegacySingleTokenWhenFirstTokenIsAFormat() {
        // A first token that IS a format name was the grounds under the
        // pre-1.0.5 single-token grammar; the span keeps it rather than
        // leaving the call groundless.
        java.util.Set<String> formats = java.util.Set.of("melee", "archery");
        assertEquals(1, CallMath.groundsTokenCount(
                java.util.List.of("melee", "archery"), formats));
        assertEquals(0, CallMath.groundsTokenCount(java.util.List.of(), formats));
    }

    @Test
    void companyBookMustBeTheCallersOwn() {
        // 1.0.4 (re-audit V10): the manager passes the CALLER's own company
        // ids, so a company that exists on the server but belongs to someone
        // else is refused — the pre-1.0.4 text leg licensed the book (and
        // its R30 cut) to exactly such a third party.
        Set<String> callersOwn = Set.of("mine");
        assertTrue(CallMath.bookOperatorValid("mine", true, callersOwn));
        assertFalse(CallMath.bookOperatorValid("theirs", true, callersOwn));
        // A caller with no companies (or a Director call, which has no
        // player caller) passes an empty set: the grounds book only.
        assertFalse(CallMath.bookOperatorValid("theirs", true, Set.of()));
        assertTrue(CallMath.bookOperatorValid("SYSTEM", true, Set.of()));
    }

    @Test
    void grandMeleeNeedsTierTwoGroundsOnlyAtFullSize() {
        // 1.0.8 (GUI-flow audit L2): the manager's §T2 refusal and the
        // wizard's toggle gate are this one rule — a full-size field
        // (cap above 16) needs tier-2 grounds; a capped field runs
        // anywhere. The wizard calls at tier 1, so under the shipped
        // cap of 32 its toggle is gated, and at cap 16 it is live.
        assertFalse(CallMath.grandMeleeAllowed(1, 32));
        assertFalse(CallMath.grandMeleeAllowed(1, 17));
        assertTrue(CallMath.grandMeleeAllowed(1, 16));
        assertTrue(CallMath.grandMeleeAllowed(2, 32));
        assertTrue(CallMath.grandMeleeAllowed(3, 100));
    }

    @Test
    void callLandedOnlyWhenTheBoardGainsACard() {
        // 1.0.8 (GUI-flow audit L1): the hub's success test for the
        // Call confirm — the manager returns a line either way, so a
        // refusal (board unchanged) keeps the wizard draft and a
        // landed call (board grew) spends it.
        assertTrue(CallMath.callLanded(2, 3));
        assertFalse(CallMath.callLanded(2, 2));
        assertFalse(CallMath.callLanded(0, 0));
    }

    @Test
    void seedMustBeFiniteAndAtLeastTheMinimum() {
        // 1.0.8 (GUI-flow audit L1): the wizard's input-time seed
        // check — "NaN" and "Infinity" parse as doubles but are not
        // purses, and anything under the minimum is refused where
        // typed instead of at the confirm.
        assertTrue(CallMath.seedAcceptable(250, 250));
        assertTrue(CallMath.seedAcceptable(300, 250));
        assertFalse(CallMath.seedAcceptable(249.99, 250));
        assertFalse(CallMath.seedAcceptable(Double.NaN, 250));
        assertFalse(CallMath.seedAcceptable(Double.POSITIVE_INFINITY, 250));
    }

    @Test
    void escrowTotalIsSeedPlusPremium() {
        // 1.0.6 (full-audit FA-T5): one sum behind the manager's
        // debit, the GUI confirm's lore and the text disclosure —
        // seed for every format, premium only for prize formats.
        assertEquals(750, CallMath.escrowTotal(250, 3, 500, 0), 0.001);
        assertEquals(1250, CallMath.escrowTotal(250, 3, 500, 1), 0.001);
        assertEquals(2250, CallMath.escrowTotal(250, 3, 500, 3), 0.001);
        assertEquals(0, CallMath.escrowTotal(250, 0, 500, 0), 0.001);
    }
}
