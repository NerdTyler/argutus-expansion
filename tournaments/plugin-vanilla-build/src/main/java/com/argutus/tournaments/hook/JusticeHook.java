package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusJustice (softdepend) for §T9's
 * GamblingGate and §T10/§T11's offense records:
 *
 *  - gamblingEnabled(faction): reads the faction's J2 law code for
 *    an enabled GAMBLING article, through Justice's public
 *    manager().data().lawCodes (records expose faction + articles;
 *    each article exposes its enabled flag). Returns null when
 *    Justice or the code cannot be read — GamblingGate treats null
 *    as NOT enabled: a book needs a law that allows it.
 *  - recordOffense(...): ArgutusJustice's public API — safe-conduct
 *    violations and grounds attacks file assault records in the
 *    victim's home jurisdiction (§T10). Tournaments accuses no one
 *    beyond the mechanical record (§T11); courts do the rest.
 */
public final class JusticeHook {
    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object plugin;
    private Method managerMethod, recordOffenseMethod;

    public JusticeHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusJustice");
        if (p == null) {
            if (!absentWarned) { absentWarned = true; logger.info("ArgutusJustice not present (yet) - the book's law gate reads CLOSED and truce offenses go unfiled (§T9/§T10); hook retries on next use."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusJustice present but not enabled yet - hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            plugin = p;
            managerMethod = p.getClass().getMethod("manager");
            if (managerMethod.invoke(p) == null) {
                // Manager seam still null on an enabled plugin: transient — un-latch and retry next call.
                resolved = false;
                logger.info("ArgutusJustice enabled but manager() still null - hook will retry.");
                return false;
            }
            try { recordOffenseMethod = p.getClass().getMethod("recordOffense",
                    String.class, String.class, String.class, String.class); }
            catch (NoSuchMethodException ignored) { recordOffenseMethod = null; }
            ok = true;
            logger.info("ArgutusJustice hooked - GAMBLING law gate + offense filing live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusJustice present and ENABLED but its API could not be resolved — GENUINE signature failure, cached for this session (" + e.getMessage() + ") - law gate reads closed.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** True/false when the faction's law code is readable; null when Justice or the code is absent. */
    public Boolean gamblingEnabled(UUID factionId) {
        if (!resolve() || factionId == null) return null;
        try {
            Object mgr = managerMethod.invoke(plugin);
            Object data = mgr.getClass().getMethod("data").invoke(mgr);
            Object codes = data.getClass().getField("lawCodes").get(data);
            if (!(codes instanceof Iterable<?> it)) return null;
            for (Object rec : it) {
                if (rec == null) continue;
                Object fac = rec.getClass().getField("faction").get(rec);
                if (!factionId.toString().equals(String.valueOf(fac))) continue;
                Object articles = rec.getClass().getField("articles").get(rec);
                if (!(articles instanceof Map<?, ?> map)) return null;
                Object article = map.get("gambling");
                if (article == null) return Boolean.FALSE;
                Object enabled = article.getClass().getField("enabled").get(article);
                return Boolean.TRUE.equals(enabled) ? Boolean.TRUE : Boolean.FALSE;
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /** File an offense via Justice's public API (§T10 safe-conduct / §T11 evidence). Returns the record id or "". */
    public String recordOffense(UUID factionId, String offenderKey, String offenderName, String offenseId) {
        if (!resolve() || recordOffenseMethod == null || factionId == null) return "";
        try {
            Object r = recordOffenseMethod.invoke(plugin, factionId.toString(), offenderKey, offenderName, offenseId);
            return r == null ? "" : String.valueOf(r);
        } catch (ReflectiveOperationException e) { return ""; }
    }
}
