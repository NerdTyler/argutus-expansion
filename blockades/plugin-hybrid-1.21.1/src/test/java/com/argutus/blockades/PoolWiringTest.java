package com.argutus.blockades;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Parity V4 (R69) pin: the record a contribution joins is the OPEN,
 * POOLED record at that port issued by ANOTHER faction - never the
 * actor's own commitment, never a closed record, never a non-pooled
 * one. BlockadesManager.contribute resolves its target through this
 * selector, and withdrawContribution was already implemented in the
 * manager; 1.0.3 wires both to the surfaces (see ParityTest for the
 * shared function list).
 *
 * Re-audit N1 (1.0.4): two pools CAN close one port under different
 * wars (B2), so the selectors are set-valued and the single-record
 * selector refuses ambiguity - poolAt is null between two pools,
 * never the last one in the list.
 */
class PoolWiringTest {
    private static final UUID ISSUER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID ALLY = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, String portId, boolean pooled, String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetPortId = portId;
        r.pooled = pooled;
        r.state = state;
        return r;
    }

    private static BlockadeRecord fundedBy(UUID blockader, String portId, UUID contributor) {
        BlockadeRecord r = rec(blockader, portId, true, "ACTIVE");
        r.ships.add(new BlockadeRecord.ShipCommit("ship-1", "Ship", 1, blockader, false));
        if (!contributor.equals(blockader))
            r.ships.add(new BlockadeRecord.ShipCommit("ship-2", "Ship Two", 1, contributor, false));
        return r;
    }

    @Test void picksTheOpenPoolIssuedByAnother() {
        BlockadeRecord pool = rec(ISSUER, "port-a", true, "ACTIVE");
        assertEquals(pool, BlockadesManager.poolAt(List.of(pool), ALLY, "port-a"));
    }

    @Test void neverOnesOwnCommitment() {
        BlockadeRecord own = rec(ALLY, "port-a", true, "ACTIVE");
        assertNull(BlockadesManager.poolAt(List.of(own), ALLY, "port-a"));
    }

    @Test void neverClosedOrNonPooled() {
        BlockadeRecord closed = rec(ISSUER, "port-a", true, "CLOSED");
        BlockadeRecord solo = rec(ISSUER, "port-a", false, "ACTIVE");
        BlockadeRecord elsewhere = rec(ISSUER, "port-b", true, "ACTIVE");
        assertNull(BlockadesManager.poolAt(List.of(closed, solo, elsewhere), ALLY, "port-a"));
    }

    @Test void poolsAtListsEveryPoolAtThePort() {
        BlockadeRecord a = rec(ISSUER, "port-a", true, "ACTIVE");
        BlockadeRecord b = rec(OTHER, "port-a", true, "ACTIVE");
        BlockadeRecord own = rec(ALLY, "port-a", true, "ACTIVE");
        assertEquals(List.of(a, b), BlockadesManager.poolsAt(List.of(a, b, own), ALLY, "port-a"));
    }

    @Test void poolAtRefusesToPickBetweenTwoPools() {
        BlockadeRecord a = rec(ISSUER, "port-a", true, "ACTIVE");
        BlockadeRecord b = rec(OTHER, "port-a", true, "ACTIVE");
        assertNull(BlockadesManager.poolAt(List.of(a, b), ALLY, "port-a"));
        assertNull(BlockadesManager.poolAt(List.of(b, a), ALLY, "port-a"));
    }

    @Test void contributionsAtFindsEachPoolTheActorFunds() {
        BlockadeRecord a = fundedBy(ISSUER, "port-a", ALLY);
        BlockadeRecord b = fundedBy(OTHER, "port-a", ALLY);
        BlockadeRecord notMine = fundedBy(OTHER, "port-a", ISSUER);
        BlockadeRecord ownIssued = fundedBy(ALLY, "port-a", ALLY);
        BlockadeRecord closed = fundedBy(ISSUER, "port-a", ALLY);
        closed.state = "CLOSED";
        assertEquals(List.of(a, b), BlockadesManager.contributionsAt(
                List.of(a, b, notMine, ownIssued, closed), ALLY, "port-a"));
    }
}
