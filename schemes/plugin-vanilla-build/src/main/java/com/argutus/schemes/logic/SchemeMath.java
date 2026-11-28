package com.argutus.schemes.logic;

import java.util.Locale;

/**
 * Scheme math (ArgutusSchemes SPEC §S15) — pure logic, no Bukkit.
 * Schemes file Crown LEGITIMACY LEDGER EVENTS only; nothing in this
 * module (or this plugin) ever writes a legitimacy VALUE (§S0 law,
 * tested invariant — the only legitimacy arithmetic here is the
 * §S6 undermine tick computing what ONE ledger event carries, and
 * its floor check, both returned to the caller as an event size).
 */
public final class SchemeMath {
    private SchemeMath() {}

    public enum Type { FABRICATE, SWAY, UNDERMINE, ASSASSINATION, HUNT }

    /** §25.11 access levels; DESK and OFFICER are the same depth (§S2.1). */
    public enum Access {
        NONE(0), RESIDENT(1), WORKER(2), OFFICER(3);
        public final int depth;
        Access(int d) { depth = d; }
        public static Access parse(String s) {
            if (s == null) return NONE;
            return switch (s.trim().toUpperCase(Locale.ROOT)) {
                case "RESIDENT" -> RESIDENT;
                case "WORKER" -> WORKER;
                case "OFFICER", "DESK", "DESK/OFFICER" -> OFFICER;
                default -> NONE;
            };
        }
    }

    public enum Discovery { NONE, QUIET_FAILURE, UNATTRIBUTED, ATTRIBUTED }
    public enum ClaimQuality { CRUDE, PLAUSIBLE, COMPELLING }
    public enum ExecutionMode { CONFIRM_AT_READY, PRE_AUTHORIZED }

    private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    // ------------------------------------------------------------ access (§S2.1, §S4–§S7)

    /** Minimum §25.11 access inside the TARGET faction, per type. */
    public static Access requiredAccess(Type t) {
        return switch (t) {
            case FABRICATE -> Access.WORKER;
            case SWAY, ASSASSINATION -> Access.OFFICER;
            case UNDERMINE -> Access.RESIDENT;
            case HUNT -> Access.NONE; // a defensive posture needs no planted access
        };
    }

    // ------------------------------------------------------------ progress (§S3.1)

    /**
     * Daily progress. Unpaid = 0 (§S2.3 stall); paused access = 0
     * (§S2.1); access above the minimum accelerates; personal
     * participation accelerates more (§S2.2); NPC schemers ride the
     * §25 competence factor (§S10).
     */
    public static double progressStep(Access access, Access required, double agentQuality,
                                      boolean paid, boolean personal, boolean accessPaused,
                                      boolean npcSchemer, SchemeSettings cfg) {
        if (!paid || accessPaused) return 0;
        if (access == null || required == null || access.depth < required.depth) return 0;
        double q = Math.max(0.25, Math.min(2.0, agentQuality));
        double step = cfg.baseProgress * (1.0 + cfg.accessBonusPerLevel * (access.depth - required.depth)) * q;
        if (personal) step *= cfg.personalProgressFactor;
        if (npcSchemer) step *= cfg.npcCompetenceFactor;
        return round1(step);
    }

    // ------------------------------------------------------------ exposure (§S3.2)

    /**
     * Daily exposure. Target counter-intelligence is a CITED §25.11
     * value (0..1 posture), governmentDefenses a cited multiplier
     * (Fascist loyalty checks / Technocracy surveillance, §S12),
     * huntPressure the §S3.4 HUNT term. Personal participation is
     * far more dangerous (§S2.2); Republic targets accrue slightly
     * slower (§S12 pair, exposure side).
     */
    public static double exposureStep(Type type, double targetCI, double governmentDefenses,
                                      double huntPressure, boolean personal, boolean targetIsRepublic,
                                      SchemeSettings cfg) {
        double ci = Math.max(0, Math.min(1, targetCI));
        double step = cfg.baseExposureFor(type) * (0.5 + ci) * Math.max(0, governmentDefenses);
        if (personal) step *= cfg.personalExposureFactor;
        if (targetIsRepublic) step *= cfg.republicExposureFactor;
        return round1(step + Math.max(0, huntPressure));
    }

