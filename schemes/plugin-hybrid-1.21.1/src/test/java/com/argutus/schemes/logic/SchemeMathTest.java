package com.argutus.schemes.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.schemes.logic.SchemeMath.*;
/** Scheme math (ArgutusSchemes SPEC §S15). */
class SchemeMathTest {
    private final SchemeSettings cfg = new SchemeSettings();

    @Test void requiredAccessPerType() {
        assertEquals(Access.WORKER, SchemeMath.requiredAccess(Type.FABRICATE));
        assertEquals(Access.OFFICER, SchemeMath.requiredAccess(Type.SWAY));
        assertEquals(Access.OFFICER, SchemeMath.requiredAccess(Type.ASSASSINATION));
        assertEquals(Access.RESIDENT, SchemeMath.requiredAccess(Type.UNDERMINE));
        assertEquals(Access.NONE, SchemeMath.requiredAccess(Type.HUNT));
        assertEquals(Access.OFFICER, Access.parse("DESK")); // §S2.1: DESK/OFFICER are one depth
    }

    @Test void progressStepRules() {
        // Base step at exact minimum access, quality 1.
        assertEquals(10.0, SchemeMath.progressStep(Access.WORKER, Access.WORKER, 1.0, true, false, false, false, cfg), 0.001);
        // Access above the minimum accelerates (+25% per level).
        assertEquals(12.5, SchemeMath.progressStep(Access.OFFICER, Access.WORKER, 1.0, true, false, false, false, cfg), 0.001);
        // Unpaid = 0 (§S2.3); paused access = 0 (§S2.1); insufficient access = 0.
        assertEquals(0.0, SchemeMath.progressStep(Access.WORKER, Access.WORKER, 1.0, false, false, false, false, cfg), 0.001);
        assertEquals(0.0, SchemeMath.progressStep(Access.WORKER, Access.WORKER, 1.0, true, false, true, false, cfg), 0.001);
        assertEquals(0.0, SchemeMath.progressStep(Access.RESIDENT, Access.WORKER, 1.0, true, false, false, false, cfg), 0.001);
        // Personal participation x1.5 (§S2.2); NPC schemer x0.7 (§S10).
        assertEquals(15.0, SchemeMath.progressStep(Access.WORKER, Access.WORKER, 1.0, true, true, false, false, cfg), 0.001);
        assertEquals(7.0, SchemeMath.progressStep(Access.WORKER, Access.WORKER, 1.0, true, false, false, true, cfg), 0.001);
    }

    @Test void exposureStepRules() {
        double quiet = SchemeMath.exposureStep(Type.FABRICATE, 0.0, 1.0, 0, false, false, cfg);
        double swept = SchemeMath.exposureStep(Type.FABRICATE, 1.0, 1.0, 0, false, false, cfg);
        assertTrue(swept > quiet); // exposure rises with target counter-intelligence (§S3.2 shape)
        // Personal participation doubles exposure (§S2.2).
        assertEquals(quiet * 2, SchemeMath.exposureStep(Type.FABRICATE, 0.0, 1.0, 0, true, false, cfg), 0.001);
        // Government defenses (Technocracy x1.5 cited) and hunt pressure add.
        assertTrue(SchemeMath.exposureStep(Type.FABRICATE, 0.0, 1.5, 0, false, false, cfg) > quiet);
        assertEquals(quiet + 4.0, SchemeMath.exposureStep(Type.FABRICATE, 0.0, 1.0, 4.0, false, false, cfg), 0.001);
        // Republic target: exposure accrues slightly slower (§S12 pair).
        assertTrue(SchemeMath.exposureStep(Type.FABRICATE, 0.0, 1.0, 0, false, true, cfg) < quiet);
        // Assassination is the riskiest ride (§S7.2).
        assertTrue(SchemeMath.exposureStep(Type.ASSASSINATION, 0.5, 1.0, 0, false, false, cfg)
                > SchemeMath.exposureStep(Type.UNDERMINE, 0.5, 1.0, 0, false, false, cfg));
    }

