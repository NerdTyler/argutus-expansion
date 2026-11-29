package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCore's Annals (softdepend): the append-only
 * world chronicle. Tournaments records its significant events (laws enacted,
 * major verdicts, executions, amnesties, escapes, commutations, prisoner
 * exchanges, parole-oath breaks) through ArgutusCore.annals(
 * String type, String text) — the same write path ArgutusNpcs uses.
 * Without Core, events go to the server log only.
 */
public final class CoreHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object corePlugin;
    private Method annalsMethod;

    public CoreHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCore");
        if (p == null) {
            if (!absentWarned) { absentWarned = true; logger.info("ArgutusCore not present (yet) - Tournaments writes its chronicle to the log only; hook retries on next use."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusCore present but not enabled yet - Annals hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            annalsMethod = p.getClass().getMethod("annals", String.class, String.class);
            corePlugin = p;
            ok = true;
            logger.info("ArgutusCore hooked - Tournaments events flow into the Annals.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCore present and ENABLED but its Annals API could not be resolved — GENUINE signature failure, cached for this session (" + e.getMessage() + ") - log-only chronicle.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    public void annals(String type, String text) {
        if (!resolve()) { logger.info("[Annals:" + type + "] " + text); return; }
        try { annalsMethod.invoke(corePlugin, type, text); }
        catch (ReflectiveOperationException e) { logger.info("[Annals:" + type + "] " + text); }
    }
}