    /**
     * Discovery bands (§S3.2), resolved when accrued exposure crosses
     * the type threshold. roll in [0,1). A HUNT against the schemer
     * FORCES attribution weight: outcome 1 (quiet failure) is skipped
     * and outcome 3 is weighted (§S3.4).
     */
    public static Discovery discoveryRoll(double exposure, double threshold, boolean hunted, double roll) {
        if (exposure < threshold) return Discovery.NONE;
        double r = Math.max(0, Math.min(0.999999, roll));
        if (hunted) return r < 0.35 ? Discovery.UNATTRIBUTED : Discovery.ATTRIBUTED;
        if (r < 0.30) return Discovery.QUIET_FAILURE;
        if (r < 0.65) return Discovery.UNATTRIBUTED;
        return Discovery.ATTRIBUTED;
    }

    /** Exposure shown to the schemer as a BAND, never a number (§S13). */
    public static String exposureBand(double exposure, double threshold) {
        if (threshold <= 0 || Double.isInfinite(threshold)) return "LOW";
        double ratio = exposure / threshold;
        if (ratio < 0.33) return "LOW";
        if (ratio < 0.66) return "ELEVATED";
        if (ratio < 1.0) return "HIGH";
        return "CRITICAL";
    }

    // ------------------------------------------------------------ fabricate (§S4)

    /** Quality by final progress OVERSHOOT past the threshold (§S4 bands). */
    public static ClaimQuality claimQuality(double progress, double threshold) {
        if (threshold <= 0) return ClaimQuality.CRUDE;
        double overshootPct = (progress - threshold) / threshold * 100.0;
        if (overshootPct < 40.0) return ClaimQuality.CRUDE;
        if (overshootPct <= 100.0) return ClaimQuality.PLAUSIBLE;
        return ClaimQuality.COMPELLING;
    }

    /** CRUDE: pressing CB at halved strength, annexation NOT allowed (§S4). */
    public static double claimCbFactor(ClaimQuality q, SchemeSettings cfg) {
        return q == ClaimQuality.CRUDE ? cfg.fabricateCrudeCbFactor : 1.0;
    }

    public static boolean claimAnnexationAllowed(ClaimQuality q) { return q != ClaimQuality.CRUDE; }

    /** COMPELLING survives its first exposure roll (§S4). */
    public static boolean claimSurvivesFirstExposure(ClaimQuality q) { return q == ClaimQuality.COMPELLING; }

    // ------------------------------------------------------------ sway (§S5)

    /** Hard immunities (§S5): kin, accredited ambassadors, privileged hostages. Checked BEFORE any step. */
    public static boolean swayImmune(boolean kinToAuthorizerLine, boolean accreditedAmbassador, boolean privilegedHostage) {
        return kinToAuthorizerLine || accreditedAmbassador || privilegedHostage;
    }

    /**
     * Loyalty drift toward the schemer (the value fed to §25.9's
     * PoliticsMath inputs — this module moves the needle, politics
     * decides what it means). Gifts are real transfers: unpaid = no drift.
     */
    public static double swayStep(double loyaltyToSchemer, boolean giftsPaid, SchemeSettings cfg) {
        if (!giftsPaid) return loyaltyToSchemer;
        return Math.min(100.0, loyaltyToSchemer + cfg.swayDriftPerDay);
    }

    /** Inoculation window (§S5): after a caught bought man, sway exposure against that court doubles. */
    public static double swayExposureMultiplier(boolean targetInoculated) { return targetInoculated ? 2.0 : 1.0; }

    // ------------------------------------------------------------ undermine (§S6)

