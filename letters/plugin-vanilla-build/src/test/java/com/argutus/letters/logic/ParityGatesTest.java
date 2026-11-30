package com.argutus.letters.logic;

import com.argutus.letters.model.LetterRec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The §L14 parity gates (1.0.2) — the predicates LettersManager wraps
 * for BOTH legs. Before this pass the countersign/decline gates lived
 * only in LettersCommand; a GUI leg calling the manager directly
 * would have silently dropped them (audit V14/V15 flag). These tests
 * pin the gates at their one home so neither leg can lose them.
 */
class ParityGatesTest {

    private static final String ALICE = UUID.randomUUID().toString(); // the recipient, personally
    private static final String BOB = UUID.randomUUID().toString();   // the sender, personally
    private static final String CAROL = UUID.randomUUID().toString(); // an unrelated player
    private static final UUID RECIPIENT_FACTION = UUID.randomUUID();
    private static final UUID SENDER_FACTION = UUID.randomUUID();

    private static LetterRec personalLetter() {
        LetterRec r = new LetterRec();
        r.senderKey = BOB;
        r.recipientKey = ALICE;
        r.state = "DELIVERED";
        return r;
    }

    private static LetterRec factionLetter() {
        LetterRec r = new LetterRec();
        r.senderKey = "faction:" + SENDER_FACTION;
        r.senderFaction = SENDER_FACTION;
        r.recipientKey = "faction:" + RECIPIENT_FACTION;
        r.recipientFaction = RECIPIENT_FACTION;
        r.state = "DELIVERED";
        return r;
    }

    // ------------------------------------------------------------ party predicates

    @Test
    void recipientPartyIsTheAddresseeOrTheirOfficers() {
        LetterRec personal = personalLetter();
        assertTrue(LetterRules.recipientParty(ALICE, -1, personal));
        assertFalse(LetterRules.recipientParty(BOB, -1, personal));
        LetterRec faction = factionLetter();
        assertTrue(LetterRules.recipientParty(CAROL, 2, faction));   // officer reads the faction's mail
        assertFalse(LetterRules.recipientParty(CAROL, 1, faction));  // a rank-and-file member does not
        assertFalse(LetterRules.recipientParty(CAROL, -1, faction));
    }

    @Test
    void senderPartyIsTheSenderOrTheirMembers() {
        LetterRec personal = personalLetter();
        assertTrue(LetterRules.senderParty(BOB, -1, personal));
        assertFalse(LetterRules.senderParty(ALICE, -1, personal));
        LetterRec faction = factionLetter();
        assertTrue(LetterRules.senderParty(CAROL, 1, faction));
        assertFalse(LetterRules.senderParty(CAROL, 0, faction));
    }

    @Test
    void partyToIsTheUnionBothListLegsShare() {
        LetterRec faction = factionLetter();
        assertTrue(LetterRules.partyTo(CAROL, 2, -1, faction));  // recipient officer
        assertTrue(LetterRules.partyTo(CAROL, -1, 1, faction));  // sender member
        assertFalse(LetterRules.partyTo(CAROL, 1, 0, faction));  // neither side's threshold
        assertFalse(LetterRules.partyTo(CAROL, -1, -1, faction));
    }

    // ------------------------------------------------------------ §L10.1 countersign / decline gate

    @Test
    void countersignGateIsTheRecipientsSeal() {
        LetterRec personal = personalLetter();
        assertTrue(LetterRules.countersignGate(ALICE, -1, -1, personal));  // the recipient answers
        assertFalse(LetterRules.countersignGate(BOB, -1, -1, personal));   // the sender never answers their own instrument
        assertFalse(LetterRules.countersignGate(CAROL, -1, -1, personal)); // a stranger has no seal here
        LetterRec faction = factionLetter();
        assertTrue(LetterRules.countersignGate(CAROL, 2, -1, faction));    // recipient-faction officer
        assertFalse(LetterRules.countersignGate(CAROL, 1, -1, faction));   // recipient-faction member is not enough
    }

    // ------------------------------------------------------------ §L10.1 sender-side exclusion (1.0.8, audit-fix NEW-1)

