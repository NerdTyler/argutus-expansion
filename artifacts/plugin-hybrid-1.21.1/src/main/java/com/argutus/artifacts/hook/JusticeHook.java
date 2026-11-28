package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusJustice (softdepend). Stealing an
 * artifact is THEFT under the victim faction's law code (SPEC
 * A8.1 — Justice section J2: theft is already an article;
 * Artifacts registers artifact theft as the theft article's named
 * aggravated class). The case machinery is Justice's, cited
 * whole: this hook calls Justice's public recordOffense API with
 * the offense id "artifact-theft" (falling back to the plain
 * "theft" article when the victim's code carries no aggravated
 * class yet — the severity floor itself lives in JUSTICE's
 * config, A12). Artifacts supplies the facts (evidence inputs:
 * witness sampling of a populated building, the strong physical
 * trace of a broken anchored display); JusticeMath prices them —
 * there is no second evidence math here.
 * Without Justice: theft is grievance + provenance only (A15).
 */
public final class JusticeHook {
    private final Logger logger;
    private boolean resolved, ok;
    private Object justicePlugin;
    private Method recordOffenseMethod;

    public JusticeHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusJustice");
            if (p == null) {
                logger.info("ArgutusJustice not present - artifact theft is grievance + provenance only (A15).");
                return false;
            }
            recordOffenseMethod = p.getClass().getMethod("recordOffense",
                    String.class, String.class, String.class, String.class);
            justicePlugin = p;
            ok = true;
            logger.info("ArgutusJustice hooked - artifact theft files aggravated theft cases.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusJustice hook failed (" + e.getMessage() + ") - theft is provenance only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /**
     * File the theft case. Returns the Justice offense record id,
     * or "" when Justice is absent or the victim faction's code
     * carries neither the aggravated class nor the theft article.
     */
    public String recordArtifactTheft(UUID victimFaction, String offenderKey, String offenderName) {
        if (!resolve() || victimFaction == null) return "";
        try {
            Object r = recordOffenseMethod.invoke(justicePlugin, victimFaction.toString(),
                    offenderKey, offenderName, "artifact-theft");
            if (r != null && !String.valueOf(r).isBlank()) return String.valueOf(r);
            Object r2 = recordOffenseMethod.invoke(justicePlugin, victimFaction.toString(),
                    offenderKey, offenderName, "theft");
            return r2 == null ? "" : String.valueOf(r2);
        } catch (ReflectiveOperationException e) { return ""; }
    }
}
