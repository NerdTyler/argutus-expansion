package com.argutus.tournaments.store;

import com.argutus.tournaments.TournamentsManager;
import com.argutus.tournaments.model.PayoutRec;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MED-10 / HIGH-5 (1.0.2): failed external payouts persist as
 * PENDING PayoutRecs in tournaments.yml — they survive a reload
 * (so the retry vehicle is never lost) and are the only retry path.
 * LOW-11: day math takes its zone from configuration, tested here
 * as the pure epochDayAt the manager's todayEpochDay() delegates to.
 */
class PendingPayoutCodecTest {

    @Test
    void pendingPayoutSurvivesCodecRoundTrip() {
        TournamentsData d = new TournamentsData();
        PayoutRec q = new PayoutRec();
        q.id = "P1"; q.kind = "VAULT"; q.targetKey = "550e8400-e29b-41d4-a716-446655440000";
        q.amount = 125; q.label = "book settle T1|melee|outright"; q.state = "PENDING";
        d.pendingPayouts.add(q);
        d.payoutSeq = 1;

        TournamentsData back = TournamentsData.fromMap(d.toMap());
        assertEquals(1, back.pendingPayouts.size());
        PayoutRec r = back.pendingPayouts.get(0);
        assertEquals("P1", r.id);
        assertEquals("VAULT", r.kind);
        assertEquals(125, r.amount, 0.001);
        assertEquals("PENDING", r.state);
        assertEquals(1, back.payoutSeq);
    }

    @Test
    void epochDayUsesTheGivenZone() {
        // 2026-11-28T04:30:00Z is still Nov 27 in Detroit (23:30 EST)
        // but already Nov 28 in UTC — the split LOW-11 forbids when
        // the scheduler and the day math disagree on the zone.
        long instant = java.time.Instant.parse("2026-11-28T04:30:00Z").toEpochMilli();
        long detroit = TournamentsManager.epochDayAt(instant, ZoneId.of("America/Detroit"));
        long utc = TournamentsManager.epochDayAt(instant, ZoneId.of("UTC"));
        assertEquals(java.time.LocalDate.of(2026, 11, 27).toEpochDay(), detroit);
        assertEquals(java.time.LocalDate.of(2026, 11, 28).toEpochDay(), utc);
    }
}
