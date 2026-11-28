package com.argutus.artifacts.logic;

import java.util.List;
import java.util.Map;

/**
 * Fame (ArgutusArtifacts SPEC A10). Pure logic. Fame is provenance,
 * priced: a theft-and-ransom arc is fame, ten quiet custody changes
 * are not — the entry-class weights live in config and arrive as a
 * map. Fame NEVER feeds a combat or production number anywhere; it
 * prices prestige weight, ransom and Annals thresholds only.
 */
public final class FameMath {
    private FameMath() {}

    public enum Band { OBSCURE, KNOWN, RENOWNED, LEGENDARY }

    /**
     * The fame score: the mint band the artifact STARTED with (A3.1 —
     * a masterwork from a legendary smith starts famous; it does not
     * start powerful, A0.4), plus the weighted provenance, plus a
     * per-distinct-holder bonus, plus a capped age term.
     */
    public static double score(Map<String, Double> weights, List<String> entryKinds,
                               int distinctHolders, long ageDays, double mintStart,
                               double holderBonus, double agePerDay, double ageCap) {
        double s = mintStart;
        double def = weights.getOrDefault("DEFAULT", 1.0);
        if (entryKinds != null) for (String k : entryKinds) s += weights.getOrDefault(k, def);
        s += Math.max(0, distinctHolders) * holderBonus;
        s += Math.min(ageCap, Math.max(0, ageDays) * agePerDay);
        return Math.round(s * 10.0) / 10.0;
    }

    /** Band edges (thresholds from config: KNOWN / RENOWNED / LEGENDARY cut points). */
    public static Band band(double score, double knownAt, double renownedAt, double legendaryAt) {
        if (score >= legendaryAt) return Band.LEGENDARY;
        if (score >= renownedAt) return Band.RENOWNED;
        if (score >= knownAt) return Band.KNOWN;
        return Band.OBSCURE;
    }

    public static Band bandOf(String s) {
        if (s == null) return Band.OBSCURE;
        try { return Band.valueOf(s.trim().toUpperCase()); } catch (IllegalArgumentException e) { return Band.OBSCURE; }
    }

    /** The fame multiplier prestige and ransom read (config map, band name -> factor). */
    public static double multiplier(Band band, Map<String, Double> multipliers) {
        if (multipliers == null) return 1.0;
        return multipliers.getOrDefault(band.name(), 1.0);
    }
}
