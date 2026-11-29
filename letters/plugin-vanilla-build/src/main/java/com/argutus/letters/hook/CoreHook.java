package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCore's Annals (softdepend): the append-only
 * world chronicle. Letters records declaration FORMS permanently through
 * it (§L7.6: "declared by letter, seal intact, warning given" / "declared
 * without warning" / the ambush second entry of a voided letter
 * declaration). The chronicle is append-only; no later act rewrites an
 * entry. Without Core, entries go to the server log only.
 *
 * Audit 2026-11-28 HIGH-1: resolution follows the NPCs 1.4.2
 * RetryableHook pattern — TRANSIENT outcomes (Core absent / not yet
 * enabled) are NEVER cached; only a genuine reflective signature
 * failure against an ENABLED Core hard-caches, with a distinguishing
 * "HARD FAILURE (cached)" log line.
 */
public final class CoreHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object corePlugin;
    private Method annalsMethod;

    public CoreHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCore");
        if (p == null) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusCore not present (yet) - Letters writes its chronicle to the log only for now; the hook will retry.");
            }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusCore present but not enabled yet - Annals hook will retry.");
            }
            return false;
        }
        // Target is enabled: a reflective failure from here is GENUINE.
        resolved = true;
        try {
            annalsMethod = p.getClass().getMethod("annals", String.class, String.class);
            corePlugin = p;
            ok = true;
            logger.info("ArgutusCore hooked - Letters events flow into the Annals.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCore Annals hook HARD FAILURE (cached): enabled ArgutusCore has no compatible annals(String,String) method ("
                    + e.getMessage() + ") - log-only chronicle for this session.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusCore"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    public void annals(String type, String text) {
        if (!resolve()) { logger.info("[Annals:" + type + "] " + text); return; }
        try { annalsMethod.invoke(corePlugin, type, text); }
        catch (ReflectiveOperationException e) { logger.info("[Annals:" + type + "] " + text); }
    }
}
