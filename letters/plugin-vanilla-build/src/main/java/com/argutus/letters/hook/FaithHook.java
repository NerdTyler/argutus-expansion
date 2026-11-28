package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFaith (softdepend) — §L7.5: without
 * Faith, §L7.5 is inert. Faith supplies the doctrine predicate
 * through its own machinery (FAITH-SPEC §F10 tenet-compliance):
 * honorsOpenDealing(factionId) reads the faction's STATE FAITH —
 * state faiths carrying the War tenet return true (open challenge
 * is sacred), as does any faith Faith flags with the open-dealing
 * doctrine; a state cult (the nation's god is the leader) follows
 * the leader's form without censure.
 *
 * Sanction is Faith's currency, spent through Faith's own pipes:
 * Letters defines NO number for it. Where Faith exposes a sanction
 * amount, Letters passes it to Crown's ledger as a FAITH_SANCTION
 * cause through CrownHook; where it does not, the sanction is
 * recorded in Letters' ledger + the Annals and lands when Faith's
 * pipe is present. Censure pressure accrues inside Faith's own
 * at-war/violated-tenet machinery (cited) — Letters only reports
 * the declaration's form via its public API.
 */
public final class FaithHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object faithPlugin;
    private Method honorsMethod, sanctionMethod, censureMethod;

    public FaithHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFaith");
            if (p == null) {
                logger.info("ArgutusFaith not present - L7.5 (doctrine honors open dealing) is inert.");
                return false;
            }
            faithPlugin = p;
            honorsMethod = find(p.getClass(), "honorsOpenDealing", UUID.class);
            sanctionMethod = find(p.getClass(), "sanctionAmount", UUID.class);
            if (sanctionMethod == null) sanctionMethod = find(p.getClass(), "faithSanctionAmount", UUID.class);
            censureMethod = find(p.getClass(), "censurePressure", UUID.class);
            ok = honorsMethod != null || censureMethod != null;
            logger.info("ArgutusFaith hooked - honorsOpenDealing=" + (honorsMethod != null)
                    + ", sanctionPipe=" + (sanctionMethod != null) + ", censurePressure=" + (censureMethod != null) + ".");
            return ok;
        } catch (RuntimeException e) {
            logger.warning("ArgutusFaith hook failed (" + e.getMessage() + ") - L7.5 inert.");
            ok = false;
            return false;
        }
    }

    private static Method find(Class<?> cls, String name, Class<?>... params) {
        try { return cls.getMethod(name, params); } catch (NoSuchMethodException e) { return null; }
    }

    public boolean available() { return resolve(); }

    /** §L7.5 predicate; false when Faith or the predicate is absent (the section is inert). */
    public boolean honorsOpenDealing(UUID factionId) {
        if (!resolve() || honorsMethod == null || factionId == null) return false;
        try {
            Object r = honorsMethod.invoke(faithPlugin, factionId);
            return r instanceof Boolean b && b;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** Faith's sanction amount for a sanctioned act, or NaN when Faith defines no pipe here. */
    public double sanctionAmount(UUID factionId) {
        if (!resolve() || sanctionMethod == null || factionId == null) return Double.NaN;
        try {
            Object r = sanctionMethod.invoke(faithPlugin, factionId);
            return r instanceof Number n ? n.doubleValue() : Double.NaN;
        } catch (ReflectiveOperationException e) { return Double.NaN; }
    }

    /** Read-only: Faith's standing censure pressure value for a faction (cited, §F10). */
    public double censurePressure(UUID factionId) {
        if (!resolve() || censureMethod == null || factionId == null) return 0.0;
        try {
            Object r = censureMethod.invoke(faithPlugin, factionId);
            return r instanceof Number n ? n.doubleValue() : 0.0;
        } catch (ReflectiveOperationException e) { return 0.0; }
    }
}
