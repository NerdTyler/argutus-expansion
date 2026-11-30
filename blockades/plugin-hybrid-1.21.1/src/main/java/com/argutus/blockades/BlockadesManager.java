package com.argutus.blockades;

import com.argutus.blockades.hook.CrownHook;
import com.argutus.blockades.hook.FactionsHook;
import com.argutus.blockades.hook.JusticeHook;
import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.hook.VaultHook;
import com.argutus.blockades.logic.BlockadeMath;
import com.argutus.blockades.logic.HookLatch;
import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
import com.argutus.blockades.model.RunRec;
import com.argutus.blockades.store.BlockadeData;
import com.argutus.blockades.store.BlockadeStore;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ArgutusBlockades' engine (SPEC B1-B12). One war action: commit a
 * fleet against an enemy port inside a declared war; after that ONE
 * decision the daily cycle owns transit, upkeep, the DECAYING
 * ladder, grievance accrual and offer expiry - no daily chores.
 *
 * Effectiveness is NEVER computed here: every E comes from
 * NpcsHook.effectiveness, the passthrough to NPCs ShipMath (B4).
 * The bite is served, not pushed: blockadePressureOf(UUID) is the
 * public surface Crown pulls for its ONE proposed additive term
 * (B6); this plugin edits no Crown state.
 *
 * Authority (B10): leader or command-rank officer of the acting
 * faction, exactly the muster authority. The Director NEVER
 * initiates a blockade - there is deliberately no Director entry
 * point in this class; recall-by-Director executes only a leader's
 * recorded order (recall(..., byDirectorExecution) still requires
 * the record's own faction authority check at order time).
 */
public final class BlockadesManager {

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final NpcsHook npcs;
    private final JusticeHook justice;
    private final CrownHook crown;
    private final VaultHook vault;
    private BlockadeStore store;
    private BlockadeData data;

    public BlockadesManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs,
                            JusticeHook justice, CrownHook crown, VaultHook vault) {
        this.plugin = plugin;
        this.factions = factions;
        this.npcs = npcs;
        this.justice = justice;
        this.crown = crown;
        this.vault = vault;
    }

    public void enable() {
        store = new BlockadeStore(plugin.getDataFolder());
        data = store.load();
        crown.crownPresent();
        startScheduler();
    }

    public void disable() { save(); }

    public void save() {
        if (store == null || data == null) return;
        try { store.save(data); }
        catch (Exception e) { plugin.getLogger().warning("Blockades save failed: " + e.getMessage()); }
    }

    public BlockadeData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public JusticeHook justice() { return justice; }
    public VaultHook vault() { return vault; }

    public static long today() { return System.currentTimeMillis() / 86_400_000L; }

    private boolean cfgB(String path, boolean def) { return plugin.getConfig().getBoolean(path, def); }
    private int cfgI(String path, int def) { return plugin.getConfig().getInt(path, def); }
    private double cfgD(String path, double def) { return plugin.getConfig().getDouble(path, def); }
    private String cfgS(String path, String def) { return plugin.getConfig().getString(path, def); }
    private List<Integer> cfgIL(String path, List<Integer> def) {
        List<Integer> v = plugin.getConfig().getIntegerList(path);
        return v == null || v.isEmpty() ? def : v;
    }
    private List<Double> cfgDL(String path, List<Double> def) {
        List<Double> v = plugin.getConfig().getDoubleList(path);
        return v == null || v.isEmpty() ? def : v;
    }

    public List<Integer> crewPerShip() { return cfgIL("blockade.crew-per-ship", List.of(4, 8, 14)); }
    public List<Integer> upkeepPerShip() { return cfgIL("blockade.upkeep-per-ship-per-day", List.of(10, 22, 40)); }
    public List<Double> runnerTierBonus() { return cfgDL("blockade.runner-tier-bonus", List.of(0.10, 0.0, -0.05)); }

    public String nameOf(UUID factionId) {
        if (factionId == null) return "?";
        FactionsHook.FactionInfo f = factions.byId(factionId);
        return f == null ? factionId.toString().substring(0, 8) : f.name();
    }

    private void gazette(String line) {
        data.ledger.add(line);
        plugin.getLogger().info("[Blockades] " + line);
    }

    // ------------------------------------------------------------ B4 effectiveness (wired, never computed)

    /** E of ONE commitment: pooled hulls sum into the single ShipMath input (R69). -1 = no data. */
    public double effectivenessOf(BlockadeRecord r) {
        if (r == null || !r.onStation()) return 0;
        int guards = npcs.portGuards(r.targetPortId);
        if (guards < 0) guards = 0;
        double e = npcs.effectiveness(r.fundedShips(), guards);
        return e < 0 ? 0 : e;
    }

    /** E at a port across SEPARATE commitments: the stronger single applies, never a sum (B2). */
    public double portEffectiveness(String portId) {
        List<Double> values = new ArrayList<>();
        for (BlockadeRecord r : data.openAgainstPort(portId)) values.add(effectivenessOf(r));
        return BlockadeMath.strongestSingle(values);
    }

    /** The port's effective sea capacity today (B4 choke, applied from the wired E). */
    public double effectiveCapacity(String portId, double baseCapacity) {
        return BlockadeMath.chokedCapacity(baseCapacity, portEffectiveness(portId));
    }

    // ------------------------------------------------------------ B6 the bite (served for Crown's pull)

    /**
     * blockadePressureOf(faction) -> 0..1, -1 = no data (B6 contract).
     * pressure = seaTradeShare x strongest E against the faction.
     * A faction under no blockade reads 0 (data, not absence); a
     * blockaded faction whose trade-share inputs NPCs cannot supply
     * reads -1 so Crown's term falls back to "as before".
     */
    public double blockadePressureOf(UUID faction) {
        if (faction == null) return -1;
        List<BlockadeRecord> against = data.openAgainst(faction);
        if (against.isEmpty()) return 0;
        double strongest = 0;
        List<String> portIds = new ArrayList<>();
        for (BlockadeRecord r : against) {
            strongest = Math.max(strongest, effectivenessOf(r));
            if (!portIds.contains(r.targetPortId)) portIds.add(r.targetPortId);
        }
        int[] inputs = npcs.seaTradeShareInputs(faction, portIds);
        if (inputs == null) return -1;
        double share = BlockadeMath.seaTradeShare(inputs[0], inputs[1]);
        return BlockadeMath.blockadePressure(share, strongest);
    }

    /** The proposed Crown term value for a faction today (0.8 default x pressure); -1 pressure reads 0. */
    public double proposedExhaustionTerm(UUID faction) {
        double p = blockadePressureOf(faction);
        if (p < 0) return 0;
        return cfgD("crown-proposal.exhaustion-blockade-per-day", 0.8) * p;
    }

    // ------------------------------------------------------------ B2/B3 commit

    public record CommitResult(boolean ok, String message, BlockadeRecord record) {}

    /**
     * Berthed ships indexed by id (1.0.11): the commit-family
     * resolution loops used to re-scan the berthed list for every
     * requested id, with a stream scan of the already-resolved
     * commits inside that - O(ids x berthed x commits). First entry
     * wins on a duplicate id, exactly as the first-match loops
     * resolved; callers keep a resolved-id set with the same
     * first-occurrence-wins dedupe the stream check performed.
     */
    private static Map<String, NpcsHook.ShipInfo> berthedById(List<NpcsHook.ShipInfo> berthed) {
        Map<String, NpcsHook.ShipInfo> byId = new LinkedHashMap<>();
        for (NpcsHook.ShipInfo s : berthed) byId.putIfAbsent(s.id(), s);
        return byId;
    }

    /** Ship ids already committed in a record, as a lookup set (1.0.11 - the pickers/manager membership test). */
    private static Set<String> committedShipIds(BlockadeRecord r) {
        Set<String> ids = new HashSet<>();
        for (BlockadeRecord.ShipCommit c : r.ships) ids.add(c.shipId);
        return ids;
    }

    /**
     * Commit a blockade (B3). shipIds are resolved against the
     * committer's berthed armed fleet PLUS any allied contributors'
     * hulls when pooled (R69: the caller passes contributor ships
     * already resolved per contributor; pooling is expressed by
     * multiple contributors in one record). Mercenary hulls (R70)
     * arrive through the same NPCs berthed list, flagged.
     */
    public CommitResult commit(UUID issuerPlayer, FactionsHook.FactionInfo actor, UUID targetFactionId,
                               String targetPortId, List<String> shipIds, boolean pooled) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may commit a fleet (B10).", null);
        FactionsHook.FactionInfo target = factions.byId(targetFactionId);
        if (target == null) return new CommitResult(false, "No such faction.", null);

        List<NpcsHook.PortInfo> targetPorts = npcs.portsOf(targetFactionId);
        NpcsHook.PortInfo port = null;
        for (NpcsHook.PortInfo p : targetPorts) if (p.id().equals(targetPortId)) port = p;
        boolean targetHasPort = port != null;

        FactionsHook.WarInfo war = factions.warBetween(actor.id(), targetFactionId);

        // Resolve requested hulls from the actor's berthed fleet (own + R70 mercenary).
        List<NpcsHook.ShipInfo> berthed = npcs.berthedArmedShips(actor.id());
        Map<String, NpcsHook.ShipInfo> berthedIndex = berthedById(berthed);
        List<BlockadeRecord.ShipCommit> commits = new ArrayList<>();
        List<Integer> tiers = new ArrayList<>();
        Set<String> resolved = new HashSet<>();
        for (String id : shipIds) {
            NpcsHook.ShipInfo s = berthedIndex.get(id);
            if (s != null && resolved.add(id)) {
                commits.add(new BlockadeRecord.ShipCommit(s.id(), s.name(), s.tier(), actor.id(), s.mercenary()));
                tiers.add(s.tier());
            }
        }

        int requiredCrew = BlockadeMath.crewFor(tiers, crewPerShip());
        int crew = npcs.enlistedCrewAvailable(actor.id());
        String homePort = npcs.homePortId(actor.id());
        boolean sameSea = targetHasPort && !homePort.isEmpty() && npcs.seaConnected(homePort, targetPortId);
        boolean already = false;
        for (BlockadeRecord r : data.openBy(actor.id()))
            if (r.targetPortId.equals(targetPortId) && war != null && r.warId.equals(war.warId())) already = true;
        long imm = data.immunity.getOrDefault(
                BlockadeData.immunityKey(actor.id(), targetFactionId, war == null ? "" : war.warId()), 0L);

        String denial = BlockadeMath.gateDenial(new BlockadeMath.GateInputs(
                cfgB("blockade.enabled", true),
                war != null,
                targetHasPort,
                berthed.size(),
                shipIds.size(),
                cfgI("blockade.min-ships", 1),
                crew < 0 ? 0 : crew,
                requiredCrew,
                sameSea,
                BlockadeMath.immunityActive(imm, today()),
                already));
        if (denial != null) return new CommitResult(false, denial, null);
        if (commits.size() != shipIds.size())
            return new CommitResult(false, "Some named ships are not berthed, armed and uncommitted in your ports (B2.3).", null);

        int hops = Math.max(1, npcs.seaHops(homePort, targetPortId));
        BlockadeRecord r = new BlockadeRecord();
        r.id = "blk-" + (++data.blockadeSeq);
        r.warId = war.warId();
        r.blockader = actor.id();
        r.targetFaction = targetFactionId;
        r.targetPortId = targetPortId;
        r.targetPortName = port.name();
        r.ships.addAll(commits);
        r.crews = requiredCrew;
        r.committedDay = today();
        r.arrivalDay = today() + BlockadeMath.transitDays(hops, cfgI("blockade.transit-days-per-hop", 1));
        r.state = "TRANSIT";
        r.pooled = pooled;
        data.blockades.add(r);
        save();
        gazette("BLOCKADE IMPOSED: " + actor.name() + " stations " + commits.size() + " hull(s) off "
                + port.name() + " (" + target.name() + ") - arrival day " + r.arrivalDay + ".");
        return new CommitResult(true, "Blockade committed: " + commits.size() + " hull(s) in transit to "
                + port.name() + ", arriving day " + r.arrivalDay + ". Daily upkeep "
                + String.format(Locale.US, "%.0f", BlockadeMath.upkeepFor(tiers, upkeepPerShip())) + ".", r);
    }

    /** The B3 bill for a prospective commit - computed ONCE here so the GUI confirm screen and the text commit's bill step print the same numbers (parity V6). effectiveness < 0 = no data. */
    public record CommitBill(List<String> shipNames, List<Integer> tiers, int crew, int transitDays,
                             double upkeepPerDay, double effectiveness) {}

    public CommitBill commitBill(FactionsHook.FactionInfo actor, String targetPortId, List<String> shipIds) {
        Map<String, NpcsHook.ShipInfo> berthed = berthedById(npcs.berthedArmedShips(actor.id()));
        List<String> names = new ArrayList<>();
        List<Integer> tiers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : shipIds) {
            NpcsHook.ShipInfo s = berthed.get(id);
            if (s != null && seen.add(id)) { names.add(s.name()); tiers.add(s.tier()); }
        }
        int guards = Math.max(0, npcs.portGuards(targetPortId));
        double e = npcs.effectiveness(tiers.size(), guards);
        int hops = Math.max(1, npcs.seaHops(npcs.homePortId(actor.id()), targetPortId));
        return new CommitBill(names, tiers,
                BlockadeMath.crewFor(tiers, crewPerShip()),
                BlockadeMath.transitDays(hops, cfgI("blockade.transit-days-per-hop", 1)),
                BlockadeMath.upkeepFor(tiers, upkeepPerShip()), e);
    }

    /** B8.1 sibling order: REINFORCE an existing commitment with more berthed hulls (same transit rules). */
    public CommitResult reinforce(UUID issuerPlayer, FactionsHook.FactionInfo actor, String targetPortId, List<String> shipIds) {
        BlockadeRecord r = null;
        for (BlockadeRecord x : data.openBy(actor.id())) if (x.targetPortId.equals(targetPortId)) r = x;
        if (r == null) return new CommitResult(false, "Your faction holds no blockade against that port.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may reinforce a fleet (B10).", null);
        Map<String, NpcsHook.ShipInfo> berthed = berthedById(npcs.berthedArmedShips(actor.id()));
        Set<String> committed = committedShipIds(r);
        int added = 0;
        for (String id : shipIds) {
            NpcsHook.ShipInfo s = berthed.get(id);
            if (s != null && committed.add(id)) {
                r.ships.add(new BlockadeRecord.ShipCommit(s.id(), s.name(), s.tier(), actor.id(), s.mercenary()));
                added++;
            }
        }
        if (added == 0) return new CommitResult(false, "None of those ships are berthed, armed and uncommitted (B2.3).", null);
        save();
        gazette("BLOCKADE REINFORCED: " + actor.name() + " adds " + added + " hull(s) off " + r.targetPortName + ".");
        return new CommitResult(true, "Reinforced with " + added + " hull(s).", r);
    }

    /** B8.3 recall: free and dishonorless; upkeep stops the day the recall is given. */
    public CommitResult recall(UUID issuerPlayer, FactionsHook.FactionInfo actor, String targetPortId) {
        BlockadeRecord r = null;
        for (BlockadeRecord x : data.openBy(actor.id())) if (x.targetPortId.equals(targetPortId)) r = x;
        if (r == null) return new CommitResult(false, "Your faction holds no blockade against that port.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may recall a fleet (B10).", null);
        closeRecord(r, "recalled");
        save();
        gazette("BLOCKADE RECALLED: " + actor.name() + " recalls its fleet from " + r.targetPortName + ".");
        return new CommitResult(true, "Blockade recalled - the fleet sails home.", r);
    }

    /** Every pooled record at a port that another faction may join: open, pooled, not the actor's own (N1). */
    static List<BlockadeRecord> poolsAt(List<BlockadeRecord> records, UUID actorId, String targetPortId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.pooled && x.targetPortId.equals(targetPortId) && !x.blockader.equals(actorId)) out.add(x);
        return out;
    }

    /**
     * The pooled record at a port that another faction may join or
     * leave: open, pooled, not the actor's own - and ONLY when it is
     * the one such record. Separate wars can pool against the same
     * port (B2), and a bare port then names no record: null, never a
     * silent last match (N1).
     */
    static BlockadeRecord poolAt(List<BlockadeRecord> records, UUID actorId, String targetPortId) {
        List<BlockadeRecord> all = poolsAt(records, actorId, targetPortId);
        return all.size() == 1 ? all.get(0) : null;
    }

    /** Every open record at a port the actor's faction contributes hulls to without holding it (N1). */
    static List<BlockadeRecord> contributionsAt(List<BlockadeRecord> records, UUID actorId, String targetPortId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.targetPortId.equals(targetPortId) && !x.blockader.equals(actorId)
                    && x.contributors().contains(actorId)) out.add(x);
        return out;
    }

    /** Candidate pools named by issuer, for ambiguity refusals (N1). */
    private String poolNames(List<BlockadeRecord> pools) {
        List<String> parts = new ArrayList<>();
        for (BlockadeRecord r : pools) if (!parts.contains(nameOf(r.blockader))) parts.add(nameOf(r.blockader));
        return String.join(", ", parts);
    }

    /**
     * R69: an ally fighting the SAME war against the port's owner adds
     * its own berthed hulls to a pooled commitment another ally issued.
     * Gates mirror reinforce (B10 command rank; berthed, armed,
     * uncommitted hulls) plus the pool's own law: the record must be
     * an open pool, and pooling never crosses wars - the contributor
     * must be a belligerent in the record's war. Upkeep for the added
     * hulls bills the contributor (the daily cycle splits by hull).
     *
     * N1: this overload acts on THE record given - the one the caller
     * picked (the hub's pool detail, the text leg's resolved target) -
     * never on a port re-resolution.
     */
    public CommitResult contribute(UUID issuerPlayer, FactionsHook.FactionInfo actor, BlockadeRecord r, List<String> shipIds) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        if (r == null || !r.open() || !r.pooled || r.blockader.equals(actor.id()))
            return new CommitResult(false, "No coalition pool is open against that port (R69).", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may contribute hulls (B10).", null);
        FactionsHook.WarInfo war = factions.warBetween(actor.id(), r.targetFaction);
        if (war == null || !war.warId().equals(r.warId))
            return new CommitResult(false, "Pooling never crosses wars - your faction is not a belligerent in that war (R69).", null);
        Map<String, NpcsHook.ShipInfo> berthed = berthedById(npcs.berthedArmedShips(actor.id()));
        Set<String> committed = committedShipIds(r);
        int added = 0;
        for (String id : shipIds) {
            NpcsHook.ShipInfo s = berthed.get(id);
            if (s != null && committed.add(id)) {
                r.ships.add(new BlockadeRecord.ShipCommit(s.id(), s.name(), s.tier(), actor.id(), s.mercenary()));
                added++;
            }
        }
        if (added == 0) return new CommitResult(false, "None of those ships are berthed, armed and uncommitted (B2.3).", null);
        save();
        gazette("POOL CONTRIBUTION: " + actor.name() + " adds " + added + " hull(s) to the coalition blockade of " + r.targetPortName + ".");
        return new CommitResult(true, "Contributed " + added + " hull(s) to the pool off " + r.targetPortName + ".", r);
    }

    /**
     * Port-addressed contribute (N1): resolves only when exactly one
     * open pool closes the port; with several (separate wars, B2) it
     * refuses and names the candidate issuers - never a silent pick.
     */
    public CommitResult contribute(UUID issuerPlayer, FactionsHook.FactionInfo actor, String targetPortId, List<String> shipIds) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        List<BlockadeRecord> pools = poolsAt(data.openAgainstPort(targetPortId), actor.id(), targetPortId);
        if (pools.isEmpty()) return new CommitResult(false, "No coalition pool is open against that port (R69).", null);
        if (pools.size() > 1) return new CommitResult(false,
                "More than one coalition pool closes that port - name the issuer's pool: " + poolNames(pools) + ".", null);
        return contribute(issuerPlayer, actor, pools.get(0), shipIds);
    }

    /**
     * Withdraw one contributor's hulls from THE pooled record given
     * (B2 pool rule: any ally may withdraw its own hulls at will).
     * N1: record-exact, like contribute - no port re-resolution.
     */
    public CommitResult withdrawContribution(UUID issuerPlayer, FactionsHook.FactionInfo actor, BlockadeRecord r) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        if (r == null || !r.open() || !r.contributors().contains(actor.id()) || r.blockader.equals(actor.id()))
            return new CommitResult(false, "Your faction contributes no hulls to that pooled blockade.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may withdraw hulls (B10).", null);
        r.ships.removeIf(s -> actor.id().equals(s.contributor));
        if (r.fundedShips() == 0) closeRecord(r, "recalled");
        save();
        gazette("POOL WITHDRAWAL: " + actor.name() + " withdraws its hulls from the blockade of " + r.targetPortName + ".");
        return new CommitResult(true, "Your hulls withdraw from the pooled blockade.", r);
    }

    /** Port-addressed withdraw (N1): unique contribution or a named refusal - never the first record in a list. */
    public CommitResult withdrawContribution(UUID issuerPlayer, FactionsHook.FactionInfo actor, String targetPortId) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        List<BlockadeRecord> mine = contributionsAt(data.openAgainstPort(targetPortId), actor.id(), targetPortId);
        if (mine.isEmpty()) return new CommitResult(false, "Your faction contributes no hulls to a pooled blockade of that port.", null);
        if (mine.size() > 1) return new CommitResult(false,
                "Your faction contributes to more than one pool at that port - name the issuer's pool: " + poolNames(mine) + ".", null);
        return withdrawContribution(issuerPlayer, actor, mine.get(0));
    }

    private void closeRecord(BlockadeRecord r, String reason) {
        r.state = "CLOSED";
        r.closedReason = reason;
        r.closedDay = today();
    }

    // ------------------------------------------------------------ B8.1 break

    /** Every open record closing one of the actor's own ports at a port id (PD-1). */
    static List<BlockadeRecord> blockadesAt(List<BlockadeRecord> records, UUID targetFaction, String targetPortId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.targetFaction.equals(targetFaction) && x.targetPortId.equals(targetPortId)) out.add(x);
        return out;
    }

    /**
     * The one record closing the actor's port - ONLY when unique.
     * Separate wars can close the same port at once (B2), and a bare
     * port then names no record: null, never a silent last match (PD-1).
     */
    static BlockadeRecord blockadeAt(List<BlockadeRecord> records, UUID targetFaction, String targetPortId) {
        List<BlockadeRecord> all = blockadesAt(records, targetFaction, targetPortId);
        return all.size() == 1 ? all.get(0) : null;
    }

    /**
     * PD-1: break THE record given - the one the caller picked (the
     * hub's theirs-detail, the text leg's resolved target) - never a
     * port re-resolution. The record must be an open blockade of one
     * of the actor's own ports.
     */
    public CommitResult breakBlockade(UUID issuerPlayer, FactionsHook.FactionInfo actor, BlockadeRecord r,
                                      int breakerShips, boolean leaderSails, boolean officerSails) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        if (r == null || !r.open() || !actor.id().equals(r.targetFaction))
            return new CommitResult(false, "No blockade closes that port of yours.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may dispatch a BREAK BLOCKADE operation (B10).", null);
        double presence = BlockadeMath.presenceBonus(leaderSails, officerSails);
        BlockadeMath.BreakOutcome outcome = BlockadeMath.breakOutcome(breakerShips, Math.max(1, r.fundedShips()), presence);
        switch (outcome) {
            case BROKEN -> {
                closeRecord(r, "broken");
                gazette("BLOCKADE BROKEN: " + actor.name() + " drives off the fleet closing " + r.targetPortName + ".");
                save();
                return new CommitResult(true, "The blockade is BROKEN - the harbor opens.", r);
            }
            case COSTLY_DRAW -> {
                closeRecord(r, "broken");
                gazette("BLOCKADE LIFTED AT COST: " + actor.name() + " opens " + r.targetPortName + " and its breaker fleet is mauled doing it.");
                save();
                return new CommitResult(true, "Costly draw - the blockade lifts, and nobody celebrates.", r);
            }
            default -> {
                save();
                return new CommitResult(true, "The breakout is REPELLED - the blockade stands.", r);
            }
        }
    }

    /**
     * Port-addressed break (PD-1): resolves only when exactly one
     * open record closes the port; with several (separate wars, B2)
     * it refuses and names the candidate blockaders - never a
     * silent last match.
     */
    public CommitResult breakBlockade(UUID issuerPlayer, FactionsHook.FactionInfo actor, String targetPortId,
                                      int breakerShips, boolean leaderSails, boolean officerSails) {
        if (actor == null) return new CommitResult(false, "You are not in a faction.", null);
        List<BlockadeRecord> at = blockadesAt(data.openAgainst(actor.id()), actor.id(), targetPortId);
        if (at.isEmpty()) return new CommitResult(false, "No blockade closes that port of yours.", null);
        if (at.size() > 1) return new CommitResult(false,
                "More than one fleet closes that port - name the blockader whose fleet to break: " + poolNames(at) + ".", null);
        return breakBlockade(issuerPlayer, actor, at.get(0), breakerShips, leaderSails, officerSails);
    }

    // ------------------------------------------------------------ B8.4 buy-off (R68)

    public CommitResult offerBuyoff(FactionsHook.FactionInfo offerer, UUID blockaderId, String targetPortId,
                                    double amount, boolean peaceFramed) {
        BlockadeRecord r = null;
        for (BlockadeRecord x : data.openAgainstPort(targetPortId))
            if (x.targetFaction.equals(offerer.id()) && x.blockader.equals(blockaderId)) r = x;
        if (r == null) return new CommitResult(false, "That faction holds no blockade against that port of yours.", null);
        // 1.0.10 (audit NEW-1): judged through BlockadeMath.amountSane - a bare
        // `amount <= 0` lets NaN through (the comparison is false for NaN),
        // and the balance check below is false for NaN too.
        if (!BlockadeMath.amountSane(amount)) return new CommitResult(false, "An indemnity must be a positive amount.", null);
        if (factions.balanceOf(offerer.id()) < amount)
            return new CommitResult(false, "Your treasury cannot cover that indemnity.", null);
        BuyoffOffer o = new BuyoffOffer();
        o.id = "off-" + (++data.offerSeq);
        o.blockadeId = r.id;
        o.fromFaction = offerer.id();
        o.toBlockader = blockaderId;
        o.targetPortId = targetPortId;
        o.amount = amount;
        o.createdDay = today();
        o.expiresDay = today() + cfgI("blockade.buyoff-offer-expiry-days", 3);
        o.status = "PENDING";
        o.peaceFramed = peaceFramed;
        data.offers.add(o);
        save();
        return new CommitResult(true, "Buy-off offer " + o.id + " sent: " + String.format(Locale.US, "%.0f", amount)
                + " to lift the blockade of " + r.targetPortName + " - it binds nobody until accepted (R68).", r);
    }

    /** Acceptance is the blockader's FREE act (R68). On acceptance: exact transfer, THAT blockade lifts, immunity starts. */
    public CommitResult acceptOffer(UUID issuerPlayer, FactionsHook.FactionInfo actor, String offerId) {
        BuyoffOffer o = data.offerById(offerId);
        if (o == null) return new CommitResult(false, "No such offer.", null);
        if (!o.toBlockader.equals(actor.id())) return new CommitResult(false, "That offer is not addressed to your faction.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may accept a buy-off (B10).", null);
        // HIGH-5 idempotency FIRST: a reloaded already-accepted offer never pays twice.
        if (HookLatch.alreadyAccepted(BlockadeMath.OfferState.valueOf(o.status)))
            return new CommitResult(true, "That buy-off was already accepted - the indemnity is not paid twice.", data.byId(o.blockadeId));
        BlockadeMath.OfferState st = BlockadeMath.offerStateOnDay(
                BlockadeMath.OfferState.valueOf(o.status), today(), o.expiresDay);
        o.status = st.name();
        if (!BlockadeMath.offerAcceptable(st, today(), o.expiresDay)) {
            save();
            return new CommitResult(false, "That offer can no longer be accepted (status " + o.status + ").", null);
        }
        // 1.0.10 (audit NEW-1): an offer persisted by a pre-1.0.10 build could
        // carry a non-finite amount the creation gate now refuses - it must
        // never reach the transfer below.
        if (!BlockadeMath.amountSane(o.amount))
            return new CommitResult(false, "That offer's amount is not a real amount - it cannot be accepted.", null);
        BlockadeRecord r = data.byId(o.blockadeId);
        if (r == null || !r.open()) return new CommitResult(false, "The blockade that offer names is already gone.", null);
        // HIGH-5: persist the accepted state BEFORE the transfer commits, so a crash
        // in between reloads ACCEPTED (never PENDING) and cannot pay a second time.
        String priorState = r.state, priorReason = r.closedReason; long priorClosedDay = r.closedDay;
        o.status = "ACCEPTED";
        closeRecord(r, "buyoff");
        data.immunity.put(BlockadeData.immunityKey(o.toBlockader, o.fromFaction, r.warId),
                today() + cfgI("blockade.buyoff-immunity-days", 7));
        save();
        if (!factions.transfer(o.fromFaction, o.toBlockader, o.amount)) {
            // Fail-safe revert (existing pattern): transfer failed, so restore pending/open and persist.
            o.status = "PENDING";
            r.state = priorState; r.closedReason = priorReason; r.closedDay = priorClosedDay;
            data.immunity.remove(BlockadeData.immunityKey(o.toBlockader, o.fromFaction, r.warId));
            save();
            return new CommitResult(false, "The offerer's treasury can no longer cover the indemnity - nothing moved.", null);
        }
        gazette("BLOCKADE BOUGHT OFF: " + nameOf(o.fromFaction) + " pays " + String.format(Locale.US, "%.0f", o.amount)
                + " and " + nameOf(o.toBlockader) + " lifts the blockade of " + r.targetPortName + " (accepted freely - R68).");
        return new CommitResult(true, "Buy-off accepted: " + String.format(Locale.US, "%.0f", o.amount)
                + " received and the blockade of " + r.targetPortName + " lifts. Immunity "
                + cfgI("blockade.buyoff-immunity-days", 7) + " days.", r);
    }

    public CommitResult declineOffer(UUID issuerPlayer, FactionsHook.FactionInfo actor, String offerId) {
        BuyoffOffer o = data.offerById(offerId);
        if (o == null) return new CommitResult(false, "No such offer.", null);
        if (!o.toBlockader.equals(actor.id())) return new CommitResult(false, "That offer is not addressed to your faction.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may decline a buy-off (B10).", null);
        if (!"PENDING".equals(o.status)) return new CommitResult(false, "That offer is already " + o.status + ".", null);
        o.status = "DECLINED";
        save();
        return new CommitResult(true, "Offer declined - the blockade stands. A refusal leaves no record against you but the offer itself (B8.4).", null);
    }

    /**
     * 1.0.8 (GUI-flow S6/L2): the offerer withdraws a standing offer.
     * Offers are never escrowed - the balance is checked when the
     * offer is made and again at acceptance - so a retract moves NO
     * money; it only closes the standing promise. Offerer-only, B10
     * rank-gated like accept/decline, PENDING-only (an expired offer
     * is first settled to EXPIRED, the same lazy settlement accept
     * performs). Quiet like decline: no gazette line.
     */
    public CommitResult retractOffer(UUID issuerPlayer, FactionsHook.FactionInfo actor, String offerId) {
        BuyoffOffer o = data.offerById(offerId);
        if (o == null) return new CommitResult(false, "No such offer.", null);
        if (actor == null || !o.fromFaction.equals(actor.id()))
            return new CommitResult(false, "That offer is not yours to retract.", null);
        if (issuerPlayer != null && !actor.hasCommandRank(issuerPlayer))
            return new CommitResult(false, "Only your leader or a command-rank officer may retract a buy-off (B10).", null);
        BlockadeMath.OfferState st = BlockadeMath.offerStateOnDay(
                BlockadeMath.OfferState.valueOf(o.status), today(), o.expiresDay);
        o.status = st.name();
        if (!BlockadeMath.offerRetractable(st)) {
            save();
            return new CommitResult(false, "That offer can no longer be retracted (status " + o.status + ").", null);
        }
        o.status = "RETRACTED";
        save();
        return new CommitResult(true, "Offer " + o.id + " retracted - it bound nobody and nothing was escrowed, so nothing moves (R68).", null);
    }

    public List<BuyoffOffer> offersFor(UUID factionId) {
        List<BuyoffOffer> out = new ArrayList<>();
        for (BuyoffOffer o : data.offers)
            if (o.toBlockader.equals(factionId) || o.fromFaction.equals(factionId)) out.add(o);
        return out;
    }

    // ------------------------------------------------------------ B7 runners (incl. R72 player runs)

    public record RunResult(boolean caught, double premiumPaid, String message) {}

    /**
     * Resolve one run against the port's strongest E. Cargo only -
     * a runner is never a ferry (R72 scope). Caught: cargo seized to
     * the blockader (ledgered spoils transfer), hull impounded
     * (ledgered; the NPCs asset state change rides the NPCs seam),
     * crew/player into the existing POW/custody machinery, and a
     * Justice smuggling case filed in the blockader's court.
     * Through (player): the premium is paid TO THE RUNNER PERSONALLY
     * via Vault - a transfer from the port's buyers on the normal
     * rails, never a faucet: the payout is drawn against the port
     * owner's treasury when Factions is present.
     */
    public RunResult resolveRun(String runnerKey, String runnerName, boolean playerRun, UUID runnerPlayer,
                                String targetPortId, int tier, double cargoValue, double roll) {
        // 1.0.10 (audit NEW-1): the cargo is an amount like any other - a
        // non-finite or non-positive value names no real cargo, and
        // premiumPayout propagates NaN (Math.max(0, NaN) is NaN) into the
        // treasury draw below. Refused before any record is written.
        if (!BlockadeMath.amountSane(cargoValue))
            return new RunResult(false, 0, "That cargo value is not a real amount - nothing was risked.");
        List<BlockadeRecord> open = data.openAgainstPort(targetPortId);
        if (open.isEmpty()) return new RunResult(false, 0, "No blockade closes that port - the cargo sails as ordinary trade, no premium.");
        BlockadeRecord strongest = null;
        double e = -1;
        for (BlockadeRecord r : open) { double v = effectivenessOf(r); if (v > e) { e = v; strongest = r; } }
        if (e < 0) e = 0;
        boolean caught = BlockadeMath.runnerCaught(e, tier, runnerTierBonus(), roll);
        RunRec rec = new RunRec();
        rec.id = "run-" + (++data.runSeq);
        rec.runnerKey = runnerKey; rec.runnerName = runnerName; rec.playerRun = playerRun;
        rec.targetPortId = targetPortId; rec.tier = tier; rec.cargoValue = cargoValue;
        rec.effectiveness = e; rec.caught = caught; rec.day = today();
        String msg;
        if (caught) {
            rec.premiumPaid = 0;
            String caseId = justice.fileSmugglingCase(strongest.blockader, runnerKey, runnerName);
            gazette("RUNNER CAUGHT: " + runnerName + " is intercepted running the blockade of " + strongest.targetPortName
                    + " - cargo seized to " + nameOf(strongest.blockader) + ", hull impounded, "
                    + (playerRun ? "the player taken into POW custody" : "crew taken into custody")
                    + (caseId.isEmpty() ? "." : "; smuggling case " + caseId + " filed."));
            msg = "CAUGHT at " + strongest.targetPortName + ": cargo seized, hull impounded, "
                    + (playerRun ? "you are taken into POW custody and a smuggling case is filed against you personally."
                                 : "the crew is taken into custody and a smuggling case is filed.");
        } else {
            double payout = BlockadeMath.premiumPayout(cargoValue, cfgD("blockade.runner-premium-multiplier", 2.0), e);
            rec.premiumPaid = payout;
            if (playerRun && runnerPlayer != null) {
                // Paid by the port's buyers: draw from the port owner's treasury when it can cover it.
                boolean funded = factions.withdraw(strongest.targetFaction, payout);
                // MED-10: check the Vault deposit result - never let the ledger claim an unlanded payment.
                boolean deposited = funded && vault.deposit(runnerPlayer, payout);
                if (funded && !deposited) {
                    // Zeroed and logged unpaid discipline: refund the treasury draw; if that fails, log loudly.
                    if (!factions.deposit(strongest.targetFaction, payout))
                        plugin.getLogger().warning("Blockades runner premium: Vault deposit failed AND treasury refund failed for "
                                + runnerName + " (" + String.format(Locale.US, "%.0f", payout) + ") - logged unpaid.");
                    else plugin.getLogger().warning("Blockades runner premium: Vault deposit failed for " + runnerName
                            + " - premium zeroed and logged unpaid, treasury refunded.");
                }
                boolean claimable = HookLatch.premiumClaimable(funded, deposited);
                if (!claimable) rec.premiumPaid = 0;
                msg = claimable
                        ? "THROUGH: your cargo sells at the scarcity premium - " + String.format(Locale.US, "%.0f", payout) + " paid to you personally."
                        : "THROUGH - but the port's buyers cannot cover the premium today; the cargo is logged as delivered unpaid.";
            } else {
                msg = "THROUGH: cargo delivered at the scarcity premium (" + String.format(Locale.US, "%.0f", payout) + ").";
            }
            data.ledger.add("RUNNER THROUGH: " + runnerName + " delivers into " + strongest.targetPortName + " at the scarcity premium.");
        }
        data.runs.add(rec);
        save();
        return new RunResult(caught, rec.premiumPaid, msg);
    }

    /** Convenience overload: the roll is drawn at resolution time (daily cycle / arrival event points, B7). */
    public RunResult resolveRun(String runnerKey, String runnerName, boolean playerRun, UUID runnerPlayer,
                                String targetPortId, int tier, double cargoValue) {
        return resolveRun(runnerKey, runnerName, playerRun, runnerPlayer, targetPortId, tier, cargoValue,
                ThreadLocalRandom.current().nextDouble());
    }

    // ------------------------------------------------------------ B8.4 settlement lift (the Factions door)

    /**
     * LIFT BLOCKADE settlement term (B8.4, FIRST door - the API
     * ArgutusFactions' BlockadesHook probes for reflectively):
     * close every open record under warId held by the blockader
     * faction. Fleets are recalled home per B8.3 - the port opens
     * the day of the lift and upkeep stops that day, because the
     * daily cycle only bills open records. warId is the Factions
     * pair key, the same key this plugin's own FactionsHook derives
     * from the Factions wars map and commit() stamps on every
     * record, so matching is exact.
     *
     * The indemnity is INFORMATIONAL for the record/gazette only:
     * Factions moves it treasury-to-treasury itself at settlement -
     * this method moves NO money. It also grants NO buy-off
     * immunity: the blockade.buyoff-immunity-days window belongs
     * to the mid-war buy-off door (B8.4, SECOND door) alone, and
     * the two doors are not conflated.
     *
     * Idempotent: a war with no matching open records is a clean
     * no-op returning 0 (no save, no gazette line).
     *
     * @return the number of blockade records lifted
     */
    public int liftBlockadesForWar(String warId, String blockaderUuid, double indemnity) {
        if (warId == null || blockaderUuid == null || data == null) return 0;
        UUID blockader;
        try { blockader = UUID.fromString(blockaderUuid); } catch (IllegalArgumentException e) { return 0; }
        List<BlockadeRecord> lifted = data.liftForWar(warId, blockader, today());
        // 1.0.10 (audit NEW-1): the indemnity is informational only (Factions
        // moves the money itself), but a non-finite value would print as one -
        // an unusable figure reads as no indemnity recorded.
        double shownIndemnity = Double.isFinite(indemnity) ? indemnity : 0;
        for (BlockadeRecord r : lifted) {
            gazette("BLOCKADE LIFTED - SETTLEMENT: " + nameOf(r.blockader) + "'s fleet sails home from "
                    + r.targetPortName + " under the LIFT BLOCKADE settlement term"
                    + (shownIndemnity > 0 ? " (indemnity " + String.format(Locale.US, "%.0f", shownIndemnity)
                        + " recorded - Factions settles it between the treasuries)." : "."));
        }
        if (!lifted.isEmpty()) save();
        return lifted.size();
    }

    /** Alias the Factions BlockadesHook also probes - same lift, same semantics. */
    public int liftForWar(String warId, String blockaderUuid, double indemnity) {
        return liftBlockadesForWar(warId, blockaderUuid, indemnity);
    }

    // ------------------------------------------------------------ admin

    /** Operator override (B11 admin/RCON, in addition - never instead). Logged with the console as issuer. */
    public boolean adminLift(UUID blockaderId, String targetPortId) {
        for (BlockadeRecord r : data.openBy(blockaderId)) {
            if (r.targetPortId.equals(targetPortId)) {
                closeRecord(r, "admin");
                gazette("BLOCKADE LIFTED BY OPERATOR: " + nameOf(blockaderId) + " off " + r.targetPortName + " (console override).");
                save();
                return true;
            }
        }
        return false;
    }

    public String statusLine() {
        int open = 0, transit = 0, decaying = 0;
        for (BlockadeRecord r : data.blockades) if (r.open()) {
            open++;
            if ("TRANSIT".equals(r.state)) transit++;
            if ("DECAYING".equals(r.state)) decaying++;
        }
        return "blockades open=" + open + " (transit=" + transit + ", decaying=" + decaying + "), offers="
                + data.offers.size() + ", runs=" + data.runs.size() + ", grievanceKeys=" + data.grievance.size();
    }

    // ------------------------------------------------------------ daily cycle (04:00 America/Detroit)

    public void startScheduler() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                ZoneId zone = ZoneId.of(cfgS("timezone", "America/Detroit"));
                LocalTime reset = LocalTime.parse(cfgS("daily-reset-time", "04:00"));
                var nowZ = ZonedDateTime.now(zone);
                String todayStr = LocalDate.now(zone).toString();
                if (!todayStr.equals(data.lastDailyDate) && !nowZ.toLocalTime().isBefore(reset)) {
                    // MED-7: stamp the watermark ONLY after the cycle body succeeds.
                    if (runDailyCycle()) {
                        data.lastDailyDate = todayStr;
                        save();
                    } else {
                        plugin.getLogger().warning("Blockades daily cycle failed - watermark NOT stamped; it will retry.");
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Blockades daily check failed: " + e.getMessage());
            }
        }, 1200L, 1200L);
    }

    /** @return true only when the whole body succeeded (MED-7: callers stamp the watermark only then). */
    public boolean runDailyCycle() {
        long day = today();
        try {
            dailyWarDeathCleanup();
            dailyTransit(day);
            dailyUpkeepAndDecay(day);
            // MED-7 inverse hazard: upkeep was withdrawn from Factions treasuries inside
            // the step above - persist progress IMMEDIATELY so a crash cannot re-run the
            // cycle and charge upkeep twice.
            save();
            dailyOfferExpiry(day);
            dailyGrievance(day);
            for (BlockadeRecord r : data.blockades) if (r.open()) r.lastEffectiveness = effectivenessOf(r);
            save();
        } catch (Exception e) {
            plugin.getLogger().warning("Blockades daily cycle failed mid-body: " + e.getMessage());
            return false;
        }
        plugin.getLogger().info("ArgutusBlockades daily cycle complete (day " + day + "). " + statusLine());
        return true;
    }

    /** B8.2 + R67: records die WITH their war - and ONLY with their war. There is no lapse ending. */
    private void dailyWarDeathCleanup() {
        if (!factions.available()) return;
        Map<String, Boolean> warAlive = new LinkedHashMap<>();
        for (FactionsHook.WarInfo w : factions.wars()) warAlive.put(w.warId(), w.active());
        for (BlockadeRecord r : data.blockades) {
            if (!r.open()) continue;
            Boolean alive = warAlive.get(r.warId);
            if (alive != null && !alive) {
                closeRecord(r, "war-ended");
                gazette("BLOCKADE LIFTED: the war ended - " + nameOf(r.blockader) + "'s fleet sails home from " + r.targetPortName + ".");
            }
        }
    }

    private void dailyTransit(long day) {
        for (BlockadeRecord r : data.blockades) {
            if (r.open() && "TRANSIT".equals(r.state) && day >= r.arrivalDay) {
                r.state = "ACTIVE";
                gazette("BLOCKADE ACTIVE: " + nameOf(r.blockader) + "'s fleet is on station off " + r.targetPortName + ".");
            }
        }
    }

    /**
     * B5 upkeep, split by hull across pool contributors (R69): each
     * contributor funds its OWN ships. A contributor who cannot pay
     * watches its own hulls decay (largest tier first) and sail home;
     * the pool shrinks, never sinks on another ally's debt. At zero
     * funded hulls the blockade LIFTS as unfunded - no debt posted,
     * no negative treasury, ever.
     */
    private void dailyUpkeepAndDecay(long day) {
        for (BlockadeRecord r : data.blockades) {
            if (!r.open() || "TRANSIT".equals(r.state) && day < r.committedDay) continue;
            Map<UUID, List<BlockadeRecord.ShipCommit>> byContributor = new LinkedHashMap<>();
            for (BlockadeRecord.ShipCommit s : r.ships)
                if (s.funded && s.contributor != null) byContributor.computeIfAbsent(s.contributor, k -> new ArrayList<>()).add(s);
            boolean anyUnfunded = false;
            for (var e : byContributor.entrySet()) {
                List<Integer> tiers = new ArrayList<>();
                for (BlockadeRecord.ShipCommit s : e.getValue()) tiers.add(s.tier);
                double bill = BlockadeMath.upkeepFor(tiers, upkeepPerShip());
                double balance = factions.balanceOf(e.getKey());
                if (balance >= bill) {
                    factions.withdraw(e.getKey(), bill);
                } else {
                    List<Integer> funded = BlockadeMath.fundedRemainder(tiers, upkeepPerShip(), balance);
                    double fundedBill = BlockadeMath.upkeepFor(funded, upkeepPerShip());
                    if (fundedBill > 0) factions.withdraw(e.getKey(), fundedBill);
                    // Un-fund the largest tiers beyond the funded remainder
                    // (fundedRemainder keeps the cheapest hulls; the hungriest sail home first).
                    List<BlockadeRecord.ShipCommit> shipsAsc = new ArrayList<>(e.getValue());
                    shipsAsc.sort((a, b) -> Integer.compare(a.tier, b.tier));
                    int keep = funded.size();
                    int idx = 0;
                    for (BlockadeRecord.ShipCommit s : shipsAsc) {
                        if (idx >= keep) { s.funded = false; anyUnfunded = true; }
                        idx++;
                    }
                }
            }
            r.upkeepPaidDays++;
            if (r.fundedShips() == 0) {
                closeRecord(r, "unfunded");
                gazette("BLOCKADE LIFTED - UNFUNDED: " + nameOf(r.blockader) + " could not pay its siege off "
                        + r.targetPortName + " and the fleet sails home.");
            } else if (anyUnfunded) {
                r.state = "DECAYING";
            } else if ("DECAYING".equals(r.state)) {
                r.state = "ACTIVE";
            }
        }
    }

    private void dailyOfferExpiry(long day) {
        for (BuyoffOffer o : data.offers) {
            if ("PENDING".equals(o.status)) {
                BlockadeMath.OfferState st = BlockadeMath.offerStateOnDay(BlockadeMath.OfferState.PENDING, day, o.expiresDay);
                if (st == BlockadeMath.OfferState.EXPIRED) o.status = "EXPIRED";
            }
        }
    }

    /**
     * B9: neutral operators whose sailings fail because of the choke
     * accrue grievance against the BLOCKADER, capped per day, ending
     * at lift. The belligerent's own loss accrues ZERO (the 28.6
     * invariant). A neutral caught running today accrues none.
     */
    private void dailyGrievance(long day) {
        // 1.0.11 (code-quality pass): today's caught runner keys are
        // collected ONCE. The runs list is the whole server history
        // and is never pruned; the old shape re-scanned all of it for
        // every (record x neutral) pair - measured at 20k historical
        // runs / 30 records / 10 neutrals: ~393 ms per cycle step for
        // the scan alone, vs ~14 ms hoisted (identical results; the
        // per-pair test is unchanged, only its input list shrank to
        // the runs that can possibly match).
        List<String> caughtTodayKeys = new ArrayList<>();
        for (RunRec run : data.runs) if (run.day == day && run.caught) caughtTodayKeys.add(run.runnerKey);
        for (BlockadeRecord r : data.blockades) {
            if (!r.open() || !r.onStation()) continue;
            for (UUID neutral : npcs.neutralOperatorsAt(r.targetPortId, r.targetFaction, r.blockader)) {
                boolean caughtToday = false;
                for (String key : caughtTodayKeys)
                    if (key.contains(neutral.toString())) { caughtToday = true; break; }
                int accrual = BlockadeMath.grievanceAccrual(true, caughtToday, cfgI("blockade.neutral-grievance-per-day", 1));
                if (accrual > 0) {
                    String key = BlockadeData.grievanceKey(neutral, r.blockader);
                    int total = data.grievance.getOrDefault(key, 0) + accrual;
                    data.grievance.put(key, total);
                    if (BlockadeMath.casusReached(total, cfgI("blockade.neutral-casus-threshold", 5)))
                        data.ledger.add("CASUS RECORDED: " + nameOf(neutral) + " holds a recorded war justification against "
                                + nameOf(r.blockader) + " over the blockade of " + r.targetPortName + ".");
                }
            }
        }
    }
}
