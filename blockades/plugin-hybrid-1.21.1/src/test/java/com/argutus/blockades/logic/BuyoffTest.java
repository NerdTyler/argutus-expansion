package com.argutus.blockades.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SPEC B13 test 8 - buy-off hygiene (R68): acceptance is a state
 * transition on a PENDING, unexpired offer; an expired offer can
 * never be accepted; immunity blocks re-commit inside its window.
 * The exact-amount treasury transfer itself rides FactionsHook.
 * transfer (balance-checked, all-or-nothing) and is asserted at the
 * manager level by construction - here the state machine.
 */
class BuyoffTest {

    @Test void pendingUnexpiredOfferIsAcceptable() {
        assertTrue(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.PENDING, 10, 13));
        assertTrue(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.PENDING, 13, 13)); // expiry day itself
    }

    @Test void expiredOfferCannotBeAccepted() {
        assertEquals(BlockadeMath.OfferState.EXPIRED,
                BlockadeMath.offerStateOnDay(BlockadeMath.OfferState.PENDING, 14, 13));
        assertFalse(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.EXPIRED, 14, 13));
        assertFalse(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.PENDING, 14, 13));
    }

    @Test void settledOffersNeverReopen() {
        for (BlockadeMath.OfferState s : new BlockadeMath.OfferState[]{
                BlockadeMath.OfferState.ACCEPTED, BlockadeMath.OfferState.DECLINED,
                BlockadeMath.OfferState.RETRACTED}) { // 1.0.8: a retracted offer is settled too
            assertFalse(BlockadeMath.offerAcceptable(s, 10, 13));
            assertEquals(s, BlockadeMath.offerStateOnDay(s, 99, 13)); // expiry never rewrites a settled offer
        }
    }

    /** 1.0.8 (S6): only a PENDING offer can be retracted - settled and expired offers are closed history. */
    @Test void onlyPendingOffersAreRetractable() {
        assertTrue(BlockadeMath.offerRetractable(BlockadeMath.OfferState.PENDING));
        for (BlockadeMath.OfferState s : new BlockadeMath.OfferState[]{
                BlockadeMath.OfferState.ACCEPTED, BlockadeMath.OfferState.DECLINED,
                BlockadeMath.OfferState.EXPIRED, BlockadeMath.OfferState.RETRACTED}) {
            assertFalse(BlockadeMath.offerRetractable(s));
        }
    }

    @Test void immunityWindowBlocksRecommit() {
        // Bought off on day 10 with 7 immunity days: immune while today < 17.
        assertTrue(BlockadeMath.immunityActive(17, 10));
        assertTrue(BlockadeMath.immunityActive(17, 16));
        assertFalse(BlockadeMath.immunityActive(17, 17));
        assertFalse(BlockadeMath.immunityActive(0, 10)); // no immunity recorded
    }

    @Test void noSumCompelsAcceptance() {
        // R68 is structural: acceptability depends ONLY on state + expiry.
        // There is no amount parameter anywhere in the state machine -
        // a bigger offer changes nothing about whether it may be refused.
        assertTrue(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.PENDING, 1, 3));
        assertFalse(BlockadeMath.offerAcceptable(BlockadeMath.OfferState.DECLINED, 1, 3));
    }
}