    @Test void discoveryBands() {
        assertEquals(Discovery.NONE, SchemeMath.discoveryRoll(99, 100, false, 0.99));
        assertEquals(Discovery.QUIET_FAILURE, SchemeMath.discoveryRoll(100, 100, false, 0.1));
        assertEquals(Discovery.UNATTRIBUTED, SchemeMath.discoveryRoll(100, 100, false, 0.5));
        assertEquals(Discovery.ATTRIBUTED, SchemeMath.discoveryRoll(100, 100, false, 0.9));
        // HUNT forces attribution weight: quiet failure is skipped entirely (§S3.4).
        for (double roll = 0; roll < 1.0; roll += 0.05)
            assertNotEquals(Discovery.QUIET_FAILURE, SchemeMath.discoveryRoll(100, 100, true, roll));
        assertEquals(Discovery.UNATTRIBUTED, SchemeMath.discoveryRoll(100, 100, true, 0.1));
        assertEquals(Discovery.ATTRIBUTED, SchemeMath.discoveryRoll(100, 100, true, 0.5));
    }

    @Test void exposureBandIsNeverANumber() {
        assertEquals("LOW", SchemeMath.exposureBand(10, 100));
        assertEquals("ELEVATED", SchemeMath.exposureBand(50, 100));
        assertEquals("HIGH", SchemeMath.exposureBand(90, 100));
        assertEquals("CRITICAL", SchemeMath.exposureBand(100, 100));
    }

    @Test void fabricateQualityBands() {
        // Overshoot <40% CRUDE, 40-100% PLAUSIBLE, >100% COMPELLING (§S4).
        assertEquals(ClaimQuality.CRUDE, SchemeMath.claimQuality(60, 60));
        assertEquals(ClaimQuality.CRUDE, SchemeMath.claimQuality(83, 60));
        assertEquals(ClaimQuality.PLAUSIBLE, SchemeMath.claimQuality(84, 60));
        assertEquals(ClaimQuality.PLAUSIBLE, SchemeMath.claimQuality(120, 60));
        assertEquals(ClaimQuality.COMPELLING, SchemeMath.claimQuality(121, 60));
        // CRUDE: halved CB, no annexation. COMPELLING survives its first exposure roll.
        assertEquals(0.5, SchemeMath.claimCbFactor(ClaimQuality.CRUDE, cfg), 0.001);
        assertEquals(1.0, SchemeMath.claimCbFactor(ClaimQuality.PLAUSIBLE, cfg), 0.001);
        assertFalse(SchemeMath.claimAnnexationAllowed(ClaimQuality.CRUDE));
        assertTrue(SchemeMath.claimAnnexationAllowed(ClaimQuality.PLAUSIBLE));
        assertTrue(SchemeMath.claimSurvivesFirstExposure(ClaimQuality.COMPELLING));
        assertFalse(SchemeMath.claimSurvivesFirstExposure(ClaimQuality.PLAUSIBLE));
    }

    @Test void swayRules() {
        assertTrue(SchemeMath.swayImmune(true, false, false));   // kin (§S5)
        assertTrue(SchemeMath.swayImmune(false, true, false));   // ambassador
        assertTrue(SchemeMath.swayImmune(false, false, true));   // privileged hostage
        assertFalse(SchemeMath.swayImmune(false, false, false));
        // Drift only when gifts are paid (real transfers); capped at 100.
        assertEquals(4.0, SchemeMath.swayStep(0, true, cfg), 0.001);
        assertEquals(0.0, SchemeMath.swayStep(0, false, cfg), 0.001);
        assertEquals(100.0, SchemeMath.swayStep(99, true, cfg), 0.001);
        // Inoculation doubles sway exposure (§S5).
        assertEquals(2.0, SchemeMath.swayExposureMultiplier(true), 0.001);
        assertEquals(1.0, SchemeMath.swayExposureMultiplier(false), 0.001);
    }

    @Test void undermineCapsAndFloor() {
        // One event per window; the floor is absolute (§S6).
        assertEquals(2.0, SchemeMath.undermineTick(70, 0, cfg), 0.001);
        assertEquals(0.0, SchemeMath.undermineTick(70, 1, cfg), 0.001);  // window cap holds
        assertEquals(0.0, SchemeMath.undermineTick(35, 0, cfg), 0.001);  // at the floor: no event
        assertEquals(1.0, SchemeMath.undermineTick(36, 0, cfg), 0.001);  // tick truncated at the floor
        // Exposure scandal = multiple x median tick (§S6).
        assertEquals(12.0, SchemeMath.undermineExposureEventSize(2.0, cfg), 0.001);
    }

