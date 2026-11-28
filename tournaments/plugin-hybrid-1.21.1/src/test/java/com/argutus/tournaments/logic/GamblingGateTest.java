package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The §T9 permission matrix — every cell: law code x faith stance x government x gate mode. */
class GamblingGateTest {

    @Test
    void noLawArticleNoBook() {
        assertEquals(GamblingGate.Verdict.CLOSED_NO_LAW, GamblingGate.verdict(false, false, "republic", "ADVISORY"));
        assertEquals(GamblingGate.Verdict.CLOSED_NO_LAW, GamblingGate.verdict(null, false, "republic", "ADVISORY")); // unreadable code = not enabled
        assertEquals(GamblingGate.Verdict.CLOSED_NO_LAW, GamblingGate.verdict(false, true, "theocracy", "HARD"));
    }

    @Test
    void lawAllowsAndFaithSilentOpens() {
        assertEquals(GamblingGate.Verdict.OPEN, GamblingGate.verdict(true, false, "republic", "ADVISORY"));
        assertEquals(GamblingGate.Verdict.OPEN, GamblingGate.verdict(true, false, "theocracy", "HARD"));
        assertTrue(GamblingGate.bookOpen(GamblingGate.Verdict.OPEN));
    }

    @Test
    void theocracyFaithBanEndsTheQuestion() {
        assertEquals(GamblingGate.Verdict.CLOSED_FAITH, GamblingGate.verdict(true, true, "theocracy", "ADVISORY"));
        assertEquals(GamblingGate.Verdict.CLOSED_FAITH, GamblingGate.verdict(true, true, "theocracy", "HARD"));
        assertFalse(GamblingGate.bookOpen(GamblingGate.Verdict.CLOSED_FAITH));
    }

    @Test
    void hardGateClosesForNonTheocracyToo() {
        assertEquals(GamblingGate.Verdict.CLOSED_FAITH, GamblingGate.verdict(true, true, "monarchy", "HARD"));
    }

    @Test
    void advisoryGateWarnsAndOpens() {
        assertEquals(GamblingGate.Verdict.OPEN_WITH_WARNING, GamblingGate.verdict(true, true, "monarchy", "ADVISORY"));
        assertTrue(GamblingGate.bookOpen(GamblingGate.Verdict.OPEN_WITH_WARNING));
    }

    @Test
    void defaultModesFollowTheSpec() {
        assertEquals("HARD", GamblingGate.defaultMode("theocracy"));
        assertEquals("ADVISORY", GamblingGate.defaultMode("republic"));
        assertEquals("ADVISORY", GamblingGate.defaultMode(null));
    }

    @Test
    void reasonsAreNeverSilent() {
        for (GamblingGate.Verdict v : GamblingGate.Verdict.values())
            assertFalse(GamblingGate.reason(v).isBlank());
    }
}
