package com.argutus.letters.logic;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * LetterRules — the pure law around LetterMath (SPEC §L0, §L2, §L9,
 * §L11, §L15): the record state machine, the two-channel invariant,
 * the Director NEVER list, the NPC handicap, the decoy cap and the
 * Tier 0 expiry. Everything here is a predicate over plain values so
 * the §L15 test list runs without a server.
 */
public final class LetterRules {
    private LetterRules() {}

    // ------------------------------------------------------------ record states (§L2)

    public enum State { DRAFT, IN_TRANSIT, DELIVERED, INTERCEPTED_READ, SEIZED, LOST, RETURNED, EXPIRED }

    private static final Map<State, Set<State>> TRANSITIONS = new HashMap<>();
    static {
        TRANSITIONS.put(State.DRAFT, EnumSet.of(State.IN_TRANSIT, State.EXPIRED));
        TRANSITIONS.put(State.IN_TRANSIT, EnumSet.of(State.DELIVERED, State.INTERCEPTED_READ,
                State.SEIZED, State.LOST, State.RETURNED, State.EXPIRED));
        TRANSITIONS.put(State.INTERCEPTED_READ, EnumSet.of(State.DELIVERED, State.SEIZED,
                State.LOST, State.RETURNED));
        TRANSITIONS.put(State.DELIVERED, EnumSet.noneOf(State.class));
        TRANSITIONS.put(State.SEIZED, EnumSet.noneOf(State.class));
        TRANSITIONS.put(State.LOST, EnumSet.noneOf(State.class));
        TRANSITIONS.put(State.RETURNED, EnumSet.noneOf(State.class));
        TRANSITIONS.put(State.EXPIRED, EnumSet.noneOf(State.class));
    }

