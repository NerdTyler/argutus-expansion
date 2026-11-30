package com.argutus.artifacts.logic;

import java.util.Locale;

/**
 * The INTERFACE LAW (SPEC A11.1) as pure predicates — the single
 * home of the party/scope/filter rules BOTH interface legs (the
 * ArtifactHub GUI and /artifact text) must apply identically.
 * The 1.0.2 parity pass exists because these rules used to live
 * in one leg only, or in neither: gift acceptance checked only
 * that a gift existed (anyone could take it, the giver could
 * self-accept), ransom decline checked nothing, display-point
 * resolution fell back to an any-owner wildcard in text while
 * the GUI was owner-scoped, and the faction custody scope meant
 * bound-OR-custodied in text but custodied-only in the GUI.
 * Keeping the decisions here — Bukkit-free — is what lets the
 * test suite pin them.
 */
public final class ParityRules {

    private ParityRules() {}

    // ------------------------------------------------------------ gifts (A7.1)

    /** Pending-gift record value: "giverKey|recipientKey" (transient, never persisted). */
    public static String giftRecord(String giverKey, String recipientKey) {
        return (giverKey == null ? "" : giverKey) + "|" + (recipientKey == null ? "" : recipientKey);
    }

    public static String giftGiverOf(String record) {
        if (record == null) return "";
        int cut = record.indexOf('|');
        return cut < 0 ? record : record.substring(0, cut);
    }

    public static String giftRecipientOf(String record) {
        if (record == null) return "";
        int cut = record.indexOf('|');
        return cut < 0 ? "" : record.substring(cut + 1);
    }

    /**
     * A player-to-player gift confirms on the RECIPIENT's side
     * only: the recorded recipient may accept; the giver may not
     * accept their own gift, and no third party may take it.
     */
    public static boolean canAcceptGift(String record, String playerKey) {
        if (record == null || playerKey == null || playerKey.isBlank()) return false;
        String recipient = giftRecipientOf(record);
        return !recipient.isBlank() && recipient.equals(playerKey);
    }

    // ------------------------------------------------------------ ransom (A7.3)

    /**
     * Party to a ransom offer: the payer, the payee, or the
     * artifact's rightful side — the SAME test for accept and
     * decline, in the GUI and in text (decline used to test
     * nothing at all).
     */
    public static boolean isRansomParty(String playerKey, String payerKey, String payeeKey, boolean rightfulSide) {
        if (playerKey == null || playerKey.isBlank()) return false;
        return playerKey.equals(payerKey) || playerKey.equals(payeeKey) || rightfulSide;
    }

    /**
     * The party test as the manager actually composes it
     * (1.0.5, the N1-family follow-on to the 1.0.4 open-gate
     * fix): the rightful term runs through the SAME blank-owner
     * guard as the open gate ({@link #ransomRightful}). In
     * 1.0.4 the accept/decline party check still read
     * isRightfulSide unguarded, so on an UNBOUND artifact —
     * where the A1.2 custody rule hands any caller a "true"
     * rightful read — any player counted as a party to an
     * existing offer and could accept or decline somebody
     * else's negotiation. With the guard, an unbound artifact's
     * parties are exactly the parties the offer itself names:
     * its payer and its payee (the recorded opener and the
     * custodian, in whichever direction the offer runs).
     */
    public static boolean isRansomParty(String playerKey, String payerKey, String payeeKey,
                                        boolean rightfulSide, String rightfulOwnerKey) {
        return isRansomParty(playerKey, payerKey, payeeKey, ransomRightful(rightfulSide, rightfulOwnerKey));
    }

    /**
     * Who may OPEN a ransom offer (1.0.3 re-audit fix N1): the
     * custodian — the piece is in their hands — or the artifact's
     * rightful side, offering a price for its return. Those are
     * exactly the two row sets the GUI Transfer page exposes opens
     * from; before 1.0.3 the manager checked nothing at open, so
     * the text leg let any uninvolved third party open an offer on
     * any artifact on the server.
     */
    public static boolean canOpenRansom(String playerKey, String custodianKey, boolean rightfulSide) {
        if (playerKey == null || playerKey.isBlank()) return false;
        return playerKey.equals(custodianKey) || rightfulSide;
    }

