package com.argutus.tournaments.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 1.0.5 pins (pre-deploy audit PD-04): the citizen-name token
 * convention completion and the text parser now share. The parser
 * resolves the literal form first and the underscored alternate
 * only as fallback — these tests pin the pure halves of that rule:
 * what the alternate IS, and how a name continues word by word for
 * a player typing it naturally.
 */
class NameTokensTest {

    @Test
    void encodeIsTheCompletionForm() {
        assertEquals("Aldric_the_Bold", NameTokens.encode("Aldric the Bold"));
        assertEquals("Bob", NameTokens.encode("Bob"));
        assertNull(NameTokens.encode(null));
    }

    @Test
    void alternateFormDecodesOnlyUnderscoredTokens() {
        assertEquals("Aldric the Bold", NameTokens.alternateForm("Aldric_the_Bold"));
        // No underscore: there is no alternate — the literal stands alone.
        assertNull(NameTokens.alternateForm("Aldric the Bold"));
        assertNull(NameTokens.alternateForm("Bob"));
        assertNull(NameTokens.alternateForm(null));
    }

    @Test
    void literalUnderscoreNameIsNotRewrittenByTheConvention() {
        // The PD-04 corruption: a citizen literally named with an
        // underscore. The convention's decode of their name is a
        // DIFFERENT string — which is exactly why the parser tries
        // the literal first and reaches alternateForm only when the
        // literal names nobody. encode() of a spaced name can never
        // produce this token, so it is never "the completion's own".
        assertEquals("Aldric the Bold", NameTokens.alternateForm("Aldric_the_Bold"));
        assertEquals("Aldric_the_Bold", NameTokens.encode("Aldric the Bold"));
    }

    @Test
    void continuationFollowsSpacedTypingWordByWord() {
        List<String> name = NameTokens.words("Aldric the Bold");
        assertEquals(List.of("Aldric", "the", "Bold"), name);
        // First word committed, second being typed.
        assertEquals("the", NameTokens.continuation(name, List.of("Aldric"), "th"));
        assertEquals("the", NameTokens.continuation(name, List.of("Aldric"), ""));
        // Case-insensitive on the committed words.
        assertEquals("Bold", NameTokens.continuation(name, List.of("aldric", "THE"), "bo"));
        // A committed word that is not this name's: no continuation.
        assertNull(NameTokens.continuation(name, List.of("Aldric", "the", "Bold"), "x"));
        assertNull(NameTokens.continuation(name, List.of("Someone"), ""));
        // The name is complete: nothing continues it.
        assertNull(NameTokens.continuation(name, List.of("Aldric", "the", "Bold"), ""));
    }

    @Test
    void continuationUnderTheEncodedFormEndsWithTheToken() {
        // The word sequence is one rule for both forms: a committed
        // underscored token yields the name's whole word sequence, so
        // once it is committed the name cannot continue — the next
        // position belongs to the tournament (PD-04).
        assertEquals(List.of("Aldric", "the", "Bold"), NameTokens.words("Aldric_the_Bold"));
        assertEquals(NameTokens.words("Aldric the Bold"), NameTokens.words("Aldric_the_Bold"));
        List<String> committed = NameTokens.words("Aldric_the_Bold");
        assertNull(NameTokens.continuation(NameTokens.words("Aldric the Bold"), committed, "T"));
    }
}
