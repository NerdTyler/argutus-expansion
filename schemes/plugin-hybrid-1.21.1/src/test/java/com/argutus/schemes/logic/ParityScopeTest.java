package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath.Type;
/**
 * Parity law (2026-11-29 FULL audit V3/V4/V5): the scoping rules both legs
 * share — the start grammar's object position (V3), the per-act completion
 * predicates (V4), and the execution-mode rule (V5).
 *
 * V5's NAMED CHOICE: PRE_AUTHORIZED is an assassination signature (R59).
 * The engine reads executionMode only for Assassination and the GUI offers
 * the mode choice only there, so the signature is refused for every other
 * kind in the shared path (SchemeMath.executionModeError, consulted by
 * SchemesManager.startScheme) rather than stored as record data the text
 * leg could mint and no rule ever reads. Tyler may reverse this by ruling;
 * the refusal is one predicate, so reversal is one edit.
 */
class ParityScopeTest {

    // ---- V3: the object position exists only for kinds that have an object ----

    @Test void undermineTakesNoObject() {
        // The GUI wizard skips the object step for Undermine entirely; the
        // text grammar consumes no token for it either (the next token is
        // the asset). A notable-named token after an Undermine target is
        // therefore never judged or stored as an "object".
        assertFalse(SchemeMath.takesObject(Type.UNDERMINE));
        assertFalse(SchemeMath.takesObject(Type.HUNT)); // hunts never ride the start grammar
    }

    @Test void objectKindsTakeAnObject() {
        assertTrue(SchemeMath.takesObject(Type.FABRICATE));     // the claim key
        assertTrue(SchemeMath.takesObject(Type.SWAY));          // the notable key
        assertTrue(SchemeMath.takesObject(Type.ASSASSINATION)); // the notable key
    }

    // ---- V5: PRE_AUTHORIZED is an assassination-only signature ----

    @Test void preAuthorizedIsLawfulForAssassinationOnly() {
        assertNull(SchemeMath.executionModeError(Type.ASSASSINATION, "PRE_AUTHORIZED"));
        assertNotNull(SchemeMath.executionModeError(Type.FABRICATE, "PRE_AUTHORIZED"));
        assertNotNull(SchemeMath.executionModeError(Type.SWAY, "PRE_AUTHORIZED"));
        assertNotNull(SchemeMath.executionModeError(Type.UNDERMINE, "PRE_AUTHORIZED"));
        assertNotNull(SchemeMath.executionModeError(Type.HUNT, "PRE_AUTHORIZED"));
    }

    @Test void confirmAtReadyIsLawfulForEveryKind() {
        for (Type t : Type.values()) {
            assertNull(SchemeMath.executionModeError(t, "CONFIRM_AT_READY"));
            assertNull(SchemeMath.executionModeError(t, null)); // an unset mode records the default
            assertNull(SchemeMath.executionModeError(t, ""));
        }
    }

    // ---- V4: the per-act actionable predicates completion is scoped by ----

    @Test void abortableIsExactlyTheRidingStates() {
        assertTrue(SchemeMath.abortable("RUNNING"));
        assertTrue(SchemeMath.abortable("READY"));
        assertFalse(SchemeMath.abortable("EXECUTED"));
        assertFalse(SchemeMath.abortable("EXPOSED"));
        assertFalse(SchemeMath.abortable("ABORTED"));
        assertFalse(SchemeMath.abortable("SPENT"));
    }

    @Test void executableMirrorsTheManagerStateGates() {
        // FABRICATE / ASSASSINATION execute at READY — and only there.
        assertTrue(SchemeMath.executable("FABRICATE", "READY", false));
        assertTrue(SchemeMath.executable("ASSASSINATION", "READY", false));
        assertFalse(SchemeMath.executable("FABRICATE", "RUNNING", false));
        assertFalse(SchemeMath.executable("ASSASSINATION", "EXECUTED", false));
        // UNDER MINE and HUNT have no execution act at any state.
        assertFalse(SchemeMath.executable("UNDERMINE", "READY", false));
        assertFalse(SchemeMath.executable("HUNT", "READY", false));
        // A turned SWAY in its EXECUTED record: text execute doubles as
        // activate-with-DEFECT, so it belongs to execute's pool too.
        assertTrue(SchemeMath.executable("SWAY", "EXECUTED", true));
        assertFalse(SchemeMath.executable("SWAY", "EXECUTED", false));
        assertFalse(SchemeMath.executable("SWAY", "READY", true));
    }

    @Test void activatableIsExactlyTheTurnedSway() {
        assertTrue(SchemeMath.activatable("SWAY", "EXECUTED", true));
        assertFalse(SchemeMath.activatable("SWAY", "EXECUTED", false)); // not turned: nobody waits
        assertFalse(SchemeMath.activatable("SWAY", "READY", true));
        assertFalse(SchemeMath.activatable("FABRICATE", "EXECUTED", true));
        assertFalse(SchemeMath.activatable("ASSASSINATION", "EXECUTED", true));
    }
}
