package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Renown math (SPEC §T8, R32): placement points, the open-kit half rule, epithets, titles. */
class RenownMathTest {

    @Test
    void placementPointsTaperAndScaleWithField() {
        assertTrue(RenownMath.placementPoints(1, 8) > RenownMath.placementPoints(2, 8));
        assertTrue(RenownMath.placementPoints(2, 8) > RenownMath.placementPoints(3, 8));
        assertTrue(RenownMath.placementPoints(1, 32) > RenownMath.placementPoints(1, 4));
        assertEquals(0, RenownMath.placementPoints(0, 8), 0.001);
    }

    @Test
    void openKitEarnsHalfRenown() {
        assertEquals(10, RenownMath.applyKitMultiplier(10, false, 0.5), 0.001);
        assertEquals(5, RenownMath.applyKitMultiplier(10, true, 0.5), 0.001);
    }

    @Test
    void drawCreditsNeitherFighterAWin() {
        // A draw's points are half a bout win, and the record update
        // path (manager) credits no win for a draw — the points say so.
        assertEquals(RenownMath.boutWinPoints() / 2, RenownMath.drawPoints(false, 0.5), 0.001);
    }

    @Test
    void epithetTiersAndNames() {
        assertEquals(0, RenownMath.epithetTier(3));
        assertEquals(1, RenownMath.epithetTier(4));
        assertEquals(2, RenownMath.epithetTier(8));
        assertEquals(3, RenownMath.epithetTier(15));
        assertEquals("", RenownMath.epithet(0, "melee", "Sunken Pit"));
        assertEquals("the Bull of Sunken Pit", RenownMath.epithet(1, "melee", "Sunken Pit"));
        assertEquals("the Hawk of Sunken Pit", RenownMath.epithet(1, "archery", "Sunken Pit"));
    }

    @Test
    void titlesNameTheGroundsAndFormat() {
        assertEquals("Champion of Sunken Pit (Melee)", RenownMath.titleFor("melee", "Sunken Pit"));
        assertEquals("Champion of Sunken Pit (Grand Melee)", RenownMath.titleFor("grand-melee", "Sunken Pit"));
    }
}