    /** One legal step of the §L2 state machine. Terminal states never move:
     *  there is NO path from SEIZED or LOST to DELIVERED — a declaration
     *  that never arrives never happened (§L2, §L8.2). */
    public static boolean canTransition(State from, State to) {
        if (from == null || to == null) return false;
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    /** Reachability over the whole machine (BFS) — the §L15 "no path" tests read this. */
    public static boolean reachable(State from, State to) {
        if (from == null || to == null) return false;
        if (from == to) return true;
        Set<State> seen = new HashSet<>();
        java.util.ArrayDeque<State> queue = new java.util.ArrayDeque<>();
        seen.add(from); queue.add(from);
        while (!queue.isEmpty()) {
            State cur = queue.poll();
            for (State next : TRANSITIONS.getOrDefault(cur, Set.of())) {
                if (next == to) return true;
                if (seen.add(next)) queue.add(next);
            }
        }
        return false;
    }

    public static boolean isTerminal(State s) {
        return s == State.DELIVERED || s == State.SEIZED || s == State.LOST
                || s == State.RETURNED || s == State.EXPIRED;
    }

    // ------------------------------------------------------------ the two-channel law (§L0, §L15)

    /**
     * The effect profile of an INSTANT declaration (§L0). The
     * two-channel invariant of §L15: this profile is a CONSTANT — it
     * does not read whether Letters is installed, carries no delay,
     * no gate, no letter requirement and no bonus. Letters' presence
     * must be provably free to ignore; the instant path is Factions'
     * existing path, untouched, and this record is its shape.
     */
    public record InstantProfile(long delayMillis, boolean requiresLetter, boolean gated,
                                 LetterMath.BonusPackage bonus, String annalsForm) {}

    public static InstantProfile instantDeclarationProfile(boolean lettersInstalled) {
        // lettersInstalled is deliberately unread: the profile is identical either way.
        return new InstantProfile(0L, false, false, LetterMath.BonusPackage.NONE, "declared without warning");
    }

    /** The Annals form line for a declaration, by form (§L7.6): the chronicle records FORM permanently. */
    public static String annalsFormFor(String form, boolean sealIntact, boolean honorKept) {
        if (!"LETTER".equalsIgnoreCase(form)) return "declared without warning";
        if (!sealIntact) return "declared by letter, delivered under a broken seal";
        if (!honorKept) return "declared by letter, then the letter was made a lie (ambush)";
        return "declared by letter, seal intact, warning given";
    }

    // ------------------------------------------------------------ seals (§L9.3, R66)

    /** Broken-seal law (R66): the act STANDS, the bonus is VOID. Theft informs and shames; it does not veto. */
    public static boolean actStandsUnderSeal(LetterMath.SealState seal) { return seal != LetterMath.SealState.FORGED; }

    /** A forged seal means the act never happened (§L9.3): void IN FULL, unlike a broken seal. */
    public static boolean actVoidInFull(LetterMath.SealState seal) { return seal == LetterMath.SealState.FORGED; }

    // ------------------------------------------------------------ the Director NEVER list (§L11)

    /**
     * §L11: the Director NEVER dispatches a Tier 2 declaration or FINAL
     * ultimatum, under ANY mandate, ever. Formal instruments of war are
     * the one envelope the machine never sends — the dispatch act (the
     * click, the command) is the human leader's alone. There is no
     * mandate state from which this returns true for a Director actor.
     */
    public static boolean directorMayDispatch(boolean actorIsDirector, String mandate, int tier, String instrument) {
        if (!actorIsDirector) return true; // a human's own dispatch is not this predicate's business
        return false;                      // the machine never sends — any mandate, any tier, any instrument
    }

    /** §L11: an ADVISOR-mandate Director may DRAFT into the leader's outbox — composed,
     *  sealed-pending, one click from dispatch. Steward/Viceroy change nothing here. */
    public static boolean directorMayDraft(boolean actorIsDirector, String mandate) {
        if (!actorIsDirector) return true;
        return "ADVISOR".equalsIgnoreCase(mandate == null ? "" : mandate.trim());
    }

    // ------------------------------------------------------------ the handicap (§L11, §L8.6)

    /**
     * §25.11's handicap binds INTERCEPT COURIER exactly as it binds every
     * mission: NPC factions' agents act DEFENSIVELY only — no offensive
     * interception of player factions' couriers, ever. Player factions'
     * agents face no such limit against NPC couriers.
     */
    public static boolean offensiveInterceptAllowed(boolean attackerIsNpcFaction, boolean targetIsPlayerFaction) {
        return !(attackerIsNpcFaction && targetIsPlayerFaction);
    }

    /** §L11: NPC factions receive letters like anyone, and their own lawful declarations
     *  choose the letter form by persona share — a pure share test over the caller's die. */
    public static boolean npcChoosesLetterForm(double npcLetterShare, double roll) {
        double share = npcLetterShare < 0 ? 0 : Math.min(1, npcLetterShare);
        return roll < share;
    }

    // ------------------------------------------------------------ decoys & expiry (§L8.4, R63, R65)

    /** R65: the decoy cap stands at 3 per dispatch. A decoy can never carry a Tier 2 effect (§L8.4). */
    public static boolean decoyAllowed(int existingDecoys, int cap) { return existingDecoys < Math.max(0, cap); }

    public static boolean decoyMayCarryTier2Effect(boolean isDecoy) { return !isDecoy; }

    /** R63: undelivered Tier 0 mail expires at the config span (record archived, book left mundane). */
    public static boolean tier0Expired(long dispatchMillis, long nowMillis, int expiryDays, State state) {
        if (state == State.DELIVERED || state == null) return false;
        return nowMillis - dispatchMillis >= Math.max(1, expiryDays) * LetterMath.DAY_MILLIS;
    }

    /** §L10.1: an unanswered Tier 2 offer lapses at offer-expiry-days from dispatch —
     *  silence is also an answer, so a DELIVERED-but-unanswered offer lapses too
     *  (the daily cycle archives it; a still-travelling one expires outright). */
    public static boolean offerExpired(long dispatchMillis, long nowMillis, int expiryDays, State state, boolean answered) {
        if (answered || state == null) return false;
        return nowMillis - dispatchMillis >= Math.max(1, expiryDays) * LetterMath.DAY_MILLIS;
    }
}
