package com.argutus.letters.logic;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * LetterMath — the pure math of ArgutusLetters (SPEC §L12), tested with
 * the implementing build (§L15). No Bukkit types: routes, windows, the
 * honor predicate, the bonus-eligibility verdict, the intercept table
 * and board pricing are all functions over plain values, so every §L7
 * condition is independently falsifiable in a unit test.
 *
 * Time model: one in-game day is 24,000 ticks; the §L6.2 base courier
 * rate is blocks per in-game day. Real-time anchors (the §L6.3 formal
 * floor, the §L7.3 honor interval, the §L10.2 ultimatum deadline) are
 * wall-clock milliseconds, matching the spec's "real hours" wording.
 */
public final class LetterMath {
    private LetterMath() {}

    public static final long TICKS_PER_DAY = 24_000L;
    public static final long HOUR_MILLIS = 3_600_000L;
    public static final long DAY_MILLIS = 86_400_000L;

    // ------------------------------------------------------------ route modes (§L6.2, §L8.1)

    /** Transport modes a route leg can ride (NPCs TransportMath ladder, cited). */
    public enum Mode { OPEN, ROAD, BRIDGE, TUNNEL, SUBWAY, SHIP, PROJECT_ROAD }

    /** One route leg: a distance riding one mode (§L6.1). */
    public record Leg(double distanceBlocks, Mode mode) {}

    /** The §L4 estimate band + the §L6.5 overdue trigger. */
    public record DeliveryWindow(long earliestMillis, long expectedMillis, long overdueMillis) {}

    /** One act in a war record's act log (§L7.4): LetterMath judges, it does not watch. */
    public record HostileAct(long atMillis, boolean factionAct, String kind) {}

    public enum InterceptOutcome { UNSEEN_PASS, READ_RELEASED, FIGHT, SEIZED }

    /** Severity order for monotonicity checks: a worse outcome for the letter ranks higher. */
    public static int outcomeSeverity(InterceptOutcome o) {
        return switch (o) { case UNSEEN_PASS -> 0; case READ_RELEASED -> 1; case FIGHT -> 2; case SEIZED -> 3; };
    }

    /** §L6.2 default leg multipliers (config letters.leg-multipliers overrides). */
    public static double defaultLegRate(Mode mode) {
        return switch (mode) {
            case OPEN -> 1.0;
            case ROAD -> 1.5;
            case BRIDGE -> 1.6;
            case TUNNEL -> 1.75;
            case SUBWAY -> 2.5;
            case SHIP -> 1.2;
            case PROJECT_ROAD -> 2.0;
        };
    }

    /** LetterMath.legRate (§L12): the mode multiplier, read from config when present. */
    public static double legRate(Mode mode, Map<String, Double> multipliers) {
        if (multipliers != null) {
            String key = switch (mode) {
                case ROAD -> "road"; case BRIDGE -> "bridge"; case TUNNEL -> "tunnel";
                case SUBWAY -> "subway"; case SHIP -> "ship"; case PROJECT_ROAD -> "project-road";
                case OPEN -> "open";
            };
            Double v = multipliers.get(key);
            if (v != null && v > 0) return v;
        }
        return defaultLegRate(mode);
    }

    /**
     * §L8.1 mode danger from the TransportMath ladder (cited values):
     * ROAD is the most dangerous way to travel (1.0), SUBWAY the least (0.1).
     */
    public static double modeDanger(Mode mode) {
        return switch (mode) {
            case ROAD -> 1.0;
            case OPEN -> 0.9;
            case PROJECT_ROAD -> 0.85;
            case BRIDGE -> 0.8;
            case SHIP -> 0.5;
            case TUNNEL -> 0.4;
            case SUBWAY -> 0.1;
        };
    }

    // ------------------------------------------------------------ travel (§L6, §L12)

    /** legTicks (§L12): distance / (base rate x mode multiplier), in ticks. */
    public static long legTicks(double distanceBlocks, Mode mode, double blocksPerDay,
                                Map<String, Double> multipliers) {
        if (distanceBlocks <= 0) return 0;
        double rate = Math.max(1.0, blocksPerDay) * legRate(mode, multipliers);
        return Math.max(1L, Math.round(distanceBlocks / rate * TICKS_PER_DAY));
    }

    /** travelTicks (§L12): the sum over the route's legs. SHIP legs consume NPCs
     *  ShipMath's departure table at runtime (§L6.2) — the pure function prices
     *  the sailing distance only, never a teleport-with-delay. */
    public static long travelTicks(List<Leg> legs, double blocksPerDay, Map<String, Double> multipliers) {
        long total = 0;
        if (legs != null) for (Leg leg : legs) total += legTicks(leg.distanceBlocks(), leg.mode(), blocksPerDay, multipliers);
        return total;
    }