    /**
     * The ransom-open gate as the manager actually composes it
     * (1.0.4 closure-check fix): the rightful term only counts
     * when the artifact HAS a rightful owner. isRightfulSide's
     * A1.2 rule ("unbound masterwork: whoever holds it, holds
     * it") returns true for ANY caller when the owner key is
     * blank — correct for custody semantics, but as a ransom
     * term it let any third party open a ransom on an unbound
     * artifact and be stamped its "OWNER". The GUI hub's row
     * predicate already required a non-blank owner; the manager
     * gate omitted it (the 1.0.3 tests pinned the 3-arg
     * predicate with a caller-supplied boolean and never
     * covered this composition). With the guard, an unbound
     * artifact's ransom can be opened only by its custodian.
     */
    public static boolean canOpenRansom(String playerKey, String custodianKey, boolean rightfulSide,
                                        String rightfulOwnerKey) {
        boolean boundRightful = rightfulSide && rightfulOwnerKey != null && !rightfulOwnerKey.isBlank();
        return canOpenRansom(playerKey, custodianKey, boundRightful);
    }

    /**
     * The rightful term for the recorded-direction derivation,
     * under the same blank-owner guard as the open gate: on an
     * unbound artifact there is no distinct owner side, so no
     * caller is "rightful" for ransom purposes (1.0.4).
     */
    public static boolean ransomRightful(boolean rightfulSide, String rightfulOwnerKey) {
        return rightfulSide && rightfulOwnerKey != null && !rightfulOwnerKey.isBlank();
    }

    /**
     * Who OPENED an offer, as a player key (1.0.8, GUI-flow fix
     * L2). The opener identity stamped at open (openerKey, 1.0.8+)
     * wins. Offers opened before the stamp existed derive it from
     * the recorded direction — openedBy is finally READ: a
     * HOLDER-direction open was made by the payee (openRansom sets
     * payeeKey = the caller), an OWNER-direction open by the
     * payer. Anything else (blank direction, missing keys) names
     * nobody — and since 1.0.9 the accept gate below FAILS CLOSED
     * on that blank (see {@link #ransomAcceptRefused}): an offer
     * whose opener cannot be positively identified can be
     * declined, never accepted.
     */
    public static String ransomOpenerKey(String recordedOpenerKey, String openedBy,
                                         String payerKey, String payeeKey) {
        if (recordedOpenerKey != null && !recordedOpenerKey.isBlank()) return recordedOpenerKey;
        if ("HOLDER".equals(openedBy)) return payeeKey == null ? "" : payeeKey;
        if ("OWNER".equals(openedBy)) return payerKey == null ? "" : payerKey;
        return "";
    }

    /**
     * The opener of an offer may never ACCEPT it (1.0.8, GUI-flow
     * fix L2): acceptance is the OTHER side's act, the mirror of
     * the gift rule ({@link #canAcceptGift}) that 1.0.2 pinned.
     * Before 1.0.8 the accept path never read who opened the
     * offer, so a holder could open at a self-named price and
     * accept it in the same breath — charging the rightful
     * owner's balance — or an owner could open at 1 coin and
     * accept, taking the item; the counterparty's agreement was
     * never required. This predicate is the POSITIVE
     * identification only: it answers "is this accepter provably
     * the opener?" and so returns false on a blank opener key.
     * It is not the gate by itself — the manager enforces
     * {@link #ransomAcceptRefused}, which also refuses the
     * unidentifiable case (1.0.9).
     */
    public static boolean ransomSelfAccept(String accepterKey, String openerKey) {
        if (accepterKey == null || accepterKey.isBlank()) return false;
        if (openerKey == null || openerKey.isBlank()) return false;
        return openerKey.equals(accepterKey);
    }

