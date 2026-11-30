package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
/**
 * Parity law (2026-11-29 audit V1): the R59 execution gate is ONE predicate —
 * SchemeMath.mayExecute — consulted by the text /schemes execute leg AND the
 * GUI EXECUTE dispatch/render. These tests pin the gate itself: the authorizer
 * may execute, the faction leader may execute in their place, and NO other
 * scheme-authority officer may — the exact case the GUI leg used to allow.
 */
class ParityGateTest {

    private static final String AUTHORIZER = "11111111-1111-1111-1111-111111111111";
    private static final String OFFICER = "22222222-2222-2222-2222-222222222222";
    private static final String LEADER = "33333333-3333-3333-3333-333333333333";

    @Test void authorizerMayExecute() {
        assertTrue(SchemeMath.mayExecute(AUTHORIZER, AUTHORIZER, false));
    }

    @Test void leaderMayExecuteInTheAuthorizersPlace() {
        assertTrue(SchemeMath.mayExecute(AUTHORIZER, LEADER, true));
        // A leader who is also the authorizer trivially qualifies.
        assertTrue(SchemeMath.mayExecute(LEADER, LEADER, true));
    }

    @Test void mereAuthorityOfficerMayNotExecute() {
        // The V1 hole: an officer with scheme authority (rank >= gate) who is
        // neither the signer nor the leader was refused by text, allowed by GUI.
        assertFalse(SchemeMath.mayExecute(AUTHORIZER, OFFICER, false));
    }

    @Test void nobodyAnonymousExecutes() {
        assertFalse(SchemeMath.mayExecute(AUTHORIZER, null, false));
        assertFalse(SchemeMath.mayExecute(AUTHORIZER, "", false));
        assertFalse(SchemeMath.mayExecute(AUTHORIZER, " ", true));
        // A blank authorizer key (unsigned record) matches no blank actor.
        assertFalse(SchemeMath.mayExecute("", OFFICER, false));
        assertFalse(SchemeMath.mayExecute(null, OFFICER, false));
    }
}
