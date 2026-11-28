package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) — the house
 * pattern, following the contract ArgutusJustice's hook verified
 * against Factions 1.4.0: ArgutusFactions#manager() -> manager with
 * factionOf(UUID) / byId(UUID) / factions(); Faction accessors id(),
 * name(), leader(), members(), homeWorld/homeX/homeZ (the faction
 * seat the §L6.1 route runs from).
 *
 * Letters owns NO war (§L1): Factions' typed declareWar gains a form
 * field there; from this side, a delivered letter declaration is
 * REPORTED to Factions through its own public paths. Those effect
 * calls (declareWar with a form, relation-setting for treaties and
 * alliance ratifications, grievance recording) are resolved
 * TOLERANTLY by name + shape over the plugin and manager objects —
 * the Factions build owns their exact signatures. When a surface is
 * absent, the call returns false and the caller logs + Annals-records
 * the delivery with the war opening left as Factions' own act: a
 * named integration remainder, never a silent fake success.
 *
 * The INSTANT path is never touched by this hook at all (§L0): no
 * method here wraps, delays or gates Factions' existing instant
 * diplomacy — Letters only ever ADDS the letter channel beside it.
 */
public final class FactionsHook {

    public record FactionInfo(UUID id, String name, UUID leader, int memberCount,
                              String homeWorld, double homeX, double homeZ) {}

    private final Logger logger;
    private boolean resolved, ok;
    private Object plugin, manager;
    private Method factionOfMethod, byIdMethod, allFactionsMethod;

