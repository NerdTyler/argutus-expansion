package com.argutus.letters.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The /letter send option parser (§L4, §L14) — pure, so the text leg's
 * full compose surface is testable without a server. Before 1.0.2 the
 * text leg hard-coded the dispatch arguments (channel by tier, escort
 * 0, Tier 0 unsealable, terms always "") while the GUI composer let
 * the player choose every one of them; this parser is the text leg's
 * answer — every composer choice has a token:
 *
 *   0|1|2                      tier (an instrument token forces tier 2)
 *   DECLARATION|ULTIMATUM|TREATY|PEACE_OFFER|RANSOM|ALLIANCE_RATIFICATION
 *   final                      the FINAL ultimatum flag (§L10.2)
 *   via:<CHANNEL>              NPC_COURIER · PLAYER_CARRIER ·
 *                              CONTRACT_COURIER · DIPLOMATIC_POUCH
 *                              (carrier:<CHANNEL> accepted too)
 *   escort:<0..1>              escort strength (§L8.4)
 *   seal | noseal              the seal choice — Tier 0 MAY be sealed
 *                              (§L3); Tier 1+ is sealed regardless
 *   terms: / body:             switch which text the following words
 *                              feed — the Tier 2 terms, or the sender's
 *                              own words (the default sink, so the old
 *                              trailing-words form still reads as body)
 *
 * Unrecognised tokens are words, exactly as the old parser treated
 * them. Defaults match the composer's: NPC_COURIER, escort 0, no
 * explicit seal choice (null — the caller applies tier>=1 ⇒ sealed).
 */
public final class SendParse {
    private SendParse() {}

    public static final List<String> INSTRUMENTS = List.of("DECLARATION", "ULTIMATUM", "TREATY",
            "PEACE_OFFER", "RANSOM", "ALLIANCE_RATIFICATION");

    /** The parsed options. sealed is null when the sender expressed no choice. */
    public record Result(int tier, String instrument, boolean fin, LetterMath.Channel channel,
                         double escort, Boolean sealed, String terms, String body) {}

    public static Result parse(List<String> tokens) {
        int tier = 0;
        String instrument = "NONE";
        boolean fin = false;
        LetterMath.Channel channel = LetterMath.Channel.NPC_COURIER;
        double escort = 0;
        Boolean sealed = null;
        StringBuilder terms = new StringBuilder();
        StringBuilder body = new StringBuilder();
        StringBuilder sink = body;
        for (String raw : tokens) {
            String a = raw == null ? "" : raw;
            String up = a.toUpperCase(Locale.ROOT);
            if (a.equals("0") || a.equals("1") || a.equals("2")) { tier = Integer.parseInt(a); continue; }
            if (up.equals("FINAL")) { fin = true; continue; }
            if (INSTRUMENTS.contains(up)) { instrument = up; tier = 2; continue; }
            if (up.equals("SEAL")) { sealed = Boolean.TRUE; continue; }
            if (up.equals("NOSEAL") || up.equals("UNSEALED")) { sealed = Boolean.FALSE; continue; }
            if (up.equals("TERMS:")) { sink = terms; continue; }
            if (up.equals("BODY:")) { sink = body; continue; }
            if (up.startsWith("TERMS:") && a.length() > 6) {
                append(terms, a.substring(6)); sink = terms; continue;
            }
            if (up.startsWith("BODY:") && a.length() > 5) {
                append(body, a.substring(5)); sink = body; continue;
            }
            if (up.startsWith("VIA:") || up.startsWith("CARRIER:")) {
                LetterMath.Channel ch = channelOrNull(a.substring(a.indexOf(':') + 1));
                if (ch != null) { channel = ch; continue; }
            }
            if (up.startsWith("ESCORT:")) {
                double v = escortValue(a.substring(7));
                if (!Double.isNaN(v)) { escort = v; continue; }
                /* unparseable falls through as a word */
            }
            append(sink, a);
        }
        return new Result(tier, instrument, fin, channel, escort, sealed, terms.toString(), body.toString());
    }

