package com.argutus.blockades;

import com.argutus.blockades.command.BlockadeCommand;
import com.argutus.blockades.gui.BlockadesHub;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SPEC B13 test 9 - INTERFACE LAW parity: every player-facing
 * function exists on BOTH surfaces. The GUI action list and the
 * command subcommand list are the same set, by construction and by
 * this test. Admin (status/lift/cycle) exists in ADDITION on the
 * command side only, per B11 - it is not a player-facing function.
 */
class ParityTest {
    @Test void guiAndCommandCarryTheSamePlayerFunctions() {
        assertEquals(BlockadesHub.ACTIONS.size(), BlockadeCommand.SUBCOMMANDS.size());
        for (String fn : BlockadesHub.ACTIONS)
            assertTrue(BlockadeCommand.SUBCOMMANDS.contains(fn), "command missing GUI function: " + fn);
        for (String fn : BlockadeCommand.SUBCOMMANDS)
            assertTrue(BlockadesHub.ACTIONS.contains(fn), "GUI missing command function: " + fn);
    }
}
