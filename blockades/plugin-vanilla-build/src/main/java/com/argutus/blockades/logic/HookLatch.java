package com.argutus.blockades.logic;

/** Pure classification for HIGH-1 hook resolution (NPCs 1.4.2 pattern). */
public final class HookLatch {
    private HookLatch() {}
    public enum Outcome { TRANSIENT, CONNECTED, HARD_FAILED }
    public static Outcome classify(boolean present, boolean enabled, boolean managerPresent, boolean reflectiveOk) {
        if (!present || !enabled || !managerPresent) return Outcome.TRANSIENT;
        return reflectiveOk ? Outcome.CONNECTED : Outcome.HARD_FAILED;
    }
    /** A reloaded already-accepted offer must never pay again (HIGH-5). */
    public static boolean alreadyAccepted(BlockadeMath.OfferState state) {
        return state == BlockadeMath.OfferState.ACCEPTED;
    }
    /** Ledger may claim a runner premium only when funded AND the Vault deposit landed (MED-10). */
    public static boolean premiumClaimable(boolean funded, boolean depositSucceeded) {
        return funded && depositSucceeded;
    }
}
