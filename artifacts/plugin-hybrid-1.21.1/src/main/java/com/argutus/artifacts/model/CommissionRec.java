package com.argutus.artifacts.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A forging commission (SPEC A3.1): the artifact-shaped window
 * onto the Companies contract board (section 6 — escrowed
 * payment, poster confirmation, the existing machinery). Without
 * Companies, the commission posts to the smithy directly (A15:
 * no board, no escrow — poster confirmation only) and this record
 * is the whole of it. A commission is a PROJECT with a day count
 * on the daily cycle, not an anvil click; materials are consumed
 * from stores, never conjured (I5 — no faucet).
 *
 * founding=true marks the A1.4 catch-up / founding-window class:
 * those commissions may mint REGALIA; all others mint MASTERWORK
 * unless the poster is a faith (A3.2 is recognition, not
 * commission — faiths use canonization) or a tournament host
 * (A3.4 PRIZE).
 */
public final class CommissionRec {
    public String id;
    public String posterKey = "";      // player uuid string or faction uuid string
    public String posterName = "";
    public String factionId = "";      // poster faction uuid, "" for personal commissions
    public String nameWanted = "";     // the name the commissioner gives it at delivery
    public String material = "IRON_SWORD";
    public String classWanted = "MASTERWORK"; // MASTERWORK | REGALIA | PRIZE
    public boolean founding;
    public double cost;                // escrowed at posting (a transfer, I5)
    public int daysTotal;
    public int daysLeft;
    public String smithKey = "";       // citizen smith key or fulfilling player uuid; "" = unassigned
    public String smithName = "";
    public double smithLevel;          // sets the starting fame band with the material tier (A3.1)
    public String status = "OPEN";     // OPEN | IN_PROGRESS | DELIVERED | CANCELLED
    public long postedDay;
    public String artifactId = "";     // set at delivery

    public CommissionRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("posterKey", posterKey);
        m.put("posterName", posterName);
        m.put("factionId", factionId);
        m.put("nameWanted", nameWanted);
        m.put("material", material);
        m.put("classWanted", classWanted);
        m.put("founding", founding);
        m.put("cost", cost);
        m.put("daysTotal", daysTotal);
        m.put("daysLeft", daysLeft);
        m.put("smithKey", smithKey);
        m.put("smithName", smithName);
        m.put("smithLevel", smithLevel);
        m.put("status", status);
        m.put("postedDay", postedDay);
        m.put("artifactId", artifactId);
        return m;
    }

    public static CommissionRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        CommissionRec r = new CommissionRec();
        r.id = String.valueOf(m.get("id"));
        r.posterKey = ArtifactRec.str(m.get("posterKey"), "");
        r.posterName = ArtifactRec.str(m.get("posterName"), "");
        r.factionId = ArtifactRec.str(m.get("factionId"), "");
        r.nameWanted = ArtifactRec.str(m.get("nameWanted"), "");
        r.material = ArtifactRec.str(m.get("material"), "IRON_SWORD");
        r.classWanted = ArtifactRec.str(m.get("classWanted"), "MASTERWORK");
        r.founding = Boolean.TRUE.equals(m.get("founding"));
        r.cost = ArtifactRec.dbl(m.get("cost"), 0);
        r.daysTotal = (int) ArtifactRec.lng(m.get("daysTotal"), 0);
        r.daysLeft = (int) ArtifactRec.lng(m.get("daysLeft"), 0);
        r.smithKey = ArtifactRec.str(m.get("smithKey"), "");
        r.smithName = ArtifactRec.str(m.get("smithName"), "");
        r.smithLevel = ArtifactRec.dbl(m.get("smithLevel"), 0);
        r.status = ArtifactRec.str(m.get("status"), "OPEN");
        r.postedDay = ArtifactRec.lng(m.get("postedDay"), 0);
        r.artifactId = ArtifactRec.str(m.get("artifactId"), "");
        return r;
    }
}