    /**
     * One undermine tick: files at most the window cap of ledger
     * events and NEVER pushes the target below the erosion floor.
     * Returns the event size to file (0 = no event this cycle).
     * The caller files it as a Crown ledger EVENT (§S0 law) — this
     * is the event's size, not a legitimacy write.
     */
    public static double undermineTick(double currentLegitimacy, int eventsInWindow, SchemeSettings cfg) {
        if (eventsInWindow >= cfg.undermineMaxEventsPerWindow) return 0;
        if (currentLegitimacy <= cfg.undermineFloor) return 0;
        return round1(Math.min(cfg.undermineTickSize, currentLegitimacy - cfg.undermineFloor));
    }

    /** §S6 exposure: ONE attributed scandal sized at the multiple of the median tick. */
    public static double undermineExposureEventSize(double medianTick, SchemeSettings cfg) {
        return round1(Math.max(0, medianTick) * cfg.undermineExposureMultiple);
    }

    // ------------------------------------------------------------ assassination (§S7.4)

    /**
     * Atrocity benchmark against FosterMath.harmWeight (§28.14):
     * PRIVILEGED_HOSTAGE 100 > NAMED_KIN 80 > CIVILIAN 50 > SOLDIER 30.
     * A named leader/officer victim prices at the NAMED_KIN class;
     * a privileged hostage or accredited ambassador at 100.
     */
    public static int atrocityWeight(String victimClass) {
        return switch (norm(victimClass)) {
            case "privileged_hostage", "hostage", "ambassador" -> 100;
            case "leader", "heir", "officer", "senior_officer", "pretender", "named", "named_kin" -> 80;
            case "civilian", "notable" -> 50;
            case "soldier" -> 30;
            default -> 50;
        };
    }

    /** R54: an UNATTRIBUTED Warband chief death is a succession brawl — no atrocity inquest. */
    public static boolean warbandBrawlReading(String governmentId, boolean attributed) {
        return !attributed && norm(governmentId).equals("warband");
    }

    // ------------------------------------------------------------ hunt (§S3.4, R60)

    /** Blind HUNT: costs more (upkeep side, §S14) and presses weaker; unspecified target presses at the factor. */
    public static double huntDailyPressure(boolean blind, boolean specifiedTarget, SchemeSettings cfg) {
        double p = cfg.huntBasePressure;
        if (blind) p *= cfg.huntBlindPressureMult;
        if (!specifiedTarget) p *= cfg.huntUnspecifiedFactor;
        return round1(p);
    }

    public static double huntUpkeep(boolean blind, SchemeSettings cfg) {
        return round1(cfg.huntUpkeep * (blind ? cfg.huntBlindCostMult : 1.0));
    }

    /** Suspicion-backed = a suspicion record exists naming this suspect; otherwise the HUNT is blind (R60: both lawful). */
    public static boolean huntIsBlind(boolean hasSuspicionRecordForSuspect) { return !hasSuspicionRecordForSuspect; }

    // ------------------------------------------------------------ tail (§S9.2)

    /**
     * Decaying attribution chance on Justice's evidence half-life
     * (cited constant shape: traceFreshness). Witness-class evidence
     * (assassination) never fully decays INSIDE its tail — a floor
     * applies (§S7.4) — but after the tail the record is SPENT.
     */
    public static double tailAttributionChance(int daysSinceExecution, Type type, boolean witnessClass, SchemeSettings cfg) {
        int tail = cfg.tailDaysFor(type);
        if (daysSinceExecution < 0 || daysSinceExecution > tail) return 0;
        double decay = Math.pow(0.5, daysSinceExecution / Math.max(1.0, cfg.tailHalfLifeDays));
        double chance = cfg.tailBaseChance * decay * (witnessClass ? 1.5 : 1.0);
        if (witnessClass) chance = Math.max(chance, 0.02);
        return Math.min(0.9, chance);
    }

    // ------------------------------------------------------------ legitimacy scandal sizing (§S12)

