package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.List;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFaith (softdepend). Faith owns the
 * sacred facts (SPEC A3.2 / A14): canonization events designate
 * relics — Faith calls Artifacts' public canonizeRelic API — and
 * temple tiers are relic homes (section F3). Artifacts reads
 * back: the state faith of a faction (ArgutusFaith.stateFaithOf,
 * the rite's venue faith for REGALIA, A9.3), a religion's name,
 * and the temple registry (FaithManager.temples() — Temple
 * records with tier() / religionId() / name() / locRef() read
 * tolerantly) to confirm a cathedral-tier venue for the rite of
 * preservation. Without Faith: no RELIC mints and no rite (A15)
 * — regalia and masterworks are unaffected.
 */
public final class FaithHook {
    private final Logger logger;
    private boolean resolved, ok;
    private Object plugin;
    private Object manager;
    private Method stateFaithMethod, religionNameMethod, templesMethod;

    public FaithHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFaith");
            if (p == null) {
                logger.info("ArgutusFaith not present - no relic mints, no rite of preservation (A15).");
                return false;
            }
            plugin = p;
            try { stateFaithMethod = p.getClass().getMethod("stateFaithOf", java.util.UUID.class); }
            catch (NoSuchMethodException e) { stateFaithMethod = null; }
            try { religionNameMethod = p.getClass().getMethod("religionName", String.class); }
            catch (NoSuchMethodException e) { religionNameMethod = null; }
            try {
                manager = p.getClass().getMethod("manager").invoke(p);
                templesMethod = manager.getClass().getMethod("temples");
            } catch (ReflectiveOperationException e) { templesMethod = null; }
            ok = true;
            logger.info("ArgutusFaith hooked - canonization relics and cathedral rites live.");
            return true;
        } catch (RuntimeException e) {
            logger.warning("ArgutusFaith hook failed (" + e.getMessage() + ") - relics off.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** The faction's state faith id ("" when none / Faith absent) — the A9.3 venue faith for regalia. */
    public String stateFaithOf(java.util.UUID factionId) {
        if (!resolve() || stateFaithMethod == null || factionId == null) return "";
        try {
            Object r = stateFaithMethod.invoke(plugin, factionId);
            return r == null ? "" : String.valueOf(r);
        } catch (ReflectiveOperationException e) { return ""; }
    }

    public String religionName(String faithId) {
        if (!resolve() || religionNameMethod == null || faithId == null) return faithId == null ? "" : faithId;
        try {
            Object r = religionNameMethod.invoke(plugin, faithId);
            return r == null ? faithId : String.valueOf(r);
        } catch (ReflectiveOperationException e) { return faithId; }
    }

    /**
     * True when Faith's temple registry holds a CATHEDRAL-tier
     * temple of the given faith whose name or location reference
     * matches the label the officiant named. When faithId is
     * blank, any cathedral matches (an unbound masterwork may be
     * sanctified at any cathedral whose faith does not forbid it —
     * the tenet check is Faith's, A9.3).
     */
    public boolean isCathedral(String faithId, String templeLabel) {
        if (!resolve() || templesMethod == null || templeLabel == null) return false;
        try {
            Object temples = templesMethod.invoke(manager);
            if (!(temples instanceof List<?> list)) return false;
            for (Object t : list) {
                if (t == null) continue;
                String tier = str(call(t, "tier"));
                if (!"CATHEDRAL".equalsIgnoreCase(tier)) continue;
                if (faithId != null && !faithId.isBlank()) {
                    String rel = str(call(t, "religionId"));
                    if (!rel.isBlank() && !rel.equals(faithId)) continue;
                }
                String name = str(call(t, "name"));
                String loc = str(call(t, "locRef"));
                if (templeLabel.equalsIgnoreCase(name) || templeLabel.equalsIgnoreCase(loc)) return true;
            }
            return false;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** Labels of every CATHEDRAL-tier temple of a faith (hub rite picker); empty when unknown. */
    public java.util.List<String> cathedralLabels(String faithId) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (!resolve() || templesMethod == null) return out;
        try {
            Object temples = templesMethod.invoke(manager);
            if (!(temples instanceof List<?> list)) return out;
            for (Object t : list) {
                if (t == null) continue;
                if (!"CATHEDRAL".equalsIgnoreCase(str(call(t, "tier")))) continue;
                if (faithId != null && !faithId.isBlank()) {
                    String rel = str(call(t, "religionId"));
                    if (!rel.isBlank() && !rel.equals(faithId)) continue;
                }
                String name = str(call(t, "name"));
                out.add(name.isBlank() ? str(call(t, "locRef")) : name);
            }
            return out;
        } catch (ReflectiveOperationException e) { return out; }
    }

    private static Object call(Object target, String method) {
        try { return target.getClass().getMethod(method).invoke(target); }
        catch (ReflectiveOperationException e) { return null; }
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }
}
