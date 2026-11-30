package com.argutus.schemes.logic;

import java.util.Locale;

/**
 * Chat-prompt rules for the GUI wizard's chat steps (GUI-flow fix,
 * 1.0.6) — pure logic, no Bukkit.
 *
 * A chat step is an ARMED state, and armed states obey three laws
 * here: they are VISIBLE (the arming message states the window and
 * the cancel word), they EXPIRE (after {@link #TTL_MILLIS} the next
 * chat message is ordinary chat again — it is never consumed by a
 * prompt the player armed minutes ago and forgot), and they are
 * CLEARED on quit (nothing survives a relog armed). The hub enforces
 * all three; this class carries the arithmetic and the parsing so
 * the rules are testable off-server.
 */
public final class ChatPrompt {
    private ChatPrompt() {}

    /** How long a chat prompt stays armed, in milliseconds. */
    public static final long TTL_MILLIS = 60_000L;

    /** True when an armed prompt has outlived its window (a never-armed stamp counts as expired). */
    public static boolean expired(long armedAtMillis, long nowMillis) {
        return armedAtMillis <= 0 || nowMillis - armedAtMillis >= TTL_MILLIS;
    }

    /** The one cancel word, case-insensitive, whole-message. */
    public static boolean isCancel(String raw) {
        return raw != null && raw.trim().equalsIgnoreCase("cancel");
    }

    /**
     * The bribe chat step a SWAY-vs-player flow still owes, as a
     * prompt mode — "bribeprice" first, then "bribeask" — or null
     * when both terms were actually entered (tail fix, 1.0.7).
     *
     * Completion is TRACKED, never inferred from the values: a
     * price of 0 is both "never typed" and a lawful typed offer,
     * and the ask's field default (DEFECT) is indistinguishable
     * from a chosen DEFECT. So the wizard carries two entered
     * flags, and every door that advances a bribe flow — the pick,
     * the resume door, the signing screen, the sign click itself —
     * reads this one rule: a step the player never completed is
     * re-entered, never skipped, and a bribe is never signed on
     * terms that were never typed.
     */
    public static String bribePromptOwed(boolean priceEntered, boolean askEntered) {
        if (!priceEntered) return "bribeprice";
        if (!askEntered) return "bribeask";
        return null;
    }

    /**
     * The canonical bribe ask (R56) a typed answer names, or null
     * when the answer names none. The caller RE-PROMPTS on null:
     * before this rule, any unrecognized text — a typo, "defect
     * later" — silently became DEFECT, the most committal ask.
     * Exact answers and their natural shorthands are accepted;
     * anything else is not a choice.
     */
    public static String parseBribeAsk(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_')) {
            case "DEFECT" -> "DEFECT";
            case "STAND_DOWN", "STANDDOWN", "STAND" -> "STAND_DOWN";
            case "LISTENING_POST", "LISTENING", "LISTEN" -> "LISTENING_POST";
            default -> null;
        };
    }
}