    @Test
    void countersignGateRefusesTheSendingFactionItself() {
        LetterRec faction = factionLetter();
        // A rank-and-file member of the SENDING faction: partyTo used
        // to admit them — the sender key "faction:<uuid>" never equals
        // a player key, so the old !viewerKey.equals(senderKey)
        // exclusion could never fire. This is the combination the
        // shipped 1.0.7 predicate got wrong.
        assertFalse(LetterRules.countersignGate(CAROL, -1, 1, faction));
        // The sending faction's LEADER gets no answer either — the
        // countersign is the recipient's seal, full stop.
        assertFalse(LetterRules.countersignGate(CAROL, -1, 3, faction));
        // Even a player holding office on BOTH sides answers as the
        // sender's member, never as the recipient's officer.
        assertFalse(LetterRules.countersignGate(CAROL, 2, 1, faction));
        // The recipient side, with no sender tie, still answers.
        assertTrue(LetterRules.countersignGate(CAROL, 2, -1, faction));
        assertTrue(LetterRules.countersignGate(CAROL, 3, -1, faction));
    }

    // ------------------------------------------------------------ §L9.2 contents gate (1.0.8, audit-fix NEW-2)

    @Test
    void contentsOpenForTheRecipientOnlyOnDelivery() {
        LetterRec faction = factionLetter();
        faction.state = "DRAFT";
        assertFalse(LetterRules.contentReadable(CAROL, 2, -1, faction)); // recipient officer, still a draft
        faction.state = "IN_TRANSIT";
        assertFalse(LetterRules.contentReadable(CAROL, 2, -1, faction)); // on the road: no copy yet
        faction.state = "INTERCEPTED_READ";
        assertFalse(LetterRules.contentReadable(CAROL, 2, -1, faction)); // read on the road — by someone else
        faction.state = "DELIVERED";
        assertTrue(LetterRules.contentReadable(CAROL, 2, -1, faction));  // arrived: contents open
        // The sender side reads its own words at every state.
        faction.state = "DRAFT";
        assertTrue(LetterRules.contentReadable(CAROL, -1, 1, faction));
        faction.state = "IN_TRANSIT";
        assertTrue(LetterRules.contentReadable(CAROL, -1, 1, faction));
        // A stranger reads nothing at any state.
        faction.state = "DELIVERED";
        assertFalse(LetterRules.contentReadable(CAROL, -1, -1, faction));
        // Personal mail walks the same road.
        LetterRec personal = personalLetter();
        personal.state = "IN_TRANSIT";
        assertFalse(LetterRules.contentReadable(ALICE, -1, -1, personal));
        assertTrue(LetterRules.contentReadable(BOB, -1, -1, personal)); // the author, any state
        personal.state = "DELIVERED";
        assertTrue(LetterRules.contentReadable(ALICE, -1, -1, personal));
    }

    // ------------------------------------------------------------ §L3 archive membership (1.0.8, audit-fix NEW-2)

    @Test
    void archiveHoldsFinishedTier1RecordsOnly() {
        LetterRec faction = factionLetter();
        faction.tier = 1;
        faction.state = "DRAFT";
        assertFalse(LetterRules.archiveRecord(faction));       // a draft is the outbox's, not the archive's
        faction.state = "IN_TRANSIT";
        assertFalse(LetterRules.archiveRecord(faction));       // on the road: not finished
        faction.state = "INTERCEPTED_READ";
        assertFalse(LetterRules.archiveRecord(faction));       // the fog's case: never an archive row in flight
        faction.state = "DELIVERED";
        assertTrue(LetterRules.archiveRecord(faction));        // delivered: a finished record
        faction.state = "EXPIRED";
        assertTrue(LetterRules.archiveRecord(faction));        // lapsed in transit: finished, findable by its parties
        faction.state = "SEIZED";
        assertTrue(LetterRules.archiveRecord(faction));
        // The flag alone admits: a record the daily cycle archived is in.
        faction.state = "IN_TRANSIT";
        faction.archived = true;
        assertTrue(LetterRules.archiveRecord(faction));
        // Tier 0 never archives here — the archive is Tier 1+ (§L3).
        faction.tier = 0;
        faction.state = "DELIVERED";
        faction.archived = true;
        assertFalse(LetterRules.archiveRecord(faction));
    }

    // ------------------------------------------------------------ §L8.4 decoy gate

