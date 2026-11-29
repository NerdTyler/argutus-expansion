package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNPCs (softdepend): the bloodline
 * system Artifacts cites for inheritance (SPEC A7.2 / A14) — the
 * heirs store and its designatedHeirOf read (NPCs section 28.11),
 * citizen existence for custody facts, and citizen smiths for
 * commissions (A3.1). Artifacts never re-implements the line; it
 * reads the heir and routes the artifact beside the money
 * waterfall (section 4.6.1 moves MONEY; artifacts are not money).
 * Without NPCs: no citizen smiths (player-fulfilled commissions
 * only), no citizen inheritance (player heir path only), no
 * espionage theft (A15).
 *
 * Resolved API (verified against ArgutusNPCs): the plugin's
 * manager() -> NpcManager.designatedHeirOf(UUID) -> NpcRecord
 * (uuid() / name() accessors read tolerantly).
 */
public final class NpcsHook implements RetryableHook {
    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned, managerNullWarned;
    private Object manager;
    private Method designatedHeirMethod;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
        if (p == null) {
            if (!absentWarned) { absentWarned = true;
                logger.info("ArgutusNPCs not present (yet) - no citizen smiths or citizen inheritance (A15); player paths only; will retry."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true;
                logger.info("ArgutusNPCs present but not enabled yet - NPCs hook will retry."); }
            return false;
        }
        Object mgrObj;
        try { mgrObj = p.getClass().getMethod("manager").invoke(p); }
        catch (ReflectiveOperationException e) {
            resolved = true; ok = false;
            logger.warning("ArgutusNPCs hook HARD-CACHED (genuine post-enable signature failure; will not retry) - manager() seam failed (" + e.getMessage() + ").");
            return false;
        }
        if (mgrObj == null) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusNPCs manager() is null (not finished enabling) - NPCs hook will retry, NOT cached."); }
            return false;
        }
        manager = mgrObj;
        resolved = true;
        try {
            try { designatedHeirMethod = manager.getClass().getMethod("designatedHeirOf", UUID.class); }
            catch (NoSuchMethodException e) { designatedHeirMethod = null; }
            ok = true;
            logger.info("ArgutusNPCs hooked - heirs, citizen custody and citizen smiths live"
                    + (designatedHeirMethod == null ? " (no designatedHeirOf surface on this build - heir path degrades to line/vault)." : "."));
            return true;
        } catch (RuntimeException e) {
            logger.warning("ArgutusNPCs hook HARD-CACHED (genuine post-enable signature failure; will not retry) (" + e.getMessage() + ") - player paths only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusNPCs"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /**
     * The designated heir of a player (NPCs section 28.11 heirs
     * store), as a citizen key "npc:<uuid>" or a player uuid
     * string; null when there is no designated heir or NPCs is
     * absent. The heir record's own accessors are read tolerantly.
     */
    public String designatedHeirKeyOf(UUID player) {
        if (!resolve() || designatedHeirMethod == null || player == null) return null;
        try {
            Object heir = designatedHeirMethod.invoke(manager, player);
            if (heir == null) return null;
            for (String accessor : new String[]{"uuid", "id", "key"}) {
                try {
                    Object v = heir.getClass().getMethod(accessor).invoke(heir);
                    if (v != null && !String.valueOf(v).isBlank()) {
                        String s = String.valueOf(v);
                        try { UUID.fromString(s); return "npc:" + s; }
                        catch (IllegalArgumentException e) { return s; }
                    }
                } catch (NoSuchMethodException ignored) {}
            }
            return null;
        } catch (ReflectiveOperationException e) { return null; }
    }

    /** Display name for a citizen key, when NPCs can supply one; "" otherwise. */
    public String citizenName(String citizenKey) {
        return "";
    }
}
