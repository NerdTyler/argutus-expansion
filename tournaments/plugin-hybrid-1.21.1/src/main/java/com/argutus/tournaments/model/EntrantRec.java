package com.argutus.tournaments.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §T13: one ENTRANT record — a person entered in one format of one
 * tournament. personKey is the house person ref: a player UUID
 * string, or "npc:<citizenId>" for a citizen champion (§T4: a
 * champion is a NAMED, PERSISTENT citizen — purse, family, death
 * pipeline, all of it — never a spawn). feeState tracks the escrow:
 * NONE / ESCROWED / REFUNDED / FORFEIT / SETTLED. rating is the
 * champion combat rating from the military rank ladder (§T4);
 * players carry 0 (their bouts are real, not rated).
 */
public final class EntrantRec {
    public String id = "";
    public String tournamentId = "";
    public String format = "";
    public String personKey = "";
    public String personName = "";
    public String kind = "PLAYER";      // PLAYER | CITIZEN
    public UUID faction;                // the entrant's faction of citizenship/membership
    public double feePaid;
    public String feeState = "NONE";
    public int seed;                    // assigned at bracket draw; 0 = undrawn
    public int entryOrder;              // global entry sequence — first-timer seeding + waitlist order (§T4/§T6)
    public String status = "ENTERED";   // ENTERED | WAITLISTED | WITHDRAWN | FORFEIT | ELIMINATED | CHAMPION
    public int rating;                  // citizen champions: ladder-derived combat rating (SimMath)
    public int placement;               // final placement in the format; 0 = none yet

    public EntrantRec() {}

    public boolean citizen() { return "CITIZEN".equals(kind); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("tournamentId", tournamentId); m.put("format", format);
        m.put("personKey", personKey); m.put("personName", personName); m.put("kind", kind);
        m.put("faction", String.valueOf(faction));
        m.put("feePaid", feePaid); m.put("feeState", feeState);
        m.put("seed", seed); m.put("entryOrder", entryOrder);
        m.put("status", status); m.put("rating", rating); m.put("placement", placement);
        return m;
    }

    public static EntrantRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        EntrantRec r = new EntrantRec();
        r.id = String.valueOf(m.get("id"));
        r.tournamentId = Codec.str(m.get("tournamentId"), "");
        r.format = Codec.str(m.get("format"), "");
        r.personKey = Codec.str(m.get("personKey"), "");
        r.personName = Codec.str(m.get("personName"), "");
        r.kind = Codec.str(m.get("kind"), "PLAYER");
        try { r.faction = UUID.fromString(String.valueOf(m.get("faction"))); } catch (Exception e) { r.faction = null; }
        r.feePaid = Codec.dbl(m.get("feePaid"), 0);
        r.feeState = Codec.str(m.get("feeState"), "NONE");
        r.seed = Codec.integer(m.get("seed"), 0);
        r.entryOrder = Codec.integer(m.get("entryOrder"), 0);
        r.status = Codec.str(m.get("status"), "ENTERED");
        r.rating = Codec.integer(m.get("rating"), 0);
        r.placement = Codec.integer(m.get("placement"), 0);
        return r;
    }
}
