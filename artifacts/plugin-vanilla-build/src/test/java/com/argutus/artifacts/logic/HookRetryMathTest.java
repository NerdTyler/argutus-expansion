package com.argutus.artifacts.logic;

import com.argutus.artifacts.logic.HookRetryMath.State;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** HIGH-1 (1.0.1): the retry-driver decision logic copied from NPCs 1.4.2. */
class HookRetryMathTest {
    @Test void connectedWins() {
        assertEquals(State.CONNECTED, HookRetryMath.afterAttempt(true, true, 1, 40));
    }
    @Test void hardFailureStopsImmediately() {
        assertEquals(State.FAILED, HookRetryMath.afterAttempt(false, true, 1, 40));
    }
    @Test void transientStaysPendingUntilBudgetSpent() {
        assertEquals(State.PENDING, HookRetryMath.afterAttempt(false, false, 1, 40));
        assertEquals(State.EXHAUSTED, HookRetryMath.afterAttempt(false, false, 40, 40));
    }
    @Test void attemptDueOnlyForPending() {
        assertTrue(HookRetryMath.attemptDue(State.PENDING, -1, 0, 300));
        assertFalse(HookRetryMath.attemptDue(State.CONNECTED, -1, 0, 300));
        assertFalse(HookRetryMath.attemptDue(State.PENDING, 100, 200, 300));
        assertTrue(HookRetryMath.attemptDue(State.PENDING, 100, 400, 300));
    }
    @Test void allDoneRequiresEveryTerminal() {
        assertTrue(HookRetryMath.allDone(List.of(State.CONNECTED, State.FAILED, State.EXHAUSTED)));
        assertFalse(HookRetryMath.allDone(List.of(State.CONNECTED, State.PENDING)));
    }
}
