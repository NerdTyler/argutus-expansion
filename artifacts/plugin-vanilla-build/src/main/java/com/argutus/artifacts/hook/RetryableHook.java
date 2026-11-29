package com.argutus.artifacts.hook;

/**
 * Audit sweep 1.0.1 (HIGH-1) — the contract copied from ArgutusNPCs
 * 1.4.2's proven RetryableHook. Every hook in this package implements
 * it with the same semantics:
 *
 *   - a TRANSIENT outcome (target plugin absent, present but not yet
 *     enabled, its manager() still null, or Vault present with no
 *     economy provider registered yet) is NEVER cached — the next
 *     attempt retries;
 *   - a GENUINE failure (reflective signature problem against an
 *     ENABLED target whose manager is live) IS cached, with a
 *     distinguishing HARD-CACHED log line, and is terminal;
 *   - success is cached and terminal.
 *
 * attemptConnect() is the hook's existing available(); isConnected()
 * and isHardFailed() read the cached resolution state WITHOUT
 * triggering a new attempt, so the retry driver can classify the
 * outcome of the attempt it just made via HookRetryMath.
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
