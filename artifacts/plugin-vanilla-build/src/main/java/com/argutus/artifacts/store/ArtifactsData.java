package com.argutus.artifacts.store;

import com.argutus.artifacts.logic.ParityRules;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.CommissionRec;
import com.argutus.artifacts.model.DisplayPointRec;
import com.argutus.artifacts.model.RansomOfferRec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The whole Artifacts state as a pure in-memory model (no Bukkit
 * types) so the codec and the manager's bookkeeping stay
 * unit-testable. ArtifactsStore persists it to artifacts.yml —
 * the registry record of SPEC A1.1 (the spec's artifacts.yml is
 * this plugin's data file).
 *
 * Extra state, all bookkeeping in the A6/A7/A8 sense:
 *   foundingOffers:    faction uuids offered the A1.4 catch-up
 *                      founding-regalia mint (prompted once,
 *                      un-nagged — the Justice law-pending pattern)
 *   possession:        artifactId -> "factionUuid|sinceMillis" —
 *                      the A8.3 R4 vesting clock for enemy
 *                      possession that has not yet become capture
 *   inheritancePending: artifactId -> heir key awaiting a claim
 *                      (A7.2 — the artifact changes hands when the
 *                      heir claims, at the same reset the money
 *                      waterfall runs beside)
 *   ritePending:       artifactId -> days of rite preparation left
 *                      (A9.3 — the rite is a project-grade expense
 *                      on the daily cycle, not an anvil click)
 *   ledger:            this plugin's own event lines for the
 *                      console status / records surfaces (the
 *                      Annals themselves live in ArgutusCore, A4.2)
 */
public final class ArtifactsData {
    public final List<ArtifactRec> artifacts = new ArrayList<>();
    public final List<CommissionRec> commissions = new ArrayList<>();
    public final List<RansomOfferRec> ransoms = new ArrayList<>();
    public final List<DisplayPointRec> displayPoints = new ArrayList<>();

    public final List<String> foundingOffers = new ArrayList<>();
    public final Map<String, String> possession = new LinkedHashMap<>();
    public final Map<String, String> inheritancePending = new LinkedHashMap<>();
    public final Map<String, Integer> ritePending = new LinkedHashMap<>();
    public final List<String> ledger = new ArrayList<>();

    public String lastDailyDate = "";
    public boolean catchUpDone;
    public int artifactSeq, commissionSeq, ransomSeq, pointSeq;

    // ---- lookups ----

    public ArtifactRec byId(String id) {
        if (id == null) return null;
        for (ArtifactRec r : artifacts) if (id.equals(r.id)) return r;
        return null;
    }

    /** Exact id, exact name (case-insensitive), then a unique name prefix — the command/hub resolver. */
    public ArtifactRec resolve(String nameOrId) {
        if (nameOrId == null || nameOrId.isBlank()) return null;
        ArtifactRec byId = byId(nameOrId.trim());
        if (byId != null) return byId;
        String q = nameOrId.trim().toLowerCase().replace('_', ' '); // tab completion cannot carry spaces
        for (ArtifactRec r : artifacts) if (r.name.equalsIgnoreCase(q)) return r;
        ArtifactRec found = null;
        for (ArtifactRec r : artifacts) if (r.name.toLowerCase().startsWith(q)) {
            if (found != null) return null; // ambiguous prefix resolves to nothing, never a guess
            found = r;
        }
        return found;
    }

    public CommissionRec commissionById(String id) {
        if (id == null) return null;
        for (CommissionRec r : commissions) if (id.equals(r.id)) return r;
        return null;
    }

    public RansomOfferRec ransomById(String id) {
        if (id == null) return null;
        for (RansomOfferRec r : ransoms) if (id.equals(r.id)) return r;
        return null;
    }

    public DisplayPointRec pointById(String id) {
        if (id == null) return null;
        for (DisplayPointRec r : displayPoints) if (id.equals(r.id)) return r;
        return null;
    }

    public DisplayPointRec pointByLabel(String ownerKey, String label) {
        if (label == null) return null;
        for (DisplayPointRec r : displayPoints)
            if (label.equalsIgnoreCase(r.label) && (ownerKey == null || ownerKey.equals(r.ownerKey))) return r;
        return null;
    }

    public DisplayPointRec pointHolding(String artifactId) {
        if (artifactId == null) return null;
        for (DisplayPointRec r : displayPoints) if (artifactId.equals(r.artifactId)) return r;
        return null;
    }

    public List<ArtifactRec> custodyOf(String custodianId) {
        List<ArtifactRec> out = new ArrayList<>();
        if (custodianId == null) return out;
        for (ArtifactRec r : artifacts) if (custodianId.equals(r.custodianId)) out.add(r);
        return out;
    }

    /** Display points owned by any of the given keys (a player's own key and their faction's key). */
    public List<DisplayPointRec> pointsOwnedBy(String... ownerKeys) {
        List<DisplayPointRec> out = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        if (ownerKeys != null) for (String k : ownerKeys) if (k != null && !k.isBlank()) keys.add(k);
        if (keys.isEmpty()) return out;
        for (DisplayPointRec r : displayPoints) if (keys.contains(r.ownerKey)) out.add(r);
        return out;
    }

    /** The faction scope (ParityRules.inFactionScope): bound to the faction OR custodied by it. */
    public List<ArtifactRec> factionScope(String factionId) {
        List<ArtifactRec> out = new ArrayList<>();
        if (factionId == null || factionId.isBlank()) return out;
        for (ArtifactRec r : artifacts)
            if (ParityRules.inFactionScope(r.boundId, r.custodianId, factionId)) out.add(r);
        return out;
    }

    // ---- the relic fact (A5.2 / Faith section F13.2 seam) ----

    private static String normLoc(String s) {
        return s == null ? "" : s.replace(';', ',').replace(" ", "").trim().toLowerCase();
    }

    private static boolean relicPresent(ArtifactRec r) {
        return "RELIC".equals(r.clazz) && !"LOST".equals(r.state) && !"DESTROYED".equals(r.state);
    }

    /**
     * The relic whose home-temple key matches (the label Faith's
     * canonization recorded, or a temple UUID string recorded the
     * same way), or whose custodian id is that key. Null when no
     * relic answers to the key.
     */
    public ArtifactRec relicAtTempleKey(String key) {
        if (key == null || key.isBlank()) return null;
        for (ArtifactRec r : artifacts) {
            if (!relicPresent(r)) continue;
            if (key.equalsIgnoreCase(r.homeTemple) || key.equals(r.custodianId)) return r;
        }
        return null;
    }

    /**
     * The relic resting at a world location ("world;x;y;z" in
     * Faith's locRef shape, or this plugin's "world,x,y,z"): its
     * home temple recorded as that location, its vault container
     * sitting there, or its display point standing there
     * (pointLocations maps point id -> location key). Null when
     * no relic rests at the location.
     */
    public ArtifactRec relicAtLocation(String locRef, Map<String, String> pointLocations) {
        String want = normLoc(locRef);
        if (want.isBlank()) return null;
        for (ArtifactRec r : artifacts) {
            if (!relicPresent(r)) continue;
            if (want.equals(normLoc(r.homeTemple))) return r;
            if ("CONTAINER".equals(r.custodianKind) && want.equals(normLoc(r.custodianId))) return r;
            if ("DISPLAY".equals(r.custodianKind) && pointLocations != null
                    && want.equals(normLoc(pointLocations.get(r.custodianId)))) return r;
        }
        return null;
    }

    // NOTE (1.0.6, pre-deploy audit PD-1): there is deliberately no
    // payer/payee-only browse filter here any more. Both browse legs
    // used to read one, which hid offers from rightful-side parties
    // the manager's party test admits (a faction officer on a
    // faction-keyed offer could act by text but saw no GUI row).
    // Browsing now reads ArtifactsManager.ransomOffersFor — the
    // isRansomParty set — so the browse set and the act set are
    // the same set by construction.

    // ---- codec ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> l1 = new ArrayList<>(); artifacts.forEach(r -> l1.add(r.toMap())); m.put("artifacts", l1);
        List<Map<String, Object>> l2 = new ArrayList<>(); commissions.forEach(r -> l2.add(r.toMap())); m.put("commissions", l2);
        List<Map<String, Object>> l3 = new ArrayList<>(); ransoms.forEach(r -> l3.add(r.toMap())); m.put("ransoms", l3);
        List<Map<String, Object>> l4 = new ArrayList<>(); displayPoints.forEach(r -> l4.add(r.toMap())); m.put("displayPoints", l4);
        m.put("foundingOffers", new ArrayList<>(foundingOffers));
        m.put("possession", new LinkedHashMap<>(possession));
        m.put("inheritancePending", new LinkedHashMap<>(inheritancePending));
        Map<String, Object> rp = new LinkedHashMap<>(); ritePending.forEach(rp::put); m.put("ritePending", rp);
        m.put("ledger", new ArrayList<>(ledger));
        m.put("lastDailyDate", lastDailyDate);
        m.put("catchUpDone", catchUpDone);
        m.put("artifactSeq", artifactSeq);
        m.put("commissionSeq", commissionSeq);
        m.put("ransomSeq", ransomSeq);
        m.put("pointSeq", pointSeq);
        return m;
    }

    public static ArtifactsData fromMap(Map<String, Object> m) {
        ArtifactsData d = new ArtifactsData();
        if (m == null) return d;
        for (Map<String, Object> r : mapList(m.get("artifacts"))) { ArtifactRec x = ArtifactRec.fromMap(r); if (x != null) d.artifacts.add(x); }
        for (Map<String, Object> r : mapList(m.get("commissions"))) { CommissionRec x = CommissionRec.fromMap(r); if (x != null) d.commissions.add(x); }
        for (Map<String, Object> r : mapList(m.get("ransoms"))) { RansomOfferRec x = RansomOfferRec.fromMap(r); if (x != null) d.ransoms.add(x); }
        for (Map<String, Object> r : mapList(m.get("displayPoints"))) { DisplayPointRec x = DisplayPointRec.fromMap(r); if (x != null) d.displayPoints.add(x); }
        strList(m.get("foundingOffers"), d.foundingOffers);
        strMap(m.get("possession"), d.possession);
        strMap(m.get("inheritancePending"), d.inheritancePending);
        if (m.get("ritePending") instanceof Map<?, ?> map) for (var e : map.entrySet())
            if (e.getValue() instanceof Number n) d.ritePending.put(String.valueOf(e.getKey()), n.intValue());
        strList(m.get("ledger"), d.ledger);
        d.lastDailyDate = m.get("lastDailyDate") == null ? "" : String.valueOf(m.get("lastDailyDate"));
        d.catchUpDone = Boolean.TRUE.equals(m.get("catchUpDone"));
        d.artifactSeq = intOf(m.get("artifactSeq"));
        d.commissionSeq = intOf(m.get("commissionSeq"));
        d.ransomSeq = intOf(m.get("ransomSeq"));
        d.pointSeq = intOf(m.get("pointSeq"));
        return d;
    }

    private static int intOf(Object o) { return o instanceof Number n ? n.intValue() : 0; }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object e : l) if (e instanceof Map<?, ?>) out.add((Map<String, Object>) e);
        return out;
    }

    private static void strList(Object o, List<String> into) {
        if (o instanceof List<?> l) for (Object e : l) if (e != null) into.add(String.valueOf(e));
    }

    private static void strMap(Object o, Map<String, String> into) {
        if (o instanceof Map<?, ?> map) for (var e : map.entrySet())
            into.put(String.valueOf(e.getKey()), e.getValue() == null ? "" : String.valueOf(e.getValue()));
    }
}
