package com.argutus.schemes.hook;

import com.argutus.schemes.logic.SchemeMath;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * The Phase 9 espionage RUNTIME seam (NPCs SPEC §25.11, shipped in
 * ArgutusNPCs 1.2.0 wave 3 + ArgutusFactions' infiltrator system).
 * Schemes is a CONSUMER of §25.11 (§S0/S2.1: cited, never rebuilt):
 *
 *   access:  the DEEPER of Factions#espionageAccessLevel(UUID,UUID)
 *            (enum name) and NpcManager#agentAccessLevel(UUID,UUID)
 *            / #effectiveAccessLevel(UUID,UUID) (String) — exactly
 *            the deeper-of-two rule NPCs 1.2.0 itself uses.
 *   double-agent flag: NpcManager#agentTurned(UUID,UUID) when the
 *            runtime exposes it (tolerant; absent = false).
 *   counter-intelligence posture: NpcManager#counterIntelligence(UUID)
 *            / #sweepFunding(UUID) when exposed (tolerant; absent =
 *            the manager's seam-bridge posture map, then a neutral
 *            default). Fascist National Unity / Technocracy
 *            surveillance defense multipliers are §25.11's named
 *            defenses, applied from the target's government id
 *            (§S12 cites them; they are not re-derived here beyond
 *            the two named factors §25.11 itself publishes:
 *            Technocracy surveillance x1.5 sweep efficiency,
 *            Fascist loyalty +0.10 catch posture).
 *
 * Every read is tolerant: a missing seam degrades that one read,
 * never the hook. When NO live access seam answers, the manager
 * falls back to SchemesData.accessGrants (admin-set seam bridge)
 * and says so in its log line — flagged in the build report as a
 * Phase 9 seam dependency.
 */
public final class EspionageHook {
    private final Logger logger;
    private final FactionsHook factions;
    private boolean npcsResolved, npcsOk;
    private Object npcsManager;
    private Method agentAccessMethod, effectiveAccessMethod, agentTurnedMethod, ciMethod, sweepMethod;

    public EspionageHook(Logger logger, FactionsHook factions) {
        this.logger = logger;
        this.factions = factions;
    }

    private boolean resolveNpcs() {
        if (npcsResolved) return npcsOk;
        npcsResolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null) {
                logger.info("ArgutusNpcs not present - Schemes reads espionage access from ArgutusFactions only.");
                return false;
            }
            try { npcsManager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                npcsManager = f.get(plugin);
            }
            Class<?> mgr = npcsManager.getClass();
            try { agentAccessMethod = mgr.getMethod("agentAccessLevel", UUID.class, UUID.class); } catch (NoSuchMethodException ignored) {}
            try { effectiveAccessMethod = mgr.getMethod("effectiveAccessLevel", UUID.class, UUID.class); } catch (NoSuchMethodException ignored) {}
            try { agentTurnedMethod = mgr.getMethod("agentTurned", UUID.class, UUID.class); } catch (NoSuchMethodException ignored) {}
            try { ciMethod = mgr.getMethod("counterIntelligence", UUID.class); } catch (NoSuchMethodException ignored) {}
            try { sweepMethod = mgr.getMethod("sweepFunding", UUID.class); } catch (NoSuchMethodException ignored) {}
            npcsOk = agentAccessMethod != null || effectiveAccessMethod != null;
            logger.info("ArgutusNpcs espionage seam " + (npcsOk ? "resolved (agentAccessLevel)" : "present but agentAccessLevel not exposed - Factions seam only")
                    + "; doubleAgent=" + (agentTurnedMethod != null) + ", counterIntelligence=" + (ciMethod != null || sweepMethod != null) + ".");
            return npcsOk;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs espionage seam failed (" + e.getMessage() + ") - Factions seam only.");
            npcsOk = false;
            return false;
        }
    }

    public boolean npcsAvailable() { return resolveNpcs(); }

    /** Deeper-of-two §25.11 access of schemer inside target; NONE when no seam answers (caller applies the grant fallback). */
    public SchemeMath.Access accessLevel(UUID schemerFaction, UUID targetFaction) {
        SchemeMath.Access best = SchemeMath.Access.NONE;
        String f = factions.espionageAccessLevel(schemerFaction, targetFaction);
        if (!f.isBlank()) best = deeper(best, SchemeMath.Access.parse(f));
        if (resolveNpcs()) {
            try {
                if (effectiveAccessMethod != null) {
                    Object v = effectiveAccessMethod.invoke(npcsManager, schemerFaction, targetFaction);
                    if (v != null) best = deeper(best, SchemeMath.Access.parse(String.valueOf(v)));
                } else if (agentAccessMethod != null) {
                    Object v = agentAccessMethod.invoke(npcsManager, schemerFaction, targetFaction);
                    if (v != null) best = deeper(best, SchemeMath.Access.parse(String.valueOf(v)));
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        return best;
    }

    public boolean anyLiveSeam() {
        return factions.espionageSeamPresent() || npcsAvailable();
    }

    /** §S3.4 double-agent flag: a turned agent feeds the scheme FALSE progress. Absent seam = false (never invented). */
    public boolean doubleAgent(UUID schemerFaction, UUID targetFaction) {
        if (!resolveNpcs() || agentTurnedMethod == null) return false;
        try { return Boolean.TRUE.equals(agentTurnedMethod.invoke(npcsManager, schemerFaction, targetFaction)); }
        catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** Target CI posture 0..1 from the runtime when exposed; -1 when no seam answers (caller falls back). */
    public double counterIntelligence(UUID targetFaction) {
        if (!resolveNpcs()) return -1;
        try {
            if (ciMethod != null) {
                Object v = ciMethod.invoke(npcsManager, targetFaction);
                if (v instanceof Number n) return Math.max(0, Math.min(1, n.doubleValue()));
            }
            if (sweepMethod != null) {
                Object v = sweepMethod.invoke(npcsManager, targetFaction);
                if (v instanceof Number n) return Math.max(0, Math.min(1, n.doubleValue() / 100.0));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return -1;
    }

    /** §25.11's named government defenses, as cited in §S12 (multiplier on exposure / posture bump). */
    public static double governmentDefenseMultiplier(String governmentId) {
        return switch (governmentId == null ? "" : governmentId.trim().toLowerCase()) {
            case "technocracy" -> 1.5;  // surveillance raises sweep efficiency (§25.11)
            case "fascist" -> 1.25;     // National Unity loyalty checks raise exposure (§25.11)
            default -> 1.0;
        };
    }

    private static SchemeMath.Access deeper(SchemeMath.Access a, SchemeMath.Access b) {
        return b != null && b.depth > a.depth ? b : a;
    }
}
