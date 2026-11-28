package com.argutus.artifacts.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.logic.ArtifactLogic.Instance;
import com.argutus.artifacts.logic.FameMath.Band;
import java.util.List; import java.util.Map;
/** Flow rules + invariants I1/I2 (ArgutusArtifacts SPEC A2.3 / A4.2 / A5.1b / A7.2 / A8.3, rulings R3/R4). */
class ArtifactLogicTest {

    // ---- I1: dupes are DELETED, the older custody chain keeps the binding (R3)

    @Test void dupeResolutionKeepsOldestChain() {
        var deletions = ArtifactLogic.duplicateDeletions(List.of(
                new Instance("a1", "player:newer", 5_000),
                new Instance("a1", "player:older", 1_000),
                new Instance("a2", "player:solo", 100)));
        assertEquals(List.of("player:newer"), deletions.get("a1"));
        assertFalse(deletions.containsKey("a2"), "a single instance is never a dupe");
    }

    @Test void dupeResolutionLeavesAtMostOneLivePerId() {
        List<Instance> sightings = List.of(
                new Instance("x", "i1", 300), new Instance("x", "i2", 100),
                new Instance("x", "i3", 200), new Instance("y", "i4", 50),
                new Instance("y", "i5", 60));
        var deletions = ArtifactLogic.duplicateDeletions(sightings);
        long deletedX = deletions.get("x").size(), deletedY = deletions.get("y").size();
        assertEquals(2, deletedX); // 3 sightings -> 2 deletions -> exactly 1 live (I1)
        assertEquals(1, deletedY);
        assertTrue(deletions.get("x").contains("i1") && deletions.get("x").contains("i3"));
        assertFalse(deletions.get("x").contains("i2"), "the oldest chain (i2) keeps the binding");
    }

    // ---- R4: capture vests only after a full day of continuous enemy possession

    @Test void captureVestingClock() {
        long t0 = 1_000_000L;
        assertFalse(ArtifactLogic.captureVested(t0, t0 + 23L * 3_600_000, 24));
        assertTrue(ArtifactLogic.captureVested(t0, t0 + 24L * 3_600_000, 24));
        assertTrue(ArtifactLogic.captureVested(t0, t0 + 48L * 3_600_000, 24));
        assertFalse(ArtifactLogic.captureVested(0, t0, 24), "no clock started, no vesting");
        assertFalse(ArtifactLogic.captureVested(t0, t0 - 1, 24), "time travel is not possession");
    }

    // ---- A7.2: the inheritance waterfall (children, line head, vault, lost)

    @Test void inheritanceRouting() {
        assertEquals("CHILDREN", ArtifactLogic.inheritanceRoute(true, true, true));
        assertEquals("LINE_HEAD", ArtifactLogic.inheritanceRoute(false, true, true));
        assertEquals("FACTION_VAULT", ArtifactLogic.inheritanceRoute(false, false, true));
        assertEquals("LOST", ArtifactLogic.inheritanceRoute(false, false, false));
    }

    // ---- I2: the ONLY Crown writes are event appends of the five classes (A5.1b)

    @Test void crownEventsAreTheClosedSet() {
        String[] transitions = {"ENTHRONED", "CAPTURED", "RECOVERED", "DESTROYED", "ENSHRINED",
                "HELD", "GIFTED", "RANSOMED", "DAILY_TICK", "STOLEN", ""};
        String[] classes = {"REGALIA", "RELIC", "MASTERWORK", "PRIZE"};
        for (String t : transitions) for (String c : classes) {
            String ev = ArtifactLogic.crownEventFor(t, c);
            assertTrue(ev.isEmpty() || ArtifactLogic.CROWN_EVENT_CLASSES.contains(ev),
                    "event outside the closed set: " + ev);
        }
        assertEquals(5, ArtifactLogic.CROWN_EVENT_CLASSES.size());
    }

    @Test void crownEventMapping() {
        assertEquals("REGALIA_ENTHRONED", ArtifactLogic.crownEventFor("ENTHRONED", "REGALIA"));
        assertEquals("REGALIA_CAPTURED", ArtifactLogic.crownEventFor("CAPTURED", "REGALIA"));
        assertEquals("REGALIA_RECOVERED", ArtifactLogic.crownEventFor("RECOVERED", "REGALIA"));
        assertEquals("REGALIA_DESTROYED", ArtifactLogic.crownEventFor("DESTROYED", "REGALIA"));
        assertEquals("RELIC_ENSHRINED", ArtifactLogic.crownEventFor("ENSHRINED", "RELIC"));
        assertEquals("", ArtifactLogic.crownEventFor("CAPTURED", "MASTERWORK"), "a captured sword is no triumph of crowns");
        assertEquals("", ArtifactLogic.crownEventFor("HELD", "REGALIA"), "a held crown is a fact, not a wage — no daily drip");
    }

    // ---- A4.2: the Annals gate

    @Test void annalsGate() {
        assertTrue(ArtifactLogic.annalsWorthy("MINTED", "MASTERWORK", "", Band.OBSCURE, Band.RENOWNED));
        assertTrue(ArtifactLogic.annalsWorthy("CANONIZED", "RELIC", "", Band.OBSCURE, Band.RENOWNED));
        assertTrue(ArtifactLogic.annalsWorthy("DESTROYED", "REGALIA", "HELD", Band.KNOWN, Band.RENOWNED));
        assertTrue(ArtifactLogic.annalsWorthy("STOLEN", "MASTERWORK", "DISPLAYED", Band.KNOWN, Band.RENOWNED));
        assertFalse(ArtifactLogic.annalsWorthy("STOLEN", "MASTERWORK", "HELD", Band.KNOWN, Band.RENOWNED),
                "a quiet theft from a hand is bookkeeping; from a DISPLAY it is history");
        assertTrue(ArtifactLogic.annalsWorthy("CAPTURED", "REGALIA", "DISPLAYED", Band.KNOWN, Band.RENOWNED));
        assertFalse(ArtifactLogic.annalsWorthy("CAPTURED", "MASTERWORK", "HELD", Band.KNOWN, Band.RENOWNED));
        assertTrue(ArtifactLogic.annalsWorthy("RANSOMED", "REGALIA", "HELD", Band.LEGENDARY, Band.RENOWNED));
        assertFalse(ArtifactLogic.annalsWorthy("RANSOMED", "REGALIA", "HELD", Band.KNOWN, Band.RENOWNED),
                "a small ransom of an obscure piece stays in its own ledger");
        assertFalse(ArtifactLogic.annalsWorthy("HELD", "REGALIA", "HELD", Band.LEGENDARY, Band.RENOWNED));
    }

    // ---- A8.1: theft classification + the aggravated floor

    @Test void theftClassification() {
        assertTrue(ArtifactLogic.isTheft("DISPLAYED", false, false));
        assertTrue(ArtifactLogic.isTheft("VAULTED", false, false));
        assertFalse(ArtifactLogic.isTheft("HELD", false, false), "taking from a hand is possession until law says more");
        assertFalse(ArtifactLogic.isTheft("DISPLAYED", true, false), "the rightful custodian cannot steal their own piece");
        assertFalse(ArtifactLogic.isTheft("DISPLAYED", false, true), "gift/ransom/inheritance channels are lawful");
        assertTrue(ArtifactLogic.aggravatedTheft("DISPLAYED", "MASTERWORK"));
        assertTrue(ArtifactLogic.aggravatedTheft("HELD", "REGALIA"));
        assertTrue(ArtifactLogic.aggravatedTheft("HELD", "RELIC"));
        assertFalse(ArtifactLogic.aggravatedTheft("HELD", "MASTERWORK"));
    }
}
