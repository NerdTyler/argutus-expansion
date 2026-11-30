package com.argutus.artifacts.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
/**
 * The INTERFACE LAW's shared decisions (1.0.2 parity pass, audit
 * V1/V3/V4/V5/V6/V7): the party/scope/filter rules both legs —
 * ArtifactHub and /artifact text — now read from ParityRules.
 * Each test pins a divergence the audit found in the wild.
 */
class ParityRulesTest {

    // ---- V1: gift acceptance belongs to the recorded recipient ----

    @Test void giftAcceptsOnlyForTheRecordedRecipient() {
        String rec = ParityRules.giftRecord("giver-1", "recipient-1");
        assertTrue(ParityRules.canAcceptGift(rec, "recipient-1"));
        assertFalse(ParityRules.canAcceptGift(rec, "giver-1"), "the giver must not self-accept");
        assertFalse(ParityRules.canAcceptGift(rec, "stranger-9"), "no third party may take a gift");
        assertFalse(ParityRules.canAcceptGift(rec, ""));
        assertFalse(ParityRules.canAcceptGift(null, "recipient-1"));
    }

    @Test void giftRecordRoundTripsBothParties() {
        String rec = ParityRules.giftRecord("giver-1", "recipient-1");
        assertEquals("giver-1", ParityRules.giftGiverOf(rec));
        assertEquals("recipient-1", ParityRules.giftRecipientOf(rec));
        // A record with no recipient half (the pre-1.0.2 shape) names
        // nobody as recipient — acceptance must fail closed.
        assertEquals("", ParityRules.giftRecipientOf("giver-1"));
        assertFalse(ParityRules.canAcceptGift("giver-1", "giver-1"));
        assertFalse(ParityRules.canAcceptGift("giver-1", "anyone"));
    }

    // ---- V3: ransom decline carries the same party gate as accept ----

    @Test void ransomPartyIsPayerPayeeOrRightfulSide() {
        assertTrue(ParityRules.isRansomParty("payer", "payer", "payee", false));
        assertTrue(ParityRules.isRansomParty("payee", "payer", "payee", false));
        assertTrue(ParityRules.isRansomParty("officer", "payer", "payee", true), "the rightful side is a party");
        assertFalse(ParityRules.isRansomParty("stranger", "payer", "payee", false),
                "a stranger who learns the (sequential) offer id is NOT a party");
        assertFalse(ParityRules.isRansomParty("", "payer", "payee", true));
        assertFalse(ParityRules.isRansomParty(null, "payer", "payee", true));
    }

    // ---- N1 (1.0.3 re-audit): ransom OPEN is gated to holder / rightful side ----

    @Test void ransomOpenBelongsToHolderOrRightfulSide() {
        assertTrue(ParityRules.canOpenRansom("holder-1", "holder-1", false), "the custodian may open");
        assertTrue(ParityRules.canOpenRansom("owner-1", "holder-1", true), "the rightful side may open");
        assertTrue(ParityRules.canOpenRansom("holder-1", "holder-1", true), "a holder who is also rightful may open");
        assertFalse(ParityRules.canOpenRansom("stranger-9", "holder-1", false),
                "an uninvolved third party may NOT open an offer on any artifact (the text-leg hole)");
        assertFalse(ParityRules.canOpenRansom("", "holder-1", true));
        assertFalse(ParityRules.canOpenRansom(null, "holder-1", true));
    }

    // ---- N1 closure (1.0.4): the manager's composition — blank owner kills the rightful term ----
    // isRightfulSide returns TRUE for any caller on an unbound artifact (the A1.2
    // custody rule), so these calls pass rightfulSide=true exactly as the manager
    // computed it in 1.0.3; the 4-arg gate is the composition openRansom now runs.

