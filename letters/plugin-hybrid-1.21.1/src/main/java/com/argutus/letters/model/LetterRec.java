package com.argutus.letters.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §L2: the RECORD half of a letter. The BOOK is a real written-book
 * item carrying this record's id in its item metadata; mechanics read
 * the record, drama happens to the book. Destroying the book moves
 * the record to LOST and any formal effect riding it FAILS; stealing
 * the book does not steal the record — theft steals paper, not peace.
 *
 * Instruments (§L3 Tier 2 list): DECLARATION, ULTIMATUM (FINAL flag in
 * terms), TREATY, PEACE_OFFER, RANSOM, ALLIANCE_RATIFICATION (R64).
 * Tier 0/1 letters carry instrument NONE.
 */
public final class LetterRec {
    public String id = "";
    public String senderKey = "";        // player uuid string, or "faction:<uuid>"
    public String senderName = "";
    public UUID senderFaction;           // null for personal mail
    public String recipientKey = "";     // player uuid string, or "faction:<uuid>"
    public String recipientName = "";
    public UUID recipientFaction;
    public int tier;                     // 0 free, 1 official, 2 instrument of state
    public String instrument = "NONE";
    public boolean finalUltimatum;       // §L10.2: a FINAL ultimatum is also a declaration
    public String channel = "NPC_COURIER"; // NPC_COURIER / PLAYER_CARRIER / CONTRACT_COURIER / DIPLOMATIC_POUCH
    public String carrierKey = "";       // player uuid string, citizen key, or "" (desk/contract)
    public String sealState = "NONE";    // NONE / INTACT / BROKEN / FORGED (§L9)
    public String sealMark = "";         // the registered mark applied at dispatch (§L9.1)
    public String state = "DRAFT";       // LetterRules.State name (§L2)
    public long createdMillis;
    public long dispatchMillis;
    public long deliveredMillis;
    public long earliestMillis;          // §L4 estimate band
    public long expectedMillis;
    public long overdueMillis;
    public long deadlineMillis;          // §L10.2 ultimatum deadline (from delivery); offer expiry anchor
    public double distanceBlocks;
    public String routeSummary = "";     // modes ridden, e.g. "ROAD>SUBWAY"
    public double escortStrength;        // 0..1 (§L8.4)
    public String terms = "";            // structured terms block (not editable by the sender, §L2)
    public String bodyText = "";         // the sender's own words, verbatim
    public boolean decoy;                // §L8.4: a decoy never carries a Tier 2 effect
    public String parentDispatch = "";   // decoys point at the real dispatch id
    public String warPair = "";          // "declarerUuid>defenderUuid" for declarations
    public boolean firstDeclaration;     // §L7.1: the war's first declaration
    public boolean honorVoided;          // §L7.4
    public boolean bonusGranted;         // the §L7 verdict was consumed (paid once)
    public boolean answered;             // treaty/alliance/ransom countersigned or declined
    public boolean adminForced;          // §L14: carried by the gods — logged, Annals-exempt
    public boolean overdueNotified;
    public boolean archived;             // Tier 1+ archive (§L3) / expired Tier 0 (R63)

    public LetterRec() {}

