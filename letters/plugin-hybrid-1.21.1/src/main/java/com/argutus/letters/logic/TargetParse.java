package com.argutus.letters.logic;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * The /letter send TARGET grammar (§L4, §L14; 1.0.5, full-audit
 * FA-1) — pure, so the text leg's recipient addressing is testable
 * without a server.
 *
 * Before 1.0.5 the text leg resolved the target player-first and
 * had NO other form: while a player was online under a name
 * identical to a faction's name, that faction was unaddressable
 * by text — the letter silently went to the player — while the
 * GUI picker lists players and factions as separate labelled
 * items and addresses either exactly.
 *
 * The fix is the codebase's own colon convention (via:, escort:,
 * terms:, body: — and the recipient key itself is "faction:<id>"):
 *
 *   send <name>            the bare form, UNCHANGED: an online
 *                          player of that exact name wins, else
 *                          the faction of that exact name.
 *   send faction:<name>    the faction form: always a faction,
 *                          never a player. The name may span
 *                          words — it resolves by LONGEST match
 *                          over the following words, so a
 *                          multi-word faction name (the GUI
 *                          picker lists factions by full name)
 *                          consumes exactly its own words and
 *                          leaves the rest as send options.
 *
 * On the bare form, a name that matches BOTH an online player
 * and a faction still delivers to the player (the old routing),
 * but the caller now names the collision and this syntax in a
 * notice — the silence was the defect, the routing is history.
 */
public final class TargetParse {
    private TargetParse() {}

    /** The faction-form prefix, as typed (matched case-insensitively). */
    public static final String FACTION_PREFIX = "faction:";

    /** True when the token opens the faction form: "faction:" in any case. */
    public static boolean isFactionForm(String token) {
        return token != null && token.toLowerCase(Locale.ROOT).startsWith(FACTION_PREFIX);
    }

    /** The text after the prefix, case and spacing preserved ("" for a bare "faction:"). */
    public static String prefixRemainder(String token) {
        if (!isFactionForm(token)) return token == null ? "" : token;
        return token.substring(FACTION_PREFIX.length());
    }

    /**
     * The longest space-joined prefix of {@code words} the predicate
     * accepts, as a word count — 0 when no prefix is accepted. The
     * predicate is the caller's faction lookup (an exact, case-insensitive
     * name match), so the longest REAL faction name wins and option
     * words after it are never swallowed: a candidate that names no
     * faction is not a name, however many words it spans.
     */
    public static int matchWords(List<String> words, Predicate<String> factionExists) {
        if (words == null || factionExists == null) return 0;
        for (int k = words.size(); k >= 1; k--) {
            if (factionExists.test(String.join(" ", words.subList(0, k)))) return k;
        }
        return 0;
    }
}
