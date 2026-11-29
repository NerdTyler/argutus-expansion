package com.argutus.schemes.hook;

/**
 * Audit fix 1.0.1 (HIGH-1) — the hook contract, mirroring
 * ArgutusNPCs 1.4.2's RetryableHook. Every hook in this package
 * implements it with the same semantics:
 *
 *   - a TRANSIENT outcome (target plugin absent, or present but
 *     not yet enabled, or its manager still null) is NEVER cached
 *     — the next attempt retries;
 *   - a GENUINE failure (reflective signature problem against an
 *     ENABLED target) IS cached, with a distinguishing HARD-FAILED
 *     log line, and is terminal;
 *   - success is cached and terminal.
 *
 * attemptConnect() is the hook's existing available();
 * isConnected() and isHardFailed() read the cached resolution
 * state WITHOUT triggering a new attempt. Resolution state lives
 * in a {@link HookLatch}.
 */
public interface RetryableHook {

    /** Display name for log lines (the target plugin / seam). */
    String hookName();

    /** Trigger (or read) a resolution attempt; true when connected. */
    boolean attemptConnect();

    /** True only when resolution has completed successfully. */
    boolean isConnected();

    /** True only when resolution has completed with a cached genuine failure. */
    boolean isHardFailed();
}