    /**
     * The ransom ACCEPT gate as the manager actually composes it
     * (1.0.9, GUI-flow re-audit N2) — the FAIL-CLOSED reading,
     * named: an offer whose opener cannot be positively
     * identified is UNANSWERABLE — it may be declined, never
     * accepted. The accept is refused when the accepter IS the
     * opener (a positively identified self-accept) and also when
     * the opener key is blank, which is where pre-stamp legacy
     * offers land (neither openerKey nor openedBy recorded, so
     * {@link #ransomOpenerKey} derives nobody).
     *
     * Why not the softer reading — presume the opener is the
     * party who profits from an accept? Because both sides
     * profit in their own coin: the payee takes the price, the
     * payer takes the item, and the two 1.0.8 exploit shapes run
     * through opposite parties (the holder who opened accepts
     * and pockets a self-named price; the owner who opened at
     * 1 coin accepts and takes the item). Presuming either party
     * as the opener leaves the other shape open on exactly the
     * offers whose opener is unknown. Refusing every accept on
     * an unidentifiable opener is the only reading that can
     * never let a self-accept through, and it costs the parties
     * nothing permanent: decline is free, and a fresh offer is
     * stamped at open.
     *
     * The composition, in code (1.0.12): a blank accepter
     * refuses, a blank opener refuses (fail closed), and what
     * remains is decided by the positive identification
     * {@link #ransomSelfAccept} — the same predicate the
     * Transfer render keys on through this gate, so the row a
     * player sees and the act the manager allows can never
     * drift apart.
     */
    public static boolean ransomAcceptRefused(String accepterKey, String openerKey) {
        if (accepterKey == null || accepterKey.isBlank()) return true;
        if (openerKey == null || openerKey.isBlank()) return true;
        return ransomSelfAccept(accepterKey, openerKey);
    }

    /**
     * An offer whose payer and payee are the SAME key can never be
     * answered (1.0.11, shipped-code full-audit fix N2). The holder
     * direction assigns payer = rightful owner, payee = caller; when
     * the caller is custodian AND the rightful side — every unbound
     * artifact they hold (blank owner: the payer falls back to the
     * custodian key), and any PERSON-bound piece they hold — the two
     * keys coincide. The only party is then the opener, and the
     * opener may never accept ({@link #ransomAcceptRefused}), so the
     * offer stands forever "awaiting the other side" when there is
     * none. No money can move wrongly — the harm is state honesty —
     * so the open gate refuses the shape outright and says why,
     * instead of minting an inert offer. Blank keys never count as
     * identical: a malformed direction is the accept gate's
     * fail-closed case, not this one.
     */
    public static boolean ransomSelfPriced(String payerKey, String payeeKey) {
        if (payerKey == null || payerKey.isBlank()) return false;
        if (payeeKey == null || payeeKey.isBlank()) return false;
        return payerKey.equals(payeeKey);
    }

    /**
     * The Transfer row's payment-direction line, computed for the
     * ACTUAL viewer (1.0.11, shipped-code full-audit fix N3). The
     * row set is every offer the viewer is a party to (PD-1) —
     * including a rightful-side party, e.g. a faction officer on a
     * faction-keyed offer, who may be NEITHER payer nor payee. The
     * render used to be binary ("You pay X" / "X pays you"), which
     * named that officer as the payee when the money would move
     * between two other keys. Three cases, named: the viewer pays,
     * the viewer is paid, or the viewer watches two other keys
     * settle. The text leg prints "payer → payee" neutrally and
     * never had the defect; this is the GUI row's one home for the
     * wording so it cannot drift from the party set again.
     */
    public static String transferDirection(String viewerKey, String payerKey, String payeeKey,
                                           String payerName, String payeeName) {
        if (viewerKey != null && viewerKey.equals(payerKey)) return "You pay " + payeeName;
        if (viewerKey != null && viewerKey.equals(payeeKey)) return payerName + " pays you";
        return payerName + " pays " + payeeName;
    }

