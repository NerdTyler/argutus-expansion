package com.argutus.blockades.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * SPEC B13 test 1 - gate invariants: each failed B2 condition refuses
 * with its own reason string; all conditions green commits.
 */
class BlockadeGateTest {

    private static BlockadeMath.GateInputs ok() {
        return new BlockadeMath.GateInputs(true, true, true, 3, 2, 1, 20, 12, true, false, false);
    }

    @Test void allGreenPasses() { assertNull(BlockadeMath.gateDenial(ok())); }

    @Test void noDeclaredWarRefused() {
        var g = new BlockadeMath.GateInputs(true, false, true, 3, 2, 1, 20, 12, true, false, false);
        assertEquals(BlockadeMath.R_NO_WAR, BlockadeMath.gateDenial(g));
    }

    @Test void landlockedTargetRefused() {
        var g = new BlockadeMath.GateInputs(true, true, false, 3, 2, 1, 20, 12, true, false, false);
        assertEquals(BlockadeMath.R_NO_PORT, BlockadeMath.gateDenial(g));
    }

    @Test void noFleetRefused() {
        var g = new BlockadeMath.GateInputs(true, true, true, 0, 0, 1, 20, 0, true, false, false);
        assertEquals(BlockadeMath.R_NO_FLEET, BlockadeMath.gateDenial(g));
    }

    @Test void belowMinShipsRefused() {
        var g = new BlockadeMath.GateInputs(true, true, true, 3, 0, 1, 20, 0, true, false, false);
        assertEquals(BlockadeMath.R_TOO_FEW, BlockadeMath.gateDenial(g));
    }

    @Test void insufficientCrewRefused() {
        var g = new BlockadeMath.GateInputs(true, true, true, 3, 2, 1, 5, 12, true, false, false);
        assertEquals(BlockadeMath.R_CREW, BlockadeMath.gateDenial(g));
    }

    @Test void unconnectedSeaRefused() {
        var g = new BlockadeMath.GateInputs(true, true, true, 3, 2, 1, 20, 12, false, false, false);
        assertEquals(BlockadeMath.R_NO_SEA, BlockadeMath.gateDenial(g));
    }

    @Test void buyoffImmunityRefused() {
        var g = new BlockadeMath.GateInputs(true, true, true, 3, 2, 1, 20, 12, true, true, false);
        assertEquals(BlockadeMath.R_IMMUNITY, BlockadeMath.gateDenial(g));
    }

    @Test void disabledRefused() {
        var g = new BlockadeMath.GateInputs(false, true, true, 3, 2, 1, 20, 12, true, false, false);
        assertEquals(BlockadeMath.R_DISABLED, BlockadeMath.gateDenial(g));
    }
}
