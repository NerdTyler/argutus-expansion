package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath.*;
/** Initiation invariants + handicap law + the Director NEVER (SPEC §S15, §S10, §S11, R57, R58). */
class SchemeValidationTest {
    private final SchemeSettings cfg = new SchemeSettings();
    private static final String A = "faction-a", B = "faction-b";

    private String v(Type t, boolean victimPlayer, boolean npc, boolean targetPlayer, boolean director,
                     boolean schemerPlayer, String authorizer, int active, boolean dup, boolean crownProject,
                     boolean immune, boolean access) {
        return SchemeMath.validateInitiation(t, A, B, victimPlayer, npc, targetPlayer, director, schemerPlayer,
                authorizer, active, dup, crownProject, immune, access, cfg);
    }

    @Test void happyPathsPass() {
        assertNull(v(Type.FABRICATE, false, false, false, false, true, "player-1", 0, false, false, false, true));
        assertNull(v(Type.SWAY, false, false, false, false, true, "player-1", 1, false, false, false, true));
        assertNull(v(Type.UNDERMINE, false, false, false, false, true, "player-1", 0, false, false, false, true));
        assertNull(v(Type.ASSASSINATION, false, false, false, false, true, "player-1", 0, false, false, false, true));
        // Player -> NPC and player -> player carry the full menu (§S10).
        assertNull(v(Type.ASSASSINATION, false, false, true, false, true, "player-1", 0, false, false, false, true));
    }

    @Test void assassinationInvariants() {
        // Citizens only: a player victim is invalid at initiation (§S7.1, tested invariant).
        assertNotNull(v(Type.ASSASSINATION, true, false, false, false, true, "player-1", 0, false, false, false, true));
        // No named human signature anywhere in the record = invalid, in both R59 forms (§S7.2).
        assertNotNull(v(Type.ASSASSINATION, false, false, false, false, true, "", 0, false, false, false, true));
        assertNotNull(v(Type.ASSASSINATION, false, false, false, false, true, null, 0, false, false, false, true));
        // Foreign only: schemer == victim's faction is invalid (§S7.5) — for every type.
        assertNotNull(SchemeMath.validateInitiation(Type.ASSASSINATION, A, A, false, false, false, false, true,
                "player-1", 0, false, false, false, true, cfg));
        assertNotNull(SchemeMath.validateInitiation(Type.UNDERMINE, A, A, false, false, false, false, true,
                "player-1", 0, false, false, false, true, cfg));
    }

    @Test void directorNeverForPlayerFactions() {
        // §S11: rejected at the API at EVERY mandate level — the math gate itself is mandate-blind.
        for (String mandate : new String[]{"OFF", "ADVISOR", "STEWARD", "VICEROY"})
            assertFalse(SchemeMath.directorMayInitiateForPlayerFaction(mandate));
        // A Director initiation attempt for a player faction is rejected in validation.
        assertNotNull(v(Type.UNDERMINE, false, false, false, true, true, "DIRECTOR", 0, false, false, false, true));
        assertNotNull(v(Type.FABRICATE, false, false, false, true, true, "DIRECTOR", 0, false, false, false, true));
        // A Director cannot borrow a player's signature either.
        assertNotNull(v(Type.UNDERMINE, false, false, false, true, true, "player-9", 0, false, false, false, true));
    }

    @Test void handicapLawNpcVsPlayer() {
        // §S10: NPC offensive schemes vs a player faction resolve as FLAVOR (no state change) — every type.
        for (Type t : new Type[]{Type.FABRICATE, Type.SWAY, Type.UNDERMINE, Type.ASSASSINATION})
            assertEquals("FLAVOR", v(t, false, true, true, true, false, "DIRECTOR", 0, false, false, false, true));
        // HUNT is defense — always legal, even NPC -> player (§S10).
        assertNull(v(Type.HUNT, false, true, true, true, false, "DIRECTOR", 0, false, false, false, true));
        assertFalse(SchemeMath.npcOffensiveAllowedAgainstPlayerFaction(Type.ASSASSINATION));
        assertTrue(SchemeMath.npcOffensiveAllowedAgainstPlayerFaction(Type.HUNT));
        // NPC -> NPC: the full menu at handicapped concurrency.
        assertNull(v(Type.ASSASSINATION, false, true, false, true, false, "DIRECTOR", 0, false, false, false, true));
    }

    @Test void concurrencyCapsR57() {
        // 2 active per faction, 1 per NPC faction — the caps stand.
        assertNotNull(v(Type.UNDERMINE, false, false, false, false, true, "player-1", 2, false, false, false, true));
        assertNull(v(Type.UNDERMINE, false, false, false, false, true, "player-1", 1, false, false, false, true));
        assertNotNull(v(Type.UNDERMINE, false, true, false, true, false, "DIRECTOR", 1, false, false, false, true));
        // One scheme per (type, target faction) pair (§S1).
        assertNotNull(v(Type.SWAY, false, false, false, false, true, "player-1", 0, true, false, false, true));
    }

    @Test void fabricateXorR58() {
        // Crown project XOR scheme per claim, never both.
        assertNotNull(v(Type.FABRICATE, false, false, false, false, true, "player-1", 0, false, true, false, true));
        assertNull(v(Type.FABRICATE, false, false, false, false, true, "player-1", 0, false, false, false, true));
    }

    @Test void swayImmunityRejectsAtInitiation() {
        assertNotNull(v(Type.SWAY, false, false, false, false, true, "player-1", 0, false, false, true, true));
    }

    @Test void accessGate() {
        assertNotNull(v(Type.FABRICATE, false, false, false, false, true, "player-1", 0, false, false, false, false));
    }
}
