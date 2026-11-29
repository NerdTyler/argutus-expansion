package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCrown (softdepend) — §L1/§L7.1: without
 * Crown, the §L7.1/§L7.2 bonuses have no ledger to land in and are
 * simply absent (the letter still delivers, the war still begins).
 *
 * §C4 is absolute: legitimacy has NO API path outside the event
 * ledger, so the §L7.1 bonus IS a ledger event, appended through
 * Crown's own event path — the same CrownData.addLegitimacyEvent
 * (UUID, day, delta, kind, detail) that CrownManager itself calls,
 * reached via ArgutusCrown.manager().data(). Letters never touches
 * the derived score. Voiding (§L7.4) appends an equal and opposite
 * event ("the letter was a lie"); the pair stands forever.
 *
 * The §L7.2 exhaustion factor is NOT applied here: accrual is Crown's
 * math (§C3) and Crown reads the declaration FORM + the
 * LetterMath.bonusEligibility verdict through Letters' public API
 * (ArgutusLetters#declarationBonus) — the cited-modifier pattern of
 * §C3's mercenary precedent, never a Letters-side adjustment.
 *
 * Audit 2026-11-28 HIGH-1: resolution follows the NPCs 1.4.2
 * RetryableHook pattern — TRANSIENT outcomes (Crown absent / not yet
 * enabled / manager() or data() still null) are NEVER cached; only a
 * genuine reflective signature failure against an ENABLED Crown with
 * a live manager hard-caches, with a distinguishing "HARD FAILURE
 * (cached)" log line.
 */
public final class CrownHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object crownData;
    private Method addEventMethod;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
        if (p == null) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusCrown not present (yet) - the L7.1/L7.2 bonuses have no ledger to land in for now; the hook will retry. Letters still deliver.");
            }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusCrown present but not enabled yet - Crown hook will retry.");
            }
            return false;
        }
        try {
            Method managerM = p.getClass().getMethod("manager");
            Object manager = managerM.invoke(p);
            if (manager == null) {
                if (!notReadyWarned) {
                    notReadyWarned = true;
                    logger.info("ArgutusCrown enabled but manager() is still null - Crown hook will retry.");
                }
                return false;
            }
            Method dataM = manager.getClass().getMethod("data");
            Object data = dataM.invoke(manager);
            if (data == null) {
                if (!notReadyWarned) {
                    notReadyWarned = true;
                    logger.info("ArgutusCrown manager live but data() is still null - Crown hook will retry.");
                }
                return false;
            }
            // Manager + data are live: a signature failure from here is GENUINE.
            resolved = true;
            addEventMethod = data.getClass().getMethod("addLegitimacyEvent",
                    UUID.class, long.class, double.class, String.class, String.class);
            crownData = data;
            ok = true;
            logger.info("ArgutusCrown hooked - letter-declaration legitimacy lands as ledger events (C4 path).");
            return true;
        } catch (NoSuchMethodException e) {
            resolved = true;
            logger.warning("ArgutusCrown ledger hook HARD FAILURE (cached): enabled ArgutusCrown has no compatible manager/data/addLegitimacyEvent surface ("
                    + e.getMessage() + ") - L7.1/L7.2 bonuses absent for this session.");
            ok = false;
            return false;
        } catch (InvocationTargetException | IllegalAccessException | RuntimeException e) {
            // A live target whose accessors throw is mid-enable, not a
            // signature failure: transient, never cached.
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusCrown accessors not ready yet (" + e.getMessage() + ") - Crown hook will retry.");
            }
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusCrown"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /** Append one legitimacy ledger event through Crown's own event path (§L7.1). */
    public boolean appendLegitimacyEvent(UUID factionId, long day, double delta, String kind, String detail) {
        if (!resolve() || factionId == null) return false;
        try {
            addEventMethod.invoke(crownData, factionId, day, delta, kind, detail);
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("Crown ledger append failed: " + e.getMessage());
            return false;
        }
    }
}
