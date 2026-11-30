package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SendParse (§L4, §L14): the text leg's full compose surface — the
 * 1.0.2 parity fix for the audit's V1–V4 (the GUI composer chose
 * channel, escort, seal and terms while text send hard-coded them)
 * and V17 (completion must offer every token the parser accepts, at
 * every position — `final` above all).
 */
class SendParseTest {

    @Test
    void defaultsMatchTheComposer() {
        SendParse.Result r = SendParse.parse(List.of("hello", "there"));
        assertEquals(0, r.tier());
        assertEquals("NONE", r.instrument());
        assertEquals(LetterMath.Channel.NPC_COURIER, r.channel()); // the composer's default — no surprise CONTRACT fee
        assertEquals(0.0, r.escort());
        assertNull(r.sealed()); // no explicit choice: Tier 1+ forces the seal, Tier 0 does not
        assertEquals("", r.terms());
        assertEquals("hello there", r.body());
    }

    @Test
    void everyChannelIsChoosableByText_V1() {
        assertEquals(LetterMath.Channel.PLAYER_CARRIER, SendParse.parse(List.of("via:PLAYER_CARRIER")).channel());
        assertEquals(LetterMath.Channel.CONTRACT_COURIER, SendParse.parse(List.of("via:CONTRACT_COURIER")).channel());
        assertEquals(LetterMath.Channel.DIPLOMATIC_POUCH, SendParse.parse(List.of("via:DIPLOMATIC_POUCH")).channel());
        assertEquals(LetterMath.Channel.NPC_COURIER, SendParse.parse(List.of("carrier:npc_courier")).channel());
        // An unknown channel name is a word, not a silent default.
        SendParse.Result bad = SendParse.parse(List.of("via:PIGEON"));
        assertEquals(LetterMath.Channel.NPC_COURIER, bad.channel());
        assertEquals("via:PIGEON", bad.body());
    }

    @Test
    void escortIsChoosableAndClamped_V2() {
        assertEquals(0.5, SendParse.parse(List.of("escort:0.5")).escort());
        assertEquals(1.0, SendParse.parse(List.of("escort:2")).escort());
        assertEquals(0.0, SendParse.parse(List.of("escort:-1")).escort());
        assertEquals("escort:strong", SendParse.parse(List.of("escort:strong")).body());
    }

    @Test
    void escortValueReadsTheComposerPromptAnswer_1_0_3() {
        // The GUI composer's chat prompt (re-audit NEW-1) reads its answer
        // through this one helper, so both legs accept the same values.
        assertEquals(0.1, SendParse.escortValue("0.1"));
        assertEquals(0.9, SendParse.escortValue("0.9"));
        assertEquals(0.35, SendParse.escortValue(" 0.35 "));
        assertEquals(1.0, SendParse.escortValue("2"));   // clamped, as the token clamps
        assertEquals(0.0, SendParse.escortValue("-1"));  // clamped, as the token clamps
        assertTrue(Double.isNaN(SendParse.escortValue("strong")));
        assertTrue(Double.isNaN(SendParse.escortValue("")));
        // The token path reads through the same helper — one clamp home.
        assertEquals(0.35, SendParse.parse(List.of("escort:0.35")).escort());
    }

    @Test
    void tierZeroCanBeSealedByText_V3() {
        assertEquals(Boolean.TRUE, SendParse.parse(List.of("seal")).sealed());
        assertEquals(Boolean.FALSE, SendParse.parse(List.of("noseal")).sealed());
        assertEquals(Boolean.FALSE, SendParse.parse(List.of("unsealed")).sealed());
    }

    @Test
    void termsAreNotEmptyByConstruction_V4() {
        SendParse.Result r = SendParse.parse(List.of(
                "2", "TREATY", "terms:", "the", "river", "border", "body:", "sign", "it"));
        assertEquals(2, r.tier());
        assertEquals("TREATY", r.instrument());
        assertEquals("the river border", r.terms());
        assertEquals("sign it", r.body());
        // One-word marker forms, and words before any marker are body (the old trailing form).
        SendParse.Result r2 = SendParse.parse(List.of("terms:peace", "in", "our", "time"));
        assertEquals("peace in our time", r2.terms());
        assertEquals("", r2.body());
    }

