package com.argutus.blockades.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Audit 2026-11-28 fix tests: HIGH-1 latch classification, HIGH-5 idempotency, MED-10 premium claim. */
class AuditFixTest {
    @Test void transientsNeverLatch() {
        assertEquals(HookLatch.Outcome.TRANSIENT, HookLatch.classify(false, false, false, true));
        assertEquals(HookLatch.Outcome.TRANSIENT, HookLatch.classify(true, false, true, true));
        assertEquals(HookLatch.Outcome.TRANSIENT, HookLatch.classify(true, true, false, true));
    }
    @Test void genuinePostEnableFailureHardCaches() {
        assertEquals(HookLatch.Outcome.HARD_FAILED, HookLatch.classify(true, true, true, false));
        assertEquals(HookLatch.Outcome.CONNECTED, HookLatch.classify(true, true, true, true));
    }
    @Test void acceptedOfferNeverPaysTwice() {
        assertTrue(HookLatch.alreadyAccepted(BlockadeMath.OfferState.ACCEPTED));
        assertFalse(HookLatch.alreadyAccepted(BlockadeMath.OfferState.PENDING));
        assertFalse(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.ACCEPTED, 1, 99));
    }
    @Test void premiumClaimableOnlyWhenFundedAndDeposited() {
        assertTrue(HookLatch.premiumClaimable(true, true));
        assertFalse(HookLatch.premiumClaimable(true, false));
        assertFalse(HookLatch.premiumClaimable(false, true));
        assertFalse(HookLatch.premiumClaimable(false, false));
    }
}
