package com.argutus.blockades.command;

import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full-audit FA-V1 pins: text port-NAME resolution is record-exact on
 * every player path (run / reinforce / recall / buyoff / commit) -
 * the PD-1 standard break already met. Port names are not unique, so
 * a name matching several records resolves to NONE of them (the
 * caller refuses and names the candidates); an exact port id is
 * record-exact; a unique match proceeds. No first/last-match
 * survives on any of these paths.
 */
class PortNameResolutionTest {
    private static final UUID US = UUID.randomUUID();
    private static final UUID ALPHA = UUID.randomUUID();
    private static final UUID BETA = UUID.randomUUID();
    private static final UUID BLOCKADER = UUID.randomUUID();

    private static BlockadeRecord rec(UUID blockader, UUID target, String portId, String portName) {
        BlockadeRecord r = new BlockadeRecord();
        r.blockader = blockader;
        r.targetFaction = target;
        r.targetPortId = portId;
        r.targetPortName = portName;
        return r;
    }

    private static NpcsHook.PortInfo port(String id, String name) {
        return new NpcsHook.PortInfo(id, name, 100, ALPHA);
    }

    // ------------------------------------------------------------ commit ports

    @Test void commitPortExactIdCollapsesOverNameMatches() {
        List<NpcsHook.PortInfo> ports = List.of(port("harbor-1", "Harbor"), port("harbor-2", "Harbor"));
        // An exact id is record-exact even while the name is shared.
        assertEquals(List.of(ports.get(1)), BlockadeCommand.portCandidates(ports, "harbor-2"));
    }

    @Test void commitPortSharedNameYieldsEveryCandidate() {
        List<NpcsHook.PortInfo> ports = List.of(port("harbor-1", "Harbor"), port("harbor-2", "Harbor"), port("dock-1", "Dock"));
        assertEquals(2, BlockadeCommand.portCandidates(ports, "Harbor").size());
        assertEquals(List.of(ports.get(2)), BlockadeCommand.portCandidates(ports, "dock"));
        assertTrue(BlockadeCommand.portCandidates(ports, "Nowhere").isEmpty());
    }

    // ------------------------------------------------------------ reinforce / recall

    @Test void oursCandidatesCollectSameNamedBlockades() {
        BlockadeRecord a = rec(US, ALPHA, "port-a", "Harbor");
        BlockadeRecord b = rec(US, BETA, "port-b", "Harbor");
        BlockadeRecord c = rec(US, ALPHA, "port-c", "Dock");
        List<BlockadeRecord> openBy = List.of(a, b, c);
        assertEquals(List.of(a, b), BlockadeCommand.oursCandidates(openBy, "harbor"));
        assertEquals(List.of(b), BlockadeCommand.oursCandidates(openBy, "port-b"));
        assertTrue(BlockadeCommand.oursCandidates(openBy, "Nowhere").isEmpty());
    }

    @Test void pickOursTargetNeedsTheFactionNameWhenAmbiguous() {
        BlockadeRecord a = rec(US, ALPHA, "port-a", "Harbor");
        BlockadeRecord b = rec(US, BETA, "port-b", "Harbor");
        List<BlockadeRecord> candidates = List.of(a, b);
        assertNull(BlockadeCommand.pickOursTarget(candidates, null)); // bare name: refuse, never first
        assertEquals(b, BlockadeCommand.pickOursTarget(candidates, BETA));
        assertEquals(a, BlockadeCommand.pickOursTarget(candidates, ALPHA));
        assertNull(BlockadeCommand.pickOursTarget(candidates, UUID.randomUUID())); // named faction holds none of them
        assertEquals(a, BlockadeCommand.pickOursTarget(List.of(a), null)); // unique match proceeds
    }

    @Test void pickOursTargetRefusesSameFactionTwoSameNamedPorts() {
        // Re-audit 2 V1 tail (1.0.7): ONE target faction holding TWO
        // same-named ports, both blockaded by us. The 1.0.6 named pick
        // returned the first faction-axis match silently; the port
        // axis now refuses, in either record order.
        BlockadeRecord a = rec(US, ALPHA, "harbor-1", "Harbor");
        BlockadeRecord b = rec(US, ALPHA, "harbor-2", "Harbor");
        List<BlockadeRecord> candidates = List.of(a, b);
        assertNull(BlockadeCommand.pickOursTarget(candidates, ALPHA));
        assertNull(BlockadeCommand.pickOursTarget(List.of(b, a), ALPHA));
        assertEquals(List.of("harbor-1", "harbor-2"), BlockadeCommand.distinctPortIds(candidates));
        assertEquals(List.of(a, b), BlockadeCommand.oursAxisMatches(candidates, ALPHA));
        // A typed port id collapses the candidate set to that port
        // before the pick, and then the named pick resolves exactly.
        assertEquals(b, BlockadeCommand.pickOursTarget(
                BlockadeCommand.oursCandidates(List.of(a, b), "harbor-2"), ALPHA));
    }

    // ------------------------------------------------------------ run

    @Test void runTargetsArePortsNotRecords() {
        BlockadeRecord a1 = rec(BLOCKADER, ALPHA, "port-a", "Harbor");
        BlockadeRecord a2 = rec(US, ALPHA, "port-a", "Harbor"); // a second fleet closing the SAME port
        BlockadeRecord b = rec(BLOCKADER, BETA, "port-b", "Harbor"); // a different port, same name
        List<BlockadeRecord> all = List.of(a1, a2, b);
        assertEquals(List.of("port-a", "port-b"), BlockadeCommand.runTargetPortIds(all, "Harbor"));
        assertEquals(List.of("port-a"), BlockadeCommand.runTargetPortIds(List.of(a1, a2), "Harbor"));
        assertEquals(List.of("port-b"), BlockadeCommand.runTargetPortIds(all, "port-b"));
        assertTrue(BlockadeCommand.runTargetPortIds(all, "Nowhere").isEmpty());
    }

    @Test void runTargetsSkipClosedRecords() {
        BlockadeRecord closed = rec(BLOCKADER, ALPHA, "port-a", "Harbor");
        closed.state = "CLOSED";
        assertTrue(BlockadeCommand.runTargetPortIds(List.of(closed), "Harbor").isEmpty());
    }

    // ------------------------------------------------------------ buyoff

    @Test void buyoffSameNamedPortsAreAmbiguousByNameExactById() {
        BlockadeRecord a = rec(BLOCKADER, US, "port-a", "Harbor");
        BlockadeRecord b = rec(BLOCKADER, US, "port-b", "Harbor");
        List<BlockadeRecord> against = List.of(a, b);
        // The pre-fix code returned the LAST name match (b); now a shared
        // name resolves to nothing and the caller refuses naming both.
        assertNull(BlockadeCommand.pickBuyoffTarget(against, BLOCKADER, "Harbor"));
        assertEquals(a, BlockadeCommand.pickBuyoffTarget(against, BLOCKADER, "port-a"));
        assertEquals(b, BlockadeCommand.pickBuyoffTarget(against, BLOCKADER, "port-b"));
    }
}
