package com.argutus.blockades.store;

import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
import com.argutus.blockades.model.RunRec;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Codec round-trip + the B13 test 5 shape: war-death cleanup reads
 * openUnderWar - every record under a dead war is reachable for
 * same-cycle closure, and closed records are not.
 */
class BlockadeDataCodecTest {

    @Test void roundTripPreservesRecordsOffersRunsAndLedgers() {
        BlockadeData d = new BlockadeData();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        BlockadeRecord r = new BlockadeRecord();
        r.id = "blk-1"; r.warId = "war-1"; r.blockader = a; r.targetFaction = b;
        r.targetPortId = "port-9"; r.targetPortName = "Saltmarsh";
        r.ships.add(new BlockadeRecord.ShipCommit("ship-1", "HMS Argument", 2, a, false));
        r.ships.add(new BlockadeRecord.ShipCommit("ship-2", "Hired Hull", 1, a, true)); // R70 mercenary
        r.crews = 12; r.committedDay = 100; r.arrivalDay = 102; r.state = "ACTIVE"; r.pooled = true;
        d.blockades.add(r);
        BuyoffOffer o = new BuyoffOffer();
        o.id = "off-1"; o.blockadeId = "blk-1"; o.fromFaction = b; o.toBlockader = a;
        o.targetPortId = "port-9"; o.amount = 500; o.createdDay = 101; o.expiresDay = 104; o.status = "PENDING";
        d.offers.add(o);
        RunRec run = new RunRec();
        run.id = "run-1"; run.runnerKey = "npc:7"; run.runnerName = "Quiet Caravan"; run.targetPortId = "port-9";
        run.tier = 1; run.cargoValue = 80; run.effectiveness = 0.66; run.caught = false; run.premiumPaid = 132.8; run.day = 103;
        d.runs.add(run);
        d.grievance.put(BlockadeData.grievanceKey(b, a), 3);
        d.immunity.put(BlockadeData.immunityKey(a, b, "war-1"), 110L);
        d.ledger.add("BLOCKADE IMPOSED");
        d.blockadeSeq = 1; d.offerSeq = 1; d.runSeq = 1;

        BlockadeData back = BlockadeData.fromMap(d.toMap());
        assertEquals(1, back.blockades.size());
        BlockadeRecord br = back.blockades.get(0);
        assertEquals("war-1", br.warId);
        assertEquals(2, br.ships.size());
        assertTrue(br.ships.get(1).mercenary);
        assertEquals(2, br.fundedShips());
        assertEquals("ACTIVE", br.state);
        assertEquals(1, back.offers.size());
        assertEquals(500.0, back.offers.get(0).amount, 0.001);
        assertEquals(1, back.runs.size());
        assertEquals(132.8, back.runs.get(0).premiumPaid, 0.001);
        assertEquals(3, back.grievance.get(BlockadeData.grievanceKey(b, a)));
        assertEquals(110L, back.immunity.get(BlockadeData.immunityKey(a, b, "war-1")));
        assertEquals(1, back.openUnderWar("war-1").size());
        br.state = "CLOSED";
        assertEquals(0, back.openUnderWar("war-1").size()); // closed records leave no orphan state
        Map<String, Object> m = back.toMap();
        assertTrue(m.containsKey("blockades"));
    }
}
