package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath.*;
import com.argutus.schemes.model.SchemeRec;
import java.util.Random;
import java.util.UUID;
/** Lifecycle + daily-step engine (SPEC §S16 lifecycle, §S3, §S9.2). */
class SchemeEngineTest {
    private final SchemeSettings cfg = new SchemeSettings();

    private SchemeRec rec(Type t) {
        SchemeRec r = new SchemeRec();
        r.id = "SC1"; r.type = t.name(); r.state = "RUNNING";
        r.schemerFaction = UUID.randomUUID(); r.targetFaction = UUID.randomUUID();
        r.authorizerKey = "player-1"; r.authorizerName = "Tyler";
        r.executionMode = "CONFIRM_AT_READY";
        r.startedDay = 0;
        return r;
    }

    private SchemeEngine.Inputs inputs(Access a) {
        SchemeEngine.Inputs in = new SchemeEngine.Inputs();
        in.paid = true; in.access = a; in.accessAvailable = true;
        in.targetCI = 0.0; in.governmentDefenses = 1.0;
        return in;
    }

    private void ride(SchemeRec r, SchemeEngine.Inputs in, int days, long startDay) {
        Random rng = new Random(42);
        for (int d = 0; d < days; d++) SchemeEngine.dailyStep(r, in, cfg, startDay + d, rng);
    }

    @Test void lifecycleSwayTurnsAtReady() {
        SchemeRec r = rec(Type.SWAY);
        ride(r, inputs(Access.OFFICER), 5, 0); // 10/day vs threshold 50
        assertEquals("EXECUTED", r.state);
        assertTrue(r.turned);
        assertEquals(20.0, r.loyaltyDrift, 0.001); // 4/day of drift fed to §25.9 inputs (§S5)
    }

    @Test void lifecycleFabricateHoldsAtReadyForExecute() {
        SchemeRec r = rec(Type.FABRICATE);
        ride(r, inputs(Access.WORKER), 6, 0); // 60 threshold
        assertEquals("READY", r.state);
        assertTrue(r.readyDay >= 0);
        // Riding past READY buys quality with exposure (§S4 overshoot: 120/60 = 100% -> PLAUSIBLE).
        ride(r, inputs(Access.WORKER), 6, 6);
        assertEquals("READY", r.state);
        assertEquals(ClaimQuality.PLAUSIBLE, SchemeMath.claimQuality(r.progress, cfg.fabricateThreshold));
    }

    @Test void assassinationConfirmAtReadyHolds() {
        SchemeRec r = rec(Type.ASSASSINATION);
        ride(r, inputs(Access.OFFICER), 9, 0); // 90 threshold
        assertEquals("READY", r.state); // the knife never falls on a forgotten timer (§S7.2)
        assertEquals(0, r.executedDay);
    }

    @Test void assassinationPreAuthorizedFiresAtReady() {
        SchemeRec r = rec(Type.ASSASSINATION);
        r.executionMode = "PRE_AUTHORIZED"; // R59: signed at initiation, fires at READY
        ride(r, inputs(Access.OFFICER), 9, 0);
        assertEquals("EXECUTED", r.state);
        assertTrue(r.executedDay > 0);
    }

    @Test void swayVsPlayerBecomesOvertBribeOffer() {
        SchemeRec r = rec(Type.SWAY);
        r.targetIsPlayer = true; r.bribeTargetPlayer = UUID.randomUUID().toString(); r.bribePrice = 500;
        ride(r, inputs(Access.OFFICER), 5, 0);
        assertEquals("READY", r.state);       // holds as an OFFER, never a silent turn (R56)
        assertEquals("OFFERED", r.bribeState);
        assertFalse(r.turned);
        assertEquals(0.0, r.loyaltyDrift, 0.001); // a player's loyalty value is never drifted
    }

    @Test void unpaidStallThenCollapseBurnsAsset() {
        SchemeRec r = rec(Type.FABRICATE);
        SchemeEngine.Inputs in = inputs(Access.WORKER);
        in.paid = false;
        Random rng = new Random(1);
        for (int d = 0; d < 3; d++) SchemeEngine.dailyStep(r, in, cfg, d, rng);
        assertEquals("RUNNING", r.state);      // grace window (§S2.3)
        assertEquals(0.0, r.progress, 0.001);  // stalled: no progress while unpaid
        SchemeEngine.dailyStep(r, in, cfg, 3, rng);
        SchemeEngine.dailyStep(r, in, cfg, 4, rng);
        assertEquals("ABORTED", r.state);
        assertTrue(r.assetBurned);             // an unpaid network talks
    }

    @Test void accessPauseKeepsExposureAccruing() {
        SchemeRec r = rec(Type.FABRICATE);
        SchemeEngine.Inputs in = inputs(Access.NONE);
        in.accessAvailable = false;            // agent caught / cover blown (§S2.1)
        SchemeEngine.dailyStep(r, in, cfg, 0, new Random(1));
        assertEquals(0.0, r.progress, 0.001);  // paused: no progress
        assertTrue(r.exposure > 0);            // exposure still accrues at the base rate
        // Access restored: the scheme resumes.
        in.accessAvailable = true; in.access = Access.WORKER;
        SchemeEngine.dailyStep(r, in, cfg, 1, new Random(1));
        assertTrue(r.progress > 0);
    }