    @Test void atrocityBenchmarks() {
        // FosterMath.harmWeight classes (§S7.4): hostage/ambassador 100, named leader 80, civilian 50, soldier 30.
        assertEquals(100, SchemeMath.atrocityWeight("PRIVILEGED_HOSTAGE"));
        assertEquals(100, SchemeMath.atrocityWeight("AMBASSADOR"));
        assertEquals(80, SchemeMath.atrocityWeight("LEADER"));
        assertEquals(80, SchemeMath.atrocityWeight("OFFICER"));
        assertEquals(80, SchemeMath.atrocityWeight("PRETENDER"));
        assertEquals(50, SchemeMath.atrocityWeight("CIVILIAN"));
        assertEquals(30, SchemeMath.atrocityWeight("SOLDIER"));
    }

    @Test void warbandBrawlReading() {
        // R54: unattributed Warband chief death = succession brawl, no inquest.
        assertTrue(SchemeMath.warbandBrawlReading("warband", false));
        assertFalse(SchemeMath.warbandBrawlReading("warband", true));  // attribution prices normally (§S7.4)
        assertFalse(SchemeMath.warbandBrawlReading("monarchy", false));
    }

    @Test void huntPostures() {
        // R60: blind costs 1.5x and presses at 0.6x; unspecified target presses at 0.5x (§S3.4).
        assertEquals(22.5, SchemeMath.huntUpkeep(true, cfg), 0.001);
        assertEquals(15.0, SchemeMath.huntUpkeep(false, cfg), 0.001);
        assertEquals(4.0, SchemeMath.huntDailyPressure(false, true, cfg), 0.001);
        assertEquals(2.4, SchemeMath.huntDailyPressure(true, true, cfg), 0.001);
        assertEquals(2.0, SchemeMath.huntDailyPressure(false, false, cfg), 0.001);
        assertTrue(SchemeMath.huntIsBlind(false));   // no suspicion record -> blind posture
        assertFalse(SchemeMath.huntIsBlind(true));   // a suspicion record -> suspicion-backed
    }

    @Test void tailAttributionDecays() {
        double early = SchemeMath.tailAttributionChance(0, Type.FABRICATE, false, cfg);
        double late = SchemeMath.tailAttributionChance(20, Type.FABRICATE, false, cfg);
        assertTrue(early > late); // evidence half-life decay (§S9.2)
        assertEquals(0.0, SchemeMath.tailAttributionChance(31, Type.FABRICATE, false, cfg), 0.001); // past tail = SPENT
        // Assassination's tail is 90 days and its witness class never fully decays inside it (§S7.4).
        assertTrue(SchemeMath.tailAttributionChance(60, Type.ASSASSINATION, true, cfg) >= 0.02);
        assertEquals(0.0, SchemeMath.tailAttributionChance(91, Type.ASSASSINATION, true, cfg), 0.001);
    }

    @Test void republicScandalPair() {
        // §S12: exposure against a Republic schemer files its scandal at the multiple.
        assertEquals(15.0, SchemeMath.scandalEventSize(10, true, cfg), 0.001);
        assertEquals(10.0, SchemeMath.scandalEventSize(10, false, cfg), 0.001);
    }

    @Test void bribePriceSanity() {
        // Audit fix, 1.0.8: the shared numeric rule startScheme judges at
        // signing. Lawful: 0 (a pointed but lawful offer) and any finite
        // positive amount.
        assertNull(SchemeMath.bribePriceError(0));
        assertNull(SchemeMath.bribePriceError(250));
        assertNull(SchemeMath.bribePriceError(0.5));
        // Insane: negative, NaN, either infinity. Double.parseDouble
        // accepts all four — which is exactly how they used to reach a
        // signing on both legs, uninspected.
        assertNotNull(SchemeMath.bribePriceError(-1));
        assertNotNull(SchemeMath.bribePriceError(-0.01));
        assertNotNull(SchemeMath.bribePriceError(Double.NaN));
        assertNotNull(SchemeMath.bribePriceError(Double.POSITIVE_INFINITY));
        assertNotNull(SchemeMath.bribePriceError(Double.NEGATIVE_INFINITY));
    }
}
