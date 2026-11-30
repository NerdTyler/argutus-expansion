package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
/** Chat-prompt rules (GUI-flow fix 1.0.6, §S19): expiry, cancel, and the
 *  bribe-ask parse that replaced the silent DEFECT default. */
class ChatPromptTest {

    @Test void promptExpiresAtTheWindow() {
        long armed = 1_000_000L;
        assertFalse(ChatPrompt.expired(armed, armed));
        assertFalse(ChatPrompt.expired(armed, armed + ChatPrompt.TTL_MILLIS - 1));
        assertTrue(ChatPrompt.expired(armed, armed + ChatPrompt.TTL_MILLIS));
        assertTrue(ChatPrompt.expired(armed, armed + ChatPrompt.TTL_MILLIS * 60));
    }

    @Test void neverArmedCountsAsExpired() {
        // A zero/negative stamp can never consume a chat message.
        assertTrue(ChatPrompt.expired(0, 5_000L));
        assertTrue(ChatPrompt.expired(-1, 5_000L));
    }

    @Test void cancelIsTheWholeMessage() {
        assertTrue(ChatPrompt.isCancel("cancel"));
        assertTrue(ChatPrompt.isCancel("  Cancel "));
        assertFalse(ChatPrompt.isCancel("cancel the hunt"));
        assertFalse(ChatPrompt.isCancel(""));
        assertFalse(ChatPrompt.isCancel(null));
    }

    @Test void bribeAskParsesExactAsksAndShorthands() {
        assertEquals("DEFECT", ChatPrompt.parseBribeAsk("DEFECT"));
        assertEquals("DEFECT", ChatPrompt.parseBribeAsk("defect"));
        assertEquals("STAND_DOWN", ChatPrompt.parseBribeAsk("STAND_DOWN"));
        assertEquals("STAND_DOWN", ChatPrompt.parseBribeAsk("stand down"));
        assertEquals("STAND_DOWN", ChatPrompt.parseBribeAsk("STAND"));
        assertEquals("LISTENING_POST", ChatPrompt.parseBribeAsk("LISTENING_POST"));
        assertEquals("LISTENING_POST", ChatPrompt.parseBribeAsk("listening post"));
        assertEquals("LISTENING_POST", ChatPrompt.parseBribeAsk("LISTEN"));
    }

    @Test void bribeAskNeverGuessesDefect() {
        // The pre-fix rule: anything not containing STAND/LISTEN became
        // DEFECT — including typos and sentences merely mentioning it.
        assertNull(ChatPrompt.parseBribeAsk("defect later"));
        assertNull(ChatPrompt.parseBribeAsk("defct"));
        assertNull(ChatPrompt.parseBribeAsk("whatever"));
        assertNull(ChatPrompt.parseBribeAsk(""));
        assertNull(ChatPrompt.parseBribeAsk(null));
    }

    // ---- Bribe-step completion (tail fix, 1.0.7): resume re-enters the
    // steps a lapsed prompt left unfinished, and only those.

    @Test void expiredPricePromptIsReaskedOnResume() {
        // The NEW-1 face: the price prompt lapsed, nothing was entered —
        // the step owed is the price, so resume re-enters it instead of
        // walking on to the asset step.
        assertEquals("bribeprice", ChatPrompt.bribePromptOwed(false, false));
    }

    @Test void expiredAskPromptIsReaskedOnResume() {
        // Price landed, the ask prompt lapsed: only the ask is owed —
        // the DEFECT field default is not a choice the player made.
        assertEquals("bribeask", ChatPrompt.bribePromptOwed(true, false));
    }

    @Test void completedStepsAreNotReasked() {
        // Both terms entered: nothing is owed, the flow advances and
        // the signing screen may render.
        assertNull(ChatPrompt.bribePromptOwed(true, true));
    }

    @Test void priceIsAlwaysTheFirstStepOwed() {
        // Even in the (unreachable-by-construction) state where an ask
        // stands without a price, the price is judged first — a bribe
        // is never complete on half its terms, in either order.
        assertEquals("bribeprice", ChatPrompt.bribePromptOwed(false, true));
    }
}
