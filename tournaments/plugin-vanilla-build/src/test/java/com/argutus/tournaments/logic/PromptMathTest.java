package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.0.8 pins (GUI-flow audit S2): the chat-capture rules — one
 * cancel word, one timeout — that every hub prompt now honours.
 */
class PromptMathTest {

    @Test
    void cancelWordIsTrimmedAndCaseInsensitive() {
        assertTrue(PromptMath.isCancel("cancel"));
        assertTrue(PromptMath.isCancel("CANCEL"));
        assertTrue(PromptMath.isCancel("  Cancel  "));
        // Anything else is input, never a silent cancellation.
        assertFalse(PromptMath.isCancel("cancel please"));
        assertFalse(PromptMath.isCancel("cance"));
        assertFalse(PromptMath.isCancel(""));
        assertFalse(PromptMath.isCancel(null));
    }

    @Test
    void renownSearchArmsWithoutASelection() {
        // 1.0.9 (GUI-flow re-audit NEW-1): the Renown panel is
        // reachable straight from the hub with no card ever opened,
        // so its search click must be exempt from the hub's
        // no-selection guard — otherwise it is silently dead.
        assertTrue(PromptMath.needsNoSelection("renownprompt"));
        // Every other prompt acts on a card and keeps the guard.
        assertFalse(PromptMath.needsNoSelection("championprompt"));
        assertFalse(PromptMath.needsNoSelection("championwithdrawprompt"));
        assertFalse(PromptMath.needsNoSelection("betoutprompt"));
        assertFalse(PromptMath.needsNoSelection("betbout:1:2"));
        assertFalse(PromptMath.needsNoSelection("nav:HUB"));
        assertFalse(PromptMath.needsNoSelection(""));
        assertFalse(PromptMath.needsNoSelection(null));
    }

    @Test
    void promptExpiresOnlyAfterTheTimeout() {
        long armedAt = 1_000_000L;
        long timeout = 60_000L;
        assertFalse(PromptMath.expired(armedAt, armedAt, timeout));
        assertFalse(PromptMath.expired(armedAt, armedAt + timeout, timeout));
        assertTrue(PromptMath.expired(armedAt, armedAt + timeout + 1, timeout));
        // A clock reading before the arming instant never expires a prompt.
        assertFalse(PromptMath.expired(armedAt, armedAt - 5_000L, timeout));
    }
}