    @Test void unboundArtifactRansomOpensForCustodianOnly() {
        assertFalse(ParityRules.canOpenRansom("stranger-9", "holder-1", true, ""),
                "an unbound artifact has no rightful side — a stranger may NOT open its ransom");
        assertFalse(ParityRules.canOpenRansom("stranger-9", "holder-1", true, null),
                "a null owner key is blank — same refusal");
        assertTrue(ParityRules.canOpenRansom("holder-1", "holder-1", true, ""),
                "the custodian of an unbound artifact may still open");
        assertFalse(ParityRules.ransomRightful(true, ""), "no owner, no rightful term");
        assertTrue(ParityRules.ransomRightful(true, "owner-1"), "a bound owner keeps the term");
        assertFalse(ParityRules.ransomRightful(false, "owner-1"));
    }

    @Test void boundArtifactRansomGateUnchangedByTheOwnerGuard() {
        assertTrue(ParityRules.canOpenRansom("owner-1", "holder-1", true, "owner-1"),
                "the bound rightful side may open");
        assertTrue(ParityRules.canOpenRansom("holder-1", "holder-1", false, "owner-1"),
                "the custodian of a bound artifact may open");
        assertFalse(ParityRules.canOpenRansom("stranger-9", "holder-1", false, "owner-1"),
                "a stranger to a bound artifact is still refused");
    }

    // ---- N1 follow-on (1.0.5): the accept/decline PARTY test runs the same guard ----
    // 1.0.4 guarded the ransom OPEN and reported isRansomParty as observed-but-
    // untouched; it composed its rightful term from the same unguarded A1.2 read.
    // These calls pass rightfulSide=true (what isRightfulSide hands ANY caller on
    // an unbound artifact) through the 5-arg composition the manager now runs.

    @Test void unboundArtifactRansomPartyIsOpenerAndCustodianOnly() {
        // An owner-direction offer on an unbound artifact (the pre-1.0.4 shape,
        // or any offer whose record names an opener and a custodian):
        // payer = the recorded opener, payee = the custodian.
        assertFalse(ParityRules.isRansomParty("stranger-9", "opener-7", "holder-1", true, ""),
                "an unbound artifact has no rightful side — a stranger is NOT a party and can neither accept nor decline");
        assertFalse(ParityRules.isRansomParty("stranger-9", "opener-7", "holder-1", true, null),
                "a null owner key is blank — same refusal");
        assertTrue(ParityRules.isRansomParty("opener-7", "opener-7", "holder-1", true, ""),
                "the recorded opener is a party");
        assertTrue(ParityRules.isRansomParty("holder-1", "opener-7", "holder-1", true, ""),
                "the custodian is a party");
        // The holder-direction shape 1.0.4+ actually records for an unbound
        // artifact: the custodian opens as HOLDER and is both payer and payee.
        assertTrue(ParityRules.isRansomParty("holder-1", "holder-1", "holder-1", true, ""),
                "the custodian who opened as HOLDER is a party");
        assertFalse(ParityRules.isRansomParty("stranger-9", "holder-1", "holder-1", true, ""),
                "and nobody else is");
    }

    @Test void boundArtifactRansomPartyUnchangedByTheOwnerGuard() {
        assertTrue(ParityRules.isRansomParty("officer", "payer", "payee", true, "owner-1"),
                "the bound rightful side is a party, as in 1.0.4");
        assertTrue(ParityRules.isRansomParty("payer", "payer", "payee", false, "owner-1"));
        assertTrue(ParityRules.isRansomParty("payee", "payer", "payee", false, "owner-1"));
        assertFalse(ParityRules.isRansomParty("stranger", "payer", "payee", false, "owner-1"),
                "a stranger to a bound artifact is still not a party");
        assertFalse(ParityRules.isRansomParty("", "payer", "payee", true, "owner-1"));
        assertFalse(ParityRules.isRansomParty(null, "payer", "payee", true, "owner-1"));
    }

