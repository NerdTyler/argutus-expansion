package com.argutus.artifacts.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A ransom offer (SPEC A7.3). Either side may open one — the
 * holder offering return-for-price, or the owner offering
 * price-for-return. Acceptance moves money and item through
 * ESCROW custody in the SAME transaction: no trust-me trades, no
 * item-first scams; the plugin is the escrow, as Companies
 * section 6 escrows contracts. Refusal is free and final for
 * that offer.
 *
 * Direction: {@code payerKey} pays {@code payeeKey} (the current
 * custodian) on acceptance, and custody of the artifact passes
 * to {@code receiverKey} (normally the payer / rightful owner).
 * Keys are player uuid strings or faction uuid strings.
 */
public final class RansomOfferRec {
    public String id;
    public String artifactId = "";
    public String openedBy = "";       // "HOLDER" | "OWNER"
    /**
     * The player key that OPENED the offer (1.0.8, GUI-flow fix
     * L2). openedBy records only the DIRECTION; before 1.0.8 the
     * opener's identity was recorded nowhere, so nothing stopped
     * the opener accepting their own offer. Blank on offers opened
     * before 1.0.8 — the opener is then derived from openedBy
     * (ParityRules.ransomOpenerKey). An offer with BOTH blank
     * (opened before openedBy existed at all) has an
     * unidentifiable opener and is unanswerable since 1.0.9:
     * the accept gate fails closed on it (decline still works).
     */
    public String openerKey = "";
    public String payerKey = "";
    public String payerName = "";
    public String payeeKey = "";
    public String payeeName = "";
    public String receiverKey = "";    // who receives the item on acceptance
    public double price;
    public String relation = "LAWFUL_CAPTOR"; // WAR_CAPTIVE | LAWFUL_CAPTOR | THIEF_FENCE
    public String status = "OPEN";     // OPEN | ACCEPTED | DECLINED
    public long openedDay;

    public RansomOfferRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("artifactId", artifactId);
        m.put("openedBy", openedBy);
        m.put("openerKey", openerKey);
        m.put("payerKey", payerKey);
        m.put("payerName", payerName);
        m.put("payeeKey", payeeKey);
        m.put("payeeName", payeeName);
        m.put("receiverKey", receiverKey);
        m.put("price", price);
        m.put("relation", relation);
        m.put("status", status);
        m.put("openedDay", openedDay);
        return m;
    }

    public static RansomOfferRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        RansomOfferRec r = new RansomOfferRec();
        r.id = String.valueOf(m.get("id"));
        r.artifactId = ArtifactRec.str(m.get("artifactId"), "");
        r.openedBy = ArtifactRec.str(m.get("openedBy"), "");
        r.openerKey = ArtifactRec.str(m.get("openerKey"), "");
        r.payerKey = ArtifactRec.str(m.get("payerKey"), "");
        r.payerName = ArtifactRec.str(m.get("payerName"), "");
        r.payeeKey = ArtifactRec.str(m.get("payeeKey"), "");
        r.payeeName = ArtifactRec.str(m.get("payeeName"), "");
        r.receiverKey = ArtifactRec.str(m.get("receiverKey"), "");
        r.price = ArtifactRec.dbl(m.get("price"), 0);
        r.relation = ArtifactRec.str(m.get("relation"), "LAWFUL_CAPTOR");
        r.status = ArtifactRec.str(m.get("status"), "OPEN");
        r.openedDay = ArtifactRec.lng(m.get("openedDay"), 0);
        return r;
    }
}
