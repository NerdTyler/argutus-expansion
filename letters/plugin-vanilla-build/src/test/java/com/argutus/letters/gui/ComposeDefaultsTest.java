package com.argutus.letters.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The composer's no-choice defaults (§L3, §L14) — the 1.0.3 mop-up of
 * re-audit V3 (residual). A fresh Compose must start exactly where a
 * bare /letter send starts: Tier 0, NPC_COURIER, escort 0, and
 * UNSEALED — the seal is forced only at Tier 1+, at dispatch, or
 * chosen outright. In 1.0.2 the composer initialised sealed=true, so
 * an untouched Tier 0 GUI dispatch went out sealed while its text
 * twin (SendParse: no seal token → no explicit choice) went out
 * unsealed.
 */
class ComposeDefaultsTest {

    @Test
    void freshComposeStartsUnsealed_V3() {
        LettersHub.Compose c = new LettersHub.Compose();
        assertFalse(c.sealed, "the Tier 0 no-choice default is unsealed on both legs (§L3)");
        assertEquals(0, c.tier);
        assertEquals(0.0, c.escort);
        assertEquals("NPC_COURIER", c.channel);
    }
}