    @Test void ransomOpenDirectionIsTheCallersActualRole() {
        assertTrue(ParityRules.opensAsHolder(true, false, true), "holder direction, as asked");
        assertTrue(ParityRules.opensAsHolder(true, false, false),
                "a custodian who is not the rightful side can only open as HOLDER — never stamped OWNER");
        assertTrue(ParityRules.opensAsHolder(true, true, true));
        assertFalse(ParityRules.opensAsHolder(true, true, false),
                "a custodian who IS the rightful side may choose the owner direction");
        assertFalse(ParityRules.opensAsHolder(false, true, true),
                "a non-custodian never opens as HOLDER, whatever they ask for");
        assertFalse(ParityRules.opensAsHolder(false, true, false));
        assertFalse(ParityRules.opensAsHolder(false, false, true));
    }

    // ---- L2 (1.0.8 GUI-flow fix): the opener may never accept their own ransom ----
    // acceptRansom gated only on party status, and the record stamped only the
    // DIRECTION (openedBy) — the opener's identity was read nowhere, so a holder
    // could open at a self-named price and accept it in the same breath (charging
    // the owner's balance), or an owner open at 1 coin and accept (taking the
    // item). The manager now composes ransomOpenerKey + ransomSelfAccept.

    @Test void ransomOpenerIsTheStampOrDerivedFromTheDirection() {
        // The 1.0.8 stamp wins whenever present.
        assertEquals("opener-7", ParityRules.ransomOpenerKey("opener-7", "HOLDER", "payer-1", "payee-2"));
        assertEquals("opener-7", ParityRules.ransomOpenerKey("opener-7", "OWNER", "payer-1", "payee-2"));
        // Pre-1.0.8 offers (no stamp): openedBy is finally read — a HOLDER
        // open was made by the payee, an OWNER open by the payer (the keys
        // openRansom assigns to the caller in each direction).
        assertEquals("payee-2", ParityRules.ransomOpenerKey("", "HOLDER", "payer-1", "payee-2"),
                "a holder-direction open was made by the payee");
        assertEquals("payer-1", ParityRules.ransomOpenerKey("", "OWNER", "payer-1", "payee-2"),
                "an owner-direction open was made by the payer");
        assertEquals("payee-2", ParityRules.ransomOpenerKey(null, "HOLDER", "payer-1", "payee-2"));
        // An unidentifiable opener names nobody — the gate must not guess.
        assertEquals("", ParityRules.ransomOpenerKey("", "", "payer-1", "payee-2"));
        assertEquals("", ParityRules.ransomOpenerKey("", "SIDEWAYS", "payer-1", "payee-2"));
        assertEquals("", ParityRules.ransomOpenerKey(null, null, null, null));
    }

    @Test void ransomSelfAcceptIsTheOpenersOwnKeyOnly() {
        // The two exploit shapes, in both directions:
        assertTrue(ParityRules.ransomSelfAccept("holder-1",
                ParityRules.ransomOpenerKey("", "HOLDER", "owner-9", "holder-1")),
                "the holder who opened may not accept — that charged the owner's balance at a self-named price");
        assertTrue(ParityRules.ransomSelfAccept("owner-9",
                ParityRules.ransomOpenerKey("", "OWNER", "owner-9", "holder-1")),
                "the owner who opened at 1 coin may not accept — that took the item unilaterally");
        // The counterparty accepting is the whole design — never blocked:
        assertFalse(ParityRules.ransomSelfAccept("owner-9",
                ParityRules.ransomOpenerKey("", "HOLDER", "owner-9", "holder-1")),
                "the owner answering a holder's offer is the legitimate accept");
        assertFalse(ParityRules.ransomSelfAccept("holder-1",
                ParityRules.ransomOpenerKey("", "OWNER", "owner-9", "holder-1")),
                "the holder answering an owner's offer is the legitimate accept");
        assertFalse(ParityRules.ransomSelfAccept("officer-3",
                ParityRules.ransomOpenerKey("opener-7", "OWNER", "faction-1", "holder-1")),
                "a different party (a faction officer on a faction-keyed offer) is not the opener");
        // The positive-identification predicate alone fires only on a
        // proven self-accept — the GATE the manager enforces is the
        // composed one below (1.0.9), which also refuses the blank.
        assertFalse(ParityRules.ransomSelfAccept("holder-1", ""), "the predicate alone proves no self-accept on a blank opener");
        assertFalse(ParityRules.ransomSelfAccept("holder-1", null));
        assertFalse(ParityRules.ransomSelfAccept("", "holder-1"));
        assertFalse(ParityRules.ransomSelfAccept(null, "holder-1"));
    }

