package com.argutus.blockades.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

/**
 * The Crown seam (SPEC B6): Blockades does NOT push exhaustion into
 * Crown; Crown PULLS blockadePressureOf. This class only reports
 * presence. HIGH-1: absence / not-yet-enabled is TRANSIENT and is
 * never cached - only a confirmed present Crown is cached.
 */
public final class CrownHook implements RetryableHook {
    private final Logger logger;
    private Boolean present;
    private boolean warnedAbsent;

    public CrownHook(Logger logger) { this.logger = logger; }

    public boolean crownPresent() {
        if (present != null) return present;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
        if (p == null || !p.isEnabled()) {
            if (!warnedAbsent) { warnedAbsent = true; logger.info("ArgutusCrown not present/enabled yet - blockadePressureOf is still served; presence will be re-checked (not cached)."); }
            return false;
        }
        present = true;
        logger.info("ArgutusCrown present - the B6 bite lands when Crown's pull of blockadePressureOf is wired on ITS side (proposed key exhaustion.blockade-per-day: 0.8). Blockades serves the number either way.");
        return true;
    }

    @Override public String hookName() { return "ArgutusCrown"; }
    @Override public boolean attemptConnect() { return crownPresent(); }
    @Override public boolean isConnected() { return Boolean.TRUE.equals(present); }
    @Override public boolean isHardFailed() { return false; }
}
