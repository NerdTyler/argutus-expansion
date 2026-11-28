package com.argutus.letters.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * THE TWO-CHANNEL INVARIANT (SPEC §L0, §L15): an instant declaration
 * is byte-identical in effect to a world without Letters installed.
 * The module's presence must be provably free to ignore — instant
 * diplomacy keeps its existing path, with no delay, no gate, no
 * letter requirement and no bonus, whether or not Letters is present.
 * Tyler's ruling verbatim: "for 3 keep both, with bonuses for using
 * the non-instant declaration."
 */
class InstantDiplomacyInvariantTest {

    @Test
    void instantProfileIsIdenticalWithAndWithoutLetters() {
        LetterRules.InstantProfile withLetters = LetterRules.instantDeclarationProfile(true);
        LetterRules.InstantProfile withoutLetters = LetterRules.instantDeclarationProfile(false);
        assertEquals(withoutLetters, withLetters); // record equality: byte-identical effect profile
    }

    @Test
    void instantPathHasNoDelayNoGateNoLetterNoBonus() {
        LetterRules.InstantProfile p = LetterRules.instantDeclarationProfile(true);
        assertEquals(0L, p.delayMillis());       // no delay added
        assertFalse(p.gated());                  // no gate added
        assertFalse(p.requiresLetter());         // no letter required
        assertEquals(LetterMath.BonusPackage.NONE, p.bonus()); // and no bonus either — honors are priced, not mandated
        assertEquals("declared without warning", p.annalsForm()); // the Annals record its form (§L7.6), nothing else
    }

    @Test
    void aPlayerWhoNeverWritesLosesNothing() {
        // The whole of the instant player's world, stated as assertions:
        // the profile above is complete — there is no other field through
        // which Letters could tax the instant path, and the letter path's
        // package (LetterMath) is reachable only via a DELIVERED Tier 2
        // letter record, never via the instant form.
        LetterMath.EligibilityInput instantForm = new LetterMath.EligibilityInput(
                0, "NONE", LetterMath.Channel.NPC_COURIER, LetterMath.SealState.NONE,
                false, true, true, true);
        assertEquals(LetterMath.BonusPackage.NONE,
                LetterMath.bonusEligibility(instantForm, 4.0, 0.5, 3));
    }
}
