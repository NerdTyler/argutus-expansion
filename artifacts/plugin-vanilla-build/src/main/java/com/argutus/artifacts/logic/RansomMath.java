package com.argutus.artifacts.logic;

import java.util.Map;

/**
 * Ransom pricing (ArgutusArtifacts SPEC A7.3 / A10). Pure logic.
 * Mirrors prisoner ransom (NPCs section 28.4): a price is a
 * TRANSFER, never a faucet, and it is an OFFER anchor, not a value
 * truth — negotiation is the parties' business. Class base x fame
 * multiplier x relation factor: a war captive's regalia costs more
 * to buy back than a lawful captor's, and a thief's fence price is
 * the cheapest road home.
 */
public final class RansomMath {
    private RansomMath() {}

    public static double relationFactor(String relation, Map<String, Double> factors) {
        if (factors == null || relation == null) return 1.0;
        return factors.getOrDefault(relation.trim().toUpperCase(), 1.0);
    }

    public static double price(double classBase, FameMath.Band band, Map<String, Double> fameMultipliers,
                               String relation, Map<String, Double> relationFactors) {
        double p = classBase * FameMath.multiplier(band, fameMultipliers)
                * relationFactor(relation, relationFactors);
        return Math.round(p * 100.0) / 100.0;
    }

    /** Class base lookup (config map by class name; a trophy prices by its ORIGINAL class, A1.2). */
    public static double classBase(String artifactClass, Map<String, Double> bases) {
        if (bases == null || artifactClass == null) return 0;
        return bases.getOrDefault(artifactClass, 0.0);
    }
}
