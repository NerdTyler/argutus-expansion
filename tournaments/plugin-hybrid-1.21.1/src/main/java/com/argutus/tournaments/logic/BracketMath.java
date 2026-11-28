package com.argutus.tournaments.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bracket math (ArgutusTournaments SPEC §T5/§T6). Pure logic.
 * Seeding is by renown where a record exists; first-timers seed by
 * entry order in the lower half. Single elimination; byes go to the
 * top seeds in order. A draw advances the higher seed and is recorded
 * as a draw (neither fighter credited a win). The yield rule is ONE
 * rule for every bout: a bout ends when a fighter's health fraction
 * crosses the yield fraction — unless the card is a deathmatch card
 * (player-only, opt-in, §T5 exception; citizens never fight one —
 * see EntryMath).
 */
public final class BracketMath {
    private BracketMath() {}

    /** One entrant as the bracket sees them: key, renown points (0 = no record), entry order. */
    public record SeedInput(String key, double renownPoints, int entryOrder) {}

    /**
     * Seed order (best first): entrants WITH a renown record sort by
     * renown descending (ties by entry order); first-timers (renown
     * <= 0 and no record flag — callers pass renownPoints = -1 for
     * "no record") fill the lower half in entry order.
     */
    public static List<String> seedOrder(List<SeedInput> entrants) {
        List<SeedInput> withRecord = new ArrayList<>();
        List<SeedInput> firstTimers = new ArrayList<>();
        for (SeedInput e : entrants) (e.renownPoints() >= 0 ? withRecord : firstTimers).add(e);
        withRecord.sort(Comparator.comparingDouble(SeedInput::renownPoints).reversed()
                .thenComparingInt(SeedInput::entryOrder));
        firstTimers.sort(Comparator.comparingInt(SeedInput::entryOrder));
        List<String> out = new ArrayList<>();
        withRecord.forEach(e -> out.add(e.key()));
        firstTimers.forEach(e -> out.add(e.key()));
        return out;
    }

    /** Smallest power of two >= n (n >= 1). */
    public static int bracketSize(int n) {
        int s = 1;
        while (s < n) s <<= 1;
        return Math.max(2, s);
    }

    /** Byes in round one: bracketSize - entrants, awarded to the top seeds in order (§T6). */
    public static int byes(int entrants) { return bracketSize(entrants) - Math.max(0, entrants); }

    /**
     * Round-one pairings over the SEEDED list (seed 1 first). Standard
     * fold pairing: seed i meets seed (size+1-i) in a full bracket;
     * seeds whose fold partner does not exist receive a bye (null
     * partner). Returns pairs as [aKey, bKeyOrNull] in bracket order.
     */
    public static List<String[]> roundOnePairings(List<String> seededKeys) {
        List<String[]> out = new ArrayList<>();
        int n = seededKeys.size();
        if (n == 0) return out;
        if (n == 1) { out.add(new String[]{seededKeys.get(0), null}); return out; }
        int size = bracketSize(n);
        // Standard seed positions for a bracket of `size`.
        List<Integer> positions = seedPositions(size);
        List<String> slots = new ArrayList<>();
        for (int pos : positions) slots.add(pos <= n ? seededKeys.get(pos - 1) : null);
        for (int i = 0; i < slots.size(); i += 2) out.add(new String[]{slots.get(i), slots.get(i + 1)});
        return out;
    }

    /** Recursive standard seeding order: for size 8 -> [1,8,4,5,2,7,3,6]. */
    static List<Integer> seedPositions(int size) {
        List<Integer> cur = new ArrayList<>(List.of(1, 2));
        while (cur.size() < size) {
            List<Integer> next = new ArrayList<>();
            int sum = cur.size() * 2 + 1;
            for (int s : cur) { next.add(s); next.add(sum - s); }
            cur = next;
        }
        return cur;
    }

    /** Number of rounds in a single-elimination bracket of this field size. */
    public static int rounds(int entrants) {
        int size = bracketSize(Math.max(2, entrants));
        int r = 0;
        while (size > 1) { size >>= 1; r++; }
        return r;
    }

    /**
     * The yield rule (§T5): a non-deathmatch bout ends the moment a
     * fighter's health FRACTION crosses the yield fraction (default
     * 0.20). Deathmatch cards fight to actual death instead.
     */
    public static boolean yielded(double healthFraction, double yieldFraction, boolean deathmatch) {
        if (deathmatch) return healthFraction <= 0.0;
        return healthFraction <= Math.max(0.0, Math.min(1.0, yieldFraction));
    }

    /** Clock-expiry decision (§T5): higher health fraction wins; exact tie is a DRAW (returns ""). */
    public static String decisionWinner(String aKey, double aHealthFraction, String bKey, double bHealthFraction) {
        if (aHealthFraction > bHealthFraction) return aKey;
        if (bHealthFraction > aHealthFraction) return bKey;
        return "";
    }

    /**
     * Draw advancement (§T5/§T6): in an elimination bracket the higher
     * seed (lower seed number) advances; the bout is still recorded a
     * draw. Returns the advancing key.
     */
    public static String drawAdvances(String aKey, int aSeed, String bKey, int bSeed) {
        return aSeed <= bSeed ? aKey : bKey;
    }

    /** Ring-out (§T5): outside the pit for MORE than the grace seconds forfeits the bout. */
    public static boolean ringOut(double secondsOutside, double graceSeconds) {
        return secondsOutside > Math.max(0, graceSeconds);
    }

    /** Disconnect forfeit (§T5): gone longer than the grace = forfeit. */
    public static boolean disconnectForfeit(double secondsDisconnected, double graceSeconds) {
        return secondsDisconnected > Math.max(0, graceSeconds);
    }

    /**
     * Grand Melee placements (§T5): elimination order reversed — the
     * last fighter eliminated places 2nd, the survivor 1st. Input is
     * the order fighters were eliminated (first out first); output is
     * key -> placement (1 = winner).
     */
    public static java.util.Map<String, Integer> grandMeleePlacements(List<String> eliminationOrder, String survivor) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        if (survivor != null) out.put(survivor, 1);
        int place = 2;
        for (int i = eliminationOrder.size() - 1; i >= 0; i--) out.put(eliminationOrder.get(i), place++);
        return out;
    }
}
