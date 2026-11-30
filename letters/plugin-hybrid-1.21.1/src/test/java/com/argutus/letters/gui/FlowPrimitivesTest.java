package com.argutus.letters.gui;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.0.6 GUI-flow primitives, pinned pure: the chat-capture expiry
 * (S6 — an armed prompt is bounded; an expired line passes as ordinary
 * chat) and the fee rendering every surface shares (L1 — the fee is
 * printed at the point of action, exactly, with no trailing-zero noise).
 * 1.0.7 adds the re-audit tail pins: draft dispatch choices belong to
 * ONE draft (NEW-1) and the expiry wake-up applies only to the capture
 * that armed it (NEW-2).
 */
class FlowPrimitivesTest {

    @Test
    void captureExpiresAfterTheTtl() {
        long armed = 1_000_000L;
        assertFalse(LettersHub.inputExpired(armed, armed));
        assertFalse(LettersHub.inputExpired(armed, armed + LettersHub.INPUT_TTL_MILLIS));
        assertTrue(LettersHub.inputExpired(armed, armed + LettersHub.INPUT_TTL_MILLIS + 1));
    }

    @Test
    void draftChoicesBelongToOneDraft() {
        Map<UUID, Map<String, LettersHub.DraftSend>> store = new HashMap<>();
        UUID player = UUID.randomUUID();
        LettersHub.DraftSend a = LettersHub.draftSendIn(store, player, "L-1");
        a.channel = "CONTRACT_COURIER";
        a.sealed = true;
        a.escort = 0.5;
        // A different draft of the same player starts from the defaults —
        // nothing chosen for L-1 bleeds into L-2 (re-audit NEW-1).
        LettersHub.DraftSend b = LettersHub.draftSendIn(store, player, "L-2");
        assertEquals("NPC_COURIER", b.channel);
        assertFalse(b.sealed);
        assertEquals(0.0, b.escort);
        // L-1 keeps its own choices; peeking never creates or mutates.
        assertEquals("CONTRACT_COURIER", LettersHub.draftSendPeekIn(store, player, "L-1").channel);
        assertEquals("NPC_COURIER", LettersHub.draftSendPeekIn(store, player, "L-3").channel);
        // Clearing one draft (dispatched / discarded) forgets only that draft.
        b.escort = 0.25;
        LettersHub.draftSendClearIn(store, player, "L-1");
        assertEquals("NPC_COURIER", LettersHub.draftSendPeekIn(store, player, "L-1").channel);
        assertEquals(0.25, LettersHub.draftSendPeekIn(store, player, "L-2").escort);
    }

    @Test
    void expiryWakeUpAppliesOnlyToTheSameCapture() {
        long armed = 1_000_000L;
        long past = armed + LettersHub.INPUT_TTL_MILLIS + 1;
        // The same capture, past its TTL: the wake-up disarms + announces.
        assertTrue(LettersHub.expiryApplies("body", armed, "body", armed, past));
        // Not yet lapsed: no announcement.
        assertFalse(LettersHub.expiryApplies("body", armed, "body", armed, armed + LettersHub.INPUT_TTL_MILLIS));
        // Consumed or cancelled: nothing armed, nothing announced.
        assertFalse(LettersHub.expiryApplies("body", armed, null, 0L, past));
        // Replaced by a newer capture of the same mode: the stale
        // wake-up must not disarm (or announce) the fresh prompt.
        assertFalse(LettersHub.expiryApplies("body", armed, "body", armed + 5_000L, past));
        // A different capture entirely: not this wake-up's business.
        assertFalse(LettersHub.expiryApplies("body", armed, "sealmark", armed, past));
    }

    @Test
    void feesPrintExactly() {
        assertEquals("10", LettersHub.fmtFee(10.0));
        assertEquals("17.5", LettersHub.fmtFee(17.5));
        assertEquals("12.25", LettersHub.fmtFee(12.25));
        assertEquals("0", LettersHub.fmtFee(0.0));
    }

    @Test
    void readPanelWrapsLongText() {
        // Width 7: "one two" fills a line exactly; "three", "four",
        // "five" and "six" can share with nothing (5+1+4, 4+1+4 and
        // 4+1+3 all exceed 7) — five lines is the only greedy packing.
        var lines = LettersHub.wrap("one two three four five six", 7);
        assertEquals(5, lines.size());
        assertEquals("one two", lines.get(0));
        assertEquals("three", lines.get(1));
        assertEquals("six", lines.get(4));
        assertTrue(LettersHub.wrap("", 44).isEmpty());
    }
}
