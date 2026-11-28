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
 */
public final class CoreHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object corePlugin;
    private Method annalsMethod;

    public CoreHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCore");
            if (p == null) {
                logger.info("ArgutusCore not present - Letters writes its chronicle to the log only.");
                return false;
            }
            annalsMethod = p.getClass().getMethod("annals", String.class, String.class);
            corePlugin = p;
            ok = true;
            logger.info("ArgutusCore hooked - Letters events flow into the Annals.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCore Annals hook failed (" + e.getMessage() + ") - log-only chronicle.");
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
