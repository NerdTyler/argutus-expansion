package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LetterRules (SPEC §L2, §L9, §L11, §L15): the record state machine
 * (no path from SEIZED/LOST to DELIVERED), broken-seal law (R66),
 * the Director NEVER list (no mandate state from which a dispatch
 * call is reachable), the §25.11 handicap, the decoy cap (R65) and
 * Tier 0 expiry (R63).
 */
class LetterRulesTest {

    // ------------------------------------------------------------ state machine (§L2, §L15)

    @Test
    void legalTransitionsRunTheLifecycle() {
        assertTrue(LetterRules.canTransition(LetterRules.State.DRAFT, LetterRules.State.IN_TRANSIT));
        assertTrue(LetterRules.canTransition(LetterRules.State.IN_TRANSIT, LetterRules.State.DELIVERED));
        assertTrue(LetterRules.canTransition(LetterRules.State.IN_TRANSIT, LetterRules.State.INTERCEPTED_READ));
        assertTrue(LetterRules.canTransition(LetterRules.State.INTERCEPTED_READ, LetterRules.State.DELIVERED));
        assertTrue(LetterRules.canTransition(LetterRules.State.IN_TRANSIT, LetterRules.State.RETURNED));
        assertTrue(LetterRules.reachable(LetterRules.State.DRAFT, LetterRules.State.DELIVERED));
    }

