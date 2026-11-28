package com.argutus.schemes.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §S3.2 outcome 2 / §S3.4: a suspicion record — the target learned a
 * scheme of a TYPE was running against them (the wound, not the
 * hand). suspectFaction is null when the hand is unknown. A record
 * naming a suspect makes a HUNT against that suspect
 * suspicion-backed (full pressure); no record = blind HUNT (R60).
 */
public final class SuspicionRec {
    public UUID faction;                  // the faction holding the suspicion (the target)
    public UUID suspectFaction;           // nullable
    public String schemeType = "";
    public long day;
    public String source = "";            // DISCOVERY_UNATTRIBUTED | ESPIONAGE_REPORT

    public SuspicionRec() {}

    public SuspicionRec(UUID faction, UUID suspectFaction, String schemeType, long day, String source) {
        this.faction = faction; this.suspectFaction = suspectFaction;
        this.schemeType = schemeType; this.day = day; this.source = source;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("faction", faction == null ? "" : faction.toString());
        m.put("suspectFaction", suspectFaction == null ? "" : suspectFaction.toString());
        m.put("schemeType", schemeType); m.put("day", day); m.put("source", source);
        return m;
    }

    public static SuspicionRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("faction") == null) return null;
        SuspicionRec r = new SuspicionRec();
        String f = Codec.str(m.get("faction"), "");
        if (!f.isBlank()) { try { r.faction = UUID.fromString(f); } catch (Exception e) { return null; } }
        String s = Codec.str(m.get("suspectFaction"), "");
        if (!s.isBlank()) { try { r.suspectFaction = UUID.fromString(s); } catch (Exception ignored) {} }
        r.schemeType = Codec.str(m.get("schemeType"), "");
        r.day = Codec.lng(m.get("day"), 0);
        r.source = Codec.str(m.get("source"), "");
        return r;
    }
}