    /** Republic exposure side of the §S12 pair: a free press prints it — scandal events file at the multiple. */
    public static double scandalEventSize(double baseSize, boolean schemerIsRepublic, SchemeSettings cfg) {
        return round1(baseSize * (schemerIsRepublic ? cfg.republicScandalMultiple : 1.0));
    }

    // ------------------------------------------------------------ authority & handicap law (§S10, §S11)

    /** §S11: the Director NEVER initiates a scheme for a player faction, at ANY mandate level. Not config-relaxable. */
    public static boolean directorMayInitiateForPlayerFaction(String mandateLevel) { return false; }

    /** §S10: an NPC faction's only lawful scheme against a player faction is HUNT (defense). */
    public static boolean npcOffensiveAllowedAgainstPlayerFaction(Type t) { return t == Type.HUNT; }

    /**
     * Initiation validation (§S15 invariants). Returns null when the
     * scheme may start, "FLAVOR" when an NPC offensive scheme against
     * a player faction resolves as a flavor no-op (§S10: no progress,
     * no exposure, no effect, ever — the manager records flavor only),
     * or a human-readable rejection reason.
     *
     * Tested invariants enforced here, at the API, not by convention:
     *  - assassination never names a player UUID as victim (§S7.1)
     *  - assassination always carries a named human signature (§S7.2/R59)
     *  - schemer and victim/target never share a faction (§S7.5, foreign only)
     *  - the Director never initiates for a player faction (§S11)
     *  - sway immunities reject at initiation (§S5)
     *  - Fabricate Claim: Crown project XOR scheme per claim (R58)
     *  - concurrency caps: 2 per faction, 1 per NPC faction (R57)
     *  - one scheme per (type, target faction) pair (§S1)
     */
    public static String validateInitiation(Type type, String schemerFaction, String targetFaction,
                                            boolean victimIsPlayer, boolean schemerIsNpc,
                                            boolean targetIsPlayerFaction, boolean directorInitiated,
                                            boolean schemerIsPlayerFaction, String authorizerKey,
                                            int activeCount, boolean duplicateTypeTarget,
                                            boolean crownProjectActiveForClaim, boolean swayTargetImmune,
                                            boolean accessSufficient, SchemeSettings cfg) {
        if (type == null) return "Unknown scheme type.";
        if (schemerFaction == null || targetFaction == null) return "Schemer and target factions are required.";
        if (schemerFaction.equals(targetFaction)) return "Schemes are FOREIGN only — schemer and target share a faction (§S7.5).";
        if (directorInitiated && schemerIsPlayerFaction) return "The Director NEVER initiates a scheme for a player faction (§S11).";
        if (directorInitiated && authorizerKey != null && !authorizerKey.isBlank() && !authorizerKey.equals("DIRECTOR"))
            return "A Director-initiated scheme cannot carry a player signature.";
        if (type == Type.ASSASSINATION) {
            if (victimIsPlayer) return "Citizens only — a scheme can never target a player character (§S7.1).";
            if (authorizerKey == null || authorizerKey.isBlank())
                return "Assassination requires a named human authorizer — a signed act in the record (§S7.2/R59).";
        }
        if (schemerIsNpc && targetIsPlayerFaction && type != Type.HUNT) return "FLAVOR";
        if (duplicateTypeTarget) return "One scheme per (type, target faction) pair (§S1).";
        int cap = schemerIsNpc ? cfg.npcMaxActive : cfg.maxActivePerFaction;
        if (activeCount >= cap) return "Concurrency cap reached (" + cap + " active) (§S1/R57).";
        if (type == Type.FABRICATE && crownProjectActiveForClaim)
            return "Crown project XOR scheme per claim — a §C2 fabrication project already runs on this claim (R58).";
        if (type == Type.SWAY && swayTargetImmune)
            return "Target is immune — kin, accredited ambassador or privileged hostage (§S5).";
        if (!accessSufficient) return "Insufficient §25.11 access in the target faction (§S2.1).";
        return null;
    }
}
