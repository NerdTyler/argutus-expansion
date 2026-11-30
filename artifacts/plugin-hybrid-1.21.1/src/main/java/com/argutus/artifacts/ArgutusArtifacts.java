package com.argutus.artifacts;

import com.argutus.artifacts.command.ArtifactCommand;
import com.argutus.artifacts.gui.ArtifactHub;
import com.argutus.artifacts.hook.CompaniesHook;
import com.argutus.artifacts.hook.HookRetryDriver;
import com.argutus.artifacts.hook.CoreHook;
import com.argutus.artifacts.hook.CrownHook;
import com.argutus.artifacts.hook.FactionsHook;
import com.argutus.artifacts.hook.FaithHook;
import com.argutus.artifacts.hook.JusticeHook;
import com.argutus.artifacts.hook.NpcsHook;
import com.argutus.artifacts.hook.VaultHook;
import com.argutus.artifacts.model.ArtifactRec;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * ArgutusArtifacts 1.0.1 — named, unique, PHYSICAL artifacts for
 * the Argutus stack (SPEC A0–A15). Separate jar, softdepends on
 * ArgutusFactions / ArgutusCore / ArgutusNpcs / ArgutusFaith /
 * ArgutusCrown / ArgutusJustice / ArgutusCompanies / Vault and
 * degrades per the A15 matrix with ANY subset: no Crown ->
 * prestige is computed for local surfaces only and A5.1b events
 * drop silently; no Faith -> no relic mints; no Justice -> theft
 * is grievance + provenance only; no NPCs -> no citizen smiths
 * or citizen inheritance; no Companies -> commissions post to
 * the smithy directly; no Factions -> personal masterworks,
 * gifts and provenance still work. Install order does not
 * matter: first enable is a catch-up (A1.4), never a green field.
 *
 * PUBLIC API (consumed reflectively by sibling plugins —
 * signatures deliberately stay String/UUID/boolean/double):
 *   mintGreatWorkArtifact  — NPCs section 30 project type 7 (A3.6, R7)
 *   canonizeRelic          — Faith canonization events (A3.2)
 *   mintDiscoveryArtifact  — Charters discovery events (A3.3; inert until Charters calls it)
 *   artifactPrestigeOf     — the A5.1a publication Crown reads
 *   relicRestsAt           — the A5.2 fact Faith's temple drift reads
 *   custodyOf              — coarse custody of one artifact (A2.2)
 *   settleInheritance      — the A7.2 death/reset routing
 * There is deliberately NO legitimacy API here: legitimacy moves
 * only as A5.1b EVENTS into Crown's ledger (invariant I2).
 * There is no BlueMap API either — R5: no markers, ever.
 */
