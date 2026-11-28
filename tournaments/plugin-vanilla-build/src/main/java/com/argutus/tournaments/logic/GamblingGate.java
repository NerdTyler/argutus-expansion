package com.argutus.tournaments.logic;

/**
 * The betting permission matrix (ArgutusTournaments SPEC §T9).
 * Pure logic. GamblingGate reads two hooks and nothing else:
 *
 *  1. The host faction's LAW CODE (ArgutusJustice J2): GAMBLING is
 *     a law-code article — enabled/disabled in the host's code.
 *     No article enabled = no book at that grounds, full stop.
 *     (lawEnabled == null means no Justice / no code read: treated
 *     as NOT enabled — a book needs a law that allows it.)
 *  2. The state FAITH's stance (ArgutusFaith tenets): where the
 *     host's state faith forbids gambling, the book is closed even
 *     if the law allows it — in a Theocracy that ends the question;
 *     elsewhere the faith gate follows config
 *     tournaments.faith-gate: HARD closes the book, ADVISORY posts
 *     a warning and the book stays open. (Default: HARD for
 *     Theocracy hosts, ADVISORY otherwise — the caller resolves the
 *     default; this class takes the effective mode.)
 *
 * The tournament itself is never gated — a dry grounds hosts
 * fights, not wagers.
 */
public final class GamblingGate {
    private GamblingGate() {}

    public enum Verdict { OPEN, OPEN_WITH_WARNING, CLOSED_NO_LAW, CLOSED_FAITH }

    public static Verdict verdict(Boolean lawEnabled, boolean faithForbids,
                                  String governmentId, String faithGateMode) {
        if (!Boolean.TRUE.equals(lawEnabled)) return Verdict.CLOSED_NO_LAW;
        if (!faithForbids) return Verdict.OPEN;
        if (isTheocracy(governmentId)) return Verdict.CLOSED_FAITH; // Faith F10 hierarchy: ends the question
        String mode = faithGateMode == null ? "" : faithGateMode.trim().toUpperCase();
        return "HARD".equals(mode) ? Verdict.CLOSED_FAITH : Verdict.OPEN_WITH_WARNING;
    }

    public static boolean isTheocracy(String governmentId) {
        return governmentId != null && governmentId.trim().equalsIgnoreCase("theocracy");
    }

    /** The effective default gate mode (§T9): HARD for Theocracy hosts, ADVISORY otherwise. */
    public static String defaultMode(String governmentId) {
        return isTheocracy(governmentId) ? "HARD" : "ADVISORY";
    }

    public static boolean bookOpen(Verdict v) { return v == Verdict.OPEN || v == Verdict.OPEN_WITH_WARNING; }

    /** Human reason for a closed book — shown in the hub, never silent (house rule). */
    public static String reason(Verdict v) {
        return switch (v) {
            case OPEN -> "The book is open.";
            case OPEN_WITH_WARNING -> "The host's faith frowns on wagering — the book is open under advisory warning (§T9).";
            case CLOSED_NO_LAW -> "No book: the host's law code does not enable the GAMBLING article (§T9).";
            case CLOSED_FAITH -> "No book: the host's state faith forbids gambling (§T9).";
        };
    }
}
