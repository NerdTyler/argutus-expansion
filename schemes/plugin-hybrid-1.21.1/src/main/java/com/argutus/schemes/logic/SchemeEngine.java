package com.argutus.schemes.logic;

import com.argutus.schemes.model.SchemeRec;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The daily-cycle step engine (SPEC §S3, §S9.2) — pure logic over a
 * SchemeRec so the full lifecycle is unit-testable without Bukkit.
 * SchemesManager gathers the inputs from the hooks (funding paid,
 * live §25.11 access, cited CI posture, active HUNT pressure,
 * double-agent flag) and applies the returned event codes to the
 * world (claims, deaths, ledger events, evidence, notifications to
 * the SCHEMER only — §S0 zero-notification: no event code here ever
 * instructs telling the target anything except the R56 overt bribe
 * offer, which is overt by law).
 *
 * Event codes: PAUSED_ACCESS, FALSE_PROGRESS, UNPAID_STALL,
 * UNPAID_COLLAPSE, READY, EXECUTE (pre-authorized assassination /
 * auto turn), TURNED, BRIBE_OFFER, UNDERMININE_TICK (carries
 * tickSize), DISCOVERY_QUIET, DISCOVERY_UNATTRIBUTED,
 * DISCOVERY_ATTRIBUTED, TAIL_ATTRIBUTED, TAIL_SPENT.
 */
public final class SchemeEngine {
    private SchemeEngine() {}

    public static final class Inputs {
        public boolean paid = true;
        public SchemeMath.Access access = SchemeMath.Access.NONE;
        public boolean accessAvailable = true;      // false = access degraded (§S2.1 pause)
        public double agentQuality = 1.0;
        public double targetCI = 0.25;
        public double governmentDefenses = 1.0;
        public double huntPressure = 0;
        public boolean hunted = false;
        public boolean doubleAgent = false;         // §S3.4: turned agent feeds FALSE progress
        public boolean targetIsRepublic = false;
        public boolean targetInoculated = false;    // §S5 sway inoculation window
        public double targetLegitimacy = 70.0;      // undermine floor input (Crown reading / mirror)
        public int undermineEventsInWindow = 0;
    }

    public static final class Result {
        public final List<String> events = new ArrayList<>();
        public double undermineTickSize = 0;
    }

