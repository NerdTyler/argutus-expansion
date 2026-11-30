package com.argutus.blockades;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pre-deploy PD-1 (1.0.5): the manager-side break selectors behind
 * the port-addressed breakBlockade overload. blockadesAt is
 * set-valued (every open record closing the actor's port, across
 * wars - B2) and blockadeAt resolves ONLY when unique, so the port
 * overload refuses ambiguity instead of the pre-1.0.5 last-match
 * loop. The surfaces themselves call the record-exact overload.
 */
class BreakWiringTest {
    private static final UUID BLOCKADER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID VICTIM = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, UUID target, String portId, String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetFaction = target;
        r.targetPortId = portId;
        r.state = state;
        return r;
    }

    @Test void blockadesAtListsEveryWarAtThePort() {
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "port-a", "ACTIVE");
        BlockadeRecord b = rec(OTHER, VICTIM, "port-a", "ACTIVE");
        BlockadeRecord closed = rec(BLOCKADER, VICTIM, "port-a", "CLOSED");
        BlockadeRecord againstOther = rec(BLOCKADER, OTHER, "port-a", "ACTIVE");
        BlockadeRecord elsewhere = rec(BLOCKADER, VICTIM, "port-b", "ACTIVE");
        assertEquals(List.of(a, b), BlockadesManager.blockadesAt(
                List.of(a, b, closed, againstOther, elsewhere), VICTIM, "port-a"));
    }

    @Test void blockadeAtResolvesTheUniqueRecord() {
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "port-a", "ACTIVE");
        assertEquals(a, BlockadesManager.blockadeAt(List.of(a), VICTIM, "port-a"));
        assertNull(BlockadesManager.blockadeAt(List.of(), VICTIM, "port-a"));
        assertNull(BlockadesManager.blockadeAt(List.of(a), OTHER, "port-a"));
    }

    @Test void blockadeAtRefusesToPickBetweenTwoWars() {
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "port-a", "ACTIVE");
        BlockadeRecord b = rec(OTHER, VICTIM, "port-a", "ACTIVE");
        assertNull(BlockadesManager.blockadeAt(List.of(a, b), VICTIM, "port-a"));
        assertNull(BlockadesManager.blockadeAt(List.of(b, a), VICTIM, "port-a"));
    }
}
