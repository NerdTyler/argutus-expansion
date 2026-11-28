package com.argutus.tournaments.logic;

/**
 * Entry admission rules (ArgutusTournaments SPEC §T4/§T5, rulings
 * R27/R28). Pure logic — the manager feeds it the facts (barred?
 * at war? invited? citizen? deathmatch?) and it answers.
 *
 * R28: factions AT WAR with the host are neither barred nor open —
 * admitted ONLY by the host's explicit per-faction invitation, and
 * then fight under the §T10 truce. Everyone else is welcome unless
 * the host bars them.
 *
 * R27 + §T5 INVARIANT: a citizen champion can NEVER be entered in a
 * lethal bout. Deathmatch cards are player-only, opt-in, default
 * off. This is an invariant, not a config — no caller may override.
 */
public final class EntryMath {
    private EntryMath() {}

    public enum Admission { ADMITTED, BARRED, WAR_NEEDS_INVITATION, DEATHMATCH_CITIZEN_FORBIDDEN }

    /**
     * May this entrant enter? Order matters: the deathmatch/citizen
     * invariant is checked first (it binds even an invited friend),
     * then the host's barred list, then the war-invitation rule.
     */
    public static Admission admission(boolean citizen, boolean deathmatchFormat,
                                      boolean barred, boolean atWarWithHost, boolean invitedByHost) {
        if (citizen && deathmatchFormat) return Admission.DEATHMATCH_CITIZEN_FORBIDDEN;
        if (barred) return Admission.BARRED;
        if (atWarWithHost && !invitedByHost) return Admission.WAR_NEEDS_INVITATION;
        return Admission.ADMITTED;
    }

    /** The citizen/lethal invariant on its own, for bout-time double-checks (§T5, §T16 tested invariant). */
    public static boolean citizenMayFight(boolean citizen, boolean deathmatchFormat) {
        return !(citizen && deathmatchFormat);
    }

    /** Champions per faction cap (§T4, default 2): may a faction enter one more champion? */
    public static boolean championSlotOpen(int championsAlreadyEntered, int cap) {
        return championsAlreadyEntered < Math.max(0, cap);
    }

    /** Per-format entrant cap (§T4): ENTERED while under cap, WAITLISTED at/over it (entry order). */
    public static boolean entrantSlotOpen(int enteredCount, int cap) {
        return enteredCount < Math.max(1, cap);
    }

    /**
     * Withdrawal (§T4): before brackets are drawn the fee refunds in
     * full; after the draw, withdrawal is a FORFEIT and the fee is
     * lost to the purse.
     */
    public static boolean withdrawalRefundsFee(boolean bracketsDrawn) { return !bracketsDrawn; }
}
