package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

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
 */
public final class CrownHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object crownData;
    private Method addEventMethod;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
            if (p == null) {
                logger.info("ArgutusCrown not present - the L7.1/L7.2 bonuses have no ledger to land in and are absent; letters still deliver.");
                return false;
            }
            Method managerM = p.getClass().getMethod("manager");
            Object manager = managerM.invoke(p);
            Method dataM = manager.getClass().getMethod("data");
            crownData = dataM.invoke(manager);
            addEventMethod = crownData.getClass().getMethod("addLegitimacyEvent",
                    UUID.class, long.class, double.class, String.class, String.class);
            ok = true;
            logger.info("ArgutusCrown hooked - letter-declaration legitimacy lands as ledger events (C4 path).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCrown ledger hook failed (" + e.getMessage() + ") - L7.1/L7.2 bonuses absent.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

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
