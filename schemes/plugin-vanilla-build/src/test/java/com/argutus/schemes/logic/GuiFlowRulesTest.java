package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath.*;
/** GUI-flow rules (1.0.6, §S19): the object picker refuses at the pick
 *  what signing would refuse — and nothing signing would accept. */
class GuiFlowRulesTest {

    @Test void assassinationCanNeverPickAPlayer() {
        String refusal = SchemeMath.pickerObjectRefusal(Type.ASSASSINATION, true, false);
        assertNotNull(refusal);
        assertTrue(refusal.contains("§S7.1"));
        // A citizen officer advances.
        assertNull(SchemeMath.pickerObjectRefusal(Type.ASSASSINATION, false, false));
    }

    @Test void swayCanNeverPickAnImmuneOfficer() {
        String refusal = SchemeMath.pickerObjectRefusal(Type.SWAY, false, true);
        assertNotNull(refusal);
        assertTrue(refusal.contains("§S5"));
        assertNull(SchemeMath.pickerObjectRefusal(Type.SWAY, false, false));
    }

    @Test void swayPickingAPlayerIsTheLawfulBribePath() {
        // A player object in a SWAY is R56's overt bribe — the pick itself
        // is never refused for being a player.
        assertNull(SchemeMath.pickerObjectRefusal(Type.SWAY, true, false));
        // But immunity binds whoever it flags: the manager refuses a SWAY
        // against an immune-flagged object at signing, player or not, so
        // the picker refuses it too (one law, judged at the pick).
        assertNotNull(SchemeMath.pickerObjectRefusal(Type.SWAY, true, true));
    }

    @Test void immunityBindsSwayOnly() {
        // validateInitiation judges immunity under SWAY alone; an immune
        // citizen remains a lawful assassination object for the picker.
        assertNull(SchemeMath.pickerObjectRefusal(Type.ASSASSINATION, false, true));
        assertNull(SchemeMath.pickerObjectRefusal(Type.FABRICATE, false, true));
        assertNull(SchemeMath.pickerObjectRefusal(Type.UNDERMINE, true, true));
    }
}
