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
public final class JusticeHook implements RetryableHook {
    private final Logger logger;
    // 1.0.1 (HIGH-1): transients never latch; only a genuine post-enable
    // reflective signature failure hard-caches (see HookLatch).
    private final HookLatch latch = new HookLatch();
    private boolean absentWarned, notReadyWarned;
    private Object plugin;
    private Method recordOffenseMethod;

    public JusticeHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (latch.isConnected()) return true;
        if (latch.isHardFailed()) return false;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusJustice");
        if (p == null) {
            latch.noteTransient();
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusJustice not present (yet) - scheme evidence is ledgered internally (intake-shaped); will retry on next use.");
            }
            return false;
        }
        if (!p.isEnabled()) {
            latch.noteTransient();
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusJustice present but not enabled yet - justice hook will retry.");
            }
            return false;
        }
        try {
            plugin = p;
            recordOffenseMethod = plugin.getClass().getMethod("recordOffense", String.class, String.class, String.class, String.class);
            latch.connect();
            logger.info("ArgutusJustice hooked - scheme exposure files §J3 evidence through Justice intake.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            latch.hardFail();
            logger.warning("ArgutusJustice hook HARD-FAILED (" + e.getMessage()
                    + ") - genuine reflective signature failure against the ENABLED plugin; cached, will NOT retry"
                    + " (transient absences are never cached). Evidence ledgered internally.");
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusJustice"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return latch.isConnected(); }
    @Override public boolean isHardFailed() { return latch.isHardFailed(); }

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
