package com.argutus.letters.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * §L9.1: a seal is a CREDENTIAL in Letters' seal registry — the owner's
 * registered mark (name + emblem text), applied at dispatch, recorded
 * in the letter record and written into the book's lore. Deliberately
 * NOT a physical signet item class (Artifacts forward-reference only).
 * A player's personal mark is their name until they register better.
 */
public final class SealRec {
    public String ownerKey = "";   // "faction:<uuid>" or player uuid string
    public String mark = "";       // display name of the mark
    public String emblem = "";     // emblem text

    public SealRec() {}
    public SealRec(String ownerKey, String mark, String emblem) {
        this.ownerKey = ownerKey; this.mark = mark; this.emblem = emblem;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ownerKey", ownerKey); m.put("mark", mark); m.put("emblem", emblem);
        return m;
    }

    public static SealRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("ownerKey") == null) return null;
        SealRec r = new SealRec();
        r.ownerKey = LetterRec.str(m.get("ownerKey"), "");
        r.mark = LetterRec.str(m.get("mark"), "");
        r.emblem = LetterRec.str(m.get("emblem"), "");
        return r;
    }
}
