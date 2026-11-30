package com.argutus.blockades.command;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Re-audit N1 (1.0.4): the text legs address a pool RECORD, not a
 * port. The candidate sets are port-scoped, but resolution to one
 * record is unique-or-named: pickPoolTarget returns the only
 * candidate, or the one the issuer argument names, and null -
 * a refusal that names the candidates - whenever a bare port is
 * ambiguous between pools of different wars (B2). Never first/last.
 */
class PoolTargetTest {
    private static final UUID ISSUER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID ALLY = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, String portName, boolean pooled, String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetPortId = "id-" + portName;
        r.targetPortName = portName;
        r.pooled = pooled;
        r.state = state;
        return r;
    }

    private static BlockadeRecord fundedBy(UUID blockader, String portName, UUID contributor) {
        BlockadeRecord r = rec(blockader, portName, true, "ACTIVE");
        r.ships.add(new BlockadeRecord.ShipCommit("ship-1", "Ship", 1, blockader, false));
        if (!contributor.equals(blockader))
            r.ships.add(new BlockadeRecord.ShipCommit("ship-2", "Ship Two", 1, contributor, false));
        return r;
    }

    @Test void poolCandidatesMatchByNameOrIdOnly() {
        BlockadeRecord pool = rec(ISSUER, "Haven", true, "ACTIVE");
        BlockadeRecord own = rec(ALLY, "Haven", true, "ACTIVE");
        BlockadeRecord solo = rec(ISSUER, "Haven", false, "ACTIVE");
        BlockadeRecord closed = rec(ISSUER, "Haven", true, "CLOSED");
        BlockadeRecord elsewhere = rec(ISSUER, "Roost", true, "ACTIVE");
        List<BlockadeRecord> all = List.of(pool, own, solo, closed, elsewhere);
        assertEquals(List.of(pool), BlockadeCommand.poolCandidates(all, ALLY, "haven"));
        assertEquals(List.of(pool), BlockadeCommand.poolCandidates(all, ALLY, "id-Haven"));
        assertEquals(List.of(), BlockadeCommand.poolCandidates(all, ALLY, "Nowhere"));
    }

    @Test void pickResolvesTheUniqueCandidate() {
        BlockadeRecord pool = rec(ISSUER, "Haven", true, "ACTIVE");
        assertEquals(pool, BlockadeCommand.pickPoolTarget(List.of(pool), null));
    }

    @Test void pickRefusesAnAmbiguousPortAlone() {
        BlockadeRecord a = rec(ISSUER, "Haven", true, "ACTIVE");
        BlockadeRecord b = rec(OTHER, "Haven", true, "ACTIVE");
        assertNull(BlockadeCommand.pickPoolTarget(List.of(a, b), null));
        assertNull(BlockadeCommand.pickPoolTarget(List.of(b, a), null));
        assertNull(BlockadeCommand.pickPoolTarget(List.of(), null));
    }

    @Test void pickResolvesByIssuer() {
        BlockadeRecord a = rec(ISSUER, "Haven", true, "ACTIVE");
        BlockadeRecord b = rec(OTHER, "Haven", true, "ACTIVE");
        assertEquals(b, BlockadeCommand.pickPoolTarget(List.of(a, b), OTHER));
        assertEquals(a, BlockadeCommand.pickPoolTarget(List.of(a, b), ISSUER));
        assertNull(BlockadeCommand.pickPoolTarget(List.of(a, b), ALLY));
    }

    @Test void withdrawCandidatesRequireTheActorsOwnHulls() {
        BlockadeRecord mine = fundedBy(ISSUER, "Haven", ALLY);
        BlockadeRecord alsoMine = fundedBy(OTHER, "Haven", ALLY);
        BlockadeRecord theirs = fundedBy(OTHER, "Haven", ISSUER);
        BlockadeRecord ownIssued = fundedBy(ALLY, "Haven", ALLY);
        List<BlockadeRecord> all = List.of(mine, alsoMine, theirs, ownIssued);
        assertEquals(List.of(mine, alsoMine), BlockadeCommand.withdrawCandidates(all, ALLY, "Haven"));
        // Both are the actor's to leave - but only one at a time, by issuer.
        assertNull(BlockadeCommand.pickPoolTarget(BlockadeCommand.withdrawCandidates(all, ALLY, "Haven"), null));
        assertEquals(alsoMine, BlockadeCommand.pickPoolTarget(
                BlockadeCommand.withdrawCandidates(all, ALLY, "Haven"), OTHER));
    }

    @Test void pickRefusesOneIssuerTwoSameNamedPorts() {
        // Re-audit 2 NEW-1 (1.0.7): ONE issuer running pools at TWO
        // same-named ports. The issuer axis alone is not record-exact;
        // the named pick (contribute's path) refuses.
        BlockadeRecord a = rec(ISSUER, "Haven", true, "ACTIVE");
        a.targetPortId = "haven-1";
        BlockadeRecord b = rec(ISSUER, "Haven", true, "ACTIVE");
        b.targetPortId = "haven-2";
        List<BlockadeRecord> candidates = BlockadeCommand.poolCandidates(List.of(a, b), ALLY, "Haven");
        assertEquals(List.of(a, b), candidates);
        assertNull(BlockadeCommand.pickPoolTarget(candidates, ISSUER));
        assertNull(BlockadeCommand.pickPoolTarget(List.of(b, a), ISSUER));
        assertEquals(List.of(a, b), BlockadeCommand.poolAxisMatches(candidates, ISSUER));
        // By port id the candidate set collapses first and resolves.
        assertEquals(b, BlockadeCommand.pickPoolTarget(
                BlockadeCommand.poolCandidates(List.of(a, b), ALLY, "haven-2"), ISSUER));
    }

    @Test void withdrawPickRefusesOneIssuerTwoSameNamedPorts() {
        // Re-audit 2 NEW-1 (1.0.7): the withdraw leg (pickNamedTarget
        // over the actor's own contributions) - one issuer, two
        // same-named ports the actor funds: the named pick refuses.
        BlockadeRecord a = fundedBy(ISSUER, "Haven", ALLY);
        a.targetPortId = "haven-1";
        BlockadeRecord b = fundedBy(ISSUER, "Haven", ALLY);
        b.targetPortId = "haven-2";
        List<BlockadeRecord> candidates = BlockadeCommand.withdrawCandidates(List.of(a, b), ALLY, "Haven");
        assertEquals(2, candidates.size());
        assertNull(BlockadeCommand.pickNamedTarget(candidates, ISSUER));
        assertEquals(b, BlockadeCommand.pickNamedTarget(
                BlockadeCommand.withdrawCandidates(List.of(a, b), ALLY, "haven-2"), ISSUER));
    }
}
