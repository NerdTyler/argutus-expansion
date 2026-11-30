package com.argutus.schemes.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Multi-word faction-name resolution for the text leg (parity law,
 * pre-deploy PD-3). The GUI pickers select a faction by UUID, so any
 * name — spaced or not — is GUI-reachable; the text leg reads tokens,
 * so a spaced name must be JOINED back into one name before lookup,
 * the same cure Faith's /faith cbs took (1.2.4, re-audit NEW-3).
 *
 * Pure string logic over the faction-name list (no Bukkit), so the
 * command layer stays a thin shell over it and the rules are pinned
 * by unit tests.
 */
public final class NameMatch {

    private NameMatch() {}

    /**
     * The end index (exclusive) of the longest run of tokens
     * args[from..end) that exactly names a faction (case-insensitive,
     * tokens joined with single spaces), scanning only up to
     * {@code limit}; -1 when no run matches. Longest wins: completion
     * offers full names as single entries, so a typed full name must
     * resolve whole even when trailing positional arguments follow it
     * (start's object/asset/mode train). The caller resolves the
     * matched name and reads the remaining tokens positionally.
     */
    public static int nameEnd(List<String> factionNames, String[] args, int from, int limit) {
        int hi = Math.min(limit, args.length);
        for (int end = hi; end > from; end--) {
            String candidate = String.join(" ", java.util.Arrays.copyOfRange(args, from, end));
            for (String name : factionNames)
                if (name.equalsIgnoreCase(candidate)) return end;
        }
        return -1;
    }

    /**
     * Completion candidates for a faction name being typed. {@code head}
     * is the already-typed name tokens BEFORE the current one, joined
     * ("" when the current token is the name's first); {@code partial}
     * is the token being typed. A candidate is the REMAINDER of a
     * matching name after the head — Bukkit completion replaces only
     * the current token, so offering the full name after a typed head
     * would duplicate the head; offering the remainder completes the
     * line to exactly the full name. A name matches when it begins
     * with the head and its next token begins with the partial
     * (both case-insensitive). With an empty head the remainder is
     * the whole name, the pre-PD-3 single-token behavior.
     */
    public static List<String> completions(List<String> factionNames, String head, String partial) {
        List<String> out = new ArrayList<>();
        String headLc = head.toLowerCase(Locale.ROOT);
        String partialLc = partial.toLowerCase(Locale.ROOT);
        for (String name : factionNames) {
            String rest;
            if (head.isEmpty()) {
                rest = name;
            } else {
                if (!name.toLowerCase(Locale.ROOT).startsWith(headLc + " ")) continue;
                rest = name.substring(head.length() + 1);
            }
            String first = rest.split(" ", 2)[0];
            if (first.toLowerCase(Locale.ROOT).startsWith(partialLc)) out.add(rest);
        }
        return out;
    }
}
