package com.argutus.tournaments;

import com.argutus.tournaments.command.TournamentCommand;
import com.argutus.tournaments.gui.TournamentHub;
import com.argutus.tournaments.hook.CompaniesHook;
import com.argutus.tournaments.hook.CoreHook;
import com.argutus.tournaments.hook.CrownHook;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.hook.FaithHook;
import com.argutus.tournaments.hook.JusticeHook;
import com.argutus.tournaments.hook.NpcsHook;
import com.argutus.tournaments.hook.VaultHook;
import com.argutus.tournaments.model.RenownRec;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * ArgutusTournaments 1.0.2 — called tournament events for the
 * Argutus stack (SPEC.md §T1–§T17, rulings R27–R33). A separate
 * lightweight plugin, dual-variant like ArgutusCrown and
 * ArgutusJustice: it reads Factions, NPCs, Crown, Justice,
 * Companies and Faith through softdepend hooks and owns nothing
 * they own. Install order does not matter; every hook degrades
 * per its own pattern (no Factions -> no hosts; no NPCs -> no
 * citizen champions; no Justice -> the book's law gate reads
 * closed; no Crown -> triumph entries are skipped silently).
 *
 * RESULTS STAY IN-GAME (R31): this plugin posts nothing to any
 * bridge. The board, the hub and the Annals are the theater.
 *
 * PUBLIC API (consumed reflectively by sibling plugins —
 * signatures deliberately stay String/double/boolean):
 *   renownPoints(personKey), renownTitle(personKey),
 *   bookOpenFor(tournamentId), isEntered(tournamentId, personKey).
 */
public final class ArgutusTournaments extends JavaPlugin {
    private TournamentsManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        FaithHook faith = new FaithHook(getLogger());
        CoreHook core = new CoreHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        CompaniesHook companies = new CompaniesHook(getLogger());
        JusticeHook justice = new JusticeHook(getLogger());
        CrownHook crown = new CrownHook(getLogger());
        // Log-only enable verdict (1.0.2, HIGH-1): hooks never latch a
        // transient outcome, so this call cannot poison the Factions
        // hook — it reports the state at enable and the hook keeps
        // retrying on later use if Factions was not ready yet.
        boolean fOk = factions.available();
        manager = new TournamentsManager(this, factions, npcs, faith, core, vault, companies, justice, crown);
        manager.enable();
        TournamentHub hub = new TournamentHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        getServer().getPluginManager().registerEvents(new RefereeListener(manager), this);
        TournamentCommand cmd = new TournamentCommand(hub, manager);
        // 1.0.10 (flowtrain audit NEW-B): the command listens for
        // quits so its text-leg arms clear on relog, as the hub's do.
        getServer().getPluginManager().registerEvents(cmd, this);
        if (getCommand("tournament") != null) {
            getCommand("tournament").setExecutor(cmd);
            getCommand("tournament").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusTournaments enabled - factionsHook=" + fOk
                + ", tournaments=" + manager.data().tournaments.size()
                + ", entrants=" + manager.data().entrants.size()
                + ", bouts=" + manager.data().bouts.size()
                + ", renownRecords=" + manager.renown().records.size() + " (shared store)");
        if (!fOk) getLogger().warning("ArgutusTournaments running WITHOUT ArgutusFactions: no faction can host — the board stays empty.");
    }

    @Override
    public void onDisable() { if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public TournamentsManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    /** Shared-store renown points for a person (player UUID string or "npc:<citizenId>"); 0 when unrecorded. */
    public double renownPoints(String personKey) {
        if (manager == null || personKey == null) return 0;
        RenownRec r = manager.renownOf(personKey);
        return r == null ? 0 : r.points;
    }

    /** The person's first held title from the shared store, or "" — titles hold on both servers (R32). */
    public String renownTitle(String personKey) {
        if (manager == null || personKey == null) return "";
        RenownRec r = manager.renownOf(personKey);
        return r == null || r.titles.isEmpty() ? "" : r.titles.get(0);
    }

    /** Whether the book may open at a tournament right now (§T9 GamblingGate). */
    public boolean bookOpenFor(String tournamentId) {
        if (manager == null) return false;
        var t = manager.data().tournamentByRef(tournamentId);
        return t != null && com.argutus.tournaments.logic.GamblingGate.bookOpen(manager.bookVerdict(t));
    }

    public boolean isEntered(String tournamentId, String personKey) {
        if (manager == null) return false;
        var t = manager.data().tournamentByRef(tournamentId);
        return t != null && manager.isEntered(t.id, personKey);
    }
}