    /**
     * The direction an open is RECORDED under — the caller's actual
     * role, never the caller's say-so (1.0.3 re-audit fix N1: an
     * offer used to be stamped openedBy "OWNER" for a caller who
     * was neither holder nor owner). Only a custodian can open as
     * HOLDER; a custodian who is not the rightful side can ONLY
     * open as holder (the owner direction would pay themselves);
     * a custodian who IS the rightful side may choose either
     * direction; a non-custodian always opens as OWNER.
     */
    public static boolean opensAsHolder(boolean custodian, boolean rightfulSide, boolean holderOpens) {
        if (!custodian) return false;
        return holderOpens || !rightfulSide;
    }

    // --------------------------------------- the rite's text-leg confirm (1.0.9, GUI-flow re-audit N1)

    /** How long a text-leg rite arming stands, in milliseconds. */
    public static final long RITE_CONFIRM_WINDOW_MILLIS = 60_000L;

    /**
     * The text leg's repeat-to-confirm for the Rite of
     * Preservation (1.0.9, GUI-flow re-audit N1) — the deliberate
     * step the GUI leg got in 1.0.8 (L1's confirm page), in the
     * text leg's own idiom: REPEAT-TO-CONFIRM, the same shape
     * Crown's text renounce uses. The first
     * {@code /artifact rite <artifact> <cathedral>} only quotes
     * the price (ArtifactsManager.ritePriceLine — the accessors
     * startRite charges through) and ARMS the rite; the rite
     * begins only when the SAME command — same artifact, same
     * cathedral — is repeated inside the window. A repeat that
     * names a different artifact or cathedral does not confirm
     * the armed one (the caller re-arms the new one instead),
     * and an expired arming confirms nothing. Temple labels
     * compare case-insensitively, surrounding spaces ignored —
     * the command has already read underscores as spaces, the
     * tab-completion convention.
     */
    public static boolean riteRepeatConfirms(String armedArtifactId, String armedTempleLabel, long armedAtMillis,
                                             String artifactId, String templeLabel, long nowMillis) {
        if (armedArtifactId == null || armedTempleLabel == null || artifactId == null || templeLabel == null)
            return false;
        long age = nowMillis - armedAtMillis;
        if (age < 0 || age > RITE_CONFIRM_WINDOW_MILLIS) return false;
        return armedArtifactId.equals(artifactId)
                && armedTempleLabel.trim().equalsIgnoreCase(templeLabel.trim());
    }

    // --------------------------------------- the theft-undisplay's text-leg confirm (1.0.11, full-audit fix N1)

    /** How long a text-leg theft-undisplay arming stands, in milliseconds. */
    public static final long UNDISPLAY_CONFIRM_WINDOW_MILLIS = 60_000L;

    /**
     * The text leg's repeat-to-confirm for the THEFT un-display
     * (1.0.11, shipped-code full-audit fix N1) — the twin of the
     * GUI's Undisplay Confirm page (1.0.8, S3), in the same
     * repeat-to-confirm idiom as the rite's above. Taking a piece
     * that is not rightfully yours down from your own point is
     * the A8.1 theft act (STOLEN ledger entry + an aggravated
     * Justice case); the GUI leg names that in red on a dedicated
     * page before the click, and since 1.0.11 the text leg warns
     * and arms on the first {@code /artifact undisplay <point>}
     * and commits only on the identical repeat — same POINT —
     * inside the window. A repeat naming a different point
     * confirms nothing (the caller re-arms the new one instead),
     * and an expired arming confirms nothing. The rightful
     * take-down is NOT this rule's business: it stays one-step on
     * both legs, exactly as the GUI's free branch carries no
     * warning at all.
     */
    public static boolean undisplayRepeatConfirms(String armedPointId, long armedAtMillis,
                                                  String pointId, long nowMillis) {
        if (armedPointId == null || pointId == null) return false;
        long age = nowMillis - armedAtMillis;
        if (age < 0 || age > UNDISPLAY_CONFIRM_WINDOW_MILLIS) return false;
        return armedPointId.equals(pointId);
    }

