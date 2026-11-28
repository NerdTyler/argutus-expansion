package com.argutus.schemes.logic;

/**
 * Every schemes.* number from SPEC §S14 in one pure POJO (DESIGN
 * DEFAULTS, awaiting Tyler / the balance audit — none Tyler-locked).
 * SchemesManager fills this from config.yml; tests construct it
 * directly. Adding a number anywhere else is a spec violation:
 * all numbers live in config (§S14) and land here.
 */
public final class SchemeSettings {
    // §S1 / R57 concurrency
    public int maxActivePerFaction = 2;
    public int npcMaxActive = 1;
    // §S3.4 / R60 hunt postures
    public double huntBlindCostMult = 1.5;
    public double huntBlindPressureMult = 0.6;
    public double huntUnspecifiedFactor = 0.5;
    public double huntBasePressure = 4.0;
    public double huntUpkeep = 15.0;
    // §S2.3 funding
    public int unpaidGraceDays = 3;
    // §S2.2 personal participation
    public double personalProgressFactor = 1.5;
    public double personalExposureFactor = 2.0;
    // §S9.2 exposure tail
    public int tailDays = 30;
    public int assassinationTailDays = 90;
    public double tailHalfLifeDays = 10.0;
    public double tailBaseChance = 0.25;
    // progress / exposure shape (§S3, §S15)
    public double baseProgress = 10.0;
    public double accessBonusPerLevel = 0.25;
    public double npcCompetenceFactor = 0.7;   // §S10 cited §25 handicap
    public double quietAgentSurvivalChance = 0.5;
    // FABRICATE (§S4)
    public double fabricateThreshold = 60.0;
    public double fabricateUpkeep = 25.0;
    public double fabricateBaseExposure = 6.0;
    public double fabricateDiscoveryThreshold = 100.0;
    public double fabricateCrudeCbFactor = 0.5;
    // SWAY (§S5)
    public double swayThreshold = 50.0;
    public double swayUpkeep = 40.0;
    public double swayBaseExposure = 7.0;
    public double swayDiscoveryThreshold = 90.0;
    public double swayDriftPerDay = 4.0;
    public int swayInoculationDays = 14;
    // UNDERMINE (§S6)
    public double undermineUpkeep = 10.0;
    public double undermineBaseExposure = 4.0;
    public double undermineDiscoveryThreshold = 80.0;
    public int undermineMaxEventsPerWindow = 1;
    public int undermineWindowDays = 7;
    public double undermineFloor = 35.0;
    public double undermineTickSize = 2.0;
    public double undermineExposureMultiple = 6.0;
    // ASSASSINATION (§S7)
    public double assassinationThreshold = 90.0;
    public double assassinationUpkeep = 60.0;
    public double assassinationBaseExposure = 10.0;
    public double assassinationDiscoveryThreshold = 100.0;
    // §S12 republic pair
    public double republicExposureFactor = 0.85;
    public double republicScandalMultiple = 1.5;

    public double thresholdFor(SchemeMath.Type t) {
        return switch (t) {
            case FABRICATE -> fabricateThreshold;
            case SWAY -> swayThreshold;
            case ASSASSINATION -> assassinationThreshold;
            case UNDERMINE, HUNT -> Double.POSITIVE_INFINITY; // continuous / standing, never READY-fired
        };
    }

    public double upkeepFor(SchemeMath.Type t) {
        return switch (t) {
            case FABRICATE -> fabricateUpkeep;
            case SWAY -> swayUpkeep;
            case UNDERMINE -> undermineUpkeep;
            case ASSASSINATION -> assassinationUpkeep;
            case HUNT -> huntUpkeep;
        };
    }

    public double baseExposureFor(SchemeMath.Type t) {
        return switch (t) {
            case FABRICATE -> fabricateBaseExposure;
            case SWAY -> swayBaseExposure;
            case UNDERMINE -> undermineBaseExposure;
            case ASSASSINATION -> assassinationBaseExposure;
            case HUNT -> 0.0; // hunters are not discovered by their own scheme record
        };
    }

    public double discoveryThresholdFor(SchemeMath.Type t) {
        return switch (t) {
            case FABRICATE -> fabricateDiscoveryThreshold;
            case SWAY -> swayDiscoveryThreshold;
            case UNDERMINE -> undermineDiscoveryThreshold;
            case ASSASSINATION -> assassinationDiscoveryThreshold;
            case HUNT -> Double.POSITIVE_INFINITY;
        };
    }

    public int tailDaysFor(SchemeMath.Type t) {
        return t == SchemeMath.Type.ASSASSINATION ? assassinationTailDays : tailDays;
    }
}
