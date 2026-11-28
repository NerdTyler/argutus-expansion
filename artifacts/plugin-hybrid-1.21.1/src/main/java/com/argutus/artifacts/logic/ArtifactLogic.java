package com.argutus.artifacts.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The flow rules of ArgutusArtifacts (SPEC A2.3 / A4.2 / A5.1b /
 * A7.2 / A8.3) as pure functions, unit-tested like the math. This
 * class carries three of the A13 invariants in testable form:
 * I1 (dupe resolution leaves at most one live instance per id),
 * I2 (the ONLY Crown legitimacy writes are event appends of the
 * five classes in CROWN_EVENT_CLASSES — {@link #crownEventFor} can
 * return nothing else), and the A8.3 vesting clock of ruling R4.
 */
public final class ArtifactLogic {
    private ArtifactLogic() {}

    // ------------------------------------------------------------ I2: Crown events (A5.1b)

    /**
     * The complete, closed set of legitimacy event classes Artifacts
     * may append to Crown's ledger. Deltas are CROWN's config; this
     * plugin supplies only the class, the parties and the artifact's
     * fame as context. There is deliberately no other string this
     * class can produce for Crown.
     */
    public static final Set<String> CROWN_EVENT_CLASSES = Set.of(
            "REGALIA_ENTHRONED", "REGALIA_CAPTURED", "REGALIA_RECOVERED",
            "RELIC_ENSHRINED", "REGALIA_DESTROYED");

    /**
     * The legitimacy event a custody TRANSITION fires, or "" when it
     * fires none (a held crown is a fact, not a wage — events fire
     * on transitions, never as a daily drip). Transitions:
     * ENTHRONED (regalia displayed/held at a succession moment),
     * CAPTURED / RECOVERED (regalia only — the triumph classes),
     * ENSHRINED (a relic reaching its home cathedral),
     * DESTROYED (regalia only).
     */
    public static String crownEventFor(String transition, String artifactClass) {
        if (transition == null || artifactClass == null) return "";
        boolean regalia = artifactClass.equals("REGALIA");
        return switch (transition) {
            case "ENTHRONED" -> regalia ? "REGALIA_ENTHRONED" : "";
            case "CAPTURED" -> regalia ? "REGALIA_CAPTURED" : "";
            case "RECOVERED" -> regalia ? "REGALIA_RECOVERED" : "";
            case "DESTROYED" -> regalia ? "REGALIA_DESTROYED" : "";
            case "ENSHRINED" -> artifactClass.equals("RELIC") ? "RELIC_ENSHRINED" : "";
            default -> "";
        };
    }

    // ------------------------------------------------------------ I1: dupe resolution (A2.3, R3)

    /** One sighted live instance of a bound item: its key and when its continuous custody chain began. */
    public record Instance(String artifactId, String instanceKey, long custodySinceMillis) {}

    /**
     * Ruling R3: dupes are DELETED — there is no replica state. For
     * each artifact id with more than one live instance, the
     * instance with the older continuous custody chain keeps the
     * binding; every other instance key is returned for deletion.
     * After this resolution is applied, live instances per id <= 1
     * (invariant I1).
     */
    public static Map<String, List<String>> duplicateDeletions(List<Instance> instances) {
        Map<String, Instance> keeper = new LinkedHashMap<>();
        Map<String, List<String>> deletions = new LinkedHashMap<>();
        if (instances == null) return deletions;
        for (Instance in : instances) {
            if (in == null || in.artifactId() == null) continue;
            Instance cur = keeper.get(in.artifactId());
            if (cur == null) { keeper.put(in.artifactId(), in); continue; }
            if (in.custodySinceMillis() < cur.custodySinceMillis()) {
                deletions.computeIfAbsent(in.artifactId(), k -> new ArrayList<>()).add(cur.instanceKey());
                keeper.put(in.artifactId(), in);
            } else {
                deletions.computeIfAbsent(in.artifactId(), k -> new ArrayList<>()).add(in.instanceKey());
            }
        }
        return deletions;
    }

    // ------------------------------------------------------------ capture vesting (A8.3, R4)

    /**
     * Ruling R4: an artifact dropped by a defeated carrier and
     * picked up by an enemy is mere POSSESSION. Capture — trophy
     * rights, the CAPTURED provenance entry, the Crown events —
     * vests only after the enemy side holds it CONTINUOUSLY for the
     * configured vest window (default 24h). A possession
     * interrupted resets the clock (the caller clears the start).
     */
    public static boolean captureVested(long possessionSinceMillis, long nowMillis, double vestHours) {
        if (possessionSinceMillis <= 0 || nowMillis < possessionSinceMillis) return false;
        return nowMillis - possessionSinceMillis >= vestHours * 3_600_000.0;
    }

    // ------------------------------------------------------------ inheritance routing (A7.2)

    /**
     * The inheritance waterfall for ARTIFACTS (money has its own
     * waterfall in NPCs section 4.6.1 — artifacts never enter it):
     * children first, then the line's head, then the faction vault,
     * then LOST-with-provenance when no institution exists.
     */
    public static String inheritanceRoute(boolean hasChildren, boolean hasLineHead, boolean hasFactionVault) {
        if (hasChildren) return "CHILDREN";
        if (hasLineHead) return "LINE_HEAD";
        if (hasFactionVault) return "FACTION_VAULT";
        return "LOST";
    }

    // ------------------------------------------------------------ the Annals gate (A4.2)

    /**
     * Which provenance entries are history (written to the Annals
     * through Core's chronicle seam) and which are bookkeeping (the
     * artifact's own ledger only): mints, canonizations,
     * recoveries, destructions, thefts of DISPLAYED artifacts,
     * captures of regalia, and ransoms at/above the fame threshold.
     */
    public static boolean annalsWorthy(String kind, String artifactClass, String custodyBefore,
                                       FameMath.Band band, FameMath.Band ransomThreshold) {
        if (kind == null) return false;
        return switch (kind) {
            case "MINTED", "CANONIZED", "RECOVERED", "DESTROYED", "ADMIN-GRANTED", "SANCTIFIED" -> true;
            case "STOLEN" -> "DISPLAYED".equals(custodyBefore);
            case "CAPTURED" -> "REGALIA".equals(artifactClass);
            case "RANSOMED" -> band != null && ransomThreshold != null && band.ordinal() >= ransomThreshold.ordinal();
            default -> false;
        };
    }

    // ------------------------------------------------------------ theft classification (A8)

    /**
     * Whether taking an artifact from its previous custody is THEFT
     * (A8.1) rather than a lawful transfer: the taker is not the
     * rightful owner, the artifact was anchored (displayed) or
     * vaulted, and no lawful channel (gift / ransom / inheritance /
     * capture) explains the move. Display theft is the aggravated
     * class — breaking an anchored display is a deliberate act.
     */
    public static boolean isTheft(String custodyBefore, boolean takerIsRightful, boolean lawfulChannel) {
        if (takerIsRightful || lawfulChannel) return false;
        return "DISPLAYED".equals(custodyBefore) || "VAULTED".equals(custodyBefore);
    }

    /** The aggravated severity floor applies to displayed, regalia and relic theft (A8.1). */
    public static boolean aggravatedTheft(String custodyBefore, String artifactClass) {
        return "DISPLAYED".equals(custodyBefore) || "REGALIA".equals(artifactClass) || "RELIC".equals(artifactClass);
    }
}
