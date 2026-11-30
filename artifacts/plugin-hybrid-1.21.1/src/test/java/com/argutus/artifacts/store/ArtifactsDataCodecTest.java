package com.argutus.artifacts.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.CommissionRec;
import com.argutus.artifacts.model.DisplayPointRec;
import com.argutus.artifacts.model.RansomOfferRec;
/** Codec round-trip + invariant I3 (provenance is append-only) + I4 bookkeeping (ArgutusArtifacts SPEC A13). */
class ArtifactsDataCodecTest {

    private static ArtifactRec sample() {
        ArtifactRec r = new ArtifactRec();
        r.id = "11111111-2222-3333-4444-555555555555";
        r.name = "Sword of the Founding";
        r.clazz = "REGALIA";
        r.material = "NETHERITE_SWORD";
        r.mintPath = "COMMISSION";
        r.mintedBy = "Master Edda";
        r.mintedFor = "Argutus";
        r.boundKind = "FACTION";
        r.boundId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        r.mintDay = 100;
        r.mintBandStart = 20;
        r.state = "DISPLAYED";
        r.custodianKind = "DISPLAY";
        r.custodianId = "point-1";
        r.custodianLabel = "displayed in the hall of Argutus";
        r.sanctified = true;
        r.addEntry("MINTED", 100, "Master Edda", "forged for the founding of Argutus");
        r.addEntry("DISPLAYED", 101, "Tyler", "displayed in the hall");
        r.addEntry("SANCTIFIED", 108, "", "the rite of preservation completed");
        r.noteHolder("point-1");
        return r;
    }

    @Test void roundTripPreservesEverything() {
        ArtifactsData d = new ArtifactsData();
        d.artifacts.add(sample());
        CommissionRec c = new CommissionRec();
        c.id = "com-1"; c.posterKey = "p1"; c.nameWanted = "Axe of Dawn"; c.status = "IN_PROGRESS"; c.daysLeft = 2;
        d.commissions.add(c);
        RansomOfferRec o = new RansomOfferRec();
        o.id = "ran-1"; o.artifactId = d.artifacts.get(0).id; o.price = 750; o.relation = "WAR_CAPTIVE";
        o.openedBy = "OWNER"; o.openerKey = "opener-7";
        d.ransoms.add(o);
        DisplayPointRec pt = new DisplayPointRec();
        pt.id = "point-1"; pt.label = "Hall of Argutus"; pt.ownerKey = "f1"; pt.world = "world"; pt.x = 1; pt.y = 64; pt.z = -3;
        pt.artifactId = d.artifacts.get(0).id;
        d.displayPoints.add(pt);
        d.possession.put(d.artifacts.get(0).id, "f2|12345");
        d.inheritancePending.put(d.artifacts.get(0).id, "heir-1");
        d.ritePending.put(d.artifacts.get(0).id, 3);
        d.foundingOffers.add("f1");
        d.catchUpDone = true;

        ArtifactsData back = ArtifactsData.fromMap(d.toMap());
        assertEquals(1, back.artifacts.size());
        ArtifactRec r = back.artifacts.get(0);
        assertEquals("Sword of the Founding", r.name);
        assertEquals("REGALIA", r.clazz);
        assertTrue(r.sanctified);
        assertEquals(3, r.provenance.size());
        assertEquals("SANCTIFIED", r.provenance.get(2).kind);
        assertEquals(1, back.commissions.size());
        assertEquals(2, back.commissions.get(0).daysLeft);
        assertEquals(750.0, back.ransoms.get(0).price, 0.001);
        assertEquals("opener-7", back.ransoms.get(0).openerKey, "the 1.0.8 opener stamp round-trips");
        assertEquals("Hall of Argutus", back.displayPoints.get(0).label);
        assertEquals("f2|12345", back.possession.get(r.id));
        assertEquals("heir-1", back.inheritancePending.get(r.id));
        assertEquals(3, back.ritePending.get(r.id));
        assertTrue(back.catchUpDone);
        assertEquals(r.id, back.resolve("Sword of the Founding").id);
        assertEquals(r.id, back.resolve("sword of").id, "unique prefix resolves");
        assertNull(back.resolve(""), "blank resolves to nothing");
    }

    @Test void legacyRansomWithoutOpenerStampDecodesBlank() {
        // An offer persisted before 1.0.8 has no openerKey in its map:
        // it must decode to blank (the manager then derives the opener
        // from openedBy) — never to a guessed identity.
        RansomOfferRec o = new RansomOfferRec();
        o.id = "ran-old"; o.artifactId = "a1"; o.openedBy = "HOLDER"; o.payerKey = "owner-9"; o.payeeKey = "holder-1";
        java.util.Map<String, Object> m = o.toMap();
        m.remove("openerKey");
        RansomOfferRec back = RansomOfferRec.fromMap(m);
        assertEquals("", back.openerKey);
        assertEquals("HOLDER", back.openedBy, "the direction survives — it is what the derivation reads");
    }

    @Test void provenanceIsAppendOnly() {
        ArtifactRec r = sample();
        int before = r.provenance.size();
        String firstKind = r.provenance.get(0).kind;
        String firstDetail = r.provenance.get(0).detail;
        r.addEntry("STOLEN", 200, "unknown", "taken in the Night of the Long Raid");
        assertEquals(before + 1, r.provenance.size());
        assertEquals(firstKind, r.provenance.get(0).kind, "an old entry is never edited (I3)");
        assertEquals(firstDetail, r.provenance.get(0).detail);
        assertEquals("STOLEN", r.provenance.get(before).kind);
        // The correction pattern: attribution lands later as a NEW entry, never an edit (A8.1).
        r.addEntry("HELD", 205, "", "attribution: the thief was named by a caught spy");
        assertEquals("unknown", r.provenance.get(before).actor, "the original STOLEN entry still says what was known then");
    }

    @Test void emptyAndCorruptMapsDegrade() {
        ArtifactsData d = ArtifactsData.fromMap(null);
        assertEquals(0, d.artifacts.size());
        assertNull(ArtifactRec.fromMap(null));
        assertNull(ArtifactRec.fromMap(java.util.Map.of("name", "no id")));
    }
}