    // ---- N2 (1.0.9 GUI-flow re-audit): the accept gate FAILS CLOSED ----
    // 1.0.8's gate fired only on a positively identified self-accept, so an
    // offer carrying NEITHER openerKey NOR openedBy (opened before openedBy
    // existed at all) derived a blank opener and stayed self-acceptable by
    // either party. The composed gate the manager enforces refuses every
    // accept on such an offer — the fail-closed reading: an offer whose
    // opener cannot be positively identified is unanswerable (declinable,
    // never acceptable). Presuming the opener is "the party who profits"
    // cannot work: the payee profits the price, the payer profits the
    // item, and the two exploit shapes run through opposite parties.

    @Test void ransomAcceptGateFailsClosedOnAnUnidentifiableOpener() {
        // A legacy offer with BOTH fields absent: the derivation names
        // nobody, exactly as a pre-stamp record loads.
        String legacyOpener = ParityRules.ransomOpenerKey("", "", "owner-9", "holder-1");
        assertEquals("", legacyOpener, "both fields absent — the opener is unidentifiable");
        // NEITHER party may accept it: either could be its opener.
        assertTrue(ParityRules.ransomAcceptRefused("owner-9", legacyOpener),
                "the payer cannot accept an offer he may have opened at 1 coin");
        assertTrue(ParityRules.ransomAcceptRefused("holder-1", legacyOpener),
                "the payee cannot accept an offer she may have opened at a self-named price");
        assertTrue(ParityRules.ransomAcceptRefused("officer-3", legacyOpener),
                "no third party answers an unanswerable offer either");
        assertTrue(ParityRules.ransomAcceptRefused("owner-9",
                ParityRules.ransomOpenerKey(null, null, "owner-9", "holder-1")),
                "null fields derive nobody and refuse the same way");
        // An unidentifiable ACCEPTER is refused too — the gate never
        // waves an accept through on a blank on either side.
        assertTrue(ParityRules.ransomAcceptRefused("", "holder-1"));
        assertTrue(ParityRules.ransomAcceptRefused(null, "holder-1"));
    }

    @Test void ransomAcceptGateStillAnswersIdentifiedOffers() {
        // The positively identified self-accept stays refused:
        assertTrue(ParityRules.ransomAcceptRefused("holder-1",
                ParityRules.ransomOpenerKey("", "HOLDER", "owner-9", "holder-1")));
        assertTrue(ParityRules.ransomAcceptRefused("owner-9",
                ParityRules.ransomOpenerKey("owner-9", "OWNER", "owner-9", "holder-1")));
        // And the counterparty's accept — the design's whole point —
        // still goes through under the composed gate:
        assertFalse(ParityRules.ransomAcceptRefused("owner-9",
                ParityRules.ransomOpenerKey("", "HOLDER", "owner-9", "holder-1")),
                "the owner answering a holder's identified offer is the legitimate accept");
        assertFalse(ParityRules.ransomAcceptRefused("holder-1",
                ParityRules.ransomOpenerKey("", "OWNER", "owner-9", "holder-1")),
                "the holder answering an owner's identified offer is the legitimate accept");
        assertFalse(ParityRules.ransomAcceptRefused("officer-3",
                ParityRules.ransomOpenerKey("opener-7", "OWNER", "faction-1", "holder-1")),
                "a different party on a faction-keyed offer is not the opener");
    }