    @Test
    void noPathFromSeizedOrLostToDelivered() {
        // §L2/§L8.2: a declaration that never arrives never happened.
        assertFalse(LetterRules.canTransition(LetterRules.State.SEIZED, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.canTransition(LetterRules.State.LOST, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.reachable(LetterRules.State.SEIZED, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.reachable(LetterRules.State.LOST, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.reachable(LetterRules.State.RETURNED, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.reachable(LetterRules.State.EXPIRED, LetterRules.State.DELIVERED));
        assertFalse(LetterRules.reachable(LetterRules.State.DELIVERED, LetterRules.State.IN_TRANSIT));
        assertTrue(LetterRules.isTerminal(LetterRules.State.SEIZED));
        assertTrue(LetterRules.isTerminal(LetterRules.State.DELIVERED));
        assertFalse(LetterRules.isTerminal(LetterRules.State.IN_TRANSIT));
    }

    // ------------------------------------------------------------ seals (§L9.3, R66)

    @Test
    void brokenSealVoidsTheBonusNeverTheAct_R66() {
        assertTrue(LetterRules.actStandsUnderSeal(LetterMath.SealState.BROKEN)); // the declaration STANDS
        assertFalse(LetterRules.actVoidInFull(LetterMath.SealState.BROKEN));
        assertTrue(LetterRules.actStandsUnderSeal(LetterMath.SealState.INTACT));
    }

    @Test
    void forgedSealVoidsTheActInFull() {
        assertFalse(LetterRules.actStandsUnderSeal(LetterMath.SealState.FORGED));
        assertTrue(LetterRules.actVoidInFull(LetterMath.SealState.FORGED)); // the act never happened (§L9.3)
    }

    // ------------------------------------------------------------ Director NEVER (§L11, §L15)

    @Test
    void directorNeverDispatchesUnderAnyMandate() {
        // No mandate state from which a dispatch call is reachable — swept exhaustively.
        for (String mandate : new String[]{"ADVISOR", "STEWARD", "VICEROY", "NONE", "", "advisor", null}) {
            for (int tier : new int[]{0, 1, 2}) {
                for (String inst : new String[]{"DECLARATION", "FINAL_ULTIMATUM", "ULTIMATUM", "TREATY", "NONE"}) {
                    assertFalse(LetterRules.directorMayDispatch(true, mandate, tier, inst),
                            mandate + "/" + tier + "/" + inst);
                }
            }
        }
        // a human's own dispatch is not this predicate's business
        assertTrue(LetterRules.directorMayDispatch(false, "NONE", 2, "DECLARATION"));
    }

    @Test
    void advisorDirectorMayDraftOnly() {
        assertTrue(LetterRules.directorMayDraft(true, "ADVISOR"));   // drafts into the leader's outbox (§L11)
        assertFalse(LetterRules.directorMayDraft(true, "STEWARD"));  // Steward/Viceroy change nothing here
        assertFalse(LetterRules.directorMayDraft(true, "VICEROY"));
        assertFalse(LetterRules.directorMayDraft(true, "NONE"));
        assertTrue(LetterRules.directorMayDraft(false, "NONE"));     // humans draft freely
    }

    // ------------------------------------------------------------ handicap (§L11, §L8.6)

    @Test
    void npcOffensiveInterceptAgainstPlayersIsBarred() {
        assertFalse(LetterRules.offensiveInterceptAllowed(true, true));   // NPC vs player courier: NEVER
        assertTrue(LetterRules.offensiveInterceptAllowed(true, false));   // NPC vs NPC: the sim may fight itself
        assertTrue(LetterRules.offensiveInterceptAllowed(false, true));   // player agents vs NPC couriers: no limit
        assertTrue(LetterRules.offensiveInterceptAllowed(false, false));
    }

    @Test
    void npcLetterShareIsAPersonaShare() {
        assertTrue(LetterRules.npcChoosesLetterForm(0.7, 0.69));
        assertFalse(LetterRules.npcChoosesLetterForm(0.7, 0.7));
        assertFalse(LetterRules.npcChoosesLetterForm(0.7, 0.99));
        assertTrue(LetterRules.npcChoosesLetterForm(1.0, 0.99));
        assertFalse(LetterRules.npcChoosesLetterForm(0.0, 0.0));
    }

    // ------------------------------------------------------------ decoys & expiry (R63, R65)

    @Test
    void decoyCapStandsAtThree_R65() {
        assertTrue(LetterRules.decoyAllowed(0, 3));
        assertTrue(LetterRules.decoyAllowed(2, 3));
        assertFalse(LetterRules.decoyAllowed(3, 3));
        assertFalse(LetterRules.decoyAllowed(4, 3));
        assertFalse(LetterRules.decoyMayCarryTier2Effect(true));  // a decoy never carries an instrument (§L8.4)
        assertTrue(LetterRules.decoyMayCarryTier2Effect(false));
    }

    @Test
    void tier0MailExpiresAtThirtyDays_R63() {
        long dispatch = 1_700_000_000_000L;
        long day = LetterMath.DAY_MILLIS;
        assertFalse(LetterRules.tier0Expired(dispatch, dispatch + 29 * day, 30, LetterRules.State.IN_TRANSIT));
        assertTrue(LetterRules.tier0Expired(dispatch, dispatch + 30 * day, 30, LetterRules.State.IN_TRANSIT));
        assertTrue(LetterRules.tier0Expired(dispatch, dispatch + 90 * day, 30, LetterRules.State.DRAFT));
        // delivered mail is not "undelivered" — it never expires out of the inbox
        assertFalse(LetterRules.tier0Expired(dispatch, dispatch + 90 * day, 30, LetterRules.State.DELIVERED));
    }

    @Test
    void unansweredOffersLapse() {
        long dispatch = 1_700_000_000_000L;
        long day = LetterMath.DAY_MILLIS;
        assertFalse(LetterRules.offerExpired(dispatch, dispatch + 6 * day, 7, LetterRules.State.DELIVERED, false));
        assertTrue(LetterRules.offerExpired(dispatch, dispatch + 7 * day, 7, LetterRules.State.DELIVERED, false));
        assertFalse(LetterRules.offerExpired(dispatch, dispatch + 30 * day, 7, LetterRules.State.DELIVERED, true)); // answered
    }

    // ------------------------------------------------------------ the §L8.2 fog (1.0.4, PD-3)

    @Test
    void presentedStateFogsOnlyTheInterception() {
        // The one reader-facing state rule: an intercepted-read letter
        // presents as IN_TRANSIT; every other state presents as itself,
        // so no surface can name the interception the fog hides.
        assertEquals("IN_TRANSIT", LetterRules.presentedState("INTERCEPTED_READ"));
        assertEquals("IN_TRANSIT", LetterRules.presentedState("IN_TRANSIT"));
        assertEquals("DELIVERED", LetterRules.presentedState("DELIVERED"));
        assertEquals("DRAFT", LetterRules.presentedState("DRAFT"));
        assertEquals("SEIZED", LetterRules.presentedState("SEIZED"));
        assertEquals("LOST", LetterRules.presentedState("LOST"));
        assertEquals("RETURNED", LetterRules.presentedState("RETURNED"));
        assertEquals("EXPIRED", LetterRules.presentedState("EXPIRED"));
    }

    // ------------------------------------------------------------ Annals forms (§L7.6)

    @Test
    void annalsRecordsTheFormPermanently() {
        assertEquals("declared without warning", LetterRules.annalsFormFor("INSTANT", false, false));
        assertEquals("declared by letter, seal intact, warning given", LetterRules.annalsFormFor("LETTER", true, true));
        assertEquals("declared by letter, delivered under a broken seal", LetterRules.annalsFormFor("LETTER", false, true));
        assertTrue(LetterRules.annalsFormFor("LETTER", true, false).contains("ambush"));
    }
}