public final class ArgutusArtifacts extends JavaPlugin {
    private ArtifactsManager manager;
    private HookRetryDriver hookRetryDriver;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        FaithHook faith = new FaithHook(getLogger());
        CrownHook crown = new CrownHook(getLogger());
        JusticeHook justice = new JusticeHook(getLogger());
        CompaniesHook companies = new CompaniesHook(getLogger());
        CoreHook core = new CoreHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        manager = new ArtifactsManager(this, factions, npcs, faith, crown, justice, companies, core, vault);
        manager.enable();
        // Audit sweep 1.0.1 (HIGH-1): the enable-path available() calls in the
        // log line below can no longer poison hook state (transients never
        // latch), and this driver guarantees a later attempt for every hook
        // that lost the enable race; a late Factions connect re-runs the
        // deferred founding-regalia catch-up (HIGH-3).
        hookRetryDriver = new HookRetryDriver(this,
                List.of(factions, npcs, faith, crown, justice, companies, core, vault),
                300L, 40, name -> { if ("ArgutusFactions".equals(name)) manager.retryCatchUp(); });
        hookRetryDriver.start(200L);
        boolean fOk = factions.available();
        getServer().getPluginManager().registerEvents(new ArtifactListener(manager), this);
        ArtifactHub hub = new ArtifactHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        ArtifactCommand cmd = new ArtifactCommand(hub, manager);
        // 1.0.11: the command is a listener too — its quit handler
        // disarms the text-leg rite/undisplay confirmations, the
        // behaviour the rite arming's doc has claimed since 1.0.9.
        getServer().getPluginManager().registerEvents(cmd, this);
        if (getCommand("artifact") != null) {
            getCommand("artifact").setExecutor(cmd);
            getCommand("artifact").setTabCompleter(cmd);
        }
        long held = manager.data().artifacts.stream().filter(a -> "HELD".equals(a.state)).count();
        long lost = manager.data().artifacts.stream().filter(a -> "LOST".equals(a.state)).count();
        getLogger().info("ArgutusArtifacts enabled - artifacts=" + manager.data().artifacts.size()
                + " (held=" + held + ", lost=" + lost + "), commissions=" + manager.data().commissions.size()
                + ", displayPoints=" + manager.data().displayPoints.size()
                + ", interlocks: factions=" + fOk + ", npcs=" + npcs.available() + ", faith=" + faith.available()
                + ", crown=" + crown.available() + " (event seam bound=" + crown.eventSeamBound() + ")"
                + ", justice=" + justice.available() + ", companies=" + companies.available());
    }

    @Override
    public void onDisable() { if (hookRetryDriver != null) hookRetryDriver.stop(); if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public ArtifactsManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    /**
     * A3.6 (ruling R7): completion of the masterwork Great Project
     * (NPCs section 30.2, type 7) mints exactly ONE artifact through
     * this entry point — class and name chosen at the project's
     * dedication, the commissioner the building faction, the makers
     * the project's master crew. Returns the artifact id, or "".
     */
    public String mintGreatWorkArtifact(String factionUuid, String clazz, String name, String material,
                                        String makersLabel, String deliverToPlayerUuid) {
        if (manager == null) return "";
        UUID deliver = null;
        try { if (deliverToPlayerUuid != null && !deliverToPlayerUuid.isBlank()) deliver = UUID.fromString(deliverToPlayerUuid); }
        catch (IllegalArgumentException ignored) {}
        ArtifactRec r = manager.mintGreatWork(factionUuid, clazz, name, material, makersLabel, deliver);
        return r == null ? "" : r.id;
    }

    /**
     * A3.2: a Faith canonization event designates an object; this
     * mints it as a RELIC bound to that faith, provenance opening
     * with the canonization entry, its home the temple of the
     * event. Returns the artifact id, or "".
     */
    public String canonizeRelic(String faithId, String name, String material, String templeLabel,
                                String officiant, String deliverToPlayerUuid) {
        if (manager == null) return "";
        UUID deliver = null;
        try { if (deliverToPlayerUuid != null && !deliverToPlayerUuid.isBlank()) deliver = UUID.fromString(deliverToPlayerUuid); }
        catch (IllegalArgumentException ignored) {}
        ArtifactRec r = manager.canonizeRelic(faithId, name, material, templeLabel, officiant, deliver);
        return r == null ? "" : r.id;
    }

    /** A3.3: a Charters discovery event designates a found object. Inert until Charters ships and calls it. */
    public String mintDiscoveryArtifact(String name, String clazz, String material, String siteLabel,
                                        String discovererKey, String deliverToPlayerUuid) {
        if (manager == null) return "";
        UUID deliver = null;
        try { if (deliverToPlayerUuid != null && !deliverToPlayerUuid.isBlank()) deliver = UUID.fromString(deliverToPlayerUuid); }
        catch (IllegalArgumentException ignored) {}
        ArtifactRec r = manager.mintDiscovery(name, clazz, material, siteLabel, discovererKey, deliver);
        return r == null ? "" : r.id;
    }

    /** A5.1a: the published artifact prestige of an owner/custodian key — a fact Crown reads, never a score Artifacts grants. */
    public double artifactPrestigeOf(String ownerKey) {
        if (manager == null || ownerKey == null) return 0;
        return manager.publishedPrestige().getOrDefault(ownerKey, 0.0);
    }

    /**
     * SEAM for ArgutusFaith 1.2.0 pilgrimage (section F13.2): the
     * faith id of the relic present at the given temple (Faith's
     * temple UUID, as recorded at canonization), or null when no
     * relic is present. Faith probes this name/signature
     * reflectively on this class and on manager(); both answer.
     */
    public String relicFaithAtTemple(UUID templeId) {
        return manager == null ? null : manager.relicFaithAtTemple(templeId);
    }

    /**
     * SEAM for ArgutusFaith 1.2.0 pilgrimage (section F13.2): the
     * faith id of the relic resting at a world location (Faith's
     * locRef "world;x;y;z" or "world,x,y,z"), or null when no
     * relic rests there. Faith probes this name/signature
     * reflectively on this class and on manager(); both answer.
     */
    public String relicFaithAt(String locRef) {
        return manager == null ? null : manager.relicFaithAt(locRef);
    }

    /** A5.2: the single fact Faith prices — a relic of this faith rests at its home temple. */
    public boolean relicRestsAt(String faithId, String templeLabel) {
        if (manager == null || faithId == null) return false;
        for (ArtifactRec r : manager.data().artifacts) {
            if (!"RELIC".equals(r.clazz) || !"FAITH".equals(r.boundKind) || !faithId.equals(r.boundId)) continue;
            if ("LOST".equals(r.state) || "DESTROYED".equals(r.state)) continue;
            if (templeLabel == null || templeLabel.isBlank() || templeLabel.equalsIgnoreCase(r.homeTemple)) return true;
        }
        return false;
    }

    /** Coarse custody of one artifact (A2.2): "HELD|held by X" — custody-level, never live coordinates. */
    public String custodyOf(String artifactId) {
        if (manager == null) return "";
        ArtifactRec r = manager.data().byId(artifactId);
        return r == null ? "" : r.state + "|" + r.custodianLabel;
    }

    /** A7.2: route a dead/reset holder's artifacts beside the money waterfall. Returns the lines settled. */
    public List<String> settleInheritance(String holderKey, String heirKey, String lineHeadKey, String factionId) {
        if (manager == null) return List.of();
        return manager.settleInheritance(holderKey, heirKey, lineHeadKey, factionId);
    }
}
