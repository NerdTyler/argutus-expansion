package com.argutus.blockades.store;

import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
import com.argutus.blockades.model.RunRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The whole Blockades state as a pure in-memory model (no Bukkit
 * types) so the codec stays unit-testable - house pattern, mirrors
 * JusticeData. BlockadeStore persists it to blockades.yml.
 *
 *   grievance:  "neutralUuid|blockaderUuid" -> accumulated B9 steps
 *   immunity:   "blockaderUuid|targetUuid|warId" -> immunity-until day (B8.4)
 *   ledger:     gazette-tier event lines (imposition, breaking,
 *               buy-off, unfunded lifting - B11 theater; daily choke
 *               numbers are NEVER posted, they are read in the panel)
 */
public final class BlockadeData {
    public final List<BlockadeRecord> blockades = new ArrayList<>();
    public final List<BuyoffOffer> offers = new ArrayList<>();
    public final List<RunRec> runs = new ArrayList<>();
    public final List<String> ledger = new ArrayList<>();
    public final Map<String, Integer> grievance = new LinkedHashMap<>();
    public final Map<String, Long> immunity = new LinkedHashMap<>();

    public String lastDailyDate = "";
    public int blockadeSeq, offerSeq, runSeq;

    // ---- lookups ----

    public BlockadeRecord byId(String id) {
        if (id == null) return null;
        for (BlockadeRecord r : blockades) if (id.equals(r.id)) return r;
        return null;
    }

    public BuyoffOffer offerById(String id) {
        if (id == null) return null;
        for (BuyoffOffer o : offers) if (id.equals(o.id)) return o;
        return null;
    }

    /** Open records against one port (separate pairwise wars stay separate records - B2). */
    public List<BlockadeRecord> openAgainstPort(String portId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : blockades) if (r.open() && r.targetPortId.equals(portId)) out.add(r);
        return out;
    }

    public List<BlockadeRecord> openBy(UUID blockader) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : blockades) if (r.open() && blockader.equals(r.blockader)) out.add(r);
        return out;
    }

    public List<BlockadeRecord> openAgainst(UUID targetFaction) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : blockades) if (r.open() && targetFaction.equals(r.targetFaction)) out.add(r);
        return out;
    }

    /** The open record of one war (war-death cleanup closes every record under a dead warId - B8.2). */
    public List<BlockadeRecord> openUnderWar(String warId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : blockades) if (r.open() && r.warId.equals(warId)) out.add(r);
        return out;
    }

    /**
     * Settlement lift selection + closure (B8.4, FIRST door): every OPEN
     * record under warId held by blockader closes with the settlement
     * cause on the given day - TRANSIT, ACTIVE and DECAYING alike.
     * warId is the Factions pair key, the same key commit() stamps on
     * records from FactionsHook.WarInfo, so the match is exact string
     * equality plus blockader equality. Pure (no Bukkit) so the
     * matching contract stays unit-testable at this layer; the manager
     * adds gazette + save. Idempotent: CLOSED records never match
     * again, so a repeat lift returns an empty list.
     */
    public List<BlockadeRecord> liftForWar(String warId, UUID blockader, long day) {
        List<BlockadeRecord> lifted = new ArrayList<>();
        if (warId == null || blockader == null) return lifted;
        for (BlockadeRecord r : blockades) {
            if (r.open() && warId.equals(r.warId) && blockader.equals(r.blockader)) {
                r.state = "CLOSED";
                r.closedReason = "settlement";
                r.closedDay = day;
                lifted.add(r);
            }
        }
        return lifted;
    }

    public static String grievanceKey(UUID neutral, UUID blockader) { return neutral + "|" + blockader; }
    public static String immunityKey(UUID blockader, UUID target, String warId) { return blockader + "|" + target + "|" + warId; }

    // ---- codec ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> bs = new ArrayList<>();
        for (BlockadeRecord r : blockades) bs.add(r.toMap());
        m.put("blockades", bs);
        List<Map<String, Object>> os = new ArrayList<>();
        for (BuyoffOffer o : offers) os.add(o.toMap());
        m.put("offers", os);
        List<Map<String, Object>> rs = new ArrayList<>();
        for (RunRec r : runs) rs.add(r.toMap());
        m.put("runs", rs);
        m.put("ledger", new ArrayList<>(ledger));
        m.put("grievance", new LinkedHashMap<>(grievance));
        Map<String, Object> imm = new LinkedHashMap<>();
        immunity.forEach((k, v) -> imm.put(k, v));
        m.put("immunity", imm);
        m.put("lastDailyDate", lastDailyDate);
        m.put("blockadeSeq", blockadeSeq); m.put("offerSeq", offerSeq); m.put("runSeq", runSeq);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static BlockadeData fromMap(Map<String, Object> m) {
        BlockadeData d = new BlockadeData();
        if (m == null) return d;
        if (m.get("blockades") instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> mm) { BlockadeRecord r = BlockadeRecord.fromMap((Map<String, Object>) mm); if (r != null) d.blockades.add(r); }
        if (m.get("offers") instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> mm) { BuyoffOffer r = BuyoffOffer.fromMap((Map<String, Object>) mm); if (r != null) d.offers.add(r); }
        if (m.get("runs") instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> mm) { RunRec r = RunRec.fromMap((Map<String, Object>) mm); if (r != null) d.runs.add(r); }
        if (m.get("ledger") instanceof List<?> list) for (Object o : list) if (o != null) d.ledger.add(String.valueOf(o));
        if (m.get("grievance") instanceof Map<?, ?> gm) for (var e : gm.entrySet())
            if (e.getValue() instanceof Number n) d.grievance.put(String.valueOf(e.getKey()), n.intValue());
        if (m.get("immunity") instanceof Map<?, ?> im) for (var e : im.entrySet())
            if (e.getValue() instanceof Number n) d.immunity.put(String.valueOf(e.getKey()), n.longValue());
        d.lastDailyDate = m.get("lastDailyDate") == null ? "" : String.valueOf(m.get("lastDailyDate"));
        d.blockadeSeq = m.get("blockadeSeq") instanceof Number n ? n.intValue() : 0;
        d.offerSeq = m.get("offerSeq") instanceof Number n ? n.intValue() : 0;
        d.runSeq = m.get("runSeq") instanceof Number n ? n.intValue() : 0;
        return d;
    }
}