    // --------------------------------------- terms validation (1.0.6, pre-deploy audit PD-2/PD-3/PD-4)
    // Three rules the GUI legs enforced BY CONSTRUCTION — the draft's
    // class comes only from its three buttons/prefixes, its relation
    // only from its three rows, its price only from a capture that
    // requires v > 0 — while the shared manager path validated none
    // of them, so the text leg could post a commission for ANY class
    // token (RELIC included, whose only legitimate mint is Faith
    // canonization, A3.2), open a ransom on an unpriced relation
    // (stored verbatim, pricing at the default factor 1.0), and name
    // a zero or negative price (which payKey treats as success — the
    // item moved for no money). The rules now live here, pure, and
    // the manager enforces them for BOTH legs.

    /** Classes a forging commission may ask for — the GUI draft's set. */
    public static boolean isCommissionClass(String clazz) {
        if (clazz == null) return false;
        String c = clazz.trim().toUpperCase(Locale.ROOT);
        return c.equals("MASTERWORK") || c.equals("REGALIA") || c.equals("PRIZE");
    }

    /** Relations a ransom may be opened under — the priced three (A7.3/A10). */
    public static boolean isPricedRelation(String relation) {
        if (relation == null) return false;
        String r = relation.trim().toUpperCase(Locale.ROOT);
        return r.equals("LAWFUL_CAPTOR") || r.equals("WAR_CAPTIVE") || r.equals("THIEF_FENCE");
    }

    /**
     * A named ransom price must be positive. Null names no price —
     * the anchor stands, and that is always valid. NaN is not > 0,
     * so it fails here exactly as it fails the GUI's capture.
     */
    public static boolean validNamedPrice(Double namedPrice) {
        return namedPrice == null || namedPrice > 0;
    }

    // ------------------------------------------------------------ display points (A6.2)

    /**
     * A display point is usable by its owner only: the owning
     * player, or a member of the owning faction (the point's
     * ownerKey IS the faction key for faction points). There is
     * no any-owner fallback in either leg.
     */
    public static boolean pointInScope(String pointOwnerKey, String playerKey, String factionKey) {
        if (pointOwnerKey == null || pointOwnerKey.isBlank()) return false;
        return pointOwnerKey.equals(playerKey) || (factionKey != null && !factionKey.isBlank() && pointOwnerKey.equals(factionKey));
    }

    // ------------------------------------------------------------ scopes + filters

    /**
     * The faction scope of /artifact list faction and the GUI
     * Mine faction section: an artifact belongs to the faction's
     * scope when it is BOUND to the faction or CUSTODIED by it —
     * one definition, both legs.
     */
    public static boolean inFactionScope(String boundId, String custodianId, String factionId) {
        if (factionId == null || factionId.isBlank()) return false;
        return factionId.equals(boundId) || factionId.equals(custodianId);
    }

    /**
     * The registry name-fragment filter: case-insensitive
     * substring, underscores in the fragment read as spaces (the
     * tab-completion convention). A blank fragment matches
     * everything. The GUI search and the text list filter share
     * this one test.
     */
    public static boolean matchesFilter(String name, String fragment) {
        if (fragment == null || fragment.isBlank()) return true;
        if (name == null) return false;
        String f = fragment.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        return name.toLowerCase(Locale.ROOT).contains(f);
    }

    // ------------------------------------------------------------ pagination

    /** Pages needed for {@code size} rows at {@code cap} rows per page (always at least 1). */
    public static int pageCount(int size, int cap) {
        if (cap <= 0) return 1;
        return Math.max(1, (size + cap - 1) / cap);
    }

    /** Clamp a requested page index into [0, pageCount-1] for the CURRENT row count. */
    public static int clampPage(int page, int size, int cap) {
        int max = pageCount(size, cap) - 1;
        return Math.max(0, Math.min(page, max));
    }
}
