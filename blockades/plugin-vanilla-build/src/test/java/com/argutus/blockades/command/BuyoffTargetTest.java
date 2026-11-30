package com.argutus.blockades.command;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parity V3 + V6 pins:
 * - V3: the text buy-off targets the SAME record the GUI would (the
 *   port clicked), never the last record in a list; without a port it
 *   resolves only when unambiguous.
 * - V6: a text commit executes only against the identical bill that
 *   was printed - same faction, same port, same hull set - and only
 *   inside its 5-minute window.
 */
class BuyoffTargetTest {
    private static final UUID BLOCKADER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, String portId, String portName) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetPortId = portId;
        r.targetPortName = portName;
        return r;
    }

    @Test void portArgumentPicksTheClickedPort() {
        BlockadeRecord a = rec(BLOCKADER, "port-a", "Alpha");
        BlockadeRecord b = rec(BLOCKADER, "port-b", "Beta");
        List<BlockadeRecord> against = List.of(a, b);
        assertEquals(b, BlockadeCommand.pickBuyoffTarget(against, BLOCKADER, "Beta"));
        assertEquals(a, BlockadeCommand.pickBuyoffTarget(against, BLOCKADER, "port-a"));
    }

    @Test void noPortResolvesOnlyWhenUnambiguous() {
        BlockadeRecord a = rec(BLOCKADER, "port-a", "Alpha");
        BlockadeRecord b = rec(BLOCKADER, "port-b", "Beta");
        assertEquals(a, BlockadeCommand.pickBuyoffTarget(List.of(a), BLOCKADER, null));
        assertNull(BlockadeCommand.pickBuyoffTarget(List.of(a, b), BLOCKADER, null));
    }

    @Test void otherBlockadersAreIgnored() {
        BlockadeRecord a = rec(OTHER, "port-a", "Alpha");
        assertNull(BlockadeCommand.pickBuyoffTarget(List.of(a), BLOCKADER, "Alpha"));
        assertNull(BlockadeCommand.pickBuyoffTarget(List.of(a), BLOCKADER, null));
    }

    @Test void pendingCommitMatchesOnlyThePrintedBill() {
        UUID target = UUID.randomUUID();
        BlockadeCommand.PendingCommit pc = new BlockadeCommand.PendingCommit(
                target, "port-a", List.of("ship-1", "ship-2"), true, 1_000L);
        assertTrue(pc.matches(target, "port-a", List.of("ship-2", "ship-1"), true)); // hull order is not the bill
        assertFalse(pc.matches(target, "port-a", List.of("ship-1", "ship-2"), false)); // pool flag is part of the bill
        assertFalse(pc.matches(target, "port-b", List.of("ship-1", "ship-2"), true));
        assertFalse(pc.matches(UUID.randomUUID(), "port-a", List.of("ship-1", "ship-2"), true));
        assertFalse(pc.matches(target, "port-a", List.of("ship-1"), true));
        assertFalse(pc.expired(1_000L + 299_000L));
        assertTrue(pc.expired(1_000L + 301_000L));
    }
}
