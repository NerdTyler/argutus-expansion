package com.argutus.tournaments.store;

import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.RenownRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Codec round-trips (house pattern): every record survives toMap/fromMap, and the shared renown store with it (R32). */
class TournamentsDataCodecTest {

    @Test
    void fullStateRoundTrips() {
        TournamentsData d = new TournamentsData();
        TournamentRec t = new TournamentRec();
        t.id = "T1"; t.hostFaction = UUID.randomUUID(); t.hostName = "Argutus";
        t.groundsId = "arena-1"; t.groundsName = "Sunken Pit"; t.groundsTier = 2;
        t.eventDay = 20000; t.state = "IN_PROGRESS";
        t.formats.add("melee"); t.formats.add("grand-melee");
        t.feeFormats.add("melee"); t.deathmatchFormats.add("melee");
        t.seedPerFormat = 500; t.bookOperator = "SYSTEM";
        t.barredFactions.add(UUID.randomUUID().toString());
        d.tournaments.add(t);

        EntrantRec e = new EntrantRec();
        e.id = "E1"; e.tournamentId = "T1"; e.format = "melee";
        e.personKey = "npc:cit-1"; e.personName = "Aldric"; e.kind = "CITIZEN";
        e.faction = t.hostFaction; e.rating = 350; e.seed = 1; e.status = "ENTERED";
        d.entrants.add(e);

        BoutRec b = new BoutRec();
        b.id = "B1"; b.tournamentId = "T1"; b.format = "melee"; b.round = 1;
        b.aKey = e.personKey; b.aName = "Aldric"; b.bKey = "p-2"; b.bName = "Bea";
        b.state = "DONE"; b.winnerKey = e.personKey; b.howDecided = "YIELD";
        d.bouts.add(b);

        StakeRec s = new StakeRec();
        s.id = "S1"; s.poolKey = b.poolKey(); s.tournamentId = "T1";
        s.bettorKey = "p-9"; s.bettorName = "Cato"; s.targetKey = e.personKey; s.targetName = "Aldric";
        s.amount = 100; s.state = "ESCROWED";
        d.stakes.add(s);
        d.bookLedger.add("STAKE S1 Cato 100 on Aldric");
        d.tournamentSeq = 1; d.entrantSeq = 1; d.boutSeq = 1; d.stakeSeq = 1;

        TournamentsData back = TournamentsData.fromMap(d.toMap());
        assertEquals(1, back.tournaments.size());
        TournamentRec bt = back.tournaments.get(0);
        assertEquals("Sunken Pit", bt.groundsName);
        assertEquals(2, bt.groundsTier);
        assertTrue(bt.deathmatch("melee"));
        assertTrue(bt.feeCharged("melee"));
        assertEquals(t.hostFaction, bt.hostFaction);
        EntrantRec be = back.entrants.get(0);
        assertEquals(350, be.rating);
        assertTrue(be.citizen());
        BoutRec bb = back.bouts.get(0);
        assertEquals("YIELD", bb.howDecided);
        assertEquals(b.poolKey(), back.stakes.get(0).poolKey);
        assertEquals(1, back.bookLedger.size());
        assertEquals(1, back.tournamentSeq);
    }

    @Test
    void renownRoundTripsForTheSharedStore() {
        RenownData rd = new RenownData();
        RenownRec r = rd.ofOrCreate("npc:cit-1", "Aldric");
        r.points = 42.5; r.boutsFought = 9; r.boutsWon = 6; r.titlesWon = 1;
        r.titles.add("Champion of Sunken Pit (Melee)");
        r.epithet = "the Bull of Sunken Pit";
        RenownData back = RenownData.fromMap(rd.toMap());
        RenownRec br = back.of("npc:cit-1");
        assertEquals(42.5, br.points, 0.001);
        assertEquals(6, br.boutsWon);
        assertEquals("Champion of Sunken Pit (Melee)", br.titles.get(0));
        assertEquals("the Bull of Sunken Pit", br.epithet);
        assertEquals("Aldric", back.ranked().get(0).personName);
    }
}
