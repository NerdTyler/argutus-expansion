package com.argutus.tournaments.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * §T13: one BOOK record — a single pari-mutuel stake (§T9). Stakes
 * escrow at placement (Companies §6 discipline), settle pro rata
 * on the pool, and refund whole on cancellation. The book's ledger
 * is PUBLIC — every stake and settlement readable in the hub —
 * because a secret book is a rigged book, and because Justice
 * evidence (J3) needs a source.
 *
 * poolKey: "<tournamentId>|<format>|bout:<boutId>" for a bout pool,
 * or "<tournamentId>|<format>|outright" for the format outright
 * pool (pick the champion).
 */
public final class StakeRec {
    public String id = "";
    public String poolKey = "";
    public String tournamentId = "";
    public String bettorKey = "";       // player UUID string or "npc:<citizenId>"
    public String bettorName = "";
    public boolean citizen;
    public String targetKey = "";       // the entrant (or team faction) backed
    public String targetName = "";
    public double amount;
    public String state = "ESCROWED";   // ESCROWED | PAID | REFUNDED
    public double payout;

    public StakeRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("poolKey", poolKey); m.put("tournamentId", tournamentId);
        m.put("bettorKey", bettorKey); m.put("bettorName", bettorName); m.put("citizen", citizen);
        m.put("targetKey", targetKey); m.put("targetName", targetName);
        m.put("amount", amount); m.put("state", state); m.put("payout", payout);
        return m;
    }

    public static StakeRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        StakeRec r = new StakeRec();
        r.id = String.valueOf(m.get("id"));
        r.poolKey = Codec.str(m.get("poolKey"), "");
        r.tournamentId = Codec.str(m.get("tournamentId"), "");
        r.bettorKey = Codec.str(m.get("bettorKey"), "");
        r.bettorName = Codec.str(m.get("bettorName"), "");
        r.citizen = Boolean.TRUE.equals(m.get("citizen"));
        r.targetKey = Codec.str(m.get("targetKey"), "");
        r.targetName = Codec.str(m.get("targetName"), "");
        r.amount = Codec.dbl(m.get("amount"), 0);
        r.state = Codec.str(m.get("state"), "ESCROWED");
        r.payout = Codec.dbl(m.get("payout"), 0);
        return r;
    }
}
