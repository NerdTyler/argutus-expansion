package com.argutus.schemes;

import com.argutus.schemes.command.SchemesCommand;
import com.argutus.schemes.gui.SchemesHub;
import com.argutus.schemes.hook.CrownHook;
import com.argutus.schemes.hook.EspionageHook;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.hook.JusticeHook;
import com.argutus.schemes.hook.NpcsHook;
import com.argutus.schemes.hook.VaultHook;
import com.argutus.schemes.logic.SchemeMath;

import java.util.UUID;

/**
 * ArgutusSchemes 1.0.1 — espionage's offensive half for the Argutus
 * stack (SPEC.md §S0–§S16, rulings R54–R60). Four schemes —
 * Fabricate Claim, Sway/Turn (citizens covertly; players only via
 * the R56 OVERT bribe), Undermine, Assassination (citizens only,
 * never players) — plus the HUNT counter-scheme in both postures
 * (blind standing and suspicion-backed, R60). Sabotage is NOT a
 * scheme (§S8: espionage missions and war/Justice own it).
 *
 * PLACEMENT NOTE: the SPEC's design home is the Factions tree
 * (schemes surfaced inside /f). This build ships as its own plugin
 * mirroring ArgutusJustice's dual-variant layout, per the build
 * order; the /schemes hub + command carry §S13's exact surfaces,
 * and the coordinator's integration pass can re-home the surface
 * into /f without touching the engine (all state changes ride
 * SchemesManager).
 *
 * Softdepends on ArgutusFactions / ArgutusNpcs / ArgutusCrown /
 * ArgutusJustice / Vault and degrades per seam: no Factions ->
 * schemes stay off (a scheme is a faction act); no espionage seam
 * -> admin access grants bridge the §25.11 read; no Crown claim
 * seam -> claim/legitimacy/CB acts are ledgered intake-shaped in
 * schemes.yml (see the build report's seam list).
 *
 * PUBLIC API (consumed reflectively by sibling plugins —
 * signatures deliberately stay String/UUID/boolean):
 *   schemeState, activeSchemeCount, startNpcScheme (Director-run
 *   NPC factions, §S10 law enforced in SchemeMath), and
 *   directorStartSchemeForPlayerFaction — which ALWAYS refuses
 *   (§S11: the Director NEVER schemes for a player faction, at
 *   any mandate level; rejection at the API, tested invariant).
 */
public final class ArgutusSchemes extends org.bukkit.plugin.java.JavaPlugin {
    private SchemesManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        EspionageHook espionage = new EspionageHook(getLogger(), factions);
        CrownHook crown = new CrownHook(getLogger());
        JusticeHook justice = new JusticeHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        boolean fOk = factions.available();
        manager = new SchemesManager(this, factions, espionage, crown, justice, npcs, vault);
        manager.enable();
        SchemesHub hub = new SchemesHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        SchemesCommand cmd = new SchemesCommand(hub, manager);
        if (getCommand("schemes") != null) {
            getCommand("schemes").setExecutor(cmd);
            getCommand("schemes").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusSchemes enabled - factionsHook=" + fOk + ", " + manager.statusLine());
        if (!fOk) getLogger().warning("ArgutusSchemes running WITHOUT ArgutusFactions: a scheme is a faction act - scheme systems are disabled.");
    }

    @Override
    public void onDisable() { if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public SchemesManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    /** The state of a scheme record (RUNNING/READY/EXECUTED/ABORTED/EXPOSED/SPENT), or "" when unknown. */
    public String schemeState(String schemeId) {
        if (manager == null || schemeId == null) return "";
        var r = manager.data().schemeById(schemeId);
        return r == null ? "" : r.state;
    }

    public int activeSchemeCount(String factionUuid) {
        if (manager == null || factionUuid == null) return 0;
        try { return manager.data().activeCount(UUID.fromString(factionUuid)); }
        catch (IllegalArgumentException e) { return 0; }
    }

    /**
     * §S11, at the API: a Director initiation for a PLAYER faction is
     * rejected unconditionally — OFF, ADVISOR, STEWARD or VICEROY
     * alike, never config-relaxed. Returns a refusal line, always.
     */
    public String directorStartSchemeForPlayerFaction(String factionUuid, String type, String targetFactionUuid, String mandateLevel) {
        return "REFUSED: the Director NEVER initiates a scheme for a player faction (§S11, mandate=" + mandateLevel + ").";
    }

    /**
     * §S10: a Director-run NPC faction starts a scheme under the
     * handicap law — full menu vs NPC factions (cadence x0.7,
     * cap 1), HUNT-only vs player factions, offensive attempts vs
     * player factions resolve as flavor no-ops. Returns the scheme
     * id, "" for a flavor resolution, or "ERROR: ..." on rejection.
     */
    public String startNpcScheme(String schemerFactionUuid, String targetFactionUuid, String typeName,
                                 String targetObject, boolean targetIsPlayerFaction) {
        if (manager == null) return "ERROR: not enabled";
        SchemeMath.Type type;
        try { type = SchemeMath.Type.valueOf(typeName == null ? "" : typeName.toUpperCase()); }
        catch (IllegalArgumentException e) { return "ERROR: unknown type"; }
        UUID sId, tId;
        try { sId = UUID.fromString(schemerFactionUuid); tId = UUID.fromString(targetFactionUuid); }
        catch (Exception e) { return "ERROR: bad faction uuid"; }
        var schemer = manager.factions().byId(sId);
        var target = manager.factions().byId(tId);
        if (schemer == null || target == null) return "ERROR: unknown faction";
        SchemesManager.StartRequest req = new SchemesManager.StartRequest();
        req.type = type;
        req.schemer = schemer;
        req.target = target;
        req.targetObject = targetObject == null ? "" : targetObject;
        var n = manager.data().notableByKey(req.targetObject);
        req.targetObjectName = n != null ? n.name : req.targetObject;
        req.authorizerKey = "DIRECTOR";
        req.authorizerName = "DIRECTOR";
        req.directorInitiated = true;
        req.schemerIsNpc = true;
        req.targetIsPlayerFaction = targetIsPlayerFaction;
        String[] idOut = new String[1];
        String err = manager.startScheme(req, idOut);
        return err.isBlank() ? idOut[0] : "ERROR: " + err;
    }
}
