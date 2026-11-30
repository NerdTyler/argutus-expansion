package com.argutus.tournaments.logic;

/**
 * The text leg's two-invocation arm rule (1.0.10, flowtrain audit
 * NEW-A/NEW-B). The GUI hub's destructive acts have been armed
 * since 1.0.8 — a first click arms, a second inside 30 seconds
 * confirms, and a stale arm neither renders nor fires (its
 * ARM_TIMEOUT_MS). The text leg's cancel arm, added in 1.0.3,
 * never got the timestamp: it was a bare tournament id in a map,
 * so an arm set in one sitting fired on a single invocation in a
 * later one — the S9 defect surviving on the text leg — and text
 * forfeit had no arm at all (NEW-A).
 *
 * The rule now lives here, once, for both text arms (cancel and
 * forfeit): an arm names its tournament and its arming instant,
 * and it confirms only inside the hub's own 30-second window,
 * judged through PromptMath.expired so the stack keeps ONE expiry
 * rule. The command clears both arms on quit.
 */
public final class ArmMath {

    private ArmMath() {}

    /** The text arm window — the GUI hub's ARM_TIMEOUT_MS, mirrored. */
    public static final long ARM_TIMEOUT_MS = 30_000L;

    /** One armed confirmation: the tournament it arms, and when (epoch millis). */
    public record Arm(String tournamentId, long armedAtMillis) {}

    /**
     * True when this arm can confirm an act on {@code tournamentId}
     * right now: the arm exists, it names THIS tournament (an arm
     * set on one card never fires on another), and it is inside its
     * window. A stale arm is simply not fresh — the caller's next
     * invocation re-arms and re-discloses.
     */
    public static boolean fresh(Arm arm, String tournamentId, long nowMillis) {
        return arm != null && tournamentId != null && tournamentId.equals(arm.tournamentId())
                && !PromptMath.expired(arm.armedAtMillis(), nowMillis, ARM_TIMEOUT_MS);
    }
}
