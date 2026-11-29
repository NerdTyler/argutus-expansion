package com.argutus.blockades;

import com.argutus.blockades.command.BlockadeCommand;
import com.argutus.blockades.gui.BlockadesHub;
import com.argutus.blockades.hook.CrownHook;
import com.argutus.blockades.hook.FactionsHook;
import com.argutus.blockades.hook.JusticeHook;
import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.hook.VaultHook;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * ArgutusBlockades 1.0.2 - naval blockades for the Argutus stack
 * (SPEC B1-B14, rulings R67-R72). One war action inside a declared
 * war: a fleet commitment against an enemy port. Geography is the
 * gate - no port, no blockade; no fleet, no blockade.
 *
 * DEVIATION OF RECORD (flagged, not hidden): SPEC B14's design home
 * puts blockade state inside ArgutusFactions. Tyler's Phase 10
 * build order (2026-11-27 21:34) builds Blockades as its own plugin
 * mirroring the Justice dual-variant layout, so the records live in
 * this plugin's blockades.yml keyed by warId, war state is read
 * through the Factions hook, and war-death cleanup closes every
 * record under a dead war the same cycle. The spec text is NOT
 * edited by this build.
 *
 * PUBLIC API (consumed reflectively by sibling plugins - signatures
 * deliberately stay String/primitive):
 *   blockadePressureOf(String factionUuid) -> double 0..1, -1 = no data
 *       THE B6 seam: Crown pulls this for its ONE proposed additive
 *       exhaustion term (exhaustion.blockade-per-day: 0.8). This
 *       plugin never writes Crown state.
 *   portEffectiveness(String portId) -> double (stronger-single, B2)
 *   isPortBlockaded(String portId) -> boolean
 *   liftBlockadesForWar(String warId, String blockaderUuid, double indemnity) -> int
 *       THE B8.4 first door (added 1.0.1): the LIFT BLOCKADE
 *       settlement term ArgutusFactions probes for. warId is the
 *       Factions pair key - the key this plugin's own FactionsHook
 *       derives and commit() stamps on records. The indemnity is
 *       informational only; Factions moves the money itself.
 *   fileRunnerResult(...) is internal; caught runners reach Justice
 *   through JusticeHook.recordOffense("smuggling") (B7/B14).
 */
public final class ArgutusBlockades extends JavaPlugin {
    private BlockadesManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        JusticeHook justice = new JusticeHook(getLogger());
        CrownHook crown = new CrownHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        // HIGH-1: enable-path available() verdicts are log-only - transients never latch, so this cannot poison hook state.
        boolean fOk = factions.available();
        boolean nOk = npcs.available();
        manager = new BlockadesManager(this, factions, npcs, justice, crown, vault);
        manager.enable();
        BlockadesHub hub = new BlockadesHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        BlockadeCommand cmd = new BlockadeCommand(hub, manager);
        if (getCommand("blockade") != null) {
            getCommand("blockade").setExecutor(cmd);
            getCommand("blockade").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusBlockades enabled - factionsHook=" + fOk + ", npcsHook=" + nOk + ", " + manager.statusLine());
        if (!fOk) getLogger().warning("ArgutusBlockades running WITHOUT ArgutusFactions: a blockade is war state (B1) - commits will be refused until Factions is present.");
        if (!nOk) getLogger().warning("ArgutusBlockades running WITHOUT ArgutusNpcs: no ports/ships exist to blockade with (B2) - commits will be refused.");
    }

    @Override
    public void onDisable() { if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public BlockadesManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    /** B6: pressure = seaTradeShare x strongest E against the faction. -1 = no data (Crown reads the term as 0). */
    public double blockadePressureOf(String factionUuid) {
        if (manager == null || factionUuid == null) return -1;
        UUID faction;
        try { faction = UUID.fromString(factionUuid); } catch (IllegalArgumentException e) { return -1; }
        return manager.blockadePressureOf(faction);
    }

    /** The stronger-single effectiveness closing a port today (B2/B4), wired from NPCs ShipMath. */
    public double portEffectiveness(String portId) {
        return manager == null || portId == null ? 0 : manager.portEffectiveness(portId);
    }

    public boolean isPortBlockaded(String portId) {
        return manager != null && portId != null && !manager.data().openAgainstPort(portId).isEmpty();
    }

    /**
     * B8.4 settlement lift (1.0.1): lifts every open blockade the
     * blockader holds under warId (the Factions pair key) and
     * returns how many records were lifted. Idempotent - no
     * matching records is a clean 0. Moves no money: Factions
     * settles the indemnity treasury-to-treasury itself.
     */
    public int liftBlockadesForWar(String warId, String blockaderUuid, double indemnity) {
        return manager == null ? 0 : manager.liftBlockadesForWar(warId, blockaderUuid, indemnity);
    }

    /** Alias the Factions BlockadesHook also probes - same lift, same semantics. */
    public int liftForWar(String warId, String blockaderUuid, double indemnity) {
        return liftBlockadesForWar(warId, blockaderUuid, indemnity);
    }
}
