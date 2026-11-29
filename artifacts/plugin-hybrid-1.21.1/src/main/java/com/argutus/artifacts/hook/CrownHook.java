package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCrown (softdepend) — the A5.1b
 * seam, and the ONLY way Artifacts touches Crown: legitimacy
 * EVENTS, appended to Crown's event ledger, of the five classes
 * ArtifactLogic.CROWN_EVENT_CLASSES defines. Crown's derivation
 * prices the magnitudes from Crown's config; Artifacts supplies
 * only the class, the party and the artifact's fame as context.
 * There is no score path here because Crown has none to offer —
 * invariant I2 (SPEC A13, Crown section C4's law extended across
 * the seam).
 *
 * The append is resolved tolerantly against the plugin and its
 * manager (recordLegitimacyEvent / appendLegitimacyEvent /
 * recordCrownEvent, (UUID, String, String)). The currently
 * shipped Crown build keeps its ledger write internal; when no
 * surface binds, events are dropped silently per A15 (no ledger
 * seam exists to take them) and the drop is logged once.
 */
public final class CrownHook implements RetryableHook {
    private final Logger logger;
    private boolean resolved, ok, seamMissingLogged;
    private boolean absentWarned, notReadyWarned, managerNullWarned;
    private Object target;
    private Method appendMethod;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
        if (p == null) {
            if (!absentWarned) { absentWarned = true;
                logger.info("ArgutusCrown not present (yet) - prestige publishes for local surfaces only; legitimacy events dropped (A15); will retry."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true;
                logger.info("ArgutusCrown present but not enabled yet - crown hook will retry."); }
            return false;
        }
        Object mgr = null;
        boolean managerSeam = false;
        try {
            java.lang.reflect.Method mm = p.getClass().getMethod("manager");
            managerSeam = true;
            mgr = mm.invoke(p);
        } catch (NoSuchMethodException ignored) {
            // No manager() seam on this build - plugin-only search below is the tolerant path.
        } catch (ReflectiveOperationException e) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusCrown manager() not ready yet - crown hook will retry, NOT cached."); }
            return false;
        }
        if (managerSeam && mgr == null) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusCrown manager() is null (not finished enabling) - crown hook will retry, NOT cached."); }
            return false;
        }
        resolved = true;
        try {
            for (Object t : new Object[]{p, mgr}) {
                if (t == null) continue;
                for (String name : new String[]{"recordLegitimacyEvent", "appendLegitimacyEvent", "recordCrownEvent"}) {
                    try {
                        appendMethod = t.getClass().getMethod(name, UUID.class, String.class, String.class);
                        target = t;
                        break;
                    } catch (NoSuchMethodException ignored) {}
                }
                if (appendMethod != null) break;
            }
            ok = true;
            logger.info("ArgutusCrown hooked - prestige publication readable by Crown"
                    + (appendMethod == null
                        ? " (no public legitimacy-event seam on this Crown build - A5.1b events drop silently until Crown exposes one)."
                        : " (legitimacy event seam bound)."));
            return true;
        } catch (RuntimeException e) {
            logger.warning("ArgutusCrown hook HARD-CACHED (genuine post-enable failure; will not retry) (" + e.getMessage() + ") - Crown interlock off.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusCrown"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /** True when a live event-append seam is bound (false = events drop silently, A15). */
    public boolean eventSeamBound() { resolve(); return appendMethod != null; }

    /**
     * Append ONE legitimacy event of a class from
     * ArtifactLogic.CROWN_EVENT_CLASSES. Callers pass only classes
     * ArtifactLogic.crownEventFor produced — this method refuses
     * anything outside the closed set, so no other code path can
     * widen the seam (I2).
     */
    public boolean appendLegitimacyEvent(UUID factionId, String eventClass, String context) {
        if (!resolve() || factionId == null || eventClass == null) return false;
        if (!com.argutus.artifacts.logic.ArtifactLogic.CROWN_EVENT_CLASSES.contains(eventClass)) return false;
        if (appendMethod == null) {
            if (!seamMissingLogged) {
                seamMissingLogged = true;
                logger.info("Crown legitimacy event " + eventClass + " dropped: this Crown build exposes no event-append seam (A15).");
            }
            return false;
        }
        try {
            appendMethod.invoke(target, factionId, eventClass, context == null ? "" : context);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
