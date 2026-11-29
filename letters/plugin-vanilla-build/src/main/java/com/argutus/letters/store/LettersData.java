package com.argutus.letters.store;

import com.argutus.letters.logic.LetterMath;
import com.argutus.letters.model.LetterRec;
import com.argutus.letters.model.SealRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The whole Letters state as a pure in-memory model (no Bukkit types)
 * so the codec stays unit-testable. LettersStore persists it to
 * letters.yml (§L1: ALL state lives in Letters' own store — letter
 * records, courier assignments, the seal registry; Letters writes to
 * NO other plugin's store).
 *
 * String ledgers (house pattern):
 *   ledger:  append-only event lines — voiding writes a SECOND line
 *            answering the first, never an edit (§L7.4/§L15: the pair
 *            stands in the record forever, like Crown's ledger).
 *   mailboxes: player uuid -> "world,x,y,z" designated mailbox chest (§L6.4)
 *   deskChests: faction uuid -> "world,x,y,z" post-desk chest (§L5.1/§L6.4)
 */
public final class LettersData {
    public final List<LetterRec> letters = new ArrayList<>();
    public final List<SealRec> seals = new ArrayList<>();
    public final List<String> ledger = new ArrayList<>();
    public final Map<String, String> mailboxes = new LinkedHashMap<>();
    public final Map<String, String> deskChests = new LinkedHashMap<>();

    public String lastDailyDate = "";
    public int letterSeq;

    // ---- MED-9 (audit 2026-11-28): PERSISTED delivery state ----
    // Before 1.0.1 these lived only in LettersManager memory, so a
    // restart re-rolled intercepts for in-transit letters (a letter
    // that already passed unseen could be seized after the fact, with
    // ledger/grievance effects double-firing) and let claimBook issue
    // a SECOND physical copy of an already-claimed book (duplication).
    // Now they live here, in the store: an intercept outcome is rolled
    // at most once ever, a claimed book stays claimed, and the route
    // legs an intercept roll reads survive restart too.
    // Migration: saves written before 1.0.1 simply lack these keys —
    // fromMap defaults them EMPTY (the pre-fix in-memory behavior), so
    // no outcome for a letter already delivered is retroactively
    // changed; letters dispatched after the fix accumulate the state.
    public final Set<String> interceptResolved = new LinkedHashSet<>();
    public final Set<String> bookClaimed = new LinkedHashSet<>();
    /** letter id -> route legs, each encoded "distanceBlocks:MODE" (§L6.1). */
    public final Map<String, List<String>> routes = new LinkedHashMap<>();

    /** Route legs for a letter, decoded; empty when none were persisted. */
    public List<LetterMath.Leg> routeLegs(String letterId) {
        List<String> enc = routes.get(letterId);
        if (enc == null) return List.of();
        List<LetterMath.Leg> out = new ArrayList<>();
        for (String s : enc) {
            int i = s == null ? -1 : s.lastIndexOf(':');
            if (i <= 0) continue;
            try {
                out.add(new LetterMath.Leg(Double.parseDouble(s.substring(0, i)),
                        LetterMath.Mode.valueOf(s.substring(i + 1))));
            } catch (IllegalArgumentException ignored) {}
        }
        return out;
    }

    /** Persist route legs for a letter (encoded "distanceBlocks:MODE"). */
    public void putRouteLegs(String letterId, List<LetterMath.Leg> legs) {
        List<String> enc = new ArrayList<>();
        for (LetterMath.Leg leg : legs) enc.add(leg.distanceBlocks() + ":" + leg.mode().name());
        routes.put(letterId, enc);
    }

    // ---- lookups ----
    public LetterRec byId(String id) {
        if (id == null) return null;
        for (LetterRec r : letters) if (id.equals(r.id)) return r;
        return null;
    }

    public SealRec sealOf(String ownerKey) {
        if (ownerKey == null) return null;
        for (SealRec s : seals) if (ownerKey.equals(s.ownerKey)) return s;
        return null;
    }

    public List<LetterRec> inTransit() {
        List<LetterRec> out = new ArrayList<>();
        for (LetterRec r : letters) if ("IN_TRANSIT".equals(r.state) || "INTERCEPTED_READ".equals(r.state)) out.add(r);
        return out;
    }

    public List<LetterRec> deliveredTo(String recipientKey, UUID recipientFaction) {
        List<LetterRec> out = new ArrayList<>();
        for (LetterRec r : letters) {
            if (!"DELIVERED".equals(r.state)) continue;
            if (recipientKey != null && recipientKey.equals(r.recipientKey)) out.add(r);
            else if (recipientFaction != null && recipientFaction.equals(r.recipientFaction)) out.add(r);
        }
        return out;
    }

    public int decoysOf(String parentDispatch) {
        int n = 0;
        for (LetterRec r : letters) if (r.decoy && parentDispatch.equals(r.parentDispatch)
                && ("DRAFT".equals(r.state) || "IN_TRANSIT".equals(r.state) || "INTERCEPTED_READ".equals(r.state))) n++;
        return n;
    }

    /** Append-only (§L15): lines are added, never edited or removed by any code path here. */
    public void appendLedger(String line) { ledger.add(line); }

    // ---- codec ----
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> ls = new ArrayList<>();
        for (LetterRec r : letters) ls.add(r.toMap());
        m.put("letters", ls);
        List<Map<String, Object>> ss = new ArrayList<>();
        for (SealRec s : seals) ss.add(s.toMap());
        m.put("seals", ss);
        m.put("ledger", new ArrayList<>(ledger));
        m.put("mailboxes", new LinkedHashMap<>(mailboxes));
        m.put("deskChests", new LinkedHashMap<>(deskChests));
        m.put("lastDailyDate", lastDailyDate);
        m.put("letterSeq", letterSeq);
        m.put("interceptResolved", new ArrayList<>(interceptResolved));
        m.put("bookClaimed", new ArrayList<>(bookClaimed));
        Map<String, Object> rt = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : routes.entrySet()) rt.put(e.getKey(), new ArrayList<>(e.getValue()));
        m.put("routes", rt);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static LettersData fromMap(Map<String, Object> m) {
        LettersData d = new LettersData();
        if (m == null) return d;
        Object ls = m.get("letters");
        if (ls instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> map) { LetterRec r = LetterRec.fromMap((Map<String, Object>) map); if (r != null) d.letters.add(r); }
        Object ss = m.get("seals");
        if (ss instanceof List<?> list) for (Object o : list)
            if (o instanceof Map<?, ?> map) { SealRec r = SealRec.fromMap((Map<String, Object>) map); if (r != null) d.seals.add(r); }
        Object led = m.get("ledger");
        if (led instanceof List<?> list) for (Object o : list) if (o != null) d.ledger.add(String.valueOf(o));
        for (String key : new String[]{"mailboxes", "deskChests"}) {
            Object v = m.get(key);
            if (v instanceof Map<?, ?> map) {
                Map<String, String> target = key.equals("mailboxes") ? d.mailboxes : d.deskChests;
                for (Map.Entry<?, ?> e : map.entrySet()) target.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
        }
        d.lastDailyDate = LetterRec.str(m.get("lastDailyDate"), "");
        d.letterSeq = (int) LetterRec.lng(m.get("letterSeq"), 0);
        // MED-9: absent keys (pre-1.0.1 saves) default EMPTY — see field note.
        for (String key : new String[]{"interceptResolved", "bookClaimed"}) {
            Object v = m.get(key);
            if (v instanceof List<?> list) {
                Set<String> target = key.equals("interceptResolved") ? d.interceptResolved : d.bookClaimed;
                for (Object o : list) if (o != null) target.add(String.valueOf(o));
            }
        }
        Object rt = m.get("routes");
        if (rt instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                List<String> legs = new ArrayList<>();
                if (e.getValue() instanceof List<?> list) for (Object o : list) if (o != null) legs.add(String.valueOf(o));
                d.routes.put(String.valueOf(e.getKey()), legs);
            }
        }
        return d;
    }
}