    public static Result dailyStep(SchemeRec r, Inputs in, SchemeSettings cfg, long today, Random rng) {
        Result res = new Result();
        if (r == null || r.flavorOnly) return res; // §S10 flavor never advances — no progress, no exposure, no effect
        SchemeMath.Type type;
        try { type = SchemeMath.Type.valueOf(r.type); } catch (Exception e) { return res; }
        if (type == SchemeMath.Type.HUNT) { huntStep(r, in, cfg, today, res); return res; }
        if (!r.active()) return res;

        boolean personal = "PLAYER_PERSONAL".equals(r.assetKind);

        // §S2.3 funding: unpaid stalls; past the grace it collapses and burns the asset.
        if (!in.paid) {
            r.unpaidDays++;
            res.events.add("UNPAID_STALL");
            if (r.unpaidDays > cfg.unpaidGraceDays) {
                r.state = "ABORTED"; r.endedDay = today; r.endReason = "UNPAID_COLLAPSE";
                r.assetBurned = true;
                res.events.add("UNPAID_COLLAPSE");
            }
            return res;
        }
        r.unpaidDays = 0;

        SchemeMath.Access required = SchemeMath.requiredAccess(type);
        boolean paused = !in.accessAvailable || in.access == null || in.access.depth < required.depth;

        double exposure = SchemeMath.exposureStep(type, in.targetCI, in.governmentDefenses,
                in.huntPressure, personal, in.targetIsRepublic, cfg);
        if (type == SchemeMath.Type.SWAY && in.targetInoculated) exposure *= SchemeMath.swayExposureMultiplier(true);

        if (paused) {
            // §S2.1: no progress, exposure still accrues at the base rate — a headless network is a liability.
            r.exposure += Math.round(exposure * 0.5 * 10.0) / 10.0;
            res.events.add("PAUSED_ACCESS");
        } else if (in.doubleAgent) {
            // §S3.4: the cruellest outcome — "progress" is exposure in disguise.
            double step = SchemeMath.progressStep(in.access, required, in.agentQuality, true, personal, false, r.npcSchemer, cfg);
            r.exposure += step;
            res.events.add("FALSE_PROGRESS");
        } else {
            double step = SchemeMath.progressStep(in.access, required, in.agentQuality, true, personal, false, r.npcSchemer, cfg);
            r.progress = Math.round((r.progress + step) * 10.0) / 10.0;
            r.exposure += exposure;
            if (type == SchemeMath.Type.SWAY && !r.targetIsPlayer) {
                r.loyaltyDrift = SchemeMath.swayStep(r.loyaltyDrift, true, cfg);
            }
            if (type == SchemeMath.Type.UNDERMINE) {
                double tick = SchemeMath.undermineTick(in.targetLegitimacy, in.undermineEventsInWindow, cfg);
                if (tick > 0) { res.undermineTickSize = tick; res.events.add("UNDERMINE_TICK"); }
            }
        }
        r.exposure = Math.round(r.exposure * 10.0) / 10.0;

        // §S3.2 discovery (READY fabrications still ride the risk — overshoot is bought with exposure).
        SchemeMath.Discovery d = SchemeMath.discoveryRoll(r.exposure, cfg.discoveryThresholdFor(type), in.hunted, rng.nextDouble());
        if (d != SchemeMath.Discovery.NONE) {
            switch (d) {
                case QUIET_FAILURE -> {
                    r.state = "SPENT"; r.endedDay = today; r.endReason = "QUIET_FAILURE";
                    if (rng.nextDouble() >= cfg.quietAgentSurvivalChance) r.assetBurned = true;
                    res.events.add("DISCOVERY_QUIET");
                }
                case UNATTRIBUTED -> {
                    r.state = "SPENT"; r.endedDay = today; r.endReason = "DISCOVERY_UNATTRIBUTED";
                    res.events.add("DISCOVERY_UNATTRIBUTED");
                }
                case ATTRIBUTED -> {
                    r.state = "EXPOSED"; r.endedDay = today; r.endReason = "DISCOVERY_ATTRIBUTED";
                    r.assetBurned = true; // the agent asset is the one caught (§S2.2/§S9.1)
                    res.events.add("DISCOVERY_ATTRIBUTED");
                }
                default -> {}
            }
            return res;
        }

        // READY transitions.
        if ("RUNNING".equals(r.state) && r.progress >= cfg.thresholdFor(type)) {
            r.state = "READY"; r.readyDay = today;
            res.events.add("READY");
            switch (type) {
                case SWAY -> {
                    if (r.targetIsPlayer) {
                        r.bribeState = "OFFERED"; // R56: the offer is shown; the player decides
                        res.events.add("BRIBE_OFFER");
                    } else {
                        r.turned = true; r.state = "EXECUTED"; r.executedDay = today;
                        res.events.add("TURNED"); res.events.add("EXECUTE");
                    }
                }
                case ASSASSINATION -> {
                    if ("PRE_AUTHORIZED".equals(r.executionMode)) { // R59: fires at READY on the signed act
                        r.state = "EXECUTED"; r.executedDay = today;
                        res.events.add("EXECUTE");
                    }
                }
                default -> { /* FABRICATE holds at READY for its execute act; quality rides overshoot */ }
            }
        }
        return res;
    }

    private static void huntStep(SchemeRec r, Inputs in, SchemeSettings cfg, long today, Result res) {
        if (!r.active()) return;
        if (!in.paid) {
            r.unpaidDays++;
            if (r.unpaidDays > cfg.unpaidGraceDays) {
                r.state = "ABORTED"; r.endedDay = today; r.endReason = "UNPAID_COLLAPSE";
                res.events.add("UNPAID_COLLAPSE");
            }
            return;
        }
        r.unpaidDays = 0;
        // A HUNT's progress field tracks days ridden; its pressure is computed by SchemeMath.huntDailyPressure.
        r.progress = Math.round((r.progress + 1) * 10.0) / 10.0;
    }

    /**
     * §S9.2 exposure tail for an EXECUTED scheme. Returns
     * TAIL_ATTRIBUTED when the cold case closes on this cycle,
     * TAIL_SPENT when the tail lapses un-attributed.
     */
    public static String tailStep(SchemeRec r, long today, SchemeSettings cfg, Random rng) {
        if (r == null || !"EXECUTED".equals(r.state)) return "";
        SchemeMath.Type type;
        try { type = SchemeMath.Type.valueOf(r.type); } catch (Exception e) { return ""; }
        int days = (int) Math.max(0, today - r.executedDay);
        boolean witness = type == SchemeMath.Type.ASSASSINATION;
        double chance = SchemeMath.tailAttributionChance(days, type, witness, cfg);
        if (chance <= 0) {
            r.state = "SPENT"; r.endedDay = today; r.endReason = "TAIL_LAPSED";
            return "TAIL_SPENT";
        }
        if (rng.nextDouble() < chance) {
            r.state = "EXPOSED"; r.endedDay = today; r.endReason = "TAIL_ATTRIBUTED";
            return "TAIL_ATTRIBUTED";
        }
        return "";
    }
}
