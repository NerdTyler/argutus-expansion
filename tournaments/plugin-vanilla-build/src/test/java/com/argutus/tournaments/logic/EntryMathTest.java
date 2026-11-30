package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Entry admission (SPEC §T4/§T5, rulings R27/R28) — including the §T16 invariant: a citizen can never be entered in a lethal bout. */
class EntryMathTest {

    @Test
    void citizenInDeathmatchIsForbiddenAlways() {
        // The invariant binds even a welcome, invited, unbanned champion.
        assertEquals(EntryMath.Admission.DEATHMATCH_CITIZEN_FORBIDDEN,
                EntryMath.admission(true, true, false, false, true));
        assertFalse(EntryMath.citizenMayFight(true, true));
        assertTrue(EntryMath.citizenMayFight(true, false));
        assertTrue(EntryMath.citizenMayFight(false, true)); // players may opt into deathmatch
    }

    @Test
    void warEnemyNeedsExplicitInvitation() {
        assertEquals(EntryMath.Admission.WAR_NEEDS_INVITATION,
                EntryMath.admission(false, false, false, true, false));
        assertEquals(EntryMath.Admission.ADMITTED,
                EntryMath.admission(false, false, false, true, true));
    }

    @Test
    void barredIsBarredEvenInvited() {
        assertEquals(EntryMath.Admission.BARRED,
                EntryMath.admission(false, false, true, false, true));
    }

    @Test
    void ordinaryEntryAdmitted() {
        assertEquals(EntryMath.Admission.ADMITTED,
                EntryMath.admission(false, false, false, false, false));
        assertEquals(EntryMath.Admission.ADMITTED,
                EntryMath.admission(true, false, false, false, false));
    }

    @Test
    void championAndEntrantCaps() {
        assertTrue(EntryMath.championSlotOpen(1, 2));
        assertFalse(EntryMath.championSlotOpen(2, 2));
        assertTrue(EntryMath.entrantSlotOpen(31, 32));
        assertFalse(EntryMath.entrantSlotOpen(32, 32));
    }

    @Test
    void championMustBelongToTheEnteringFaction() {
        // 1.0.5 (pre-deploy audit PD-03): the ownership gate. Pre-1.0.5
        // entry resolved citizens globally — completion and both prompts
        // said "your faction's citizens" and nothing enforced it.
        java.util.UUID mine = java.util.UUID.randomUUID();
        java.util.UUID theirs = java.util.UUID.randomUUID();
        assertTrue(EntryMath.championBelongsTo(mine, mine));
        assertFalse(EntryMath.championBelongsTo(theirs, mine));
        // Unreadable citizenship refuses (stricter leg): a citizen whose
        // faction cannot be proven is not enterable as anyone's champion.
        assertFalse(EntryMath.championBelongsTo(null, mine));
        assertFalse(EntryMath.championBelongsTo(mine, null));
        assertFalse(EntryMath.championBelongsTo(null, null));
    }

    @Test
    void withdrawalRefundsOnlyBeforeTheDraw() {
        assertTrue(EntryMath.withdrawalRefundsFee(false));
        assertFalse(EntryMath.withdrawalRefundsFee(true)); // after the draw = forfeit, fee lost to the purse
    }

    @Test
    void outrightTargetResolvesNameKeyAndTeamKey() {
        // 1.0.6 (full-audit FA-T1): ONE resolution for both legs —
        // name or personKey to the entrant, a faction id to itself
        // (the team key the outright pool settles on), else null.
        String facA = "11111111-1111-1111-1111-111111111111";
        String facB = "22222222-2222-2222-2222-222222222222";
        var entrants = java.util.List.of(
                new EntryMath.EntrantRef("Aldric", "npc:a1", facA),
                new EntryMath.EntrantRef("Berta", "npc:b2", facA),
                new EntryMath.EntrantRef("Cato", "npc:c3", facB));
        assertEquals("npc:a1", EntryMath.resolveOutrightTarget(entrants, "aldric")); // name, case-insensitive
        assertEquals("npc:b2", EntryMath.resolveOutrightTarget(entrants, "npc:b2")); // exact personKey
        assertEquals(facB, EntryMath.resolveOutrightTarget(entrants, facB));         // the team key itself
        assertEquals(null, EntryMath.resolveOutrightTarget(entrants, "Nobody"));
        assertEquals(null, EntryMath.resolveOutrightTarget(entrants, ""));
        assertEquals(null, EntryMath.resolveOutrightTarget(java.util.List.of(), facA));
    }
}