    // ---- N1 (1.0.9 GUI-flow re-audit): the text rite's repeat-to-confirm ----
    // The GUI leg got price + confirm page in 1.0.8 (L1), but /artifact rite
    // called startRite directly and quoted no price anywhere. The text twin
    // is repeat-to-confirm: the first call quotes ritePriceLine and arms;
    // only the identical repeat (same artifact, same cathedral) inside the
    // window begins the rite. The decision is this pure rule.

    @Test void riteRepeatConfirmsOnlyTheIdenticalRepeatInsideTheWindow() {
        long t0 = 1_000_000L;
        // The identical repeat confirms — at once, mid-window, and at the edge:
        assertTrue(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "High Cathedral", t0));
        assertTrue(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "High Cathedral", t0 + 30_000L));
        assertTrue(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "High Cathedral",
                t0 + ParityRules.RITE_CONFIRM_WINDOW_MILLIS));
        // Labels compare loosely (case, surrounding spaces) — the command
        // has already read underscores as spaces:
        assertTrue(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", " high cathedral ", t0 + 1));
        // A different artifact or a different cathedral confirms NOTHING —
        // the caller re-arms the new command instead:
        assertFalse(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-2", "High Cathedral", t0 + 1));
        assertFalse(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "Low Chapel", t0 + 1));
        // An expired arming confirms nothing:
        assertFalse(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "High Cathedral",
                t0 + ParityRules.RITE_CONFIRM_WINDOW_MILLIS + 1));
        // A clock reading before the arming confirms nothing:
        assertFalse(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, "art-1", "High Cathedral", t0 - 1));
        // Nothing armed (or a blank on either side) confirms nothing:
        assertFalse(ParityRules.riteRepeatConfirms(null, null, t0, "art-1", "High Cathedral", t0));
        assertFalse(ParityRules.riteRepeatConfirms("art-1", "High Cathedral", t0, null, null, t0));
    }

    // ---- PD-2 (1.0.6 pre-deploy audit): a commission's class is the GUI's set, in the manager ----

    @Test void commissionClassIsTheForgesThreeOnly() {
        assertTrue(ParityRules.isCommissionClass("MASTERWORK"));
        assertTrue(ParityRules.isCommissionClass("REGALIA"));
        assertTrue(ParityRules.isCommissionClass("PRIZE"));
        assertTrue(ParityRules.isCommissionClass("regalia"), "the manager normalises case before it judges");
        assertFalse(ParityRules.isCommissionClass("RELIC"),
                "RELIC's only legitimate mint is Faith canonization (A3.2) — never a commission");
        assertFalse(ParityRules.isCommissionClass("TROPHY"), "a trophy is made by capture, not commissioned");
        assertFalse(ParityRules.isCommissionClass("WIDGET"), "a nonsense class mints nothing");
        assertFalse(ParityRules.isCommissionClass(""));
        assertFalse(ParityRules.isCommissionClass(null));
    }

    // ---- PD-4 (1.0.6 pre-deploy audit): a ransom's relation is one of the priced three ----

    @Test void ransomRelationIsThePricedThreeOnly() {
        assertTrue(ParityRules.isPricedRelation("LAWFUL_CAPTOR"));
        assertTrue(ParityRules.isPricedRelation("WAR_CAPTIVE"));
        assertTrue(ParityRules.isPricedRelation("THIEF_FENCE"));
        assertTrue(ParityRules.isPricedRelation("war_captive"), "the manager normalises case before it judges");
        assertFalse(ParityRules.isPricedRelation("FRIEND"),
                "an unpriced relation used to store verbatim and price at the default factor 1.0");
        assertFalse(ParityRules.isPricedRelation(""));
        assertFalse(ParityRules.isPricedRelation(null));
    }

    // ---- PD-3 (1.0.6 pre-deploy audit): a named ransom price must be positive ----

    @Test void namedRansomPriceMustBePositiveOrAbsent() {
        assertTrue(ParityRules.validNamedPrice(null), "no named price — the anchor stands");
        assertTrue(ParityRules.validNamedPrice(250.0));
        assertTrue(ParityRules.validNamedPrice(0.01));
        assertFalse(ParityRules.validNamedPrice(0.0),
                "price 0 moved the item for no money — payKey treats <= 0 as success");
        assertFalse(ParityRules.validNamedPrice(-50.0), "a negative price behaves as 0 at payment — refused");
        assertFalse(ParityRules.validNamedPrice(Double.NaN), "NaN is not > 0, as in the GUI's capture");
    }

    // ---- V4: display points are owner-scoped in both legs ----

    @Test void pointScopeIsOwnerOrOwningFactionOnly() {
        assertTrue(ParityRules.pointInScope("player-1", "player-1", "faction-1"));
        assertTrue(ParityRules.pointInScope("faction-1", "player-1", "faction-1"));
        assertFalse(ParityRules.pointInScope("player-2", "player-1", "faction-1"),
                "another player's point is out of scope — no any-owner fallback");
        assertFalse(ParityRules.pointInScope("faction-2", "player-1", "faction-1"));
        assertTrue(ParityRules.pointInScope("player-1", "player-1", null), "an own point needs no faction");
        assertFalse(ParityRules.pointInScope("", "player-1", "faction-1"));
    }

    // ---- V6: the faction scope is bound-OR-custodied, one definition ----

    @Test void factionScopeCoversBoundAndCustodied() {
        assertTrue(ParityRules.inFactionScope("faction-1", "player-7", "faction-1"),
                "bound to the faction but held by a member — the case the GUI Mine section missed");
        assertTrue(ParityRules.inFactionScope("", "faction-1", "faction-1"), "faction-custodied");
        assertTrue(ParityRules.inFactionScope("faction-1", "faction-1", "faction-1"));
        assertFalse(ParityRules.inFactionScope("faction-2", "player-7", "faction-1"));
        assertFalse(ParityRules.inFactionScope("", "", "faction-1"));
        assertFalse(ParityRules.inFactionScope("faction-1", "faction-1", ""));
    }

    // ---- V7: one registry fragment filter for GUI search and text list ----

    @Test void registryFilterIsSubstringCaseInsensitiveUnderscoreTolerant() {
        assertTrue(ParityRules.matchesFilter("Sword of the Founding", ""));
        assertTrue(ParityRules.matchesFilter("Sword of the Founding", null));
        assertTrue(ParityRules.matchesFilter("Sword of the Founding", "founding"));
        assertTrue(ParityRules.matchesFilter("Sword of the Founding", "SWORD OF"));
        assertTrue(ParityRules.matchesFilter("Sword of the Founding", "of_the"),
                "underscores in the fragment read as spaces (tab-completion convention)");
        assertFalse(ParityRules.matchesFilter("Sword of the Founding", "axe"));
        assertFalse(ParityRules.matchesFilter(null, "sword"));
    }

    // ---- N2 (1.0.11 shipped-code full audit): a ransom whose payer IS its payee can never open ----
    // The holder direction assigns payer = rightful owner, payee = caller; when the
    // caller is custodian AND the rightful side (every unbound piece they hold, any
    // PERSON-bound piece they hold) the keys coincide, the only party is the opener,
    // and the opener may never accept — the offer could stand forever unanswerable.
    // openRansom refuses the shape in the manager, on this predicate.

    @Test void ransomWithIdenticalPartiesIsSelfPriced() {
        assertTrue(ParityRules.ransomSelfPriced("player-1", "player-1"),
                "custodian and rightful side in one person — no other side exists to answer");
        assertTrue(ParityRules.ransomSelfPriced("faction-1", "faction-1"));
        assertFalse(ParityRules.ransomSelfPriced("player-1", "player-2"), "two distinct purses — a real offer");
        assertFalse(ParityRules.ransomSelfPriced("faction-1", "player-2"));
        // Blank keys are NOT this rule's case: a malformed direction belongs to the
        // accept gate's fail-closed reading, not to the open refusal.
        assertFalse(ParityRules.ransomSelfPriced("", ""));
        assertFalse(ParityRules.ransomSelfPriced(null, "player-1"));
        assertFalse(ParityRules.ransomSelfPriced("player-1", null));
    }

    // ---- N3 (1.0.11 shipped-code full audit): the Transfer direction line fits the actual viewer ----
    // The row set is every offer the viewer is a party to — including a rightful-side
    // officer who is NEITHER payer nor payee. The old binary render named that
    // officer as the payee ("<payer> pays you") when the money moves between two
    // other keys.

    @Test void transferDirectionNamesTheActualParties() {
        assertEquals("You pay Holder", ParityRules.transferDirection("owner-1", "owner-1", "holder-1", "Owner", "Holder"));
        assertEquals("Owner pays you", ParityRules.transferDirection("holder-1", "owner-1", "holder-1", "Owner", "Holder"));
        assertEquals("Owner pays Holder", ParityRules.transferDirection("officer-3", "owner-1", "holder-1", "Owner", "Holder"),
                "a rightful-side officer watches two other keys settle — they are not the payee");
        assertEquals("Owner pays Holder", ParityRules.transferDirection(null, "owner-1", "holder-1", "Owner", "Holder"),
                "an unidentified viewer is never named a party");
    }

    // ---- N1 (1.0.11 shipped-code full audit): the text theft-undisplay's repeat-to-confirm ----
    // The GUI leg got its Undisplay Confirm page in 1.0.8 (S3) — the theft case named
    // in red before the click. The text leg called undisplayArtifact directly: one
    // command wrote the STOLEN entry and the Justice case. The text twin warns and
    // arms on the first call; only the identical repeat (same point) inside the
    // window commits, judged by this pure rule.

    @Test void undisplayRepeatConfirmsOnlyTheSamePointInsideTheWindow() {
        long t0 = 1_000_000L;
        assertTrue(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-1", t0));
        assertTrue(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-1", t0 + 30_000L));
        assertTrue(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-1",
                t0 + ParityRules.UNDISPLAY_CONFIRM_WINDOW_MILLIS));
        // A different point confirms NOTHING — the caller re-arms the new one instead:
        assertFalse(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-2", t0 + 1));
        // An expired arming confirms nothing:
        assertFalse(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-1",
                t0 + ParityRules.UNDISPLAY_CONFIRM_WINDOW_MILLIS + 1));
        // A clock reading before the arming confirms nothing:
        assertFalse(ParityRules.undisplayRepeatConfirms("point-1", t0, "point-1", t0 - 1));
        // Nothing armed confirms nothing:
        assertFalse(ParityRules.undisplayRepeatConfirms(null, t0, "point-1", t0));
        assertFalse(ParityRules.undisplayRepeatConfirms("point-1", t0, null, t0));
    }

    // ---- V5: pagination math behind every list page ----

    @Test void pageCountAndClamp() {
        assertEquals(1, ParityRules.pageCount(0, 45));
        assertEquals(1, ParityRules.pageCount(45, 45));
        assertEquals(2, ParityRules.pageCount(46, 45));
        assertEquals(2, ParityRules.pageCount(90, 45));
        assertEquals(3, ParityRules.pageCount(91, 45));
        assertEquals(1, ParityRules.pageCount(10, 0), "a degenerate cap degrades to one page, never a crash");
        assertEquals(0, ParityRules.clampPage(-3, 100, 45));
        assertEquals(0, ParityRules.clampPage(0, 100, 45));
        assertEquals(2, ParityRules.clampPage(99, 100, 45), "stale page indexes clamp to the last live page");
        assertEquals(0, ParityRules.clampPage(5, 0, 45), "an emptied list clamps back to page 0");
    }
}
