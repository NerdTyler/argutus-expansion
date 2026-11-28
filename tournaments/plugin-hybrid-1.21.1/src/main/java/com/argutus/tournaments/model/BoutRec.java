package com.argutus.tournaments.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * §T13: one BOUT record — a pairing, its result, and HOW it was
 * decided (yield / decision / draw / forfeit / ring-out / death /
 * simmed). A referee flag is an EVIDENCE record, not a verdict
 * (§T11): flags ride here, retained and Justice-readable, and this
 * plugin files nothing itself. simmed bouts are marked as such —
 * the Annals discipline (§T5): a simmed bout is a result, not a
 * spectacle, and the record says so.
 *
 * Team melee: aKey/bKey are faction UUID strings and the team
 * member keys ride in aMembers/bMembers. Grand melee runs as one
 * bout record per grounds with the full field in aMembers and the
 * elimination order recorded as placements land.
 */
public final class BoutRec {
    public String id = "";
    public String tournamentId = "";
    public String format = "";
    public int round;
    public int boutIndex;
    public String aKey = "", bKey = "";
    public String aName = "", bName = "";
    public final List<String> aMembers = new ArrayList<>();
    public final List<String> bMembers = new ArrayList<>();
    public String state = "PENDING";    // PENDING | LIVE | DONE
    public String winnerKey = "";       // "" while undecided; for a DRAW, the advancing key with howDecided=DRAW
    public String loserKey = "";
    public String howDecided = "";      // YIELD | DECISION | DRAW | FORFEIT | RINGOUT | DEATH | SIMMED | PLACEMENT
    public boolean simmed;
    public final List<String> flags = new ArrayList<>();  // referee flags (§T11 evidence records)
    public long startedAtMillis;
    public long endedAtMillis;

    public BoutRec() {}

    public String poolKey() { return tournamentId + "|" + format + "|bout:" + id; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("tournamentId", tournamentId); m.put("format", format);
        m.put("round", round); m.put("boutIndex", boutIndex);
        m.put("aKey", aKey); m.put("bKey", bKey); m.put("aName", aName); m.put("bName", bName);
        m.put("aMembers", new ArrayList<>(aMembers)); m.put("bMembers", new ArrayList<>(bMembers));
        m.put("state", state); m.put("winnerKey", winnerKey); m.put("loserKey", loserKey);
        m.put("howDecided", howDecided); m.put("simmed", simmed);
        m.put("flags", new ArrayList<>(flags));
        m.put("startedAtMillis", startedAtMillis); m.put("endedAtMillis", endedAtMillis);
        return m;
    }

    public static BoutRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        BoutRec r = new BoutRec();
        r.id = String.valueOf(m.get("id"));
        r.tournamentId = Codec.str(m.get("tournamentId"), "");
        r.format = Codec.str(m.get("format"), "");
        r.round = Codec.integer(m.get("round"), 0);
        r.boutIndex = Codec.integer(m.get("boutIndex"), 0);
        r.aKey = Codec.str(m.get("aKey"), ""); r.bKey = Codec.str(m.get("bKey"), "");
        r.aName = Codec.str(m.get("aName"), ""); r.bName = Codec.str(m.get("bName"), "");
        TournamentRec.strList(m.get("aMembers"), r.aMembers);
        TournamentRec.strList(m.get("bMembers"), r.bMembers);
        r.state = Codec.str(m.get("state"), "PENDING");
        r.winnerKey = Codec.str(m.get("winnerKey"), "");
        r.loserKey = Codec.str(m.get("loserKey"), "");
        r.howDecided = Codec.str(m.get("howDecided"), "");
        r.simmed = Boolean.TRUE.equals(m.get("simmed"));
        TournamentRec.strList(m.get("flags"), r.flags);
        r.startedAtMillis = Codec.lng(m.get("startedAtMillis"), 0);
        r.endedAtMillis = Codec.lng(m.get("endedAtMillis"), 0);
        return r;
    }
}