    @Test void doubleAgentConvertsProgressToExposure() {
        SchemeRec r = rec(Type.FABRICATE);
        SchemeEngine.Inputs in = inputs(Access.WORKER);
        in.doubleAgent = true;                 // §S3.4: the turned agent feeds FALSE progress
        var res = SchemeEngine.dailyStep(r, in, cfg, 0, new Random(1));
        assertEquals(0.0, r.progress, 0.001);
        assertEquals(10.0, r.exposure, 0.001); // the full step lands as exposure instead
        assertTrue(res.events.contains("FALSE_PROGRESS"));
    }

    @Test void discoveryUnderCiExtremes() {
        // A swept Technocracy (CI 1.0, defenses 1.5) is a graveyard: assassination
        // exposure 10 * 1.5 * 1.5 = 22.5/day crosses 100 inside five days.
        SchemeRec doomed = rec(Type.ASSASSINATION);
        SchemeEngine.Inputs hard = inputs(Access.OFFICER);
        hard.targetCI = 1.0; hard.governmentDefenses = 1.5;
        Random rng = new Random(7);
        int days = 0;
        while (doomed.active() && days < 12) { SchemeEngine.dailyStep(doomed, hard, cfg, days, rng); days++; }
        assertFalse(doomed.active());
        assertTrue(days <= 6, "swept target should kill the scheme fast, took " + days);
        // An unswept target is not safe, only safer: CI 0 still accrues 5/day and crosses eventually.
        SchemeRec slow = rec(Type.ASSASSINATION);
        SchemeEngine.Inputs soft = inputs(Access.OFFICER);
        Random rng2 = new Random(7);
        int d2 = 0;
        while (slow.active() && d2 < 30) { SchemeEngine.dailyStep(slow, soft, cfg, d2, rng2); d2++; }
        assertTrue(slow.progress >= cfg.assassinationThreshold || !slow.active()); // reached READY or was caught riding long
    }

    @Test void undermineTicksRideInsideEngine() {
        SchemeRec r = rec(Type.UNDERMINE);
        SchemeEngine.Inputs in = inputs(Access.RESIDENT);
        in.targetLegitimacy = 70; in.undermineEventsInWindow = 0;
        var res = SchemeEngine.dailyStep(r, in, cfg, 0, new Random(1));
        assertTrue(res.events.contains("UNDERMINE_TICK"));
        assertEquals(2.0, res.undermineTickSize, 0.001);
        assertEquals("RUNNING", r.state); // continuous, never READY-fired (§S6)
        // Window cap reached: no tick.
        in.undermineEventsInWindow = 1;
        var res2 = SchemeEngine.dailyStep(r, in, cfg, 1, new Random(1));
        assertFalse(res2.events.contains("UNDERMINE_TICK"));
        // At the floor: no tick, ever (§S6).
        in.undermineEventsInWindow = 0; in.targetLegitimacy = 35;
        var res3 = SchemeEngine.dailyStep(r, in, cfg, 2, new Random(1));
        assertFalse(res3.events.contains("UNDERMINE_TICK"));
    }

    @Test void flavorSchemesNeverAdvance() {
        // §S10 tested invariant: an NPC offensive flavor record has no progress, no exposure, no effect.
        SchemeRec r = rec(Type.ASSASSINATION);
        r.flavorOnly = true; r.npcSchemer = true;
        ride(r, inputs(Access.OFFICER), 20, 0);
        assertEquals(0.0, r.progress, 0.001);
        assertEquals(0.0, r.exposure, 0.001);
        assertEquals("RUNNING", r.state);
    }

    @Test void tailAttributionAndLapse() {
        // A witness-class (assassination) tail can attribute years of cycles later inside 90 days;
        // with a rigged always-low roll it attributes on day 0.
        SchemeRec r = rec(Type.ASSASSINATION);
        r.state = "EXECUTED"; r.executedDay = 10;
        Random low = new Random() { @Override public double nextDouble() { return 0.0; } };
        assertEquals("TAIL_ATTRIBUTED", SchemeEngine.tailStep(r, 10, cfg, low));
        assertEquals("EXPOSED", r.state);
        // Past the tail the record goes SPENT regardless of rolls.
        SchemeRec r2 = rec(Type.FABRICATE);
        r2.state = "EXECUTED"; r2.executedDay = 0;
        assertEquals("TAIL_SPENT", SchemeEngine.tailStep(r2, 31, cfg, new Random(1)));
        assertEquals("SPENT", r2.state);
    }

    @Test void huntRidesAndUnpaidCollapse() {
        SchemeRec h = rec(Type.HUNT);
        h.blind = true;
        ride(h, inputs(Access.NONE), 3, 0);
        assertEquals("RUNNING", h.state);
        assertEquals(3.0, h.progress, 0.001); // days ridden
        SchemeEngine.Inputs broke = inputs(Access.NONE);
        broke.paid = false;
        Random rng = new Random(1);
        for (int d = 0; d < 5; d++) SchemeEngine.dailyStep(h, broke, cfg, d, rng);
        assertEquals("ABORTED", h.state);
    }
}
