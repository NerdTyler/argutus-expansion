package com.argutus.schemes.gui;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
/** Wizard pick invalidation (audit fix, 1.0.8): the later picks are
 *  cleared by ONE rule — StartFlow.clearLaterPicks — behind both
 *  transitions that invalidate them: a type change (S7) and, since
 *  1.0.8, a target change. Before the target leg existed, an officer
 *  picked against faction A (with bribe terms typed for them) could
 *  be carried onto a signing screen against faction B. */
class StartFlowTest {

    /** A flow standing deep in the wizard: object picked, asset and mode
     *  chosen, bribe terms entered for the picked player. */
    private SchemesHub.StartFlow pickedFlow() {
        var fl = new SchemesHub.StartFlow();
        fl.type = "SWAY";
        fl.targetId = "faction-b"; fl.targetName = "B";
        fl.objectKey = "officer-1"; fl.objectName = "Officer One";
        fl.assetKind = "PLAYER_PERSONAL"; fl.assetChosen = true;
        fl.executionMode = "PRE_AUTHORIZED"; fl.modeChosen = true;
        fl.bribePrice = 250; fl.bribeAsk = "STAND_DOWN";
        fl.bribeFlow = true; fl.bribePriceEntered = true; fl.bribeAskEntered = true;
        return fl;
    }

    @Test void clearLaterPicksResetsEveryLaterStep() {
        var fl = pickedFlow();
        fl.clearLaterPicks();
        assertEquals("", fl.objectKey);
        assertEquals("", fl.objectName);
        assertEquals("CITIZEN_AGENT", fl.assetKind);
        assertFalse(fl.assetChosen);
        assertEquals("CONFIRM_AT_READY", fl.executionMode);
        assertFalse(fl.modeChosen);
        // The bribe terms AND their completion state clear together —
        // a cleared price with a surviving "entered" flag would let the
        // flow sign on terms never typed for the new target (the 1.0.7
        // tail defect, one transition over).
        assertEquals(0, fl.bribePrice);
        assertEquals("DEFECT", fl.bribeAsk);
        assertFalse(fl.bribeFlow);
        assertFalse(fl.bribePriceEntered);
        assertFalse(fl.bribeAskEntered);
    }

    @Test void clearBribeTermsResetsExactlyTheTermSet() {
        // 1.0.9: the term set has one home. Clearing it (the different-
        // object pick) resets the price, the ask and both entered flags —
        // and nothing else: the object the terms were re-typed against,
        // the asset/mode picks and the bribe-flow shape all stand, and
        // bribeFlow itself is the pick's own write, not the clear's.
        var fl = pickedFlow();
        fl.clearBribeTerms();
        assertEquals(0, fl.bribePrice);
        assertEquals("DEFECT", fl.bribeAsk);
        assertFalse(fl.bribePriceEntered);
        assertFalse(fl.bribeAskEntered);
        assertEquals("officer-1", fl.objectKey);
        assertEquals("PLAYER_PERSONAL", fl.assetKind);
        assertTrue(fl.assetChosen);
        assertEquals("PRE_AUTHORIZED", fl.executionMode);
        assertTrue(fl.bribeFlow);
    }

    @Test void clearLaterPicksLeavesTypeAndTargetAlone() {
        // The transitions own type/target: the type change nulls the
        // target itself before clearing; the target change writes the
        // new target after clearing. The shared clear touches neither,
        // so neither transition can lose the pick it just made.
        var fl = pickedFlow();
        fl.clearLaterPicks();
        assertEquals("SWAY", fl.type);
        assertEquals("faction-b", fl.targetId);
        assertEquals("B", fl.targetName);
    }
}
