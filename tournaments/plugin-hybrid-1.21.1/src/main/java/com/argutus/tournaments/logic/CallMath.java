package com.argutus.tournaments.logic;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * §T3 call rules shared by BOTH interface legs (1.0.3, interface
 * parity audit V10/V11). The Call wizard and the text call used to
 * validate differently: the GUI could only ever produce kit modes
 * HOST/OPEN while the text leg passed any --kit string through to
 * storage (a nonsense mode silently meant no kit issued and no
 * OPEN renown multiplier), and the GUI cycled every company on the
 * server as book operator while the text leg required an existing
 * company it resolved by name. Both legs now funnel through these
 * pure checks at execution time (TournamentsManager.callTournament),
 * so the rule lives in exactly one place and is unit-tested here.
 */
public final class CallMath {

    private CallMath() {}

    public static final String SYSTEM_BOOK = "SYSTEM";

    /**
     * The canonical kit mode for a raw input — "HOST" or "OPEN",
     * case-insensitive — or null when the input names no real mode.
     * A null result is a caller error, never a storable state.
     */
    public static String kitMode(String raw) {
        if (raw == null) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return (up.equals("HOST") || up.equals("OPEN")) ? up : null;
    }

    /**
     * A book operator is valid when it is the system book, or —
     * while ArgutusCompanies is present — names a company IN THE
     * GIVEN SET (by id, the form both legs resolve to before the
     * call). Since 1.0.4 (re-audit V10) the set is the CALLER's own
     * companies — the ones the calling player heads as CEO — not
     * every company on the server: 1.0.3 validated existence only,
     * which left the text leg able to license the book (and its
     * R30 cut) to a third party the GUI could never select. A
     * caller with no companies of their own (a Director/console
     * call has no player caller at all) passes an empty set, so
     * only the system book can run for them. With Companies absent
     * only the system book can run either way (§T9/R30).
     */
    /**
     * How many leading tokens of a text call form the GROUNDS NAME
     * (1.0.5, pre-deploy audit PD-05). The GUI wizard takes the
     * grounds as one whole chat string, so a multi-word grounds
     * name exists in the world; the text grammar
     * `call <grounds…> <formats…> [flags]` therefore reads the
     * grounds as every token up to the first KNOWN FORMAT or the
     * first flag. One legacy exception: when the first token is
     * itself a format name, the pre-1.0.5 single-token grammar
     * applies (grounds = that one token) rather than leaving the
     * call with no grounds at all. A grounds name containing a
     * format word past its first token is unrepresentable in text
     * — the GUI remains its road, the same ambiguity class as any
     * positional grammar.
     */
    public static int groundsTokenCount(List<String> tokens, java.util.Collection<String> formats) {
        if (tokens == null || tokens.isEmpty()) return 0;
        if (formats != null && formats.contains(tokens.get(0).toLowerCase(Locale.ROOT))) return 1;
        int n = 0;
        for (String tok : tokens) {
            if (tok.startsWith("--")) break;
            if (formats != null && formats.contains(tok.toLowerCase(Locale.ROOT))) break;
            n++;
        }
        return Math.max(1, n);
    }

    /**
     * The full escrow a call commits (§T3 + §T12, 1.0.6 full-audit
     * FA-T5): purse seed for every format on the card, plus the
     * champion's-prize premium for every PRIZE format. One sum for
     * every surface that names the number — the manager's treasury
     * withdrawal, the GUI confirm's "total escrow" lore, the text
     * leg's pre-commit disclosure and the post-call message — so
     * the premium can never again be debited by one leg and
     * disclosed by neither.
     */
    public static double escrowTotal(double seedPerFormat, int formatCount,
                                     double premiumPerFormat, int prizeFormatCount) {
        return seedPerFormat * Math.max(0, formatCount)
                + premiumPerFormat * Math.max(0, prizeFormatCount);
    }

    /**
     * The Grand Melee at a grounds (§T2): a full-size field — a cap
     * above 16 — needs tier-2 grounds; at a capped size of 16 or
     * fewer any tier runs it. This is the manager's execution refusal
     * stated once (1.0.8, GUI-flow audit L2): the Call wizard reads
     * the same rule to gate its grand-melee toggle with the reason
     * printed, instead of offering a format the call must refuse.
     */
    public static boolean grandMeleeAllowed(int groundsTier, int grandMeleeCap) {
        return groundsTier >= 2 || grandMeleeCap <= 16;
    }

    /**
     * A call landed when the board gained a card (1.0.8, GUI-flow
     * audit L1). The manager's call returns a status line on success
     * and on refusal alike, so the hub cannot read the outcome off
     * the text; the board's size is the fact. On a refusal the hub
     * keeps the wizard draft and reopens the wizard — on success it
     * clears the draft and shows the board.
     */
    public static boolean callLanded(int tournamentsBefore, int tournamentsAfter) {
        return tournamentsAfter > tournamentsBefore;
    }

    /**
     * A wizard seed the manager will accept (1.0.8, GUI-flow audit
     * L1): a finite number at or above the configured minimum. The
     * wizard checks at input time so a fat-fingered seed is refused
     * where it is typed — the manager re-checks at the call, as it
     * always has.
     */
    public static boolean seedAcceptable(double seed, double minSeed) {
        return Double.isFinite(seed) && seed >= minSeed;
    }

    public static boolean bookOperatorValid(String operator, boolean companiesAvailable, Set<String> companyIds) {
        if (operator == null || operator.isBlank()) return false;
        if (operator.equals(SYSTEM_BOOK)) return true;
        return companiesAvailable && companyIds != null && companyIds.contains(operator);
    }
}
