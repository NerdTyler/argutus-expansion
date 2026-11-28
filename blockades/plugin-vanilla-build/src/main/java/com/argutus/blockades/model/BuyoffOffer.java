package com.argutus.blockades.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * B8.4 mid-war buy-off (R68): an OFFER, never a lever. The blockaded
 * faction offers an indemnity (treasury-to-treasury on acceptance);
 * the blockader accepts, declines, or lets it lapse. No sum compels
 * a lifting. On acceptance THAT blockade lifts and the port gains
 * buy-off immunity against re-blockade by the same faction in the
 * same war.
 */
public final class BuyoffOffer {
    public String id = "";
    public String blockadeId = "";
    public UUID fromFaction;    // the blockaded offerer
    public UUID toBlockader;    // the issuing authority who may accept
    public String targetPortId = "";
    public double amount;
    public long createdDay;
    public long expiresDay;
    public String status = "PENDING"; // PENDING / ACCEPTED / DECLINED / EXPIRED
    public boolean peaceFramed;       // framed as a peace offer (diplomacy panel distinction, cited)

    public BuyoffOffer() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("blockadeId", blockadeId);
        m.put("fromFaction", String.valueOf(fromFaction)); m.put("toBlockader", String.valueOf(toBlockader));
        m.put("targetPortId", targetPortId); m.put("amount", amount);
        m.put("createdDay", createdDay); m.put("expiresDay", expiresDay);
        m.put("status", status); m.put("peaceFramed", peaceFramed);
        return m;
    }

    public static BuyoffOffer fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        BuyoffOffer o = new BuyoffOffer();
        o.id = String.valueOf(m.get("id"));
        o.blockadeId = BlockadeRecord.str(m.get("blockadeId"), "");
        try { o.fromFaction = UUID.fromString(String.valueOf(m.get("fromFaction"))); } catch (Exception e) { return null; }
        try { o.toBlockader = UUID.fromString(String.valueOf(m.get("toBlockader"))); } catch (Exception e) { return null; }
        o.targetPortId = BlockadeRecord.str(m.get("targetPortId"), "");
        o.amount = m.get("amount") instanceof Number n ? n.doubleValue() : 0;
        o.createdDay = BlockadeRecord.lng(m.get("createdDay"), 0);
        o.expiresDay = BlockadeRecord.lng(m.get("expiresDay"), 0);
        o.status = BlockadeRecord.str(m.get("status"), "PENDING");
        o.peaceFramed = Boolean.TRUE.equals(m.get("peaceFramed"));
        return o;
    }
}
