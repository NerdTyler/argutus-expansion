package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LetterMath (SPEC §L12, §L15): leg/window math incl. the §L6.3 formal
 * floor, the §L7.4 honor predicate over synthetic act logs (R62: a
 * carrier's private brawl never voids), the §L7 eligibility matrix —
 * every condition independently falsifiable, R61 read FIRST — and the
 * §L8 intercept bands, monotonic in each input.
 */
class LetterMathTest {

    private static final double DELTA = 4.0, FACTOR = 0.5;
    private static final int DAYS = 3;
    private static final long T0 = 1_700_000_000_000L;
    private static final long HOUR = LetterMath.HOUR_MILLIS;

    // ------------------------------------------------------------ legs & travel (§L6.2)

    @Test
    void legRatesMatchSpecTable() {
        assertEquals(1.5, LetterMath.legRate(LetterMath.Mode.ROAD, null), 0.001);
        assertEquals(1.6, LetterMath.legRate(LetterMath.Mode.BRIDGE, null), 0.001);
        assertEquals(1.75, LetterMath.legRate(LetterMath.Mode.TUNNEL, null), 0.001);
        assertEquals(2.5, LetterMath.legRate(LetterMath.Mode.SUBWAY, null), 0.001);
        assertEquals(1.2, LetterMath.legRate(LetterMath.Mode.SHIP, null), 0.001);
        assertEquals(2.0, LetterMath.legRate(LetterMath.Mode.PROJECT_ROAD, null), 0.001); // §30 highway
        assertEquals(3.0, LetterMath.legRate(LetterMath.Mode.ROAD, Map.of("road", 3.0)), 0.001); // config wins
    }

    @Test
    void legTicksScaleWithDistanceAndMode() {
        // 1200 blocks open country at the 1200/day base rate = one full day.
        assertEquals(24_000, LetterMath.legTicks(1200, LetterMath.Mode.OPEN, 1200, null));
        // ROAD x1.5: two-thirds of a day. SUBWAY x2.5 is the fast, safe way (§L8.1).
        assertEquals(16_000, LetterMath.legTicks(1200, LetterMath.Mode.ROAD, 1200, null));
        assertEquals(9_600, LetterMath.legTicks(1200, LetterMath.Mode.SUBWAY, 1200, null));
        assertEquals(0, LetterMath.legTicks(0, LetterMath.Mode.ROAD, 1200, null));
        long route = LetterMath.travelTicks(List.of(
                new LetterMath.Leg(1200, LetterMath.Mode.ROAD),
                new LetterMath.Leg(1200, LetterMath.Mode.SUBWAY)), 1200, null);
        assertEquals(16_000 + 9_600, route);
    }

    @Test
    void modeDangerFollowsTheTransportLadder() {
        assertEquals(1.0, LetterMath.modeDanger(LetterMath.Mode.ROAD), 0.001);   // most dangerous
        assertEquals(0.1, LetterMath.modeDanger(LetterMath.Mode.SUBWAY), 0.001); // least
        assertTrue(LetterMath.modeDanger(LetterMath.Mode.ROAD) > LetterMath.modeDanger(LetterMath.Mode.TUNNEL));
        assertTrue(LetterMath.modeDanger(LetterMath.Mode.TUNNEL) > LetterMath.modeDanger(LetterMath.Mode.SUBWAY));
    }

    // ------------------------------------------------------------ the window & the floor (§L6.3, §L6.5)

    @Test
    void tier2WindowNeverBeatsTheFormalFloor() {
        // A declaration for the faction across the river: 10 blocks by road is minutes of travel.
        long ticks = LetterMath.legTicks(10, LetterMath.Mode.ROAD, 1200, null);
        LetterMath.DeliveryWindow w = LetterMath.deliveryWindow(T0, ticks, 2, 1.0, 1.5);
        assertEquals(T0 + HOUR, w.earliestMillis()); // the floor hour, served in full
        assertTrue(w.expectedMillis() >= w.earliestMillis());
        assertTrue(w.overdueMillis() >= w.expectedMillis());
    }

    @Test
    void tier0WindowHasNoFloor() {
        long ticks = LetterMath.legTicks(10, LetterMath.Mode.ROAD, 1200, null);
        LetterMath.DeliveryWindow w = LetterMath.deliveryWindow(T0, ticks, 0, 1.0, 1.5);
        assertEquals(T0 + LetterMath.ticksToMillis(ticks), w.earliestMillis());
        assertTrue(w.earliestMillis() < T0 + HOUR);
    }

    @Test
    void overdueIsExpectedTimesTheMargin() {
        long ticks = LetterMath.legTicks(1200, LetterMath.Mode.OPEN, 1200, null); // one day of travel
        LetterMath.DeliveryWindow w = LetterMath.deliveryWindow(T0, ticks, 0, 1.0, 1.5);
        assertEquals(T0 + Math.round(LetterMath.ticksToMillis(ticks) * 1.5), w.overdueMillis());
    }

    // ------------------------------------------------------------ honor (§L7.4, R62)

    @Test
    void factionActInsideTheIntervalVoidsHonor() {
        long delivery = T0 + 2 * HOUR;
        var acts = List.of(new LetterMath.HostileAct(T0 + HOUR, true, "raid"));
        assertFalse(LetterMath.honorKept(acts, T0, delivery, 6));
        // an act in the grace hours after delivery voids it too — the interval runs from delivery
        var graceAct = List.of(new LetterMath.HostileAct(delivery + 3 * HOUR, true, "claim action"));
        assertFalse(LetterMath.honorKept(graceAct, T0, delivery, 6));
        // the boundary is inclusive: an act at exactly delivery + grace voids
        var edge = List.of(new LetterMath.HostileAct(delivery + 6 * HOUR, true, "kill"));
        assertFalse(LetterMath.honorKept(edge, T0, delivery, 6));
    }

    @Test
    void carrierPrivateBrawlDoesNotVoidHonor_R62() {
        long delivery = T0 + 2 * HOUR;
        // the carrier picks a personal fight en route — his own affair, his own liability (R62)
        var brawl = List.of(new LetterMath.HostileAct(T0 + HOUR, false, "tavern scuffle"));
        assertTrue(LetterMath.honorKept(brawl, T0, delivery, 6));
        var duel = List.of(new LetterMath.HostileAct(delivery + HOUR, false, "revenge killing of his own"));
        assertTrue(LetterMath.honorKept(duel, T0, delivery, 6));
    }

    @Test
    void actsOutsideTheWindowLeaveHonorKept() {
        long delivery = T0 + 2 * HOUR;
        assertTrue(LetterMath.honorKept(List.of(new LetterMath.HostileAct(T0 - HOUR, true, "old war")), T0, delivery, 6));
        assertTrue(LetterMath.honorKept(List.of(new LetterMath.HostileAct(delivery + 7 * HOUR, true, "after grace")), T0, delivery, 6));
        assertTrue(LetterMath.honorKept(List.of(), T0, delivery, 6));
        assertTrue(LetterMath.honorKept(null, T0, delivery, 6));
    }

    // ------------------------------------------------------------ eligibility (§L7, R61, R66)

    private static LetterMath.EligibilityInput eligible(String instrument, LetterMath.Channel channel) {
        return new LetterMath.EligibilityInput(2, instrument, channel, LetterMath.SealState.INTACT,
                true, true, true, true);
    }

    @Test
    void handCarriedDeclarationEarnsTheFullPackage() {
        for (LetterMath.Channel ch : List.of(LetterMath.Channel.NPC_COURIER,
                LetterMath.Channel.PLAYER_CARRIER, LetterMath.Channel.CONTRACT_COURIER)) {
            LetterMath.BonusPackage pkg = LetterMath.bonusEligibility(eligible("DECLARATION", ch), DELTA, FACTOR, DAYS);
            assertEquals(4.0, pkg.legitimacyDelta(), 0.001, ch.name());
            assertEquals(0.5, pkg.exhaustionFactor(), 0.001, ch.name());
            assertEquals(3, pkg.exhaustionDays(), ch.name());
            assertTrue(pkg.sanctionEligible(), ch.name());
            assertFalse(pkg.isEmpty(), ch.name());
        }
    }

    @Test
    void pouchDeclarationEarnsZeroBonuses_R61() {
        // R61 is read FIRST: every other condition perfect, the package is still EMPTY.
        LetterMath.BonusPackage pkg = LetterMath.bonusEligibility(
                eligible("DECLARATION", LetterMath.Channel.DIPLOMATIC_POUCH), DELTA, FACTOR, DAYS);
        assertTrue(pkg.isEmpty());
        assertEquals(0.0, pkg.legitimacyDelta(), 0.001);
        assertEquals(1.0, pkg.exhaustionFactor(), 0.001);
        assertFalse(pkg.sanctionEligible());
        assertTrue(LetterMath.guaranteedChannel(LetterMath.Channel.DIPLOMATIC_POUCH));
        assertFalse(LetterMath.guaranteedChannel(LetterMath.Channel.PLAYER_CARRIER));
        // ... and the pouch rule reaches even the smaller honors of the other instruments
        assertTrue(LetterMath.bonusEligibility(eligible("PEACE_OFFER", LetterMath.Channel.DIPLOMATIC_POUCH),
                DELTA, FACTOR, DAYS).isEmpty());
    }

    @Test
    void brokenSealVoidsThePackage_R66() {
        var broken = new LetterMath.EligibilityInput(2, "DECLARATION", LetterMath.Channel.NPC_COURIER,
                LetterMath.SealState.BROKEN, true, true, true, true);
        assertTrue(LetterMath.bonusEligibility(broken, DELTA, FACTOR, DAYS).isEmpty());
        var forged = new LetterMath.EligibilityInput(2, "DECLARATION", LetterMath.Channel.NPC_COURIER,
                LetterMath.SealState.FORGED, true, true, true, true);
        assertTrue(LetterMath.bonusEligibility(forged, DELTA, FACTOR, DAYS).isEmpty());
        var unsealed = new LetterMath.EligibilityInput(2, "DECLARATION", LetterMath.Channel.NPC_COURIER,
                LetterMath.SealState.NONE, true, true, true, true);
        assertTrue(LetterMath.bonusEligibility(unsealed, DELTA, FACTOR, DAYS).isEmpty()); // Tier 2 requires the seal (§L3)
    }

    @Test
    void everyOtherConditionIndependentlyFalsifiable() {
        // not delivered
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(2, "DECLARATION",
                LetterMath.Channel.NPC_COURIER, LetterMath.SealState.INTACT, false, true, true, true),
                DELTA, FACTOR, DAYS).isEmpty());
        // honor lost (§L7.4)
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(2, "DECLARATION",
                LetterMath.Channel.NPC_COURIER, LetterMath.SealState.INTACT, true, false, true, true),
                DELTA, FACTOR, DAYS).isEmpty());
        // not the war's FIRST declaration (§L7.1 anti-farm: paid once per war)
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(2, "DECLARATION",
                LetterMath.Channel.NPC_COURIER, LetterMath.SealState.INTACT, true, true, false, true),
                DELTA, FACTOR, DAYS).isEmpty());
        // the §L6.3 floor not genuinely served — a letter in a costume earns nothing
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(2, "DECLARATION",
                LetterMath.Channel.NPC_COURIER, LetterMath.SealState.INTACT, true, true, true, false),
                DELTA, FACTOR, DAYS).isEmpty());
        // lower tiers earn nothing mechanical, ever (§L7.7)
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(1, "NONE",
                LetterMath.Channel.NPC_COURIER, LetterMath.SealState.INTACT, true, true, true, true),
                DELTA, FACTOR, DAYS).isEmpty());
        assertTrue(LetterMath.bonusEligibility(new LetterMath.EligibilityInput(0, "NONE",
                LetterMath.Channel.PLAYER_CARRIER, LetterMath.SealState.INTACT, true, true, true, true),
                DELTA, FACTOR, DAYS).isEmpty());
    }

    @Test
    void finalUltimatumEarnsTheFullPackageWhenTheWarOpens() {
        LetterMath.BonusPackage pkg = LetterMath.bonusEligibility(
                eligible("FINAL_ULTIMATUM", LetterMath.Channel.PLAYER_CARRIER), DELTA, FACTOR, DAYS);
        assertEquals(4.0, pkg.legitimacyDelta(), 0.001);
        assertEquals(0.5, pkg.exhaustionFactor(), 0.001);
    }

    @Test
    void otherInstrumentsEarnSanctionOnly() {
        for (String inst : List.of("PEACE_OFFER", "TREATY", "ALLIANCE_RATIFICATION", "ULTIMATUM", "RANSOM")) {
            LetterMath.BonusPackage pkg = LetterMath.bonusEligibility(
                    eligible(inst, LetterMath.Channel.NPC_COURIER), DELTA, FACTOR, DAYS);
            assertTrue(pkg.sanctionEligible(), inst);
            assertEquals(0.0, pkg.legitimacyDelta(), 0.001, inst);
            assertEquals(1.0, pkg.exhaustionFactor(), 0.001, inst);
        }
    }

    // ------------------------------------------------------------ interception (§L8)

    @Test
    void interceptBandsAreMonotonicInEachInput() {
        // access up -> never better for the letter
        int prev = -1;
        for (double a = 0; a <= 1.001; a += 0.1) {
            int sev = LetterMath.outcomeSeverity(LetterMath.interceptRoll(a, 0, 0.5, 0, false, 0.5));
            assertTrue(sev >= prev, "access " + a);
            prev = sev;
        }
        // mode danger up -> never better
        prev = -1;
        for (double d = 0; d <= 1.001; d += 0.1) {
            int sev = LetterMath.outcomeSeverity(LetterMath.interceptRoll(0.5, 0, d, 0, false, 0.5));
            assertTrue(sev >= prev, "danger " + d);
            prev = sev;
        }
        // counter-intelligence up -> never worse
        prev = Integer.MAX_VALUE;
        for (double ci = 0; ci <= 1.001; ci += 0.1) {
            int sev = LetterMath.outcomeSeverity(LetterMath.interceptRoll(1, ci, 1, 0, false, 0.9));
            assertTrue(sev <= prev, "counterIntel " + ci);
            prev = sev;
        }
        // escort up -> never worse
        prev = Integer.MAX_VALUE;
        for (double es = 0; es <= 1.001; es += 0.1) {
            int sev = LetterMath.outcomeSeverity(LetterMath.interceptRoll(1, 0, 1, es, false, 0.3));
            assertTrue(sev <= prev, "escort " + es);
            prev = sev;
        }
    }

    @Test
    void sealedLetterShiftsReadTowardUnseenPass() {
        // moderate opportunity: the unsealed letter is read; the sealed one walks by —
        // the thief must choose the broken seal, and the roll gave him no such moment (§L8.1)
        assertEquals(LetterMath.InterceptOutcome.READ_RELEASED,
                LetterMath.interceptRoll(0.3, 0, 0.3, 0, false, 0.4));
        assertEquals(LetterMath.InterceptOutcome.UNSEEN_PASS,
                LetterMath.interceptRoll(0.3, 0, 0.3, 0, true, 0.4));
    }

    @Test
    void strongEscortTurnsSeizureIntoAFight() {
        assertEquals(LetterMath.InterceptOutcome.SEIZED,
                LetterMath.interceptRoll(1, 0, 1, 0, false, 0.3));
        assertEquals(LetterMath.InterceptOutcome.FIGHT,
                LetterMath.interceptRoll(1, 0, 1, 0.7, false, 0.3)); // §L8.4: espionage escalates to steel
    }

    @Test
    void hopelessAgentSeesNothing() {
        assertEquals(LetterMath.InterceptOutcome.UNSEEN_PASS,
                LetterMath.interceptRoll(0, 1, 0.1, 1, true, 0.99));
    }

    // ------------------------------------------------------------ board pricing (§L5.3)

    @Test
    void courierFeeIsBasePlusDistanceWithTheTier2Premium() {
        assertEquals(15.0, LetterMath.courierFee(1000, 0, 10, 5, 2.0), 0.001);
        assertEquals(10.0, LetterMath.courierFee(0, 0, 10, 5, 2.0), 0.001);
        assertEquals(30.0, LetterMath.courierFee(1000, 2, 10, 5, 2.0), 0.001); // state-papers premium
        assertEquals(15.0, LetterMath.courierFee(1000, 1, 10, 5, 2.0), 0.001); // Tier 1 pays no premium
    }
}
