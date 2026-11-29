package com.argutus.letters.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNPCs (softdepend) — §L1/§L5.1/§L11:
 * without NPCs there are no citizen couriers (player-carried and
 * contract-via-board paths remain, §L5.3 degradation). The POST
 * DESK is an NPCs service desk (NPCs SPEC §8, cited); couriers walk
 * NPCs transport/routing machinery (cited) — Letters computes the
 * route estimate from §L6 math and never re-implements transport.
 *
 * This hook also reads the two §L11 facts Letters must respect:
 * a faction's Director mandate (the NEVER list — Letters enforces
 * directorMayDispatch itself, in LetterRules, from the actor flag
 * its callers supply) and whether a faction is player-led (the
 * §25.11 handicap reads it in LetterRules.offensiveInterceptAllowed).
 * Both reads are tolerant: an older NPCs build without them leaves
 * the accessors on their safe defaults (no mandate known -> drafting
 * rules unchanged; player-led unknown -> treated as player, the
 * handicap's protective side).
 *
 * Audit 2026-11-28 HIGH-1: resolution follows the NPCs 1.4.2
 * RetryableHook pattern — TRANSIENT outcomes (NPCs absent / not yet
 * enabled) are NEVER cached; the tolerant accessors stay optional
 * (their absence is a safe default, not a failure), so an ENABLED
 * NPCs connects. Only a genuine probing failure against an ENABLED
 * NPCs hard-caches, with a distinguishing "HARD FAILURE (cached)"
 * log line.
 */
public final class NpcsHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object npcsPlugin;
    private Method mandateMethod, playerFactionMethod;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
        if (p == null) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusNPCs not present (yet) - no citizen couriers for now; player-carried and contract-board paths remain (L5.3). The hook will retry.");
            }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusNPCs present but not enabled yet - NPCs hook will retry.");
            }
            return false;
        }
        resolved = true;
        try {
            npcsPlugin = p;
            mandateMethod = find(p.getClass(), "directorMandateOf", UUID.class);
            if (mandateMethod == null) mandateMethod = find(p.getClass(), "mandateOf", UUID.class);
            playerFactionMethod = find(p.getClass(), "isPlayerFaction", UUID.class);
            if (playerFactionMethod == null) playerFactionMethod = find(p.getClass(), "isPlayerLed", UUID.class);
            ok = true;
            logger.info("ArgutusNPCs hooked - post-desk citizen couriers available; mandate read="
                    + (mandateMethod != null) + ".");
            return true;
        } catch (RuntimeException e) {
            logger.warning("ArgutusNPCs hook HARD FAILURE (cached): probing enabled ArgutusNPCs failed ("
                    + e.getMessage() + ") - citizen couriers unavailable for this session.");
            ok = false;
            return false;
        }
    }

    private static Method find(Class<?> cls, String name, Class<?>... params) {
        try { return cls.getMethod(name, params); } catch (NoSuchMethodException e) { return null; }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusNPCs"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /** The faction's Director mandate id (ADVISOR/STEWARD/VICEROY/NONE...), or "" when unknown. */
    public String directorMandateOf(UUID factionId) {
        if (!resolve() || mandateMethod == null || factionId == null) return "";
        try {
            Object r = mandateMethod.invoke(npcsPlugin, factionId);
            return r == null ? "" : String.valueOf(r);
        } catch (ReflectiveOperationException e) { return ""; }
    }

    /** Protective default (§L11): unknown reads as player-led, so the handicap protects. */
    public boolean isPlayerFaction(UUID factionId) {
        if (!resolve() || playerFactionMethod == null || factionId == null) return true;
        try {
            Object r = playerFactionMethod.invoke(npcsPlugin, factionId);
            return !(r instanceof Boolean b) || b;
        } catch (ReflectiveOperationException e) { return true; }
    }
}
