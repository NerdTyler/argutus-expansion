package com.argutus.tournaments.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The stack's citizen-name token convention, shared by tab
 * completion and the text parser (1.0.5, pre-deploy audit PD-04).
 *
 * Completion offers a multi-word name as ONE underscored token
 * (encode) so the argument positions behind the name never shift.
 * The parser is end-anchored and joins the name's words back
 * together — and the convention is now BIDIRECTIONAL by rule, not
 * by blanket rewrite:
 *
 *  - A name typed literally (spaced, or containing a literal
 *    underscore) resolves AS ITSELF first. The parser never
 *    rewrites a literal name.
 *  - Only when the literal form names no citizen does the parser
 *    try the alternate form (alternateForm): the underscored
 *    token with underscores read as the spaces they stand for —
 *    i.e. the escaping is honoured only for a token the
 *    completion itself could have produced.
 *
 * Pre-1.0.5 the parser applied replace('_',' ') unconditionally,
 * which corrupted any citizen name containing a literal underscore
 * (the completed path included, since encode is not reversible for
 * such names).
 */
public final class NameTokens {

    private NameTokens() {}

    /** The completion form of a display name: spaces become underscores, one token per name. */
    public static String encode(String name) {
        return name == null ? null : name.replace(' ', '_');
    }

    /**
     * The decoded alternate of a typed token — underscores read as
     * spaces — or null when the token carries no underscore (there
     * is no alternate) or decoding changes nothing. Callers try the
     * literal form FIRST and this form only as the fallback.
     */
    public static String alternateForm(String typed) {
        if (typed == null || typed.indexOf('_') < 0) return null;
        String decoded = typed.replace('_', ' ');
        return decoded.equals(typed) ? null : decoded;
    }

    /**
     * The word sequence of a name or a typed token, in EITHER form:
     * words split on spaces and underscores alike. A display name's
     * words are the same sequence in its raw and encoded forms; a
     * committed underscored token yields its full word sequence,
     * where a committed spaced word yields itself — which is what
     * lets continuation follow both typings with one rule.
     */
    public static List<String> words(String name) {
        List<String> out = new ArrayList<>();
        if (name == null) return out;
        for (String w : name.split("[ _]+")) if (!w.isBlank()) out.add(w);
        return out;
    }

    /**
     * The completion candidate for the word currently being typed,
     * given the name's words in one form and the words already
     * committed before it: the committed words must match the
     * name's leading words exactly (case-insensitive), and the
     * name's next word must start with the partial word being
     * typed. Returns that next word in full, or null when this
     * name cannot continue the input. This is what lets a player
     * who types a multi-word name NATURALLY (spaced) keep
     * completing word by word, instead of the completer assuming
     * the fixed positions of the underscored form (PD-04).
     */
    public static String continuation(List<String> nameWords, List<String> committedWords, String partial) {
        if (nameWords == null || committedWords == null || partial == null) return null;
        if (committedWords.size() >= nameWords.size()) return null;
        for (int i = 0; i < committedWords.size(); i++)
            if (!nameWords.get(i).equalsIgnoreCase(committedWords.get(i))) return null;
        String next = nameWords.get(committedWords.size());
        return next.toLowerCase(Locale.ROOT).startsWith(partial.toLowerCase(Locale.ROOT)) ? next : null;
    }
}
