package com.argutus.artifacts.store;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.artifacts.model.ArtifactRec;
import java.util.Map;
/** The relic fact behind the Faith F13.2 seam (relicFaithAtTemple / relicFaithAt): pure lookups on the data model. */
class ArtifactsDataRelicTest {

    private static ArtifactRec relic(String homeTemple, String state, String custodianKind, String custodianId) {
        ArtifactRec r = new ArtifactRec();
        r.id = "relic-1";
        r.name = "Staff of the Prophet";
        r.clazz = "RELIC";
        r.boundKind = "FAITH";
        r.boundId = "faith-of-the-dawn";
        r.homeTemple = homeTemple;
        r.state = state;
        r.custodianKind = custodianKind;
        r.custodianId = custodianId;
        return r;
    }

    @Test void templeKeyMatch() {
        ArtifactsData d = new ArtifactsData();
        d.artifacts.add(relic("123e4567-e89b-12d3-a456-426614174000", "DISPLAYED", "DISPLAY", "point-1"));
        assertEquals("relic-1", d.relicAtTempleKey("123e4567-e89b-12d3-a456-426614174000").id);
        assertNull(d.relicAtTempleKey("some-other-temple"));
        assertNull(d.relicAtTempleKey(null));
    }

    @Test void locationMatchAcrossShapes() {
        ArtifactsData d = new ArtifactsData();
        // Vaulted in a container at the location (custody id is this plugin's comma shape;
        // Faith asks in its semicolon locRef shape — both must resolve).
        d.artifacts.add(relic("North Cathedral", "VAULTED", "CONTAINER", "world,10,64,-5"));
        assertEquals("relic-1", d.relicAtLocation("world;10;64;-5", Map.of()).id);
        assertEquals("relic-1", d.relicAtLocation("world,10,64,-5", Map.of()).id);
        assertNull(d.relicAtLocation("world;0;64;0", Map.of()));
    }

    @Test void displayPointLocationMatch() {
        ArtifactsData d = new ArtifactsData();
        d.artifacts.add(relic("North Cathedral", "DISPLAYED", "DISPLAY", "point-7"));
        assertEquals("relic-1", d.relicAtLocation("world;1;70;2", Map.of("point-7", "world,1,70,2")).id);
        assertNull(d.relicAtLocation("world;1;70;2", Map.of()), "without the point map the display location is unknown");
    }

    @Test void lostAndDestroyedRelicsAreNotPresent() {
        ArtifactsData d = new ArtifactsData();
        d.artifacts.add(relic("North Cathedral", "LOST", "NONE", ""));
        assertNull(d.relicAtTempleKey("North Cathedral"), "a LOST relic rests nowhere (A9.2)");
        ArtifactsData d2 = new ArtifactsData();
        d2.artifacts.add(relic("North Cathedral", "DESTROYED", "NONE", ""));
        assertNull(d2.relicAtLocation("North Cathedral", Map.of()));
    }

    @Test void masterworksAreNotRelics() {
        ArtifactsData d = new ArtifactsData();
        ArtifactRec sword = relic("North Cathedral", "HELD", "PLAYER", "p1");
        sword.clazz = "MASTERWORK";
        d.artifacts.add(sword);
        assertNull(d.relicAtTempleKey("North Cathedral"));
    }
}
