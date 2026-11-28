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
    void withdrawalRefundsOnlyBeforeTheDraw() {
        assertTrue(EntryMath.withdrawalRefundsFee(false));
        assertFalse(EntryMath.withdrawalRefundsFee(true)); // after the draw = forfeit, fee lost to the purse
    }
}
