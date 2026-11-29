package com.argutus.schemes.hook;

/**
 * Audit fix 1.0.1 (HIGH-1) — the resolution state machine every hook
 * in this package shares, pure logic (no Bukkit) so the discipline
 * is unit-tested. It encodes the ArgutusNPCs 1.4.2 rule set:
 *
 *   - a TRANSIENT outcome (target plugin absent, present but not
 *     yet enabled, or its manager() still null) is NEVER latched —
 *     the latch stays PENDING and the next call retries;
 *   - SUCCESS latches CONNECTED (terminal);
 *   - only a GENUINE failure — a reflective signature problem
 *     against an ENABLED target — may latch HARD_FAILED (terminal),
 *     and the hook logs it with a distinguishing HARD-FAILED line.
 *
 * Because transients never latch, an enable-path available() call
 * can never poison hook state (the audit's amplifier): it merely
 * records a transient miss.
 */
public final class HookLatch {

    public enum State { PENDING, CONNECTED, HARD_FAILED }

    private State state = State.PENDING;
    private int transientAttempts;

    public State state() { return state; }
    public boolean isPending() { return state == State.PENDING; }
    public boolean isConnected() { return state == State.CONNECTED; }
    public boolean isHardFailed() { return state == State.HARD_FAILED; }
    public boolean isSettled() { return state != State.PENDING; }

    /**
     * Record one transient miss. NEVER settles the latch.
     * Returns true exactly once — on the first transient miss — so
     * the caller can log the transient once instead of every call.
     */
    public boolean noteTransient() {
        if (state != State.PENDING) return false;
        return transientAttempts++ == 0;
    }

    public int transientAttempts() { return transientAttempts; }

    /** Latch success. Terminal: later transient/failure notes cannot move it. */
    public void connect() { if (state == State.PENDING) state = State.CONNECTED; }

    /** Latch a genuine post-enable reflective failure. Terminal. */
    public void hardFail() { if (state == State.PENDING) state = State.HARD_FAILED; }
}
