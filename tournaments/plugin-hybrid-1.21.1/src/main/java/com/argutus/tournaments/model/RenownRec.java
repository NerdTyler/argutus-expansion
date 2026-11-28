package com.argutus.tournaments.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * §T8: one RENOWN record — per person (player or citizen),
 * persistent and public: bouts fought/won, titles held, placements,
 * forfeits, the generated epithet. This record lives in the SHARED
 * store both servers read (ruling R32 — the races/wallet pattern):
 * renown earned on either server is one record, and a title holds
 * on both. The tournament itself stays physical and per-server;
 * only the fame travels.
 */
public final class RenownRec {
    public String personKey = "";
    public String personName = "";
    public double points;
    public int boutsFought;
    public int boutsWon;
    public int draws;
    public int forfeits;
    public int titlesWon;
    public final List<String> titles = new ArrayList<>();      // currently held format titles (§T8)
    public final List<String> placements = new ArrayList<>();  // "<format> #<place> at <grounds> (<date>)" lines
    public String epithet = "";
    public String lastGrounds = "";

    public RenownRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("personKey", personKey); m.put("personName", personName);
        m.put("points", points);
        m.put("boutsFought", boutsFought); m.put("boutsWon", boutsWon);
        m.put("draws", draws); m.put("forfeits", forfeits); m.put("titlesWon", titlesWon);
        m.put("titles", new ArrayList<>(titles));
        m.put("placements", new ArrayList<>(placements));
        m.put("epithet", epithet); m.put("lastGrounds", lastGrounds);
        return m;
    }

    public static RenownRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("personKey") == null) return null;
        RenownRec r = new RenownRec();
        r.personKey = String.valueOf(m.get("personKey"));
        r.personName = Codec.str(m.get("personName"), "");
        r.points = Codec.dbl(m.get("points"), 0);
        r.boutsFought = Codec.integer(m.get("boutsFought"), 0);
        r.boutsWon = Codec.integer(m.get("boutsWon"), 0);
        r.draws = Codec.integer(m.get("draws"), 0);
        r.forfeits = Codec.integer(m.get("forfeits"), 0);
        r.titlesWon = Codec.integer(m.get("titlesWon"), 0);
        TournamentRec.strList(m.get("titles"), r.titles);
        TournamentRec.strList(m.get("placements"), r.placements);
        r.epithet = Codec.str(m.get("epithet"), "");
        r.lastGrounds = Codec.str(m.get("lastGrounds"), "");
        return r;
    }
}
