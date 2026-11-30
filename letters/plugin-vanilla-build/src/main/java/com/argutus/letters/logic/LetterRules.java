package com.argutus.letters.logic;

import com.argutus.letters.model.LetterRec;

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

    /**
     * The §L8.2 fog — the state a reader may be SHOWN. An intercepted-
     * and-read letter presents as plainly IN_TRANSIT on every reader-
     * facing surface: the interception is a fact the record keeps, not
     * one it tells. Every other state presents as itself. This is the
     * ONE home of the rule (1.0.4): the shared read (LettersManager)
     * presents through it, so the GUI board and the text list/read can
     * never disagree about what a letter's state says. Since 1.0.8
     * the ARCHIVE presents through here too — its raw-state printing
     * was the fog's last breach (audit-fix NEW-2: a sender watching
     * the archive saw INTERCEPTED_READ verbatim). The admin trace is
     * now the one surface that prints the raw record.
     */
    public static String presentedState(String rawState) {
        return "INTERCEPTED_READ".equals(rawState) ? "IN_TRANSIT" : rawState;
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

    // ------------------------------------------------------------ parity gates (§L14, 1.0.2)
    //
    // INTERFACE LAW: a gate that exists on one leg exists for BOTH legs,
    // so every eligibility predicate lives HERE (pure, over plain values)
    // and LettersManager wraps it with the live hook lookups. Neither the
    // hub nor the command re-derives a gate of its own — the 1.0.1 code
    // kept the countersign/decline gates in the command class only, which
    // is exactly how a new GUI leg would have silently dropped them.
    //
    // Ranks are Factions' rankOf values for the viewer in the letter's
    // recipient / sender faction (-1 when not a member or no hook):
    // recipient-side party is rank >= 2 (officers read the faction's
    // mail), sender-side party is rank >= 1 (any member owns the
    // faction's drafts).

    /** Recipient-side party: the addressee personally, or an officer of the recipient faction. */
    public static boolean recipientParty(String viewerKey, int recipientRank, LetterRec r) {
        if (r == null || viewerKey == null) return false;
        return viewerKey.equals(r.recipientKey) || recipientRank >= 2;
    }

    /** Sender-side party: the sender personally, or any member of the sender faction. */
    public static boolean senderParty(String viewerKey, int senderRank, LetterRec r) {
        if (r == null || viewerKey == null) return false;
        return viewerKey.equals(r.senderKey) || senderRank >= 1;
    }

    /** A party to the letter at all — either side. The one filter the inbox,
     *  the in-transit board, the archive and the read gate all share. */
    public static boolean partyTo(String viewerKey, int recipientRank, int senderRank, LetterRec r) {
        return recipientParty(viewerKey, recipientRank, r) || senderParty(viewerKey, senderRank, r);
    }

    /** §L10.1: the countersign is the RECIPIENT's seal — recipient-side
     *  party AND not sender-side party. The sender-side exclusion is
     *  judged by senderParty, NEVER by key equality against
     *  r.senderKey: for faction mail the sender key is "faction:<uuid>",
     *  which no player key can ever equal, so the 1.0.7 predicate's
     *  `!viewerKey.equals(r.senderKey)` could never fire and partyTo
     *  admitted the sender's own members (audit-fix NEW-1, 1.0.8).
     *  A member of the sending faction can therefore never countersign
     *  or decline their own faction's instrument — not even one who
     *  also holds recipient-side office. (State/answered checks stay
     *  with the caller: they carry different refusal messages.) */
    public static boolean countersignGate(String viewerKey, int recipientRank, int senderRank, LetterRec r) {
        return recipientParty(viewerKey, recipientRank, r) && !senderParty(viewerKey, senderRank, r);
    }

    /** §L9.2 contents gate (1.0.8, audit-fix NEW-2): who may read a
     *  letter's CONTENTS (terms, body, ultimatum deadline). The sender
     *  side reads its own words at any state — a draft is the author's
     *  desk, and a letter on the road is still the author's text. The
     *  RECIPIENT side reads contents only once the letter is
     *  DELIVERED: delivery is the moment the letter arrives (§L6.4),
     *  and before it the recipient side holds no copy — not in the
     *  archive, not by id. The gate is tier-blind: the road is the
     *  road at every tier. Non-parties read nothing, as before. */
    public static boolean contentReadable(String viewerKey, int recipientRank, int senderRank, LetterRec r) {
        if (r == null) return false;
        if (senderParty(viewerKey, senderRank, r)) return true;
        return recipientParty(viewerKey, recipientRank, r) && "DELIVERED".equals(r.state);
    }

    /** §L3 archive membership (1.0.8, audit-fix NEW-2): the archive is
     *  the Tier 1+ record of FINISHED business — a record belongs when
     *  it has been archived (the flag is set at Tier 1+ delivery, at
     *  expiry and at offer lapse) or its state is terminal. A DRAFT
     *  or a letter still on the road (IN_TRANSIT / INTERCEPTED_READ)
     *  is never an archive record for either side: the recipient side
     *  cannot learn of it before delivery, and the sender side
     *  watches live mail on the outbox / transit boards instead.
     *  Party membership stays with the caller (the manager's isParty). */
    public static boolean archiveRecord(LetterRec r) {
        if (r == null || r.tier < 1) return false;
        if (r.archived) return true;
        State st;
        try { st = State.valueOf(r.state == null ? "" : r.state); }
        catch (IllegalArgumentException e) { return false; }
        return isTerminal(st);
    }

    /** §L8.4: decoys ride with your OWN dispatch — sender-side party only. */
    public static boolean decoyGate(String viewerKey, int senderRank, LetterRec parent) {
        return senderParty(viewerKey, senderRank, parent);
    }

    /** §L3 compose gates, identical on both legs. Returns "" when the
     *  composition may proceed, else the refusal (the legs' shared wording).
     *  senderInFaction is pre-resolved by the caller: when Factions is
     *  absent the caller passes true (degraded mode — no faction to lack). */
    public static String composeRefusal(boolean senderInFaction, int tier, boolean recipientIsFaction, String instrument) {
        if (tier >= 1 && !senderInFaction)
            return "Tier 1+ is sent in a faction's name (§L3) — you are factionless.";
        if (tier == 2 && !recipientIsFaction && !"RANSOM".equals(instrument))
            return "Instruments of state are addressed to factions (§L3).";
        return "";
    }

    /** §L11 dispatch gate (1.0.6, GUI-flow L3 — the spec-intent fix):
     *  the dispatch act is the sender party's, and a FACTION's Tier 2
     *  instrument is dispatched by its LEADER alone (rank 3) — §L14
     *  describes the outbox as holding "drafted instruments awaiting
     *  a leader's dispatch", and §L11 makes the dispatch act itself
     *  the human leader's. leaderGateApplies is pre-resolved by the
     *  caller (the draft is faction-addressed at Tier 2 and the
     *  Factions hook is live, so a rank can actually be read); where
     *  it does not apply, sender-party is the whole gate, exactly as
     *  before. The rule ALSO requires a faction sender itself
     *  (senderFaction != null — personal mail carries none), so the
     *  gate can never reach a personal draft whatever the caller
     *  passes. senderRank is the viewer's rank in the SENDER faction
     *  (-1 when unreadable / not a member). */
    public static boolean dispatchAllowed(String viewerKey, int senderRank, boolean leaderGateApplies, LetterRec r) {
        if (!senderParty(viewerKey, senderRank, r)) return false;
        return !(leaderGateApplies && r.senderFaction != null && r.tier >= 2 && senderRank < 3);
    }

    /** §L4 book adoption (1.0.6, GUI-flow L2): a held written book's
     *  text is adopted ONLY into a blank page, and the book is
     *  consumed ONLY when its text was adopted. Where the sender's
     *  own page is already written, the written page wins and the
     *  book stays in the sender's hand — a dispatch may never
     *  silently eat a book whose words it did not use. */
    public static boolean bookTextAdopted(String existingBody, String bookText) {
        return (existingBody == null || existingBody.isEmpty())
                && bookText != null && !bookText.isEmpty();
    }
}
