package com.argutus.blockades.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure blockade logic (SPEC B2-B9, B13). Deliberately contains NO
 * coverage formula: effectiveness is ArgutusNPCs'
 * ShipMath.blockadeEffectiveness, shipped and tested there (B4).
 * This class only APPLIES an effectiveness value handed to it by
 * the EffectivenessSource seam (the NPCs hook in production, a stub
 * returning ShipMath values in tests - B13 test 2).
 */
public final class BlockadeMath {
    private BlockadeMath() {}

    /** The seam through which ShipMath values enter. -1 = no data. */
    public interface EffectivenessSource {
        double effectiveness(int armedShips, int portGuards);
    }

    // ------------------------------------------------------------ B2 gate

    public static final String R_DISABLED = "Blockades are disabled on this server.";
    public static final String R_NO_WAR = "No declared war with the port's owner - a blockade exists only inside a declared war (B2.1).";
    public static final String R_NO_PORT = "That faction holds no port - a landlocked faction cannot be blockaded (B2.2).";
    public static final String R_NO_FLEET = "No commissioned armed ships berthed and uncommitted - no ships, no blockade (B2.3).";
    public static final String R_TOO_FEW = "Fewer ships than blockade.min-ships (B2.3).";
    public static final String R_CREW = "Insufficient enlisted crew for the committed ships (B2.4).";
    public static final String R_NO_SEA = "No sea route connects your ports to the target port (B2.5).";
    public static final String R_IMMUNITY = "That port is under buy-off immunity against your faction in this war (B8.4).";
    public static final String R_ALREADY = "Your faction already holds a blockade commitment against that port in this war (B2).";

    public record GateInputs(boolean enabled, boolean atWar, boolean targetHasPort,
                             int berthedArmedShips, int shipsRequested, int minShips,
                             int availableCrew, int requiredCrew, boolean sameSea,
                             boolean immunityActive, boolean alreadyCommitted) {}

    /** Returns the B2 denial reason, or null when the commitment is valid. Order = spec order. */
    public static String gateDenial(GateInputs g) {
        if (!g.enabled()) return R_DISABLED;
        if (!g.atWar()) return R_NO_WAR;
        if (!g.targetHasPort()) return R_NO_PORT;
        if (g.alreadyCommitted()) return R_ALREADY;
        if (g.immunityActive()) return R_IMMUNITY;
        if (g.berthedArmedShips() <= 0) return R_NO_FLEET;
        if (g.shipsRequested() < g.minShips() || g.shipsRequested() > g.berthedArmedShips()) return R_TOO_FEW;
        if (g.availableCrew() < g.requiredCrew()) return R_CREW;
        if (!g.sameSea()) return R_NO_SEA;
        return null;
    }

    // ------------------------------------------------------------ B3/B5 bills

    public static int clampTier(int tier) { return Math.max(1, Math.min(3, tier)); }

    public static int crewFor(List<Integer> tiers, List<Integer> crewPerShip) {
        int total = 0;
        for (int t : tiers) total += crewPerShip.get(clampTier(t) - 1);
        return total;
    }

    public static double upkeepFor(List<Integer> tiers, List<Integer> upkeepPerShipPerDay) {
        double total = 0;
        for (int t : tiers) total += upkeepPerShipPerDay.get(clampTier(t) - 1);
        return total;
    }

    public static int transitDays(int hops, int daysPerHop) {
        return Math.max(0, hops) * Math.max(0, daysPerHop);
    }

    // ------------------------------------------------------------ B4 choke

    /** The port's effective sea capacity under effectiveness E (applied, never computed here). */
    public static double chokedCapacity(double capacity, double effectiveness) {
        double e = Math.max(0, Math.min(0.95, effectiveness));
        return capacity * (1.0 - e);
    }

    /** Separate commitments against one port: the STRONGER single E applies, never a sum (B2). */
    public static double strongestSingle(List<Double> effectivenessValues) {
        double best = 0;
        for (double e : effectivenessValues) best = Math.max(best, e);
        return best;
    }

