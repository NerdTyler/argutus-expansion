package com.argutus.schemes.store;

import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import com.argutus.schemes.model.SuspicionRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The whole Schemes state as a pure in-memory model (no Bukkit
 * types) so the codec and the engine's bookkeeping stay
 * unit-testable (house pattern, cf. JusticeData). SchemesStore
 * persists it to schemes.yml.
 *
 * String ledgers (house pattern):
 *   ledger:           internal event lines (starts, executions, outcomes)
 *   annals:           §S3.3 — EXPOSED schemes only; unexposed schemes
 *                     are never Annals-entered as schemes
 *   grievances:       evidence-backed diplomatic facts (§S3.3, §S5)
 *   evidenceRecords:  §S9.1 intake lines mirrored to Justice when present
 *   legitimacyEvents: Crown §C4 ledger events FILED by this plugin
 *                     (cause + size + target) — events, never values (§S0)
 *   casusBelli:       standing CB records (incl. the R55 annexation-grade
 *                     forgery CB, war goal NOT limited to the stolen land)
 *   flavorEvents:     §S10 NPC→player offensive "schemes" — gazette/briefing
 *                     flavor only, no state, no effect, ever
 *   deaths:           citizen deaths caused by executed assassinations (§S7.3)
 * Maps:
 *   accessGrants:     seam-bridge §25.11 access ("schemer->target" -> level)
 *                     used only when the live espionage hooks are absent
 *   ciPosture:        seam-bridge counter-intelligence posture per faction
 *   legitimacyMirror: seam-bridge legitimacy reading used by Undermine's
 *                     floor math only when Crown is absent (a mirror for
 *                     the tick's floor check, never a written value)
 *   inoculationUntil: §S5 court-wide inoculation windows per faction
 *   crownProjects:    seam-bridge §C2 fabrication-project claim keys per
 *                     faction, used for the R58 XOR only when Crown's own
 *                     fabrication store cannot be read reflectively
 */
public final class SchemesData {
    public final List<SchemeRec> schemes = new ArrayList<>();
    public final List<NotableRec> notables = new ArrayList<>();
    public final List<SuspicionRec> suspicions = new ArrayList<>();

    public final List<String> ledger = new ArrayList<>();
    public final List<String> annals = new ArrayList<>();
    public final List<String> grievances = new ArrayList<>();
    public final List<String> evidenceRecords = new ArrayList<>();
    public final List<String> legitimacyEvents = new ArrayList<>();
    public final List<String> casusBelli = new ArrayList<>();
    public final List<String> flavorEvents = new ArrayList<>();
    public final List<String> deaths = new ArrayList<>();

    public final Map<String, String> accessGrants = new LinkedHashMap<>();
    public final Map<String, Double> ciPosture = new LinkedHashMap<>();
    public final Map<String, Double> legitimacyMirror = new LinkedHashMap<>();
    public final Map<String, Long> inoculationUntil = new LinkedHashMap<>();
    public final Map<String, String> crownProjects = new LinkedHashMap<>();

    public String lastDailyDate = "";
    public int schemeSeq;

    // ---- lookups ----

    public SchemeRec schemeById(String id) {
        if (id == null) return null;
        for (SchemeRec r : schemes) if (id.equals(r.id)) return r;
        return null;
    }

    public NotableRec notableByKey(String key) {
        if (key == null) return null;
        for (NotableRec r : notables) if (key.equals(r.key)) return r;
        return null;
    }

    public List<SchemeRec> activeOf(UUID schemerFaction) {
        List<SchemeRec> out = new ArrayList<>();
        for (SchemeRec r : schemes) if (r.active() && schemerFaction != null && schemerFaction.equals(r.schemerFaction)) out.add(r);
        return out;
    }

    public int activeCount(UUID schemerFaction) { return activeOf(schemerFaction).size(); }

    public boolean duplicateTypeTarget(UUID schemerFaction, String type, UUID targetFaction) {
        for (SchemeRec r : schemes) {
            if (!r.active() || r.flavorOnly) continue;
            if (schemerFaction.equals(r.schemerFaction) && type.equals(r.type)
                    && targetFaction != null && targetFaction.equals(r.targetFaction)) return true;
        }
        return false;
    }

    /** Active HUNTs run BY hunterFaction AGAINST schemerFaction (or unspecified hunts, which press everyone weaker). */
    public List<SchemeRec> huntsAgainst(UUID hunterFaction, UUID schemerFaction) {
        List<SchemeRec> out = new ArrayList<>();
        for (SchemeRec r : schemes) {
            if (!r.active() || !r.isHunt() || r.flavorOnly) continue;
            if (!hunterFaction.equals(r.schemerFaction)) continue;
            if (r.targetFaction == null || r.targetFaction.equals(schemerFaction)) out.add(r);
        }
        return out;
    }

    public boolean hasSuspicion(UUID faction, UUID suspectFaction) {
        for (SuspicionRec s : suspicions)
            if (faction != null && faction.equals(s.faction) && suspectFaction != null && suspectFaction.equals(s.suspectFaction)) return true;
        return false;
    }

    public List<SuspicionRec> suspicionsOf(UUID faction) {
        List<SuspicionRec> out = new ArrayList<>();
        for (SuspicionRec s : suspicions) if (faction != null && faction.equals(s.faction)) out.add(s);
        return out;
    }

    public boolean inoculated(UUID faction, long today) {
        Long until = faction == null ? null : inoculationUntil.get(faction.toString());
        return until != null && today <= until;
    }

    public String accessGrant(UUID schemer, UUID target) {
        if (schemer == null || target == null) return "";
        return accessGrants.getOrDefault(schemer + "->" + target, "");
    }

    public boolean crownProjectActive(UUID faction, String claimKey) {
        if (faction == null || claimKey == null) return false;
        String v = crownProjects.get(faction.toString());
        return v != null && v.contains(claimKey);
    }

    // ---- codec ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> l1 = new ArrayList<>(); schemes.forEach(r -> l1.add(r.toMap())); m.put("schemes", l1);
        List<Map<String, Object>> l2 = new ArrayList<>(); notables.forEach(r -> l2.add(r.toMap())); m.put("notables", l2);
        List<Map<String, Object>> l3 = new ArrayList<>(); suspicions.forEach(r -> l3.add(r.toMap())); m.put("suspicions", l3);
        m.put("ledger", new ArrayList<>(ledger));
        m.put("annals", new ArrayList<>(annals));
        m.put("grievances", new ArrayList<>(grievances));
        m.put("evidenceRecords", new ArrayList<>(evidenceRecords));
        m.put("legitimacyEvents", new ArrayList<>(legitimacyEvents));
        m.put("casusBelli", new ArrayList<>(casusBelli));
        m.put("flavorEvents", new ArrayList<>(flavorEvents));
        m.put("deaths", new ArrayList<>(deaths));
        m.put("accessGrants", new LinkedHashMap<>(accessGrants));
        m.put("ciPosture", new LinkedHashMap<>(ciPosture));
        m.put("legitimacyMirror", new LinkedHashMap<>(legitimacyMirror));
        m.put("inoculationUntil", new LinkedHashMap<>(inoculationUntil));
        m.put("crownProjects", new LinkedHashMap<>(crownProjects));
        m.put("lastDailyDate", lastDailyDate);
        m.put("schemeSeq", schemeSeq);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static SchemesData fromMap(Map<String, Object> m) {
        SchemesData d = new SchemesData();
        if (m == null) return d;
        for (Map<String, Object> r : mapList(m.get("schemes"))) { SchemeRec x = SchemeRec.fromMap(r); if (x != null) d.schemes.add(x); }
        for (Map<String, Object> r : mapList(m.get("notables"))) { NotableRec x = NotableRec.fromMap(r); if (x != null) d.notables.add(x); }
        for (Map<String, Object> r : mapList(m.get("suspicions"))) { SuspicionRec x = SuspicionRec.fromMap(r); if (x != null) d.suspicions.add(x); }
        d.ledger.addAll(strList(m.get("ledger")));
        d.annals.addAll(strList(m.get("annals")));
        d.grievances.addAll(strList(m.get("grievances")));
        d.evidenceRecords.addAll(strList(m.get("evidenceRecords")));
        d.legitimacyEvents.addAll(strList(m.get("legitimacyEvents")));
        d.casusBelli.addAll(strList(m.get("casusBelli")));
        d.flavorEvents.addAll(strList(m.get("flavorEvents")));
        d.deaths.addAll(strList(m.get("deaths")));
        if (m.get("accessGrants") instanceof Map<?, ?> mm) mm.forEach((k, v) -> d.accessGrants.put(String.valueOf(k), String.valueOf(v)));
        if (m.get("ciPosture") instanceof Map<?, ?> mm) mm.forEach((k, v) -> { if (v instanceof Number n) d.ciPosture.put(String.valueOf(k), n.doubleValue()); });
        if (m.get("legitimacyMirror") instanceof Map<?, ?> mm) mm.forEach((k, v) -> { if (v instanceof Number n) d.legitimacyMirror.put(String.valueOf(k), n.doubleValue()); });
        if (m.get("inoculationUntil") instanceof Map<?, ?> mm) mm.forEach((k, v) -> { if (v instanceof Number n) d.inoculationUntil.put(String.valueOf(k), n.longValue()); });
        if (m.get("crownProjects") instanceof Map<?, ?> mm) mm.forEach((k, v) -> d.crownProjects.put(String.valueOf(k), String.valueOf(v)));
        d.lastDailyDate = m.get("lastDailyDate") == null ? "" : String.valueOf(m.get("lastDailyDate"));
        d.schemeSeq = m.get("schemeSeq") instanceof Number n ? n.intValue() : 0;
        return d;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> list) for (Object e : list) if (e instanceof Map<?, ?> mm) out.add((Map<String, Object>) mm);
        return out;
    }

    private static List<String> strList(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> list) for (Object e : list) if (e != null) out.add(String.valueOf(e));
        return out;
    }
}