    @Test
    void decoyGateRidesWithYourOwnDispatch() {
        LetterRec personal = personalLetter();
        personal.state = "IN_TRANSIT";
        assertTrue(LetterRules.decoyGate(BOB, -1, personal));
        assertFalse(LetterRules.decoyGate(ALICE, -1, personal)); // the recipient may not decoy the sender's road
        LetterRec faction = factionLetter();
        faction.state = "IN_TRANSIT";
        assertTrue(LetterRules.decoyGate(CAROL, 1, faction));
        assertFalse(LetterRules.decoyGate(CAROL, -1, faction)); // a recipient-side officer is not the sender
    }

    // ------------------------------------------------------------ §L3 compose gates (V5)

    @Test
    void composeRefusalSpeaksForBothLegs() {
        // Factionless: Tier 0 free mail is fine; Tier 1+ is a faction's act.
        assertEquals("", LetterRules.composeRefusal(false, 0, false, "NONE"));
        assertFalse(LetterRules.composeRefusal(false, 1, true, "NONE").isEmpty());
        assertFalse(LetterRules.composeRefusal(false, 2, true, "TREATY").isEmpty());
        // Instruments of state are addressed to factions — RANSOM excepted.
        assertFalse(LetterRules.composeRefusal(true, 2, false, "DECLARATION").isEmpty());
        assertEquals("", LetterRules.composeRefusal(true, 2, false, "RANSOM"));
        assertEquals("", LetterRules.composeRefusal(true, 2, true, "TREATY"));
        assertEquals("", LetterRules.composeRefusal(true, 1, false, "NONE"));
    }

    // ------------------------------------------------------------ §L11 dispatch gate (1.0.6, GUI-flow L3)

    @Test
    void tier2FactionDraftDispatchesByLeaderAlone() {
        LetterRec faction = factionLetter();
        faction.tier = 2;
        faction.state = "DRAFT";
        // A member (rank 1) and an officer (rank 2) of the sender
        // faction are sender-party — but the leader gate applies, so
        // only the leader (rank 3) dispatches the instrument.
        assertFalse(LetterRules.dispatchAllowed(CAROL, 1, true, faction));
        assertFalse(LetterRules.dispatchAllowed(CAROL, 2, true, faction));
        assertTrue(LetterRules.dispatchAllowed(CAROL, 3, true, faction));
        // A non-party is refused regardless of the gate.
        assertFalse(LetterRules.dispatchAllowed(ALICE, -1, true, faction));
        // Where the gate cannot apply (no live Factions hook), the
        // sender-party rule is the whole gate, exactly as before.
        assertTrue(LetterRules.dispatchAllowed(CAROL, 1, false, faction));
    }

    @Test
    void leaderGateDoesNotReachLowerTiersOrPersonalDrafts() {
        LetterRec faction = factionLetter();
        faction.state = "DRAFT";
        faction.tier = 1;
        assertTrue(LetterRules.dispatchAllowed(CAROL, 1, true, faction)); // Tier 1: any sender-party member
        faction.tier = 0;
        assertTrue(LetterRules.dispatchAllowed(CAROL, 1, true, faction));
        LetterRec personal = personalLetter();
        personal.state = "DRAFT";
        personal.tier = 2; // a personal Tier 2 record: the sender alone dispatches
        assertTrue(LetterRules.dispatchAllowed(BOB, -1, true, personal));
        assertFalse(LetterRules.dispatchAllowed(CAROL, -1, true, personal));
    }

    // ------------------------------------------------------------ §L4 book adoption (1.0.6, GUI-flow L2)

    @Test
    void bookTextAdoptedOnlyIntoABlankPage() {
        assertTrue(LetterRules.bookTextAdopted("", "the book's words"));
        assertTrue(LetterRules.bookTextAdopted(null, "the book's words"));
        // A written page wins: the book is NOT adopted, hence never consumed.
        assertFalse(LetterRules.bookTextAdopted("my own words", "the book's words"));
        // An empty book adopts nothing and is never consumed either.
        assertFalse(LetterRules.bookTextAdopted("", ""));
        assertFalse(LetterRules.bookTextAdopted("", null));
        assertFalse(LetterRules.bookTextAdopted(null, null));
    }
}