    /** Ticks -> wall-clock milliseconds at the real-time scale of one in-game day = one real day
     *  for scheduling purposes (the daily cycle reconciles arrivals, §L6.1). */
    public static long ticksToMillis(long ticks) { return Math.round(ticks * (DAY_MILLIS / (double) TICKS_PER_DAY)); }

    /**
     * deliveryWindow (§L12, §L4, §L6.3, §L6.5): earliest is NEVER before the
     * formal floor for Tier 2 — telegraphing cannot be rushed; a delivery
     * inside the floor earns the package only if the floor was served.
     */
    public static DeliveryWindow deliveryWindow(long dispatchMillis, long travelTicks, int tier,
                                                double formalFloorHours, double overdueMargin) {
        long travelMs = ticksToMillis(travelTicks);
        long expected = dispatchMillis + travelMs;
        long earliest = expected;
        if (tier >= 2) {
            long floor = dispatchMillis + Math.round(formalFloorHours * HOUR_MILLIS);
            earliest = Math.max(earliest, floor);
            expected = Math.max(expected, floor);
        }
        long overdue = dispatchMillis + Math.round(travelMs * Math.max(1.0, overdueMargin));
        if (overdue < expected) overdue = expected;
        return new DeliveryWindow(earliest, expected, overdue);
    }

    // ------------------------------------------------------------ honor (§L7.4)

    /**
     * honorKept (§L12, §L7.4): false when ANY qualifying act lands in
     * (dispatch, delivery + grace]. Qualifying means a FACTION act —
     * an ordered operation, a member's act in the war context, or a
     * contracted band's act under the hirer's ROE. A carrier's PRIVATE
     * BRAWL is not a faction act (R62, Tyler 2026-11-27): the caller
     * classifies acts (Justice adjudicates borderline cases, §J3 cited);
     * acts flagged factionAct=false never void the package here.
     */
    public static boolean honorKept(List<HostileAct> acts, long dispatchMillis, long deliveryMillis, double graceHours) {
        if (acts == null) return true;
        long end = deliveryMillis + Math.round(graceHours * HOUR_MILLIS);
        for (HostileAct a : acts) {
            if (a == null || !a.factionAct()) continue;
            if (a.atMillis() > dispatchMillis && a.atMillis() <= end) return false;
        }
        return true;
    }

    // ------------------------------------------------------------ the bonus package (§L7, R61)

    /** Delivery channels (§L5). POUCH is the guaranteed channel of §L5.4. */
    public enum Channel { NPC_COURIER, PLAYER_CARRIER, CONTRACT_COURIER, DIPLOMATIC_POUCH }

    /** True for guaranteed-delivery channels: pouch today, any future safe route (R61). */
    public static boolean guaranteedChannel(Channel channel) { return channel == Channel.DIPLOMATIC_POUCH; }

    public enum SealState { NONE, INTACT, BROKEN, FORGED }

    /** The §L7 verdict every consumer reads (Crown accrual, Crown ledger, Faith sanction). */
    public record BonusPackage(double legitimacyDelta, double exhaustionFactor, int exhaustionDays,
                               boolean sanctionEligible) {
        public static final BonusPackage NONE = new BonusPackage(0.0, 1.0, 0, false);
        public boolean isEmpty() { return legitimacyDelta == 0.0 && exhaustionFactor == 1.0 && !sanctionEligible; }
    }

    /** The delivered record, reduced to the fields eligibility reads (§L12). */
    public record EligibilityInput(int tier, String instrument, Channel channel, SealState sealState,
                                   boolean delivered, boolean honorKept, boolean firstDeclaration,
                                   boolean floorServed) {}

