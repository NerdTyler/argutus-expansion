package com.argutus.blockades.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

/**
 * The Crown seam (SPEC B6) - READ THIS BEFORE "WIRING" ANYTHING:
 * Blockades does NOT push exhaustion into Crown and does NOT edit
 * the Crown tree (another pass owns it). The contract is a PULL,
 * house hook style (cf. Crown's espionageFogWidth contract):
 *
 *   Crown calls ArgutusBlockades#blockadePressureOf(String factionUuid)
 *     -> double in [0,1], or -1 = no data (term reads 0, "as before")
 *   Crown's config gains the PROPOSED key:
 *     exhaustion.blockade-per-day: 0.8
 *   Crown's ExhaustionMath.accrue gains a trailing blockadePressure
 *   parameter defaulting to 0 at every existing call site.
 *
 * This class only reports whether Crown is present and logs the
 * seam state, so an operator can see at a glance whether the bite
 * is wired on the Crown side yet. The number itself is served by
 * BlockadesManager#blockadePressureOf regardless.
 */
public final class CrownHook {
    private final Logger logger;
    private Boolean present;

    public CrownHook(Logger logger) { this.logger = logger; }

    public boolean crownPresent() {
        if (present == null) {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
            present = p != null;
            if (present) logger.info("ArgutusCrown present - the B6 bite lands when Crown's pull of blockadePressureOf is wired on ITS side (proposed key exhaustion.blockade-per-day: 0.8). Blockades serves the number either way.");
            else logger.info("ArgutusCrown not present - blockadePressureOf is still served by this plugin's public API; no exhaustion bite until Crown is installed and pulls it.");
        }
        return present;
    }
}
