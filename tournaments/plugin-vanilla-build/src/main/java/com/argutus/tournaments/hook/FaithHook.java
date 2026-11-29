package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFaith (softdepend), via its public plugin
 * API (stateFaithOf / majorityFaithOf / religionName / censurePressure /
 * isHolySiteHeldBy) plus the manager's temple registry for holy-site
 * claim computation (Temple: religionId(), factionId(), locRef()
 * "world;x;y;z", holySite(), tier()). Tournaments uses it for the Faith
 * interlocks: heresy/apostasy articles need a faith to offend (SPEC §J2),
 * ecclesiastical courts read the state faith (§J4), and faith
 * intercession weighs on release negotiations (§J6). Without Faith,
 * heresy/apostasy articles cannot be enabled and faith inputs read none.
 */
public final class FaithHook {

    public record HolySite(String religionId, UUID holderFaction, String claimKey, String tier) {}

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object plugin;
    private Method stateFaithOf, majorityFaithOf, religionName, censurePressure;
    private Method managerMethod, managerData;
    private Field dataTemples;
    private Method tReligion, tFaction, tLocRef, tHoly, tTier;

    public FaithHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFaith");
        if (p == null) {
            if (!absentWarned) { absentWarned = true; logger.info("ArgutusFaith not present (yet) - Tournaments heresy/apostasy articles cannot be enabled (no faith data); hook retries on next use."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusFaith present but not enabled yet - hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            plugin = p;
            Class<?> pc = p.getClass();
            stateFaithOf = pc.getMethod("stateFaithOf", UUID.class);
            majorityFaithOf = pc.getMethod("majorityFaithOf", UUID.class);
            religionName = pc.getMethod("religionName", String.class);
            censurePressure = pc.getMethod("censurePressure", UUID.class);
            // Temple registry via manager().data().temples (best effort; holy claims degrade without it).
            try {
                managerMethod = pc.getMethod("manager");
                Object mgr = managerMethod.invoke(p);
                if (mgr == null) throw new IllegalStateException("manager() still null");
                managerData = mgr.getClass().getMethod("data");
                Object data = managerData.invoke(mgr);
                dataTemples = data.getClass().getField("temples");
                Object temples = dataTemples.get(data);
                if (temples instanceof Map<?, ?> map && !map.isEmpty()) {
                    Object t = map.values().iterator().next();
                    Class<?> tc = t.getClass();
                    tReligion = tc.getMethod("religionId");
                    tFaction = tc.getMethod("factionId");
                    tLocRef = tc.getMethod("locRef");
                    tHoly = tc.getMethod("holySite");
                    tTier = tc.getMethod("tier");
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { /* holy-site claims degrade */ }
            ok = true;
            logger.info("ArgutusFaith hooked - Tournaments faith interlocks (heresy/apostasy, ecclesiastical courts) live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFaith present and ENABLED but its API could not be resolved — GENUINE signature failure, cached for this session (" + e.getMessage() + ") - faith inputs off.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    public String stateFaithOf(UUID factionId) {
        if (!resolve() || factionId == null) return "";
        try { Object r = stateFaithOf.invoke(plugin, factionId); return r == null ? "" : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    public String majorityFaithOf(UUID factionId) {
        if (!resolve() || factionId == null) return "";
        try { Object r = majorityFaithOf.invoke(plugin, factionId); return r == null ? "" : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    public String religionName(String id) {
        if (!resolve() || id == null || id.isEmpty()) return id == null ? "" : id;
        try { Object r = religionName.invoke(plugin, id); return r == null ? id : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return id; }
    }

    /** Faith's censure pressure on a faction's ruler (0 = the faith is at peace with the ruler). */
    public double censurePressure(UUID factionId) {
        if (!resolve() || factionId == null) return 0;
        try { return ((Number) censurePressure.invoke(plugin, factionId)).doubleValue(); }
        catch (ReflectiveOperationException e) { return 0; }
    }

    /** Temples of any faith registered to a faction. */
    public int templesOfFaction(UUID factionId) {
        int count = 0;
        for (var t : allTemplesRaw()) if (factionId.equals(t.holder)) count++;
        return count;
    }

    private record TempleRaw(String religionId, UUID holder, String locRef, boolean holy, String tier) {}

    private List<TempleRaw> allTemplesRaw() {
        List<TempleRaw> out = new ArrayList<>();
        if (!resolve() || managerMethod == null) return out;
        try {
            if (tReligion == null) { // registry was empty at resolve time; try once more now
                Object mgr = managerMethod.invoke(plugin);
                Object data = managerData.invoke(mgr);
                Object temples = dataTemples.get(data);
                if (temples instanceof Map<?, ?> map && !map.isEmpty()) {
                    Object t = map.values().iterator().next();
                    Class<?> tc = t.getClass();
                    tReligion = tc.getMethod("religionId");
                    tFaction = tc.getMethod("factionId");
                    tLocRef = tc.getMethod("locRef");
                    tHoly = tc.getMethod("holySite");
                    tTier = tc.getMethod("tier");
                } else return out;
            }
            Object mgr = managerMethod.invoke(plugin);
            Object data = managerData.invoke(mgr);
            Object temples = dataTemples.get(data);
            if (temples instanceof Map<?, ?> map) for (Object t : map.values()) {
                out.add(new TempleRaw((String) tReligion.invoke(t), (UUID) tFaction.invoke(t),
                        (String) tLocRef.invoke(t), Boolean.TRUE.equals(tHoly.invoke(t)), (String) tTier.invoke(t)));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return out;
    }

    /** Claim keys of every chunk holding a temple registered to the faction. */
    public java.util.Set<String> templeClaimKeysOfFaction(UUID factionId) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (var t : allTemplesRaw()) if (factionId.equals(t.holder)) {
            String key = claimKeyOf(t.locRef);
            if (key != null) out.add(key);
        }
        return out;
    }

    /** All registered holy sites, with the claim key of the chunk they stand in. */
    public List<HolySite> holySites() {
        List<HolySite> out = new ArrayList<>();
        for (TempleRaw t : allTemplesRaw()) {
            if (!t.holy()) continue;
            String key = claimKeyOf(t.locRef());
            if (key != null) out.add(new HolySite(t.religionId(), t.holder, key, t.tier()));
        }
        return out;
    }

    /**
     * §T9 (Tournaments): does the faction's STATE FAITH forbid
     * gambling? Faith F1: a faith's stance on wagering derives from
     * its tenets — Wealth and War tenets read permissive by default;
     * an explicit anti-gambling doctrine flag set at founding /
     * amendment forbids. Best-effort reflective read of the doctrine
     * flag on the Faith plugin/manager; when Faith exposes no such
     * flag (or is absent), gambling reads PERMITTED by the faith —
     * the law-code gate (JusticeHook) still binds the book.
     */
    public boolean gamblingForbidden(UUID factionId) {
        if (!resolve() || factionId == null) return false;
        String faithId = stateFaithOf(factionId);
        if (faithId == null || faithId.isBlank()) return false;
        try {
            for (String name : new String[]{"gamblingForbidden", "faithForbidsGambling", "antiGambling"}) {
                try {
                    Method m = plugin.getClass().getMethod(name, String.class);
                    Object r = m.invoke(plugin, faithId);
                    if (r instanceof Boolean b) return b;
                } catch (NoSuchMethodException ignored) {}
            }
            // Doctrine flags may live on the religion record via the manager.
            try {
                Object mgr = managerMethod.invoke(plugin);
                Object data = managerData.invoke(mgr);
                Field religions = data.getClass().getField("religions");
                Object map = religions.get(data);
                if (map instanceof Map<?, ?> mm) for (Object rec : mm.values()) {
                    if (rec == null) continue;
                    try {
                        Object id = rec.getClass().getMethod("id").invoke(rec);
                        if (!faithId.equals(String.valueOf(id))) continue;
                        for (String fname : new String[]{"antiGambling", "gamblingForbidden", "forbidsGambling"}) {
                            try {
                                Field f = rec.getClass().getField(fname);
                                if (f.get(rec) instanceof Boolean b) return b;
                            } catch (NoSuchFieldException ignored) {}
                        }
                    } catch (ReflectiveOperationException ignored) {}
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return false;
    }

    /** Faith locRef "world;blockX;blockY;blockZ" -> Factions claim key "world:chunkX:chunkZ". */
    static String claimKeyOf(String locRef) {
        if (locRef == null) return null;
        String[] p = locRef.split(";");
        if (p.length != 4) return null;
        try {
            int x = Integer.parseInt(p[1].trim()), z = Integer.parseInt(p[3].trim());
            return p[0] + ":" + Math.floorDiv(x, 16) + ":" + Math.floorDiv(z, 16);
        } catch (NumberFormatException e) { return null; }
    }
}