    /**
     * bonusEligibility (§L12, §L7, R61, R66): the ONE verdict function.
     * Order is law:
     *   1. R61 FIRST, before anything else: a guaranteed-delivery channel
     *      (the diplomatic pouch, any safe route) returns the EMPTY
     *      package. Safety and honors are alternatives, never a stack.
     *   2. Tier 2 only; the instrument must have been DELIVERED.
     *   3. R66: a BROKEN seal voids the package (the act stands; §L9.3).
     *      A FORGED seal voids the act itself, so there is nothing to bonus.
     *   4. Honor must be kept (§L7.4) and the §L6.3 floor genuinely served.
     *   5. The full package (legitimacy + exhaustion) attaches to a
     *      DECLARATION — and to a FINAL ultimatum when its war opens —
     *      on the war's FIRST declaration only (§L7.1 anti-farm).
     *      Other Tier 2 instruments earn sanction eligibility only (§L7.7):
     *      peace offered openly, treaties and alliance ratifications
     *      recorded as honored instruments.
     * No consumer re-derives this verdict.
     */
    public static BonusPackage bonusEligibility(EligibilityInput in, double legitimacyDelta,
                                                double exhaustionFactor, int exhaustionDays) {
        if (in == null) return BonusPackage.NONE;
        if (guaranteedChannel(in.channel())) return BonusPackage.NONE;              // R61, read first
        if (in.tier() != 2 || !in.delivered()) return BonusPackage.NONE;
        if (in.sealState() == SealState.BROKEN || in.sealState() == SealState.FORGED) return BonusPackage.NONE; // R66 / §L9.3
        if (in.sealState() != SealState.INTACT) return BonusPackage.NONE;           // Tier 2 requires the seal (§L3)
        if (!in.honorKept() || !in.floorServed()) return BonusPackage.NONE;
        String inst = in.instrument() == null ? "" : in.instrument().trim().toUpperCase(Locale.ROOT);
        boolean declarationClass = inst.equals("DECLARATION") || inst.equals("FINAL_ULTIMATUM");
        if (declarationClass) {
            if (!in.firstDeclaration()) return BonusPackage.NONE;                    // §L7.1: once per war, first declaration
            return new BonusPackage(legitimacyDelta, exhaustionFactor, exhaustionDays, true);
        }
        if (inst.equals("PEACE_OFFER") || inst.equals("TREATY") || inst.equals("ALLIANCE_RATIFICATION")
                || inst.equals("ULTIMATUM") || inst.equals("RANSOM")) {
            return new BonusPackage(0.0, 1.0, 0, true);                              // §L7.7 smaller honors
        }
        return BonusPackage.NONE;
    }

    // ------------------------------------------------------------ interception (§L8, §L12)

    /**
     * interceptRoll (§L12, §L8.2): weighted bands over §25.11's input set.
     * The roll decides OPPORTUNITY; the seal decides PRICE: a sealed
     * letter's READ band collapses toward UNSEEN PASS unless the
     * opportunity is overwhelming (the thief must choose the broken
     * seal, §L9). Escort strength converts SEIZED toward a FIGHT — a
     * real fight, in the world (§L8.4). Monotonic by construction:
     * raising access or mode danger never improves the letter's
     * outcome; raising counter-intelligence or escort never worsens it.
     * Inputs are 0..1; roll is the caller's die (0..1) so tests are exact.
     */
    public static InterceptOutcome interceptRoll(double access, double counterIntel, double modeDanger,
                                                 double escort, boolean sealed, double roll) {
        double a = clamp01(access), ci = clamp01(counterIntel), md = clamp01(modeDanger), es = clamp01(escort);
        double opportunity = 0.45 * a + 0.35 * md - 0.30 * ci - 0.20 * es;
        double seizePressure = opportunity + 0.30 * md - 0.35 * es;
        double r = clamp01(roll);
        if (r > 0.35 + opportunity) return InterceptOutcome.UNSEEN_PASS;
        if (seizePressure > 0.45 && r <= 0.35 + opportunity) {
            // deep in the seize band: a strong escort turns the seizure into a fight
            if (es >= 0.6 && seizePressure < 0.75) return InterceptOutcome.FIGHT;
            return InterceptOutcome.SEIZED;
        }
        // read band
        if (sealed && opportunity < 0.55) return InterceptOutcome.UNSEEN_PASS;
        return InterceptOutcome.READ_RELEASED;
    }

    // ------------------------------------------------------------ board pricing (§L5.3, §L12)

    /**
     * courierFee (§L12): base + per-distance, Tier 2 carrying the
     * state-papers premium — and the board shows why (§L5.3).
     */
    public static double courierFee(double distanceBlocks, int tier, double base,
                                    double per1000Blocks, double tier2Multiplier) {
        double fee = Math.max(0, base) + Math.max(0, distanceBlocks) / 1000.0 * Math.max(0, per1000Blocks);
        if (tier >= 2) fee *= Math.max(1.0, tier2Multiplier);
        return Math.round(fee * 100.0) / 100.0;
    }

    private static double clamp01(double v) { return v < 0 ? 0 : Math.min(1, v); }
}
