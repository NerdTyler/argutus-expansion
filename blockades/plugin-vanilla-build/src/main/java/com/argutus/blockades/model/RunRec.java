package com.argutus.blockades.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * B7: one resolved blockade-running attempt (NPC caravan, company
 * shadow-board contract, or an R72 player-piloted run). Through =
 * cargo delivered at the scarcity premium; caught = cargo seized to
 * the blockader, hull impounded, crew/player into the existing
 * POW/custody machinery and a Justice smuggling case (filed by the
 * manager through the Justice hook - this record is the local log).
 */
public final class RunRec {
    public String id = "";
    public String runnerKey = "";    // player uuid string, "npc:<id>" or "company:<id>"
    public String runnerName = "";
    public boolean playerRun;        // R72
    public String targetPortId = "";
    public int tier = 1;
    public double cargoValue;
    public double effectiveness;     // the E faced
    public boolean caught;
    public double premiumPaid;       // 0 when caught
    public long day;

    public RunRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("runnerKey", runnerKey); m.put("runnerName", runnerName);
        m.put("playerRun", playerRun); m.put("targetPortId", targetPortId); m.put("tier", tier);
        m.put("cargoValue", cargoValue); m.put("effectiveness", effectiveness);
        m.put("caught", caught); m.put("premiumPaid", premiumPaid); m.put("day", day);
        return m;
    }

    public static RunRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        RunRec r = new RunRec();
        r.id = String.valueOf(m.get("id"));
        r.runnerKey = BlockadeRecord.str(m.get("runnerKey"), "");
        r.runnerName = BlockadeRecord.str(m.get("runnerName"), "");
        r.playerRun = Boolean.TRUE.equals(m.get("playerRun"));
        r.targetPortId = BlockadeRecord.str(m.get("targetPortId"), "");
        r.tier = (int) BlockadeRecord.lng(m.get("tier"), 1);
        r.cargoValue = m.get("cargoValue") instanceof Number n ? n.doubleValue() : 0;
        r.effectiveness = m.get("effectiveness") instanceof Number n ? n.doubleValue() : 0;
        r.caught = Boolean.TRUE.equals(m.get("caught"));
        r.premiumPaid = m.get("premiumPaid") instanceof Number n ? n.doubleValue() : 0;
        r.day = BlockadeRecord.lng(m.get("day"), 0);
        return r;
    }
}
