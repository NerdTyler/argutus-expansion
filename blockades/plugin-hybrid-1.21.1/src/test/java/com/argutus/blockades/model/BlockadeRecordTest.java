package com.argutus.blockades.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.0.11 pin for BlockadeRecord.onStation - the named state pair
 * (ACTIVE or DECAYING) that effectiveness (B4) and neutral
 * grievance (B9) judge by. Before 1.0.11 the two call sites spelled
 * the pair out as string tests; this test pins the truth table so
 * the named concept cannot drift from the states it replaced.
 */
class BlockadeRecordTest {

    private static BlockadeRecord inState(String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.state = state;
        return r;
    }

    @Test
    void onStationIsExactlyActiveOrDecaying() {
        assertTrue(inState("ACTIVE").onStation());
        assertTrue(inState("DECAYING").onStation());
        assertFalse(inState("TRANSIT").onStation());
        assertFalse(inState("CLOSED").onStation());
    }

    @Test
    void onStationImpliesOpenButNotTheReverse() {
        assertTrue(inState("ACTIVE").open());
        assertTrue(inState("DECAYING").open());
        // TRANSIT is open (not closed) but not yet on station.
        assertTrue(inState("TRANSIT").open());
        assertFalse(inState("TRANSIT").onStation());
        assertFalse(inState("CLOSED").open());
        assertFalse(inState("CLOSED").onStation());
    }
}
