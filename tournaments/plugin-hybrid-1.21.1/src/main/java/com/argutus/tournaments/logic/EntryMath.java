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

    /**
     * Champion ownership (§T4, 1.0.5 pre-deploy audit PD-03): a
     * faction enters only its OWN citizens as champions. The
     * manager feeds the citizen's faction of citizenship (read off
     * the citizen record via the NPCs hook) and the entering
     * faction; both legs call the same manager entry, so the rule
     * lives here exactly once. An unreadable citizenship (null)
     * refuses — the stricter leg wins, and a citizen whose faction
     * cannot be proven is not enterable as anyone's champion.
     */
    public static boolean championBelongsTo(java.util.UUID citizenFaction, java.util.UUID enteringFaction) {
        return citizenFaction != null && citizenFaction.equals(enteringFaction);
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

    /** One entrant as the outright-bet resolver sees it: display name, person key, faction id string (nullable). */
    public record EntrantRef(String personName, String personKey, String faction) {}

    /**
     * Resolve an outright-bet target to the key its pool settles on
     * (1.0.6, full-audit FA-T1). ONE resolution for both legs — the
     * text parser and the GUI chat input used to walk it separately,
     * and the text walk stopped at name/personKey, refusing the
     * faction key a team format's outright pool settles on even
     * though completion offered it. The rule: an entrant matched by
     * name (case-insensitive) or by exact personKey resolves to
     * their personKey; failing that, a reference equal to some
     * entrant's faction id resolves to itself — the TEAM key;
     * anything else resolves to null (no such target).
     */
    public static String resolveOutrightTarget(java.util.List<EntrantRef> entrants, String targetRef) {
        if (entrants == null || targetRef == null || targetRef.isBlank()) return null;
        for (EntrantRef e : entrants)
            if (e.personName() != null && e.personName().equalsIgnoreCase(targetRef)) return e.personKey();
        for (EntrantRef e : entrants)
            if (targetRef.equals(e.personKey())) return e.personKey();
        for (EntrantRef e : entrants)
            if (e.faction() != null && e.faction().equals(targetRef)) return targetRef;
        return null;
    }
}
