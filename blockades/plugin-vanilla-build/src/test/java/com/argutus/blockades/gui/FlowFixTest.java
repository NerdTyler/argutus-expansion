package com.argutus.blockades.gui;

import com.argutus.blockades.logic.BlockadeMath;
import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.0.8 GUI-flow pins: the wave CHAT-CAPTURE pattern (L2) and the
 * BREAK confirm screen's fogged odds band (L1). The hub's pure
 * helpers are pinned here the way HubPagingTest pins the paging
 * math; the screens themselves ride these exact computations.
 */
class FlowFixTest {

    // ------------------------------------------------------------ L2 chat capture

    @Test void cancelIsTheWholeTrimmedWord() {
        assertTrue(BlockadesHub.isCancelWord("cancel"));
        assertTrue(BlockadesHub.isCancelWord("  CANCEL "));
        assertTrue(BlockadesHub.isCancelWord("Cancel"));
        assertFalse(BlockadesHub.isCancelWord("cancelled"));
        assertFalse(BlockadesHub.isCancelWord("cancel the run"));
        assertFalse(BlockadesHub.isCancelWord("500"));
        assertFalse(BlockadesHub.isCancelWord(""));
        assertFalse(BlockadesHub.isCancelWord(null));
    }

    @Test void expiredEntriesEatNothing() {
        long armed = 1_000_000L;
        long expires = armed + BlockadesHub.INPUT_TTL_MILLIS;
        assertFalse(BlockadesHub.inputExpired(expires, armed));            // just armed
        assertFalse(BlockadesHub.inputExpired(expires, expires));          // the boundary itself still counts
        assertTrue(BlockadesHub.inputExpired(expires, expires + 1));       // one tick past: dead
        assertTrue(BlockadesHub.inputExpired(expires, expires + 3_600_000L)); // an hour later: long dead
    }

    @Test void inputTtlIsOneMinute() {
        assertEquals(60_000L, BlockadesHub.INPUT_TTL_MILLIS);
    }

    // ------------------------------------------------------------ L1 break confirm odds

    @Test void overwhelmingForceBreaksAcrossTheWholeBand() {
        // 20 hulls vs a sighted 5 (band 3-7): even the band's top end breaks.
        BlockadeMath.BreakOutcome[] band = BlockadesHub.breakOutcomeBand(20, 5, 0);
        assertEquals(BlockadeMath.BreakOutcome.BROKEN, band[0]);
        assertEquals(BlockadeMath.BreakOutcome.BROKEN, band[1]);
    }

    @Test void hopelessForceIsRepelledAcrossTheWholeBand() {
        // 1 hull vs a sighted 10 (band 6-14): even the kind end repels.
        BlockadeMath.BreakOutcome[] band = BlockadesHub.breakOutcomeBand(1, 10, 0);
        assertEquals(BlockadeMath.BreakOutcome.REPELLED, band[0]);
        assertEquals(BlockadeMath.BreakOutcome.REPELLED, band[1]);
    }

    @Test void evenForcesStraddleTheBand() {
        // 5 vs a sighted 5 (band 3-7): breaks against the low end, repelled at the high end -
        // the confirm screen quotes exactly this range, never a single invented odd.
        BlockadeMath.BreakOutcome[] band = BlockadesHub.breakOutcomeBand(5, 5, 0);
        assertEquals(BlockadeMath.BreakOutcome.BROKEN, band[0]);
        assertEquals(BlockadeMath.BreakOutcome.REPELLED, band[1]);
    }

    @Test void bandNeverQuotesAnEmptyFleet() {
        // A record with no funded hulls still yields a defined band (the max(1, ...) floor).
        BlockadeMath.BreakOutcome[] band = BlockadesHub.breakOutcomeBand(3, 0, 0);
        assertEquals(BlockadeMath.BreakOutcome.BROKEN, band[0]);
        assertEquals(BlockadeMath.BreakOutcome.BROKEN, band[1]);
    }

    // ------------------------------------------------------------ 1.0.9 tail (re-audit NEW-1 / NEW-2)

    @Test void breakStakesScreenNamesTheB10Gate() {
        // NEW-1: the stakes screen's signpost names the same gate the
        // manager's refusal names - leader or command-rank officer (B10).
        assertTrue(BlockadesHub.BREAK_GATE_LORE.contains("leader"));
        assertTrue(BlockadesHub.BREAK_GATE_LORE.contains("command-rank officer"));
        assertTrue(BlockadesHub.BREAK_GATE_LORE.contains("B10"));
    }

    @Test void buyoffTargetGoneCoversAbsentAndClosedRecords() {
        // NEW-2: absent record - gone. Closed record (lifted, broken,
        // bought off while the entry sat armed) - gone. Anything still
        // open - TRANSIT included - is a live target.
        assertTrue(BlockadesHub.buyoffTargetGone(null));
        BlockadeRecord closed = new BlockadeRecord();
        closed.state = "CLOSED";
        assertTrue(BlockadesHub.buyoffTargetGone(closed));
        BlockadeRecord active = new BlockadeRecord();
        active.state = "ACTIVE";
        assertFalse(BlockadesHub.buyoffTargetGone(active));
        assertFalse(BlockadesHub.buyoffTargetGone(new BlockadeRecord())); // default TRANSIT
    }

    // ------------------------------------------------------------ 1.0.10 (shipped-code audit NEW-2)

    @Test void recordGoneCoversAbsentAndClosedRecords() {
        // The row doors (detail / theirdetail / pooldetail / breakconfirm)
        // judge by the same rule as the armed buy-off: absent OR closed is
        // gone - closed records persist in the store, so byId alone would
        // render a dead row's screen. Open records (TRANSIT included) live.
        assertTrue(BlockadesHub.recordGone(null));
        BlockadeRecord closed = new BlockadeRecord();
        closed.state = "CLOSED";
        assertTrue(BlockadesHub.recordGone(closed));
        BlockadeRecord active = new BlockadeRecord();
        active.state = "ACTIVE";
        assertFalse(BlockadesHub.recordGone(active));
        assertFalse(BlockadesHub.recordGone(new BlockadeRecord())); // default TRANSIT
    }

    @Test void buyoffAndNavigationShareTheOneGoneJudgement() {
        // buyoffTargetGone delegates to recordGone - the two can never drift.
        BlockadeRecord closed = new BlockadeRecord();
        closed.state = "CLOSED";
        BlockadeRecord open = new BlockadeRecord();
        for (BlockadeRecord r : new BlockadeRecord[]{null, closed, open})
            assertEquals(BlockadesHub.recordGone(r), BlockadesHub.buyoffTargetGone(r));
    }
}
