package com.argutus.artifacts.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One entry in an artifact's provenance ledger (SPEC A4.1):
 * append-only, forever — including after destruction (a destroyed
 * artifact's ledger is its memorial). Entries are facts with days,
 * never editable; a corrected fact is a NEW entry, not an edit
 * (invariant I3 — ArtifactRec exposes no remove/replace path).
 *
 * Kinds: MINTED · COMMISSIONED · CANONIZED · RECOVERED · HELD ·
 * VAULTED / DISPLAYED / UNDISPLAYED · INHERITED · GIFTED ·
 * RANSOMED · STOLEN · RECOVERED-AFTER-THEFT · CAPTURED ·
 * TROPHY-DISPLAYED · LOST · DESTROYED · DUPE-DELETED ·
 * SANCTIFIED · ADMIN-GRANTED.
 */
public final class ProvenanceEntry {
    public String kind = "";
    public long day;              // epoch day the fact happened
    public String actor = "";     // who did it ("" when unknown — attribution may land later, A8.1)
    public String detail = "";    // circumstances as recorded

    public ProvenanceEntry() {}

    public ProvenanceEntry(String kind, long day, String actor, String detail) {
        this.kind = kind; this.day = day; this.actor = actor; this.detail = detail;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("day", day);
        m.put("actor", actor);
        m.put("detail", detail);
        return m;
    }

    public static ProvenanceEntry fromMap(Map<String, Object> m) {
        if (m == null || m.get("kind") == null) return null;
        ProvenanceEntry e = new ProvenanceEntry();
        e.kind = ArtifactRec.str(m.get("kind"), "");
        e.day = ArtifactRec.lng(m.get("day"), 0);
        e.actor = ArtifactRec.str(m.get("actor"), "");
        e.detail = ArtifactRec.str(m.get("detail"), "");
        return e;
    }
}