    /** The draft-dispatch options (1.0.8, audit-fix NEW-3): the
     *  carrier / escort / seal subset of the send surface, for
     *  /letter dispatch — the text twin of the GUI draft panel's
     *  three choices. sealed is null when no choice was expressed
     *  (the caller applies tier>=1 ⇒ sealed, as at send). */
    public record DispatchOptions(LetterMath.Channel channel, double escort, Boolean sealed) {}

    /** Parse the dispatch tokens with the send parser's own readings
     *  (via:/carrier:, escort:, seal|noseal|unsealed) — one token law
     *  for both commands. Tokens outside the dispatch subset (tier
     *  numbers, instruments, stray words) carry no dispatch meaning
     *  and are passed over: the send parser treats what it does not
     *  recognise as text, and a dispatch has no text sink, so they
     *  are simply inert. Defaults are the draft panel's starting
     *  values: NPC_COURIER, escort 0, no explicit seal choice. */
    public static DispatchOptions dispatchOptions(List<String> tokens) {
        LetterMath.Channel channel = LetterMath.Channel.NPC_COURIER;
        double escort = 0;
        Boolean sealed = null;
        for (String raw : tokens) {
            String a = raw == null ? "" : raw;
            String up = a.toUpperCase(Locale.ROOT);
            if (up.equals("SEAL")) { sealed = Boolean.TRUE; continue; }
            if (up.equals("NOSEAL") || up.equals("UNSEALED")) { sealed = Boolean.FALSE; continue; }
            if (up.startsWith("VIA:") || up.startsWith("CARRIER:")) {
                LetterMath.Channel ch = channelOrNull(a.substring(a.indexOf(':') + 1));
                if (ch != null) channel = ch;
                continue;
            }
            if (up.startsWith("ESCORT:")) {
                double v = escortValue(a.substring(7));
                if (!Double.isNaN(v)) escort = v;
            }
        }
        return new DispatchOptions(channel, escort, sealed);
    }

    /** The dispatch subset's completion tokens, offered after the id
     *  (the parser is position-free, like send's). */
    public static List<String> dispatchCompletions() {
        return List.of("via:NPC_COURIER", "via:PLAYER_CARRIER", "via:CONTRACT_COURIER", "via:DIPLOMATIC_POUCH",
                "escort:0.25", "escort:0.5", "escort:0.75", "escort:1", "seal", "noseal");
    }

    /** One escort-strength reading (§L8.4): a bare number, clamped to
     *  0..1 — the single parse the escort: token above uses, and the
     *  one the composer's chat prompt reads its answer through
     *  (1.0.3), so the GUI leg accepts precisely the values the text
     *  leg does. NaN when the text is not a number. */
    public static double escortValue(String text) {
        if (text == null) return Double.NaN;
        try { return Math.max(0, Math.min(1, Double.parseDouble(text.trim()))); }
        catch (NumberFormatException e) { return Double.NaN; }
    }

    private static LetterMath.Channel channelOrNull(String name) {
        try { return LetterMath.Channel.valueOf(name.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static void append(StringBuilder sb, String word) {
        if (sb.length() > 0) sb.append(' ');
        sb.append(word);
    }

    /** Every token the parser accepts, offered by tab completion at ANY
     *  option position (the parser is position-free; the 1.0.1 completer
     *  offered tier/instrument only at exactly arg 3 and never `final`). */
    public static List<String> completions() {
        List<String> out = new ArrayList<>(List.of("0", "1", "2"));
        out.addAll(INSTRUMENTS);
        out.addAll(List.of("final", "seal", "noseal", "terms:", "body:",
                "via:NPC_COURIER", "via:PLAYER_CARRIER", "via:CONTRACT_COURIER", "via:DIPLOMATIC_POUCH",
                "escort:0.25", "escort:0.5", "escort:0.75", "escort:1"));
        return out;
    }
}
