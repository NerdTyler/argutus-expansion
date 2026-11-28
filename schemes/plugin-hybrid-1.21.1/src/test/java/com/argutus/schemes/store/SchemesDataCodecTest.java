package com.argutus.schemes.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import com.argutus.schemes.model.SuspicionRec;
import java.util.UUID;
/** SchemesData codec round-trip (house pattern, cf. JusticeDataCodecTest). */
class SchemesDataCodecTest {
    @Test void roundTripPreservesRecords() {
        SchemesData d = new SchemesData();
        SchemeRec r = new SchemeRec();
        r.id = "SC1"; r.type = "ASSASSINATION"; r.state = "READY";
        r.schemerFaction = UUID.randomUUID(); r.targetFaction = UUID.randomUUID();
        r.schemerName = "Argutus"; r.targetName = "Resurection";
        r.targetObject = "npc:77"; r.targetObjectName = "Chief Brann";
        r.authorizerKey = UUID.randomUUID().toString(); r.authorizerName = "Tyler";
        r.executionMode = "PRE_AUTHORIZED"; r.signedDay = 12;
        r.assetKind = "PLAYER_PERSONAL"; r.progress = 95; r.exposure = 41.5;
        r.startedDay = 3; r.readyDay = 12;
        d.schemes.add(r);
        SchemeRec h = new SchemeRec();
        h.id = "SC2"; h.type = "HUNT"; h.state = "RUNNING"; h.blind = true;
        h.schemerFaction = r.targetFaction; h.targetName = "UNSPECIFIED";
        d.schemes.add(h);
        NotableRec n = new NotableRec();
        n.key = "npc:77"; n.name = "Chief Brann"; n.faction = r.targetFaction; n.roleClass = "LEADER";
        d.notables.add(n);
        d.suspicions.add(new SuspicionRec(r.targetFaction, null, "SWAY", 9, "DISCOVERY_UNATTRIBUTED"));
        d.ledger.add("0|START|SC1");
        d.casusBelli.add("1|ANNEXATION-GRADE|Resurection against Argutus");
        d.accessGrants.put("a->b", "WORKER");
        d.ciPosture.put("x", 0.4);
        d.schemeSeq = 2;

        SchemesData back = SchemesData.fromMap(d.toMap());
        assertEquals(2, back.schemes.size());
        SchemeRec b = back.schemeById("SC1");
        assertNotNull(b);
        assertEquals("ASSASSINATION", b.type);
        assertEquals("READY", b.state);
        assertEquals("PRE_AUTHORIZED", b.executionMode); // the R59 signed form survives the codec
        assertEquals(95.0, b.progress, 0.001);
        assertEquals(41.5, b.exposure, 0.001);
        assertEquals(r.schemerFaction, b.schemerFaction);
        SchemeRec bh = back.schemeById("SC2");
        assertTrue(bh.blind);
        assertNull(bh.targetFaction); // unspecified hunt
        assertEquals("Chief Brann", back.notableByKey("npc:77").name);
        assertEquals(1, back.suspicions.size());
        assertNull(back.suspicions.get(0).suspectFaction); // the wound, not the hand
        assertEquals(1, back.casusBelli.size());
        assertEquals("WORKER", back.accessGrants.get("a->b"));
        assertEquals(2, back.schemeSeq);
        // Lookups behave.
        assertEquals(1, back.activeCount(r.targetFaction));
        assertTrue(back.duplicateTypeTarget(r.schemerFaction, "ASSASSINATION", r.targetFaction));
        assertFalse(back.hasSuspicion(r.targetFaction, r.schemerFaction));
    }

    @Test void emptyAndPreWaveSavesLoadClean() {
        SchemesData empty = SchemesData.fromMap(null);
        assertTrue(empty.schemes.isEmpty());
        SchemesData partial = SchemesData.fromMap(java.util.Map.of("schemeSeq", 5));
        assertEquals(5, partial.schemeSeq);
        assertTrue(partial.notables.isEmpty());
    }
}
