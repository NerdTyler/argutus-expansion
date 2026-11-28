package com.argutus.artifacts.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One artifact's registry record (SPEC A1.1) — the facts about a
 * PHYSICAL item in the world. The registry records facts; it never
 * replaces the world (A0.1): if the item is not somewhere in the
 * world, the artifact is LOST (A9.2). The physical item carries
 * this record's id in its persistent data; the binding is the id,
 * never the visible name (names can be anvil-copied, ids cannot be
 * player-forged).
 *
 * The display name is minted at creation and renameable only by a
 * Crown-class event (coronation, canonization, united-kingdom
 * merge) — casual renames do not exist, so this record has no
 * rename path outside the manager's crown-event method.
 *
 * TROPHY (A1.2) is a custody layer on the original class, never a
 * class of its own: the loser's regalia in your hall is still
 * their regalia — {@code trophy} flags the layer, {@code clazz}
 * keeps the truth.
 */
public final class ArtifactRec {
    public String id;                                  // UUID string; also the item's PDC binding
    public String name = "";                           // minted name (A1.1)
    public String clazz = "MASTERWORK";                // REGALIA | RELIC | MASTERWORK | PRIZE
    public String material = "IRON_SWORD";             // base item captured at mint (A1.1)
    public String mintPath = "";                       // COMMISSION | CANONIZATION | DISCOVERY | TOURNAMENT | SEEDED | ADMIN | GREAT_WORK
    public String mintedBy = "";                       // maker (smith / officiant / host)
    public String mintedFor = "";                      // commissioner label
    public String boundKind = "NONE";                  // FACTION | LINE | FAITH | PERSON | NONE
    public String boundId = "";                        // faction uuid / line id / faith id / person key
    public long mintDay;
    public double mintBandStart;                       // A3.1: maker/material starting fame
    public String state = "HELD";                      // HELD | VAULTED | DISPLAYED | IN_TRANSIT | ESCROW | LOST | DESTROYED
    public String custodianKind = "NONE";              // PLAYER | CITIZEN | FACTION | FAITH | DISPLAY | CONTAINER | DROPPED | NONE
    public String custodianId = "";                    // player uuid / citizen key / faction uuid / faith id / point id / world,x,y,z
    public String custodianLabel = "";                 // custody-level description (A2.2 — never live coordinates of a person)
    public long custodySinceDay;
    public long lastSeenDay;
    public boolean sanctified;                         // A9.3 rite of preservation: indestructible, still stealable
    public boolean trophy;                             // A1.2 trophy layer (captured and displayed by a captor)
    public boolean rightfulCustody = true;             // false while stolen / captured / unvested enemy possession
    public String homeTemple = "";                     // RELIC: the temple of its canonization event (A3.2)
    public final List<ProvenanceEntry> provenance = new ArrayList<>();
    public final List<String> holders = new ArrayList<>(); // distinct custodian keys, in order — a fame input (A10)

    public ArtifactRec() {}

    /** The ONLY way history grows (I3): append. There is no edit or remove path, by design. */
    public void addEntry(String kind, long day, String actor, String detail) {
        provenance.add(new ProvenanceEntry(kind, day, actor == null ? "" : actor, detail == null ? "" : detail));
    }

    public void noteHolder(String custodianKey) {
        if (custodianKey != null && !custodianKey.isBlank() && !holders.contains(custodianKey)) holders.add(custodianKey);
    }

    public List<String> entryKinds() {
        List<String> out = new ArrayList<>();
        for (ProvenanceEntry e : provenance) out.add(e.kind);
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("clazz", clazz);
        m.put("material", material);
        m.put("mintPath", mintPath);
        m.put("mintedBy", mintedBy);
        m.put("mintedFor", mintedFor);
        m.put("boundKind", boundKind);
        m.put("boundId", boundId);
        m.put("mintDay", mintDay);
        m.put("mintBandStart", mintBandStart);
        m.put("state", state);
        m.put("custodianKind", custodianKind);
        m.put("custodianId", custodianId);
        m.put("custodianLabel", custodianLabel);
        m.put("custodySinceDay", custodySinceDay);
        m.put("lastSeenDay", lastSeenDay);
        m.put("sanctified", sanctified);
        m.put("trophy", trophy);
        m.put("rightfulCustody", rightfulCustody);
        m.put("homeTemple", homeTemple);
        List<Map<String, Object>> prov = new ArrayList<>();
        for (ProvenanceEntry e : provenance) prov.add(e.toMap());
        m.put("provenance", prov);
        m.put("holders", new ArrayList<>(holders));
        return m;
    }

    @SuppressWarnings("unchecked")
    public static ArtifactRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        ArtifactRec r = new ArtifactRec();
        r.id = String.valueOf(m.get("id"));
        r.name = str(m.get("name"), "");
        r.clazz = str(m.get("clazz"), "MASTERWORK");
        r.material = str(m.get("material"), "IRON_SWORD");
        r.mintPath = str(m.get("mintPath"), "");
        r.mintedBy = str(m.get("mintedBy"), "");
        r.mintedFor = str(m.get("mintedFor"), "");
        r.boundKind = str(m.get("boundKind"), "NONE");
        r.boundId = str(m.get("boundId"), "");
        r.mintDay = lng(m.get("mintDay"), 0);
        r.mintBandStart = dbl(m.get("mintBandStart"), 0);
        r.state = str(m.get("state"), "HELD");
        r.custodianKind = str(m.get("custodianKind"), "NONE");
        r.custodianId = str(m.get("custodianId"), "");
        r.custodianLabel = str(m.get("custodianLabel"), "");
        r.custodySinceDay = lng(m.get("custodySinceDay"), 0);
        r.lastSeenDay = lng(m.get("lastSeenDay"), 0);
        r.sanctified = Boolean.TRUE.equals(m.get("sanctified"));
        r.trophy = Boolean.TRUE.equals(m.get("trophy"));
        r.rightfulCustody = !Boolean.FALSE.equals(m.get("rightfulCustody"));
        r.homeTemple = str(m.get("homeTemple"), "");
        if (m.get("provenance") instanceof List<?> l) for (Object o : l)
            if (o instanceof Map<?, ?> mm) { ProvenanceEntry e = ProvenanceEntry.fromMap((Map<String, Object>) mm); if (e != null) r.provenance.add(e); }
        if (m.get("holders") instanceof List<?> l) for (Object o : l) if (o != null) r.holders.add(String.valueOf(o));
        return r;
    }

    static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    static long lng(Object o, long def) { return o instanceof Number n ? n.longValue() : def; }
    static double dbl(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }
}
