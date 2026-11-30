package com.argutus.tournaments.logic;

/**
 * Chat-capture prompt rules for the GUI hub (1.0.8, GUI-flow audit
 * S2). Every free-text step in the hub works by closing the
 * inventory and consuming the player's next chat message; before
 * 1.0.8 that capture had no cancel word and no expiry, and the
 * armed state survived relogging — a player who changed their mind
 * had a later, unrelated chat message silently eaten as input.
 * The capture now honours one cancel word and one timeout, both
 * judged here so the rule is unit-tested, and the hub clears armed
 * prompts on quit.
 */
public final class PromptMath {

    private PromptMath() {}

    /** The one cancel word: "cancel", any case, surrounding space ignored. */
    public static boolean isCancel(String raw) {
        return raw != null && raw.trim().equalsIgnoreCase("cancel");
    }

    /**
     * A prompt armed at {@code armedAtMillis} is expired once more
     * than {@code timeoutMillis} has passed. An expired prompt does
     * not consume the message at all — the chat goes out as chat.
     */
    public static boolean expired(long armedAtMillis, long nowMillis, long timeoutMillis) {
        return nowMillis - armedAtMillis > timeoutMillis;
    }

    /**
     * The prompt-arming clicks that need no selected tournament
     * (1.0.9, GUI-flow re-audit NEW-1): the renown search reads a
     * global record, so its click on the Renown panel — reachable
     * straight from the hub, with no card ever opened — must arm
     * even when nothing is selected. Every other prompt acts on a
     * card and keeps the hub's no-selection guard.
     */
    public static boolean needsNoSelection(String action) {
        return "renownprompt".equals(action);
    }
}