    @Test
    void finalIsAcceptedAtAnyPosition_V17() {
        assertTrue(SendParse.parse(List.of("final", "2", "ULTIMATUM", "obey")).fin());
        assertTrue(SendParse.parse(List.of("2", "ULTIMATUM", "obey", "final")).fin());
        assertTrue(SendParse.parse(List.of("2", "final", "ULTIMATUM")).fin());
    }

    @Test
    void instrumentForcesTier2AndTierDigitsStillParse() {
        assertEquals(2, SendParse.parse(List.of("RANSOM")).tier());
        assertEquals("RANSOM", SendParse.parse(List.of("RANSOM")).instrument());
        assertEquals(1, SendParse.parse(List.of("1", "official", "word")).tier());
        assertEquals("official word", SendParse.parse(List.of("1", "official", "word")).body());
    }

    @Test
    void completionOffersEveryTokenTheParserAccepts_V17() {
        List<String> offered = SendParse.completions();
        assertTrue(offered.contains("final"), "the completer must offer `final`");
        for (String token : offered) {
            SendParse.Result r = SendParse.parse(List.of(token));
            assertEquals("", r.body(), "offered token leaked into the body: " + token);
            assertEquals("", r.terms(), "offered token leaked into the terms: " + token);
        }
    }

    // ------------------------------------------------------------ draft dispatch options (1.0.8, audit-fix NEW-3)

    @Test
    void dispatchDefaultsAreTheDraftPanelsStartingValues() {
        SendParse.DispatchOptions o = SendParse.dispatchOptions(List.of());
        assertEquals(LetterMath.Channel.NPC_COURIER, o.channel());
        assertEquals(0.0, o.escort());
        assertNull(o.sealed()); // no explicit choice: Tier 1+ forces the seal, Tier 0 does not
    }

    @Test
    void dispatchOptionsReadTheSendTokenLaw() {
        SendParse.DispatchOptions o = SendParse.dispatchOptions(
                List.of("via:CONTRACT_COURIER", "escort:0.5", "seal"));
        assertEquals(LetterMath.Channel.CONTRACT_COURIER, o.channel());
        assertEquals(0.5, o.escort());
        assertEquals(Boolean.TRUE, o.sealed());
        // The carrier: alias and the noseal spelling read identically to send.
        SendParse.DispatchOptions o2 = SendParse.dispatchOptions(List.of("carrier:player_carrier", "noseal"));
        assertEquals(LetterMath.Channel.PLAYER_CARRIER, o2.channel());
        assertEquals(Boolean.FALSE, o2.sealed());
        // Escort clamps through the one escortValue reading, as at send.
        assertEquals(1.0, SendParse.dispatchOptions(List.of("escort:7")).escort());
    }

    @Test
    void dispatchIgnoresTokensOutsideItsSubset() {
        // Tier digits, instruments and stray words carry no dispatch
        // meaning; an unknown channel name leaves the default standing.
        SendParse.DispatchOptions o = SendParse.dispatchOptions(
                List.of("2", "TREATY", "via:PIGEON", "some", "words"));
        assertEquals(LetterMath.Channel.NPC_COURIER, o.channel());
        assertEquals(0.0, o.escort());
        assertNull(o.sealed());
    }

    @Test
    void dispatchCompletionsParseUnderDispatchLaw() {
        for (String token : SendParse.dispatchCompletions()) {
            SendParse.DispatchOptions o = SendParse.dispatchOptions(List.of(token));
            if (token.equals("via:NPC_COURIER")) {
                // The default channel, named explicitly — parses to it.
                assertEquals(LetterMath.Channel.NPC_COURIER, o.channel());
                continue;
            }
            boolean moved = o.channel() != LetterMath.Channel.NPC_COURIER || o.escort() != 0.0 || o.sealed() != null;
            assertTrue(moved, "offered dispatch token had no effect: " + token);
        }
    }
}
