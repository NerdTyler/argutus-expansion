package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.0.10 pins (flowtrain audit NEW-A/NEW-B): the text leg's
 * two-invocation arm — a confirmation lives only inside the GUI
 * hub's own 30-second window, only for the tournament it named.
 * Before 1.0.10 the text cancel arm carried no timestamp (an arm
 * from an earlier sitting fired on one invocation) and text
 * forfeit carried no arm at all.
 */
class ArmMathTest {

    private static final long ARMED_AT = 1_000_000L;

    @Test
    void freshArmConfirmsWithinTheWindow() {
        ArmMath.Arm arm = new ArmMath.Arm("card-1", ARMED_AT);
        assertTrue(ArmMath.fresh(arm, "card-1", ARMED_AT));
        assertTrue(ArmMath.fresh(arm, "card-1", ARMED_AT + 29_999L));
        // The boundary itself is still inside: PromptMath.expired
        // lapses only once MORE than the timeout has passed.
        assertTrue(ArmMath.fresh(arm, "card-1", ARMED_AT + ArmMath.ARM_TIMEOUT_MS));
    }

    @Test
    void staleArmNeverConfirms() {
        // NEW-B: the arm that survived to a fresh sitting. One
        // millisecond past the window it is dead, and an hour past
        // it is just as dead — the next invocation re-arms instead.
        ArmMath.Arm arm = new ArmMath.Arm("card-1", ARMED_AT);
        assertFalse(ArmMath.fresh(arm, "card-1", ARMED_AT + ArmMath.ARM_TIMEOUT_MS + 1));
        assertFalse(ArmMath.fresh(arm, "card-1", ARMED_AT + 3_600_000L));
    }

    @Test
    void armNamesItsTournament() {
        // An arm set on one card cannot confirm an act on another,
        // the invariant the hub's tournament-keyed arm maps keep.
        ArmMath.Arm arm = new ArmMath.Arm("card-1", ARMED_AT);
        assertFalse(ArmMath.fresh(arm, "card-2", ARMED_AT + 1_000L));
        assertFalse(ArmMath.fresh(arm, null, ARMED_AT + 1_000L));
        assertFalse(ArmMath.fresh(null, "card-1", ARMED_AT + 1_000L));
    }
}
