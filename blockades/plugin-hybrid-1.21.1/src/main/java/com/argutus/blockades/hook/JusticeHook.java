package com.argutus.blockades.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusJustice (softdepend) - B7's caught
 * runners land through Justice's EXISTING offense intake: the
 * smuggling article (J2), evidence generated under J3 (the
 * interception IS the guard observation; witnesses = the
 * intercepting crews). No Justice change beyond accepting the new
 * evidence source (B14). Custody/POW handling stays in the cited
 * existing machinery (NPCs prisoners / Justice J6) - this hook
 * files the case; it builds no jail.
 */
public final class JusticeHook {
    private final Logger logger;
    private boolean resolved, ok;
    private Object justicePlugin;
    private Method recordOffense;

    public JusticeHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusJustice");
            if (p == null) {
                logger.info("ArgutusJustice not present - caught runners are logged locally; no smuggling case can be filed.");
                return false;
            }
            justicePlugin = p;
            recordOffense = p.getClass().getMethod("recordOffense", String.class, String.class, String.class, String.class);
            ok = true;
            logger.info("ArgutusJustice hooked - smuggling cases file through the existing J2 intake.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusJustice hook failed (" + e.getMessage() + ") - smuggling cases will be local-log only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /**
     * File a smuggling offense in the BLOCKADER's court (jurisdiction
     * is the blockading faction's - the offense is against its war
     * measure, B7). Returns the offense record id, or "" when Justice
     * is absent or its code disables the article.
     */
    public String fileSmugglingCase(UUID blockaderFaction, String offenderKey, String offenderName) {
        if (!resolve() || blockaderFaction == null) return "";
        try {
            Object v = recordOffense.invoke(justicePlugin, blockaderFaction.toString(), offenderKey, offenderName, "smuggling");
            return v == null ? "" : String.valueOf(v);
        } catch (ReflectiveOperationException e) { return ""; }
    }
}