    public FactionsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (p == null) {
                logger.info("ArgutusFactions not present - faction instruments are unavailable; Tier 0 player mail still runs.");
                return false;
            }
            plugin = p;
            manager = p.getClass().getMethod("manager").invoke(p);
            factionOfMethod = manager.getClass().getMethod("factionOf", UUID.class);
            byIdMethod = find(manager.getClass(), "byId", UUID.class);
            allFactionsMethod = find(manager.getClass(), "factions");
            ok = true;
            logger.info("ArgutusFactions hooked - Tier 1/2 faction instruments available.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFactions hook failed (" + e.getMessage() + ") - faction instruments unavailable.");
            ok = false;
            return false;
        }
    }

    private static Method find(Class<?> cls, String name, Class<?>... params) {
        try { return cls.getMethod(name, params); } catch (NoSuchMethodException e) { return null; }
    }

    public boolean available() { return resolve(); }

    private FactionInfo info(Object faction) {
        if (faction == null) return null;
        try {
            UUID id = (UUID) faction.getClass().getMethod("id").invoke(faction);
            String name = String.valueOf(faction.getClass().getMethod("name").invoke(faction));
            UUID leader = null;
            try { leader = (UUID) faction.getClass().getMethod("leader").invoke(faction); } catch (Exception ignored) {}
            int members = 0;
            try {
                Object ms = faction.getClass().getMethod("members").invoke(faction);
                if (ms instanceof Map<?, ?> map) members = map.size();
                else if (ms instanceof Collection<?> c) members = c.size();
            } catch (Exception ignored) {}
            String world = ""; double hx = 0, hz = 0;
            try {
                if (Boolean.TRUE.equals(faction.getClass().getMethod("hasHome").invoke(faction))) {
                    world = String.valueOf(faction.getClass().getMethod("homeWorld").invoke(faction));
                    hx = ((Number) faction.getClass().getMethod("homeX").invoke(faction)).doubleValue();
                    hz = ((Number) faction.getClass().getMethod("homeZ").invoke(faction)).doubleValue();
                }
            } catch (Exception ignored) {}
            return new FactionInfo(id, name, leader, members, world, hx, hz);
        } catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo factionOf(UUID player) {
        if (!resolve() || player == null) return null;
        try { return info(factionOfMethod.invoke(manager, player)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo byId(UUID factionId) {
        if (!resolve() || byIdMethod == null || factionId == null) return null;
        try { return info(byIdMethod.invoke(manager, factionId)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public List<FactionInfo> factions() {
        List<FactionInfo> out = new ArrayList<>();
        if (!resolve() || allFactionsMethod == null) return out;
        try {
            Object all = allFactionsMethod.invoke(manager);
            if (all instanceof Collection<?> c) for (Object f : c) { FactionInfo i = info(f); if (i != null) out.add(i); }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    public FactionInfo byName(String name) {
        if (name == null) return null;
        for (FactionInfo f : factions()) if (f.name().equalsIgnoreCase(name.trim())) return f;
        return null;
    }

    /** Rank inside a faction: LEADER=3, OFFICER=2, MEMBER=1, none=0 — read tolerantly
     *  (Justice's verified member-rank surface, with a leader/membership fallback). */
    public int rankOf(UUID factionId, UUID player) {
        if (!resolve() || factionId == null || player == null) return 0;
        try {
            Object faction = byIdMethod != null ? byIdMethod.invoke(manager, factionId) : null;
            if (faction == null) return 0;
            FactionInfo fi = info(faction);
            if (fi != null && player.equals(fi.leader())) return 3;
            Object ms = faction.getClass().getMethod("members").invoke(faction);
            if (ms instanceof Map<?, ?> map) {
                Object rank = map.get(player);
                if (rank instanceof Number n) return n.intValue();
                return map.containsKey(player) ? 1 : 0;
            }
            if (ms instanceof Collection<?> c) return c.contains(player) ? 1 : 0;
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return 0;
    }

    // ------------------------------------------------- effect reports (tolerant, Factions-owned)

    /**
     * Report a DELIVERED letter declaration to Factions so the war opens
     * through Factions' own declareWar path with form=LETTER (§L1).
     * Candidate shapes are tried on the plugin then the manager; any
     * boolean/String result is honored. False = surface absent (named
     * remainder — the delivery is still law; the war opening is
     * Factions' act, reported in the caller's log + Annals line).
     */
    public boolean reportLetterDeclaration(UUID declarer, UUID defender, String warType, String letterId) {
        if (!resolve()) return false;
        Object[][] argSets = {
                {declarer, defender, warType, "LETTER", letterId},
                {declarer, defender, warType, "LETTER"},
                {declarer.toString(), defender.toString(), warType, "LETTER"},
                {declarer, defender, warType},
        };
        for (Object target : new Object[]{plugin, manager}) {
            if (target == null) continue;
            for (Object[] args : argSets) {
                Method m = findVarArgs(target.getClass(), "declareWar", args);
                if (m == null) m = findVarArgs(target.getClass(), "declareWarLetter", args);
                if (m == null) continue;
                try {
                    Object r = m.invoke(target, args);
                    if (r instanceof Boolean b) return b;
                    if (r instanceof String s) return !s.isBlank() && !s.toLowerCase().contains("error");
                    return true;
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
        }
        return false;
    }

    /** Set a standing relation (treaty / alliance ratification effect, §L10.1/R64) via Factions' diplomacy. */
    public boolean reportRelation(UUID a, UUID b, String relation) {
        if (!resolve()) return false;
        Object[][] argSets = {{a, b, relation}, {a.toString(), b.toString(), relation}};
        for (Object target : new Object[]{plugin, manager}) {
            if (target == null) continue;
            for (String name : new String[]{"setRelation", "reportRelation", "applyTreaty"}) {
                for (Object[] args : argSets) {
                    Method m = findVarArgs(target.getClass(), name, args);
                    if (m == null) continue;
                    try {
                        Object r = m.invoke(target, args);
                        if (r instanceof Boolean bool) return bool;
                        return true;
                    } catch (ReflectiveOperationException | RuntimeException ignored) {}
                }
            }
        }
        return false;
    }

    /** Record a grievance in the defender's ledger (§L7.6 class) via Factions' CB machinery (cited). */
    public boolean reportGrievance(UUID holder, UUID against, double points, String kind) {
        if (!resolve()) return false;
        Object[][] argSets = {{holder, against, points, kind}, {holder.toString(), against.toString(), points, kind}};
        for (Object target : new Object[]{plugin, manager}) {
            if (target == null) continue;
            for (String name : new String[]{"addGrievance", "recordGrievance", "reportGrievance"}) {
                for (Object[] args : argSets) {
                    Method m = findVarArgs(target.getClass(), name, args);
                    if (m == null) continue;
                    try {
                        Object r = m.invoke(target, args);
                        if (r instanceof Boolean bool) return bool;
                        return true;
                    } catch (ReflectiveOperationException | RuntimeException ignored) {}
                }
            }
        }
        return false;
    }

    /** Find a public method by name whose parameters accept the given argument values. */
    private static Method findVarArgs(Class<?> cls, String name, Object[] args) {
        for (Method m : cls.getMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            Class<?>[] pt = m.getParameterTypes();
            boolean fits = true;
            for (int i = 0; i < pt.length; i++) {
                if (args[i] == null) continue;
                Class<?> want = pt[i];
                if (want.isInstance(args[i])) continue;
                if ((want == double.class || want == Double.class) && args[i] instanceof Number) continue;
                if ((want == boolean.class || want == Boolean.class) && args[i] instanceof Boolean) continue;
                fits = false; break;
            }
            if (fits) return m;
        }
        return null;
    }
}
