package com.argutus.tournaments.logic;

/**
 * Renown math (ArgutusTournaments SPEC §T8). Pure logic. Renown is
 * what a tournament leaves behind: bouts fought/won, placements,
 * titles, forfeits. HOST-kit results are the renown-bearing mode;
 * OPEN-kit results earn HALF renown (design default — money
 * respects wealth, fame respects fairness). Renown lives in the
 * SHARED store across both servers (ruling R32); only the fame
 * travels, the event stays physical and per-server.
 *
 * Epithets: renown thresholds earn arena epithets in the record,
 * generated from format + grounds + record, renamable by no one —
 * fame is what other people call you.
 */
public final class RenownMath {
    private RenownMath() {}

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** Renown points for a placement in a field: winner scales with field size; placement points taper. */
    public static double placementPoints(int placement, int fieldSize) {
        if (placement <= 0 || fieldSize <= 0) return 0;
        double base = switch (placement) {
            case 1 -> 10;
            case 2 -> 6;
            case 3, 4 -> 3;
            default -> 1;
        };
        return round2(base + Math.max(0, fieldSize - 2) * (placement == 1 ? 0.5 : 0.25));
    }

    /** A bout win on its own (non-placement formats / mid-bracket bookkeeping). */
    public static double boutWinPoints() { return 2.0; }

    /** Kit-mode multiplier (§T5): HOST kit 1.0, OPEN kit earns half renown (design default from config). */
    public static double applyKitMultiplier(double points, boolean openKit, double openKitMultiplier) {
        return round2(points * (openKit ? Math.max(0, openKitMultiplier) : 1.0));
    }

    /** A draw credits NEITHER fighter a win (§T5): both take half a bout-win's points, no win recorded. */
    public static double drawPoints(boolean openKit, double openKitMultiplier) {
        return applyKitMultiplier(boutWinPoints() / 2.0, openKit, openKitMultiplier);
    }

    /** Epithet thresholds (§T8): career wins at a grounds earn its name. 0 = no epithet yet. */
    public static int epithetTier(int wins) {
        if (wins >= 15) return 3;
        if (wins >= 8) return 2;
        if (wins >= 4) return 1;
        return 0;
    }

    /**
     * The generated epithet: "the Bull of <Grounds>" shape — a
     * format-flavoured beast/title by tier. Deterministic from the
     * record so both servers name the same fame (R32 shared store).
     */
    public static String epithet(int tier, String format, String groundsName) {
        if (tier <= 0) return "";
        String f = format == null ? "" : format.toLowerCase();
        String beast = switch (tier) {
            case 1 -> f.contains("archery") ? "the Hawk" : "the Bull";
            case 2 -> f.contains("archery") ? "the Eagle" : "the Bear";
            default -> f.contains("archery") ? "the Stormbow" : "the Mountain";
        };
        return beast + " of " + (groundsName == null || groundsName.isBlank() ? "the Pit" : groundsName);
    }

    /** The format title a winner holds until the next tournament at that grounds settles it (§T8). */
    public static String titleFor(String format, String groundsName) {
        String pretty = format == null ? "Melee" : switch (format.toLowerCase()) {
            case "melee" -> "Melee";
            case "archery" -> "Archery";
            case "archery-duel" -> "Archery Duel";
            case "team-melee" -> "Team Melee";
            case "grand-melee" -> "Grand Melee";
            default -> format;
        };
        return "Champion of " + (groundsName == null || groundsName.isBlank() ? "the Pit" : groundsName) + " (" + pretty + ")";
    }
}
