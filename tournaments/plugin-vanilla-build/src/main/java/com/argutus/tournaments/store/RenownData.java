package com.argutus.tournaments.store;

import com.argutus.tournaments.model.RenownRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The SHARED renown store (ruling R32, §T8): one record per person,
 * read and written by BOTH servers — the races/wallet pattern, where
 * a single YAML file is shared between the two servers' data dirs
 * (bind-mounted at deploy time). Discipline mirrors the ArgutusCore
 * per-player fix: load fresh before a write, save on change, so a
 * record updated on the other server is never clobbered by a stale
 * in-memory copy.
 */
public final class RenownData {
    public final List<RenownRec> records = new ArrayList<>();

    public RenownRec of(String personKey) {
        if (personKey == null) return null;
        for (RenownRec r : records) if (personKey.equals(r.personKey)) return r;
        return null;
    }

    public RenownRec ofOrCreate(String personKey, String personName) {
        RenownRec r = of(personKey);
        if (r == null) {
            r = new RenownRec();
            r.personKey = personKey;
            r.personName = personName == null ? "" : personName;
            records.add(r);
        } else if (personName != null && !personName.isBlank()) {
            r.personName = personName;
        }
        return r;
    }

    /** All records, most renown first — the board's fame table. */
    public List<RenownRec> ranked() {
        List<RenownRec> out = new ArrayList<>(records);
        out.sort((a, b) -> Double.compare(b.points, a.points));
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> l = new ArrayList<>(); records.forEach(r -> l.add(r.toMap())); m.put("records", l);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static RenownData fromMap(Map<String, Object> m) {
        RenownData d = new RenownData();
        if (m == null) return d;
        if (m.get("records") instanceof List<?> l)
            for (Object e : l) if (e instanceof Map<?, ?>) {
                RenownRec x = RenownRec.fromMap((Map<String, Object>) e);
                if (x != null) d.records.add(x);
            }
        return d;
    }
}