    /**
     * R69 coalition pooling: ONE pooled commitment sums every contributing
     * ally's hulls into the single ShipMath input. Pooling is a SUM OF
     * SHIPS (the effectiveness call happens once, on the total) - it is
     * never a sum of effectiveness values.
     */
    public static int pooledShipCount(List<Integer> contributorShipCounts) {
        int total = 0;
        for (int n : contributorShipCounts) total += Math.max(0, n);
        return total;
    }

    // ------------------------------------------------------------ B5 decaying ladder

    /**
     * The funded remainder when the treasury can pay only part of the
     * bill: the hungriest hulls sail home first - largest tier first -
     * until the remaining bill fits the balance. Never negative, never
     * credit (B5). Returns the tiers still on station, order preserved.
     */
    public static List<Integer> fundedRemainder(List<Integer> tiers, List<Integer> upkeepPerShipPerDay, double balance) {
        List<Integer> remaining = new ArrayList<>(tiers);
        while (!remaining.isEmpty() && upkeepFor(remaining, upkeepPerShipPerDay) > Math.max(0, balance)) {
            int worst = 0;
            for (int i = 1; i < remaining.size(); i++)
                if (remaining.get(i) > remaining.get(worst)) worst = i;
            remaining.remove(worst);
        }
        return remaining;
    }

    // ------------------------------------------------------------ B6 bite

    /** seaTradeShare = sea routes through blockaded ports / all active trade routes (route count). */
    public static double seaTradeShare(int seaRoutesViaBlockadedPorts, int totalActiveRoutes) {
        if (totalActiveRoutes <= 0) return 0;
        return Math.max(0, Math.min(1, (double) seaRoutesViaBlockadedPorts / totalActiveRoutes));
    }

    /** blockadePressureOf = seaTradeShare x strongest E (B6). */
    public static double blockadePressure(double seaTradeShare, double strongestEffectiveness) {
        return Math.max(0, Math.min(1, seaTradeShare)) * Math.max(0, Math.min(0.95, strongestEffectiveness));
    }

    /** The ONE proposed Crown term: blockade-per-day x pressure (B6). Share 0 = term 0 at any E. */
    public static double exhaustionTerm(double blockadePerDay, double seaTradeShare, double strongestEffectiveness) {
        return Math.max(0, blockadePerDay) * blockadePressure(seaTradeShare, strongestEffectiveness);
    }

    /** Fogged enemy fleet band for the war panel (B11): bands, never exact hull counts. */
    public static String foggedFleetBand(int ships, double fogWidth) {
        if (ships <= 0) return "none sighted";
        double w = Math.max(0, Math.min(1, fogWidth));
        int lo = Math.max(1, (int) Math.floor(ships * (1 - w)));
        int hi = Math.max(lo, (int) Math.ceil(ships * (1 + w)));
        return lo == hi ? ("about " + lo) : (lo + "-" + hi);
    }

    // ------------------------------------------------------------ B7 runners

    /** Scarcity premium multiplier at effectiveness E: 1 + (multiplier - 1) x E (B7). */
    public static double premiumMultiplier(double baseMultiplier, double effectiveness) {
        double e = Math.max(0, Math.min(0.95, effectiveness));
        return 1.0 + (Math.max(1, baseMultiplier) - 1.0) * e;
    }

    public static double premiumPayout(double cargoValue, double baseMultiplier, double effectiveness) {
        return Math.max(0, cargoValue) * premiumMultiplier(baseMultiplier, effectiveness);
    }

    /**
     * Interception probability: the SAME E every runner faces, modified by
     * hull tier exactly as B7 reads (tier bonus is a modifier on E, not a
     * second formula). Positive bonus = slipperier hull = lower catch odds.
     */
    public static double interceptionChance(double effectiveness, int tier, List<Double> tierBonus) {
        double e = Math.max(0, Math.min(0.95, effectiveness));
        double bonus = tierBonus.get(clampTier(tier) - 1);
        return Math.max(0, Math.min(1, e - bonus));
    }

