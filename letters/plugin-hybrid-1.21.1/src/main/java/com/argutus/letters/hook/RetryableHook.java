package com.argutus.letters.hook;

/**
 * §L1 / §L16 (install-order independence, the interlock seams) +
 * Audit 2026-11-28 HIGH-1 — the contract the hook retry driver drives,
 * copied from the proven ArgutusNPCs 1.4.2 pattern (RetryableHook +
 * HookRetryDriver). Every hook in this package implements it with the
 * same semantics:
 *
 *   - a TRANSIENT outcome (target plugin absent, or present but not
 *     yet enabled, or its manager() still null) is NEVER cached — the
 *     next attempt retries;
 *   - a GENUINE failure (reflective signature problem against an
 *     ENABLED target whose manager is live) IS cached, with a
 *     distinguishing "HARD FAILURE (cached)" log line, and is terminal;
 *   - success is cached and terminal.
 *
 * attemptConnect() is the hook's existing available(); isConnected()
 * and isHardFailed() read the cached resolution state WITHOUT
 * triggering a new attempt, so the driver can classify the outcome of
 * the attempt it just made via HookRetryMath.
 */
public interface RetryableHook {

    /** Display name for driver log lines (the target plugin / seam). */
    String hookName();

    /** Trigger (or read) a resolution attempt; true when connected. */
    boolean attemptConnect();

    /** True only when resolution has completed successfully. */
    boolean isConnected();

    /** True only when resolution has completed with a cached genuine failure. */
    boolean isHardFailed();
}
