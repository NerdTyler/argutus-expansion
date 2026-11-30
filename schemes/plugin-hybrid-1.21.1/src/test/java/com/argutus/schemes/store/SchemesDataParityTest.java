package com.argutus.schemes.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import java.util.UUID;
/**
 * Parity law (2026-11-29 audit V2/V3/V5; re-audit N3; pre-deploy PD-1; full-audit V4): the shared
 * data seams both surfaces read — listedOf (the one list query),
 * objectEligibilityError (the start-object filter the GUI picker always applied,
 * now enforced for every leg, with its not-judged carve-out scoped by scheme kind,
 * and — PD-1 — the object REQUIRED for the two notable-object kinds), and the
 * bribe offer/held filters behind the panel's entry condition.
 */
class SchemesDataParityTest {

    private static final UUID A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID PLAYER = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

    private static SchemeRec rec(String id, UUID schemer, String state) {
        SchemeRec r = new SchemeRec();
        r.id = id; r.type = "SWAY"; r.state = state; r.schemerFaction = schemer;
        return r;
    }

    // ---- V5: listedOf is the list surfaces' filter, wider than activeOf ----

    @Test void listedOfShowsRidingExecutedExposedOnly() {
        SchemesData d = new SchemesData();
        d.schemes.add(rec("SC1", A, "RUNNING"));
        d.schemes.add(rec("SC2", A, "READY"));
        d.schemes.add(rec("SC3", A, "EXECUTED"));
        d.schemes.add(rec("SC4", A, "EXPOSED"));
        d.schemes.add(rec("SC5", A, "ABORTED"));
        d.schemes.add(rec("SC6", A, "SPENT"));
        d.schemes.add(rec("SC7", B, "RUNNING"));
        assertEquals(4, d.listedOf(A).size());
        assertEquals(2, d.activeOf(A).size()); // the old hub-count query — listedOf must NOT collapse to it
        assertTrue(d.listedOf(A).stream().anyMatch(r -> "EXECUTED".equals(r.state)));
        assertTrue(d.listedOf(A).stream().anyMatch(r -> "EXPOSED".equals(r.state)));
        assertTrue(d.listedOf(A).stream().noneMatch(r -> "ABORTED".equals(r.state) || "SPENT".equals(r.state)));
        assertEquals(1, d.listedOf(B).size());
        assertTrue(d.listedOf(null).isEmpty());
    }

    // ---- V2: object eligibility — living notable of the target faction only ----

    private static NotableRec notable(UUID faction, boolean alive) {
        NotableRec n = new NotableRec();
        n.key = "npc:1"; n.name = "Chief Brann"; n.faction = faction; n.alive = alive;
        return n;
    }

