package com.argutus.artifacts.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.DisplayPointRec;
/**
 * Data-level scope contracts the 1.0.2 parity pass relies on:
 * owner-scoped display points (V4) and the bound-OR-custodied
 * faction scope (V6). ArtifactsData is Bukkit-free, so these
 * pin the exact lookups both interface legs now share.
 */
class ArtifactsDataScopeTest {

    private static DisplayPointRec point(String id, String label, String ownerKey) {
        DisplayPointRec pt = new DisplayPointRec();
        pt.id = id; pt.label = label; pt.ownerKey = ownerKey; pt.world = "world"; pt.x = 1; pt.y = 64; pt.z = -3;
        return pt;
    }

    private static ArtifactRec artifact(String id, String boundId, String custodianId) {
        ArtifactRec r = new ArtifactRec();
        r.id = id; r.name = "Piece " + id; r.clazz = "REGALIA"; r.boundKind = "FACTION"; r.boundId = boundId;
        r.custodianId = custodianId;
        return r;
    }

    @Test void pointsOwnedByReturnsOnlyTheGivenKeysPoints() {
        ArtifactsData d = new ArtifactsData();
        d.displayPoints.add(point("p1", "Hall", "player-1"));
        d.displayPoints.add(point("p2", "Vault", "faction-1"));
        d.displayPoints.add(point("p3", "Stranger's Shelf", "player-2"));
        var mine = d.pointsOwnedBy("player-1", "faction-1");
        assertEquals(2, mine.size());
        assertTrue(mine.stream().anyMatch(pt -> pt.id.equals("p1")));
        assertTrue(mine.stream().anyMatch(pt -> pt.id.equals("p2")));
        assertTrue(d.pointsOwnedBy().isEmpty(), "no keys, no points — never a wildcard");
        assertTrue(d.pointsOwnedBy(null, "").isEmpty(), "blank keys are not wildcards either");
    }

    @Test void pointByLabelWithAnOwnerNeverCrossesOwners() {
        ArtifactsData d = new ArtifactsData();
        d.displayPoints.add(point("p1", "Hall", "player-1"));
        d.displayPoints.add(point("p2", "Hall", "player-2"));
        assertEquals("p1", d.pointByLabel("player-1", "Hall").id);
        assertEquals("p2", d.pointByLabel("player-2", "Hall").id);
        assertNull(d.pointByLabel("faction-9", "Hall"),
                "a scoped lookup that finds nothing returns null — the caller must not fall back to any-owner");
    }

    @Test void factionScopeIncludesBoundPiecesHeldByMembers() {
        ArtifactsData d = new ArtifactsData();
        d.artifacts.add(artifact("a1", "faction-1", "player-7"));   // bound, member-held — the V6 case
        d.artifacts.add(artifact("a2", "", "faction-1"));           // faction-custodied
        d.artifacts.add(artifact("a3", "faction-2", "player-7"));   // another faction's piece
        d.artifacts.add(artifact("a4", "", "player-9"));            // unbound, stranger-held
        var scope = d.factionScope("faction-1");
        assertEquals(2, scope.size());
        assertTrue(scope.stream().anyMatch(r -> r.id.equals("a1")));
        assertTrue(scope.stream().anyMatch(r -> r.id.equals("a2")));
        assertTrue(d.factionScope("").isEmpty());
        assertTrue(d.factionScope(null).isEmpty());
    }
}
