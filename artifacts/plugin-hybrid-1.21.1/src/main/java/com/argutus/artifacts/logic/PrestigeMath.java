package com.argutus.artifacts.logic;

import java.util.Map;

/**
 * Prestige publication (ArgutusArtifacts SPEC A5.1a / A10). Pure
 * logic. Artifacts COMPUTES and PUBLISHES this number; Crown reads
 * it where Crown already reads prestige and decides what it is
 * worth. Displayed artifacts publish at full weight, held at a
 * reduced weight, vaulted least (A5.3 — the one priced exception
 * to the heraldry identity precedent). Stolen and captured
 * artifacts publish for their CUSTODIAN at a discount — stolen
 * glory is real glory, but the world discounts it, which is why
 * ransom can be the better business. LOST and DESTROYED artifacts
 * publish nothing: nobody is impressed by a crown nobody can find.
 */
public final class PrestigeMath {
    private PrestigeMath() {}

    /** Custody multiplier key per state (config: display/held/vault/transit). */
    public static double custodyMultiplier(String state, double display, double held,
                                           double vault, double transit) {
        return switch (state == null ? "" : state) {
            case "DISPLAYED" -> display;
            case "HELD" -> held;
            case "VAULTED" -> vault;
            case "IN_TRANSIT", "ESCROW" -> transit;
            default -> 0; // LOST / DESTROYED / unknown publish nothing
        };
    }

    /**
     * The published weight of one artifact for its current custodian:
     * class base x fame multiplier x custody multiplier, discounted
     * by the stolen factor when the custodian is not the rightful
     * owner (theft, unvested possession, capture).
     */
    public static double weight(double classBase, FameMath.Band band, Map<String, Double> fameMultipliers,
                                String custodyState, boolean rightfulCustody, double stolenFactor,
                                double displayMult, double heldMult, double vaultMult, double transitMult) {
        double cm = custodyMultiplier(custodyState, displayMult, heldMult, vaultMult, transitMult);
        if (cm <= 0) return 0;
        double w = classBase * FameMath.multiplier(band, fameMultipliers) * cm;
        if (!rightfulCustody) w *= stolenFactor;
        return Math.round(w * 100.0) / 100.0;
    }

    /** Class base lookup (config map by class name; TROPHY-as-held is its own lowest tier, A10). */
    public static double classBase(String artifactClass, boolean trophy, Map<String, Double> bases) {
        if (bases == null) return 0;
        if (trophy) return bases.getOrDefault("TROPHY", 0.0);
        return bases.getOrDefault(artifactClass == null ? "" : artifactClass, 0.0);
    }
}
