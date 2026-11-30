package com.argutus.blockades.command;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pre-deploy PD-1 / PD-3 (1.0.5): BREAK addresses a RECORD, not a
 * port. Two fleets can close one of the actor's ports under
 * different wars (B2), so the text leg resolves a candidate set and
 * picks unique-or-named - the blockader's name in the issuer
 * position - and refuses ambiguity naming the candidates. A typed
 * name that resolves to NO faction (pickNamedTarget with a null id)
 * is a refusal even against a single candidate: it never falls
 * through to the bare-port pick, the silent drop PD-3 found in the
 * 1.0.4 withdraw leg.
 */
class BreakTargetTest {
    private static final UUID BLOCKADER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID VICTIM = UUID.randomUUID();
    private static final UUID BYSTANDER = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, UUID target, String portName, String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetFaction = target;
        r.targetPortId = "id-" + portName;
        r.targetPortName = portName;
        r.state = state;
        return r;
    }

    @Test void breakCandidatesMatchByNameOrIdOnly() {
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "Haven", "ACTIVE");
        BlockadeRecord b = rec(OTHER, VICTIM, "Haven", "ACTIVE");
        BlockadeRecord ownIssued = rec(VICTIM, OTHER, "Haven", "ACTIVE");
        BlockadeRecord closed = rec(BLOCKADER, VICTIM, "Haven", "CLOSED");
        BlockadeRecord againstOther = rec(BLOCKADER, OTHER, "Haven", "ACTIVE");
        BlockadeRecord elsewhere = rec(BLOCKADER, VICTIM, "Roost", "ACTIVE");
        List<BlockadeRecord> all = List.of(a, b, ownIssued, closed, againstOther, elsewhere);
        assertEquals(List.of(a, b), BlockadeCommand.breakCandidates(all, VICTIM, "haven"));
        assertEquals(List.of(a, b), BlockadeCommand.breakCandidates(all, VICTIM, "id-Haven"));
        assertEquals(List.of(), BlockadeCommand.breakCandidates(all, VICTIM, "Nowhere"));
        assertEquals(List.of(), BlockadeCommand.breakCandidates(all, BYSTANDER, "Haven"));
    }

    @Test void multiRecordBreakSelectionIsUniqueOrNamed() {
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "Haven", "ACTIVE");
        BlockadeRecord b = rec(OTHER, VICTIM, "Haven", "ACTIVE");
        List<BlockadeRecord> candidates = BlockadeCommand.breakCandidates(List.of(a, b), VICTIM, "Haven");
        // A bare port between two wars picks NEITHER - never last match.
        assertNull(BlockadeCommand.pickPoolTarget(candidates, null));
        assertNull(BlockadeCommand.pickPoolTarget(List.of(b, a), null));
        // The blockader's name picks exactly that war's record.
        assertEquals(a, BlockadeCommand.pickPoolTarget(candidates, BLOCKADER));
        assertEquals(b, BlockadeCommand.pickPoolTarget(candidates, OTHER));
        // A single candidate resolves bare.
        assertEquals(a, BlockadeCommand.pickPoolTarget(List.of(a), null));
    }

    @Test void namedButUnresolvableFactionNeverFallsThrough() {
        BlockadeRecord only = rec(BLOCKADER, VICTIM, "Haven", "ACTIVE");
        List<BlockadeRecord> candidates = List.of(only);
        // No name given: the unique candidate resolves (the kept path).
        assertEquals(only, BlockadeCommand.pickPoolTarget(candidates, null));
        // A name WAS given but resolved to no faction: refusal, even here.
        assertNull(BlockadeCommand.pickNamedTarget(candidates, null));
        // A name that resolved picks its record - and only its record.
        assertEquals(only, BlockadeCommand.pickNamedTarget(candidates, BLOCKADER));
        assertNull(BlockadeCommand.pickNamedTarget(candidates, OTHER));
    }

    @Test void namedBreakRefusesOneBlockaderTwoSameNamedPorts() {
        // Re-audit 2 NEW-1 (1.0.7): ONE blockader closing TWO of the
        // victim's same-named ports. The blockader axis alone is not
        // record-exact; the named pick refuses, in either order.
        BlockadeRecord a = rec(BLOCKADER, VICTIM, "Haven", "ACTIVE");
        a.targetPortId = "haven-1";
        BlockadeRecord b = rec(BLOCKADER, VICTIM, "Haven", "ACTIVE");
        b.targetPortId = "haven-2";
        List<BlockadeRecord> candidates = BlockadeCommand.breakCandidates(List.of(a, b), VICTIM, "Haven");
        assertEquals(List.of(a, b), candidates);
        assertNull(BlockadeCommand.pickNamedTarget(candidates, BLOCKADER));
        assertNull(BlockadeCommand.pickNamedTarget(List.of(b, a), BLOCKADER));
        // By port id the candidate set collapses and resolves exactly.
        assertEquals(b, BlockadeCommand.pickNamedTarget(
                BlockadeCommand.breakCandidates(List.of(a, b), VICTIM, "haven-2"), BLOCKADER));
    }
}