    /** roll in [0,1): the runner is caught iff roll < interceptionChance. */
    public static boolean runnerCaught(double effectiveness, int tier, List<Double> tierBonus, double roll) {
        return roll < interceptionChance(effectiveness, tier, tierBonus);
    }

    // ------------------------------------------------------------ B8.1 break / reinforce resolution

    public enum BreakOutcome { BROKEN, REPELLED, COSTLY_DRAW }

    /**
     * BREAK BLOCKADE margin model (B8.1): party strength from real hulls,
     * PresenceMath cited as a flat bonus (leader 8% / officer 4% / cap
     * 12%). Margin >= +0.15 of blockader strength breaks the blockade;
     * <= -0.15 is repelled; between them a costly draw - the blockade
     * lifts and the breaker fleet is mauled.
     */
    public static BreakOutcome breakOutcome(int breakerShips, int blockaderShips, double presenceBonus) {
        double blockader = Math.max(1, blockaderShips);
        double breaker = Math.max(0, breakerShips) * (1.0 + Math.max(0, Math.min(0.12, presenceBonus)));
        double margin = (breaker - blockader) / blockader;
        if (margin >= 0.15) return BreakOutcome.BROKEN;
        if (margin <= -0.15) return BreakOutcome.REPELLED;
        return BreakOutcome.COSTLY_DRAW;
    }

    public static double presenceBonus(boolean leaderSails, boolean officerSails) {
        double b = (leaderSails ? 0.08 : 0) + (officerSails ? 0.04 : 0);
        return Math.min(0.12, b);
    }

    // ------------------------------------------------------------ amounts (1.0.10)

    /**
     * 1.0.10 (shipped-code audit NEW-1): the ONE sanity rule for a
     * player-named amount. Double.parseDouble accepts "NaN" and
     * "Infinity", and NaN slips past the obvious guards - both
     * `amount <= 0` and `balance < amount` are false for NaN - so
     * finiteness is judged explicitly here, and the manager's
     * amount gates (offerBuyoff, resolveRun, acceptOffer) judge
     * through this method, closing both legs at the layer they
     * share. A sane amount is finite and positive.
     */
    public static boolean amountSane(double amount) {
        return Double.isFinite(amount) && amount > 0;
    }

    // ------------------------------------------------------------ B8.4 buy-off state machine (R68)

    public enum OfferState { PENDING, ACCEPTED, DECLINED, EXPIRED, RETRACTED }

    /** 1.0.8 (S6): an offer may be retracted ONLY by its offerer and ONLY while PENDING - the state half of the retract gate. */
    public static boolean offerRetractable(OfferState state) {
        return state == OfferState.PENDING;
    }

    /** An offer can be accepted only while PENDING and unexpired. Acceptance is a free act - nothing here compels it. */
    public static boolean offerAcceptable(OfferState state, long today, long expiresDay) {
        return state == OfferState.PENDING && today <= expiresDay;
    }

    public static OfferState offerStateOnDay(OfferState state, long today, long expiresDay) {
        if (state == OfferState.PENDING && today > expiresDay) return OfferState.EXPIRED;
        return state;
    }

    /** Buy-off immunity: re-commit by the same faction in the same war is blocked while today < immunityUntilDay. */
    public static boolean immunityActive(long immunityUntilDay, long today) {
        return today < immunityUntilDay;
    }

    // ------------------------------------------------------------ B9 neutrals

    /** Neutral grievance accrual for one day: capped at the per-day step; a neutral caught running that day accrues NONE. */
    public static int grievanceAccrual(boolean neutralAffected, boolean caughtRunningToday, int perDay) {
        if (!neutralAffected || caughtRunningToday) return 0;
        return Math.max(0, perDay);
    }

    /** The belligerent's own traffic loss is grievance-free (B9 / NPCs 28.6 invariant): always 0. */
    public static int belligerentGrievance() { return 0; }

    public static boolean casusReached(int accumulatedSteps, int threshold) {
        return accumulatedSteps >= Math.max(1, threshold);
    }
}
