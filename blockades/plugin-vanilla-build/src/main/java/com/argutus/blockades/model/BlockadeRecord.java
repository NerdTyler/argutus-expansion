package com.argutus.blockades.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * B3.2: a blockade is a child of the war. Persisted by THIS plugin in
 * blockades.yml keyed by warId (the standalone-plugin build of the
 * spec - B14's design home was Factions' factions.yml; see README's
 * deviation note). When the war ends, every record under it closes
 * the same cycle (B8.2) - no orphaned blockade state.
 *
 * Pooling (R69): ONE record, many contributors. Each ShipCommit
 * carries its contributing faction; upkeep splits by hull; command
 * responsibility stays personal per hull; the issuing faction holds
 * the record's war-level decisions.
 */
public final class BlockadeRecord {

    /** One committed hull. contributor = the faction that owns/funds it (hirer for R70 mercenary hulls). */
    public static final class ShipCommit {
        public String shipId = "";
        public String shipName = "";
        public int tier = 1;
        public UUID contributor;
        public boolean mercenary;   // R70: hired under a BLOCKADE SERVICE contract, commits as the hirer's contribution
        public boolean funded = true;

        public ShipCommit() {}

        public ShipCommit(String shipId, String shipName, int tier, UUID contributor, boolean mercenary) {
            this.shipId = shipId; this.shipName = shipName; this.tier = tier;
            this.contributor = contributor; this.mercenary = mercenary;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("shipId", shipId); m.put("shipName", shipName); m.put("tier", tier);
            m.put("contributor", String.valueOf(contributor)); m.put("mercenary", mercenary); m.put("funded", funded);
            return m;
        }

        public static ShipCommit fromMap(Map<String, Object> m) {
            if (m == null || m.get("shipId") == null) return null;
            ShipCommit s = new ShipCommit();
            s.shipId = String.valueOf(m.get("shipId"));
            s.shipName = str(m.get("shipName"), "");
            s.tier = (int) lng(m.get("tier"), 1);
            try { s.contributor = UUID.fromString(String.valueOf(m.get("contributor"))); } catch (Exception e) { s.contributor = null; }
            s.mercenary = Boolean.TRUE.equals(m.get("mercenary"));
            s.funded = !Boolean.FALSE.equals(m.get("funded"));
            return s;
        }
    }

    public String id = "";
    public String warId = "";
    public UUID blockader;        // issuing authority faction (the pool's holder when pooled)
    public UUID targetFaction;
    public String targetPortId = "";
    public String targetPortName = "";
    public final List<ShipCommit> ships = new ArrayList<>();
    public int crews;             // total enlisted citizens committed (B2.4)
    public long committedDay;
    public long arrivalDay;       // day the last committed ship arrives (B3.1)
    public String state = "TRANSIT"; // TRANSIT / ACTIVE / DECAYING / CLOSED
    public long upkeepPaidDays;
    public boolean pooled;
    public String closedReason = ""; // broken / recalled / buyoff / settlement / unfunded / war-ended / admin
    public long closedDay;
    public double lastEffectiveness;

    public BlockadeRecord() {}

    public boolean open() { return !"CLOSED".equals(state); }

    /**
     * On station: arrived and holding - ACTIVE, or DECAYING down the
     * B5 ladder. The one state pair effectiveness (B4) and neutral
     * grievance (B9) judge by; named once here (1.0.11) instead of
     * repeating the two string tests at every call site.
     */
    public boolean onStation() { return "ACTIVE".equals(state) || "DECAYING".equals(state); }

    /** Funded hulls on station (the DECAYING ladder un-funds hulls; they sail home). */
    public int fundedShips() { int n = 0; for (ShipCommit s : ships) if (s.funded) n++; return n; }

    public List<Integer> fundedTiers() {
        List<Integer> out = new ArrayList<>();
        for (ShipCommit s : ships) if (s.funded) out.add(s.tier);
        return out;
    }

    /** Contributors of a pool (or the single blockader): distinct factions with hulls in this record. */
    public List<UUID> contributors() {
        List<UUID> out = new ArrayList<>();
        for (ShipCommit s : ships) if (s.contributor != null && !out.contains(s.contributor)) out.add(s.contributor);
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("warId", warId);
        m.put("blockader", String.valueOf(blockader)); m.put("targetFaction", String.valueOf(targetFaction));
        m.put("targetPortId", targetPortId); m.put("targetPortName", targetPortName);
        List<Map<String, Object>> ss = new ArrayList<>();
        for (ShipCommit s : ships) ss.add(s.toMap());
        m.put("ships", ss);
        m.put("crews", crews); m.put("committedDay", committedDay); m.put("arrivalDay", arrivalDay);
        m.put("state", state); m.put("upkeepPaidDays", upkeepPaidDays); m.put("pooled", pooled);
        m.put("closedReason", closedReason); m.put("closedDay", closedDay); m.put("lastEffectiveness", lastEffectiveness);
        return m;
    }

    public static BlockadeRecord fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        BlockadeRecord r = new BlockadeRecord();
        r.id = String.valueOf(m.get("id"));
        r.warId = str(m.get("warId"), "");
        try { r.blockader = UUID.fromString(String.valueOf(m.get("blockader"))); } catch (Exception e) { return null; }
        try { r.targetFaction = UUID.fromString(String.valueOf(m.get("targetFaction"))); } catch (Exception e) { return null; }
        r.targetPortId = str(m.get("targetPortId"), "");
        r.targetPortName = str(m.get("targetPortName"), "");
        if (m.get("ships") instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> sm) { ShipCommit s = ShipCommit.fromMap(cast(sm)); if (s != null) r.ships.add(s); }
        r.crews = (int) lng(m.get("crews"), 0);
        r.committedDay = lng(m.get("committedDay"), 0);
        r.arrivalDay = lng(m.get("arrivalDay"), 0);
        r.state = str(m.get("state"), "TRANSIT");
        r.upkeepPaidDays = lng(m.get("upkeepPaidDays"), 0);
        r.pooled = Boolean.TRUE.equals(m.get("pooled"));
        r.closedReason = str(m.get("closedReason"), "");
        r.closedDay = lng(m.get("closedDay"), 0);
        r.lastEffectiveness = m.get("lastEffectiveness") instanceof Number n ? n.doubleValue() : 0;
        return r;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) { return (Map<String, Object>) m; }

    public static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    public static long lng(Object o, long def) { return o instanceof Number n ? n.longValue() : def; }
}
