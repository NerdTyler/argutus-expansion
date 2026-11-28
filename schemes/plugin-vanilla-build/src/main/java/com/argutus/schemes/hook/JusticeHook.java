package com.argutus.schemes.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusJustice (softdepend) — §S9: discovery
 * produces Justice EVIDENCE, not scheme verdicts. The intake is
 * Justice's own public API (verified against Justice 1.0.0):
 *   ArgutusJustice#recordOffense(factionUuid, offenderKey,
 *   offenderName, offenseId) -> record id ("" when the target
 *   faction's law code carries no such article — no crime without
 *   a law, the Phase 9 espionage wave's own named remainder).
 * Evidence-strength composition stays JusticeMath's (§J3); this
 * hook only files the record and reports whether it landed. When
 * Justice is absent the manager keeps the evidence lines in
 * SchemesData.evidenceRecords (intake-shaped, ready to file).
 */
public final class JusticeHook {
    private final Logger logger;
    private boolean resolved, ok;
    private Object plugin;
    private Method recordOffenseMethod;

    public JusticeHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusJustice");
            if (p == null) {
                logger.info("ArgutusJustice not present - scheme evidence is ledgered internally (intake-shaped).");
                return false;
            }
            plugin = p;
            recordOffenseMethod = plugin.getClass().getMethod("recordOffense", String.class, String.class, String.class, String.class);
            ok = true;
            logger.info("ArgutusJustice hooked - scheme exposure files §J3 evidence through Justice intake.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusJustice hook failed (" + e.getMessage() + ") - evidence ledgered internally.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /**
     * File an exposure evidence/offense record in the VICTIM faction's
     * jurisdiction against the caught asset/authorizer. Returns the
     * Justice record id, or "" when Justice is absent or the article
     * is not in that faction's code.
     */
    public String recordEvidence(UUID victimFaction, String offenderKey, String offenderName, String offenseId) {
        if (!resolve() || victimFaction == null) return "";
        try {
            Object v = recordOffenseMethod.invoke(plugin, victimFaction.toString(), offenderKey, offenderName, offenseId);
            return v == null ? "" : String.valueOf(v);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }
}
