package com.argutus.blockades.store;

import com.argutus.blockades.model.BlockadeRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B8.4 FIRST door (1.0.1) - the settlement lift selection contract
 * behind BlockadesManager.liftBlockadesForWar, exercised at the
 * pure data layer (house pattern: BlockadeData carries no Bukkit
 * types so the codec - and now the lift matching - stays testable).
 *
 * warId is the Factions pair key: FactionManager.pairKey sorts the
 * two faction UUID strings and joins them with "|"; Factions'
 * wars() map is keyed by it, Blockades' FactionsHook reads that
 * key as WarInfo.warId, and commit() stamps it on every record.
 * The settlement caller passes SettlementMath.warId(pairKey),
 * which is the pair key unchanged - so exact string equality IS
 * the verified match, and a differently-ordered key must NOT hit.
 */
class BlockadeDataLiftTest {

    private static final UUID ALPHA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BRAVO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID CHARLIE = UUID.fromString("33333333-3333-3333-3333-333333333333");

    /** Factions pairKey shape: lexicographically sorted "uuid|uuid". */
    private static String pairKey(UUID a, UUID b) {
        String x = a.toString(), y = b.toString();
        return x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
    }

    private static BlockadeRecord rec(String id, String warId, UUID blockader, UUID target, String state) {
        BlockadeRecord r = new BlockadeRecord();
        r.id = id;
        r.warId = warId;
        r.blockader = blockader;
        r.targetFaction = target;
        r.targetPortId = "port-" + id;
        r.targetPortName = "Port " + id;
        r.state = state;
        return r;
    }

    @Test void liftsEveryOpenStateOfTheMatchingWarAndBlockader() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        d.blockades.add(rec("blk-1", war, ALPHA, BRAVO, "TRANSIT"));
        d.blockades.add(rec("blk-2", war, ALPHA, BRAVO, "ACTIVE"));
        d.blockades.add(rec("blk-3", war, ALPHA, BRAVO, "DECAYING"));
        List<BlockadeRecord> lifted = d.liftForWar(war, ALPHA, 42);
        assertEquals(3, lifted.size());
        for (BlockadeRecord r : lifted) assertEquals("CLOSED", r.state);
    }

    @Test void otherWarsAndOtherBlockadersUntouched() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        String otherWar = pairKey(ALPHA, CHARLIE);
        BlockadeRecord mine = rec("blk-1", war, ALPHA, BRAVO, "ACTIVE");
        BlockadeRecord sameWarOtherBlockader = rec("blk-2", war, BRAVO, ALPHA, "ACTIVE");
        BlockadeRecord sameBlockaderOtherWar = rec("blk-3", otherWar, ALPHA, CHARLIE, "ACTIVE");
        d.blockades.add(mine);
        d.blockades.add(sameWarOtherBlockader);
        d.blockades.add(sameBlockaderOtherWar);
        List<BlockadeRecord> lifted = d.liftForWar(war, ALPHA, 42);
        assertEquals(1, lifted.size());
        assertEquals(mine, lifted.get(0));
        assertTrue(sameWarOtherBlockader.open());
        assertTrue(sameBlockaderOtherWar.open());
    }

    @Test void closureCarriesTheSettlementCauseAndDay() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        BlockadeRecord r = rec("blk-1", war, ALPHA, BRAVO, "ACTIVE");
        d.blockades.add(r);
        d.liftForWar(war, ALPHA, 42);
        assertEquals("CLOSED", r.state);
        assertEquals("settlement", r.closedReason);
        assertEquals(42, r.closedDay);
    }

    @Test void idempotentSecondLiftIsACleanNoOp() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        BlockadeRecord r = rec("blk-1", war, ALPHA, BRAVO, "ACTIVE");
        d.blockades.add(r);
        assertEquals(1, d.liftForWar(war, ALPHA, 42).size());
        // Second lift: nothing matches, and the first closure is not rewritten.
        assertTrue(d.liftForWar(war, ALPHA, 99).isEmpty());
        assertEquals(42, r.closedDay);
        assertEquals("settlement", r.closedReason);
    }

    @Test void alreadyClosedRecordsAreNeverRecounted() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        BlockadeRecord dead = rec("blk-1", war, ALPHA, BRAVO, "CLOSED");
        dead.closedReason = "war-ended";
        dead.closedDay = 7;
        d.blockades.add(dead);
        assertTrue(d.liftForWar(war, ALPHA, 42).isEmpty());
        assertEquals("war-ended", dead.closedReason);
        assertEquals(7, dead.closedDay);
    }

    @Test void unknownWarNullAndMalformedKeysAreCleanNoOps() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        BlockadeRecord r = rec("blk-1", war, ALPHA, BRAVO, "ACTIVE");
        d.blockades.add(r);
        assertTrue(d.liftForWar(pairKey(BRAVO, CHARLIE), ALPHA, 42).isEmpty());
        assertTrue(d.liftForWar(null, ALPHA, 42).isEmpty());
        assertTrue(d.liftForWar(war, null, 42).isEmpty());
        assertTrue(r.open());
    }

    @Test void warIdMatchingIsTheExactPairKeyNotAReordering() {
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO); // "1111...|2222..."
        BlockadeRecord r = rec("blk-1", war, ALPHA, BRAVO, "ACTIVE");
        d.blockades.add(r);
        // The same two UUIDs joined in the WRONG order are a different
        // key and must not lift anything - the caller derives the key
        // through pairKey, never by hand.
        String reversed = BRAVO + "|" + ALPHA;
        assertTrue(d.liftForWar(reversed, ALPHA, 42).isEmpty());
        assertTrue(r.open());
        assertEquals(1, d.liftForWar(war, ALPHA, 42).size());
    }

    @Test void settlementLiftGrantsNoBuyoffImmunity() {
        // B8.4's two doors stay distinct: the buy-off immunity window
        // is written ONLY by the mid-war acceptOffer path. A settlement
        // lift at the data layer touches records, never the immunity map.
        BlockadeData d = new BlockadeData();
        String war = pairKey(ALPHA, BRAVO);
        d.blockades.add(rec("blk-1", war, ALPHA, BRAVO, "ACTIVE"));
        d.liftForWar(war, ALPHA, 42);
        assertTrue(d.immunity.isEmpty());
    }
}