    @Test void livingNotableOfTargetFactionIsEligible() {
        SchemesData d = new SchemesData();
        assertNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "npc:1", notable(B, true), B));
        assertNull(d.objectEligibilityError(SchemeMath.Type.ASSASSINATION, "npc:1", notable(B, true), B));
        // Not a notable object at all (claim key / no object): not judged here.
        assertNull(d.objectEligibilityError(SchemeMath.Type.FABRICATE, "world:1:2", null, B));
        assertNull(d.objectEligibilityError(SchemeMath.Type.UNDERMINE, "", null, B));
    }

    @Test void wrongFactionNotableIsRejected() {
        SchemesData d = new SchemesData();
        // The V2 hole: text could start a Sway/Assassination on another faction's notable.
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "npc:1", notable(A, true), B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "npc:1", notable(null, true), B));
    }

    @Test void deadNotableIsRejected() {
        SchemesData d = new SchemesData();
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.ASSASSINATION, "npc:1", notable(B, false), B));
    }

    // ---- N3 (re-audit): the null carve-out is kind-scoped — a phantom key is
    // rejected for notable-object schemes, untouched for claim-key kinds ----

    @Test void phantomNotableKeyIsRejectedForNotableObjectSchemes() {
        SchemesData d = new SchemesData();
        // notableByKey missed (null) but the caller named a key: Sway/Assassination
        // objects ARE notables by definition, so the key names a phantom.
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "npc:ghost", null, B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.ASSASSINATION, "npc:ghost", null, B));
    }

    @Test void unregisteredKeyStaysUnjudgedForNonNotableKinds() {
        SchemesData d = new SchemesData();
        // Fabricate claim keys are not notables at all — the carve-out is correct there.
        assertNull(d.objectEligibilityError(SchemeMath.Type.FABRICATE, "world:100:64:-200", null, B));
        assertNull(d.objectEligibilityError(SchemeMath.Type.UNDERMINE, "anything", null, B));
        assertNull(d.objectEligibilityError(SchemeMath.Type.HUNT, "anything", null, B));
        // No key named at all: still nothing to judge for the non-notable kinds —
        // a Fabricate may ride on its claim key alone and an Undermine names nobody.
        assertNull(d.objectEligibilityError(SchemeMath.Type.FABRICATE, "", null, B));
        assertNull(d.objectEligibilityError(SchemeMath.Type.UNDERMINE, null, null, B));
    }

    // ---- PD-1 (pre-deploy audit; TYLER POLICY CALL, decided under his standing
    // stricter-leg rule, reversible by Tyler): the object is REQUIRED for the
    // notable-object kinds. The GUI wizard has no skip past its object picker,
    // so the text leg may not start a Sway/Assassination with no object either.
    // This flips the pre-1.0.4 pin ("no key named at all: nothing to judge")
    // for Sway/Assassination ONLY; the non-notable kinds keep it (above). ----

    @Test void missingObjectIsRefusedForNotableObjectSchemes() {
        SchemesData d = new SchemesData();
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "", null, B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, null, null, B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.SWAY, "   ", null, B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.ASSASSINATION, "", null, B));
        assertNotNull(d.objectEligibilityError(SchemeMath.Type.ASSASSINATION, null, null, B));
    }

    // ---- V3: the bribe entry condition — a held record alone is business ----

    @Test void heldOnlyPlayerStillHasBribeBusiness() {
        SchemesData d = new SchemesData();
        SchemeRec held = rec("SC9", A, "SPENT");
        held.bribeState = "REFUSED"; held.bribeTargetPlayer = PLAYER.toString();
        d.schemes.add(held);
        assertTrue(d.bribeOffersFor(PLAYER).isEmpty());
        assertEquals(1, d.bribeRecordsHeldBy(PLAYER).size());
        // The widened entry predicate the hub reads (manager.hasBribeBusiness delegates to these):
        assertTrue(!d.bribeOffersFor(PLAYER).isEmpty() || !d.bribeRecordsHeldBy(PLAYER).isEmpty());
    }

    @Test void bribeFiltersAreAddresseeScoped() {
        SchemesData d = new SchemesData();
        SchemeRec offer = rec("SC1", A, "READY");
        offer.bribeState = "OFFERED"; offer.bribeTargetPlayer = PLAYER.toString();
        SchemeRec others = rec("SC2", A, "READY");
        others.bribeState = "OFFERED"; others.bribeTargetPlayer = A.toString();
        d.schemes.add(offer); d.schemes.add(others);
        assertEquals(1, d.bribeOffersFor(PLAYER).size());
        assertTrue(d.bribeRecordsHeldBy(PLAYER).isEmpty());
    }

    // ---- Full-audit V4: completion pools are each act's actionable set ----

    private static SchemeRec typed(String id, UUID schemer, String type, String state, boolean turned) {
        SchemeRec r = rec(id, schemer, state);
        r.type = type; r.turned = turned;
        return r;
    }

    @Test void abortableOfIsExactlyTheRidingListed() {
        SchemesData d = new SchemesData();
        d.schemes.add(typed("SC1", A, "FABRICATE", "RUNNING", false));
        d.schemes.add(typed("SC2", A, "SWAY", "READY", false));
        d.schemes.add(typed("SC3", A, "FABRICATE", "EXECUTED", false));
        d.schemes.add(typed("SC4", A, "SWAY", "EXPOSED", false));
        d.schemes.add(typed("SC5", B, "FABRICATE", "RUNNING", false)); // foreign: never in A's pools
        assertEquals(4, d.listedOf(A).size());
        assertEquals(2, d.abortableOf(A).size());
        assertTrue(d.abortableOf(A).stream().allMatch(r -> r.active()));
    }

    @Test void executableAndActivatablePoolsMatchTheActs() {
        SchemesData d = new SchemesData();
        d.schemes.add(typed("SC1", A, "FABRICATE", "READY", false));      // executable
        d.schemes.add(typed("SC2", A, "ASSASSINATION", "READY", false));  // executable
        d.schemes.add(typed("SC3", A, "UNDERMINE", "READY", false));      // listed, no execution act
        d.schemes.add(typed("SC4", A, "SWAY", "EXECUTED", true));         // executable (defect twin) + activatable
        d.schemes.add(typed("SC5", A, "SWAY", "EXECUTED", false));        // listed only — nobody turned
        d.schemes.add(typed("SC6", A, "FABRICATE", "RUNNING", false));    // listed only — not READY
        assertEquals(6, d.listedOf(A).size());
        assertEquals(3, d.executableOf(A).size());
        assertTrue(d.executableOf(A).stream().anyMatch(r -> "SC4".equals(r.id)));
        assertEquals(1, d.activatableOf(A).size());
        assertEquals("SC4", d.activatableOf(A).get(0).id);
        assertTrue(d.activatableOf(B).isEmpty());
    }
}
