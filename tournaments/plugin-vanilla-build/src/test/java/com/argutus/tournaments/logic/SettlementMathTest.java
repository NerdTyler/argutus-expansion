package com.argutus.tournaments.logic;

import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;
import com.argutus.tournaments.store.TournamentsData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Settle idempotency (1.0.1, audit CRIT-2 + the HIGH-5 payout-ordering
 * item): a format's purse is computed ONCE from the actual escrow,
 * recorded, and marked settled in persisted state BEFORE money moves —
 * so a double settle pays exactly once, and a crash between the save
 * and the payout can never pay twice on reload. The manager's payout
 * paths (completeFormat / settlePool / refundFee / refundAllStakes /
 * cancel) all gate on the markers exercised here.
 */
class SettlementMathTest {

    private static TournamentRec tournament() {
        TournamentRec t = new TournamentRec();
        t.id = "T1";
        t.hostFaction = UUID.randomUUID();
        t.seedPerFormat = 500;
        t.artifactPremiumPerFormat = 500;
        t.formats.add("melee");
        return t;
    }

    @Test
    void firstSettlementRecordsThePurseComputedFromEscrow() {
        TournamentRec t = tournament();
        // Escrow at first settle: seed 500 + fees 75 + premium 500.
        double purse = SettlementMath.beginSettlement(t, "melee",
                PurseMath.purseTotal(t.seedPerFormat, 75, t.artifactPremiumPerFormat));
        assertEquals(1075.0, purse, 0.001);
        assertTrue(SettlementMath.alreadySettled(t, "melee"));
        assertEquals(1075.0, SettlementMath.recordedPurse(t, "melee", 0), 0.001);
    }

    @Test
    void doubleSettlePaysExactlyOnce() {
        TournamentRec t = tournament();
        double first = SettlementMath.beginSettlement(t, "melee", 1075.0);
        assertEquals(1075.0, first, 0.001);
        // The second settle — even with a DIFFERENT recomputed purse
        // (the old bug recomputed seed+premium from config) — is refused.
        double second = SettlementMath.beginSettlement(t, "melee", 1000.0);
        assertEquals(-1, second, 0.001);
        assertEquals(1075.0, SettlementMath.recordedPurse(t, "melee", 0), 0.001,
                "the recorded purse is never recomputed");
    }

    @Test
    void settlementIsPerFormat() {
        TournamentRec t = tournament();
        t.formats.add("archery");
        assertEquals(600.0, SettlementMath.beginSettlement(t, "melee", 600.0), 0.001);
        assertFalse(SettlementMath.alreadySettled(t, "archery"));
        assertEquals(300.0, SettlementMath.beginSettlement(t, "archery", 300.0), 0.001);
        assertEquals(-1, SettlementMath.beginSettlement(t, "melee", 600.0), 0.001);
    }

    @Test
    void crashAfterMarkerSavedReloadSettleAgainPaysNothing() {
        // Simulate the manager's ordering: compute + mark + SAVE (codec
        // round trip stands in for the persisted tournaments.yml), then
        // the crash hits before/during the payout. On reload the format
        // is already settled, so the re-settle is a no-op.
        TournamentsData d = new TournamentsData();
        TournamentRec t = tournament();
        d.tournaments.add(t);
        double purse = SettlementMath.beginSettlement(t, "melee", 1075.0);
        assertEquals(1075.0, purse, 0.001);

        TournamentsData reloaded = TournamentsData.fromMap(d.toMap());
        TournamentRec rt = reloaded.tournamentById("T1");
        assertNotNull(rt);
        assertTrue(SettlementMath.alreadySettled(rt, "melee"), "the settled marker must survive the save");
        assertEquals(1075.0, SettlementMath.recordedPurse(rt, "melee", 0), 0.001);
        assertEquals(-1, SettlementMath.beginSettlement(rt, "melee", 1075.0), 0.001,
                "a reload after the crash must not be able to pay the format again");
    }

    @Test
    void refundMarkersPersistSoReloadedRefundsSelectNothing() {
        // The refund paths select on ESCROWED and mark REFUNDED + save
        // BEFORE depositing. After a crash + reload, the same selection
        // (the exact predicates refundFee / refundAllStakes / cancel use)
        // must find nothing left to pay.
        TournamentsData d = new TournamentsData();
        TournamentRec t = tournament();
        t.state = "CANCELLED"; // cancel persists the state before moving money
        d.tournaments.add(t);

        EntrantRec e = new EntrantRec();
        e.id = "E1"; e.tournamentId = "T1"; e.format = "melee";
        e.personKey = UUID.randomUUID().toString(); e.feePaid = 25; e.feeState = "REFUNDED";
        e.status = "WITHDRAWN";
        d.entrants.add(e);

        StakeRec s = new StakeRec();
        s.id = "S1"; s.poolKey = "T1|melee|outright"; s.tournamentId = "T1";
        s.bettorKey = e.personKey; s.amount = 100; s.state = "REFUNDED"; s.payout = 100;
        d.stakes.add(s);

        TournamentsData back = TournamentsData.fromMap(d.toMap());
        TournamentRec bt = back.tournamentById("T1");
        assertEquals("CANCELLED", bt.state, "cancel re-entry is blocked by the persisted state");
        EntrantRec be = back.entrants.get(0);
        assertFalse(be.feeState.equals("ESCROWED"), "refundFee's selection predicate finds nothing");
        assertTrue(back.stakes.stream().noneMatch(x -> x.tournamentId.equals("T1") && x.state.equals("ESCROWED")),
                "refundAllStakes' selection predicate finds nothing");
    }

    @Test
    void legacyRecordsWithoutMarkersLoadUnsettled() {
        // Pre-1.0.1 saves have no settledFormats/formatPurses keys: they
        // must load as never-settled (the codec defaults), not crash.
        TournamentsData d = new TournamentsData();
        TournamentRec t = tournament();
        d.tournaments.add(t);
        TournamentsData back = TournamentsData.fromMap(d.toMap());
        TournamentRec bt = back.tournaments.get(0);
        assertTrue(bt.settledFormats.isEmpty());
        assertTrue(bt.formatPurses.isEmpty());
        assertFalse(SettlementMath.alreadySettled(bt, "melee"));
    }
}
