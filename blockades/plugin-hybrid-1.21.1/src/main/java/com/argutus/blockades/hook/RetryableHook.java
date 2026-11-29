package com.argutus.blockades.hook;

/**
 * Audit 2026-11-28 HIGH-1 — the NPCs 1.4.2 contract, copied:
 * a TRANSIENT outcome (target absent / not yet enabled / manager
 * null / Vault present but no economy provider yet) is NEVER
 * cached; only a genuine post-enable reflective signature failure
 * hard-caches, with a distinguishing log line; success caches.
 * attemptConnect() is the hook's existing available()-style call;
 * isConnected()/isHardFailed() read state WITHOUT a new attempt.
 */
public interface RetryableHook {
    String hookName();
    boolean attemptConnect();
    boolean isConnected();
    boolean isHardFailed();
}