    public boolean isTier2() { return tier == 2; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("senderKey", senderKey); m.put("senderName", senderName);
        m.put("senderFaction", String.valueOf(senderFaction));
        m.put("recipientKey", recipientKey); m.put("recipientName", recipientName);
        m.put("recipientFaction", String.valueOf(recipientFaction));
        m.put("tier", tier); m.put("instrument", instrument); m.put("finalUltimatum", finalUltimatum);
        m.put("channel", channel); m.put("carrierKey", carrierKey);
        m.put("sealState", sealState); m.put("sealMark", sealMark); m.put("state", state);
        m.put("createdMillis", createdMillis); m.put("dispatchMillis", dispatchMillis);
        m.put("deliveredMillis", deliveredMillis); m.put("earliestMillis", earliestMillis);
        m.put("expectedMillis", expectedMillis); m.put("overdueMillis", overdueMillis);
        m.put("deadlineMillis", deadlineMillis); m.put("distanceBlocks", distanceBlocks);
        m.put("routeSummary", routeSummary); m.put("escortStrength", escortStrength);
        m.put("terms", terms); m.put("bodyText", bodyText);
        m.put("decoy", decoy); m.put("parentDispatch", parentDispatch); m.put("warPair", warPair);
        m.put("firstDeclaration", firstDeclaration); m.put("honorVoided", honorVoided);
        m.put("bonusGranted", bonusGranted); m.put("answered", answered);
        m.put("adminForced", adminForced); m.put("overdueNotified", overdueNotified);
        m.put("archived", archived);
        return m;
    }

    public static LetterRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        LetterRec r = new LetterRec();
        r.id = str(m.get("id"), "");
        r.senderKey = str(m.get("senderKey"), ""); r.senderName = str(m.get("senderName"), "");
        r.senderFaction = uuid(m.get("senderFaction"));
        r.recipientKey = str(m.get("recipientKey"), ""); r.recipientName = str(m.get("recipientName"), "");
        r.recipientFaction = uuid(m.get("recipientFaction"));
        r.tier = (int) lng(m.get("tier"), 0);
        r.instrument = str(m.get("instrument"), "NONE");
        r.finalUltimatum = Boolean.TRUE.equals(m.get("finalUltimatum"));
        r.channel = str(m.get("channel"), "NPC_COURIER");
        r.carrierKey = str(m.get("carrierKey"), "");
        r.sealState = str(m.get("sealState"), "NONE"); r.sealMark = str(m.get("sealMark"), "");
        r.state = str(m.get("state"), "DRAFT");
        r.createdMillis = lng(m.get("createdMillis"), 0); r.dispatchMillis = lng(m.get("dispatchMillis"), 0);
        r.deliveredMillis = lng(m.get("deliveredMillis"), 0); r.earliestMillis = lng(m.get("earliestMillis"), 0);
        r.expectedMillis = lng(m.get("expectedMillis"), 0); r.overdueMillis = lng(m.get("overdueMillis"), 0);
        r.deadlineMillis = lng(m.get("deadlineMillis"), 0);
        r.distanceBlocks = dbl(m.get("distanceBlocks"), 0); r.routeSummary = str(m.get("routeSummary"), "");
        r.escortStrength = dbl(m.get("escortStrength"), 0);
        r.terms = str(m.get("terms"), ""); r.bodyText = str(m.get("bodyText"), "");
        r.decoy = Boolean.TRUE.equals(m.get("decoy")); r.parentDispatch = str(m.get("parentDispatch"), "");
        r.warPair = str(m.get("warPair"), "");
        r.firstDeclaration = Boolean.TRUE.equals(m.get("firstDeclaration"));
        r.honorVoided = Boolean.TRUE.equals(m.get("honorVoided"));
        r.bonusGranted = Boolean.TRUE.equals(m.get("bonusGranted"));
        r.answered = Boolean.TRUE.equals(m.get("answered"));
        r.adminForced = Boolean.TRUE.equals(m.get("adminForced"));
        r.overdueNotified = Boolean.TRUE.equals(m.get("overdueNotified"));
        r.archived = Boolean.TRUE.equals(m.get("archived"));
        return r;
    }

    // ---- shared scalar helpers (house pattern, cf. Justice LawCodeRec) ----
    public static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    public static long lng(Object o, long def) {
        if (o instanceof Number n) return n.longValue();
        try { return o == null ? def : Long.parseLong(String.valueOf(o)); } catch (Exception e) { return def; }
    }
    public static double dbl(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        try { return o == null ? def : Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return def; }
    }
    public static UUID uuid(Object o) {
        try { return o == null ? null : UUID.fromString(String.valueOf(o)); } catch (Exception e) { return null; }
    }
}
