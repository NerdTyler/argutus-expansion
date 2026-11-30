package com.argutus.blockades.command;

import com.argutus.blockades.BlockadesManager;
import com.argutus.blockades.gui.BlockadesHub;
import com.argutus.blockades.hook.FactionsHook;
import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.logic.BlockadeMath;
import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /blockade text command - INTERFACE LAW: full parity with the
 * BlockadesHub GUI (the standalone-plugin rendering of the /f war
 * panel's BLOCKADES section, SPEC B11). The spec's text surface is
 * "/f blockade ..."; this plugin registers the same subcommand set
 * under /blockade: list, commit, reinforce, recall, break, buyoff,
 * offers (+ accept/decline), run - tab completion at every argument
 * (factions at war with, their ports by name, berthed ship names,
 * our blockaded ports) and the B2 denial reasons worded identically
 * to the GUI greys, because both call the same manager methods.
 * Admin/RCON (/blockade admin ...) exists IN ADDITION, never
 * instead: status, lift, cycle.
 *
 * Replies are prefixed [Blockades] in the house voice.
 */
public final class BlockadeCommand implements CommandExecutor, TabCompleter {

    /** Player-facing subcommands - the parity contract shared with BlockadesHub.ACTIONS. */
    public static final List<String> SUBCOMMANDS = List.of(
            "list", "commit", "reinforce", "recall", "break", "buyoff", "offers", "run", "contribute", "withdraw");

    private final BlockadesHub hub;
    private final BlockadesManager manager;

    /**
     * V6: an armed text commit. The first invocation prints the B3
     * bill and arms one of these; only the identical command with
     * "confirm" appended executes - the GUI's confirm screen, in text.
     */
    record PendingCommit(UUID targetFaction, String portId, List<String> shipIds, boolean pooled, long armedAtMillis) {
        boolean matches(UUID target, String port, List<String> ships, boolean pool) {
            return targetFaction.equals(target) && portId.equals(port) && pooled == pool
                    && new HashSet<>(shipIds).equals(new HashSet<>(ships));
        }
        boolean expired(long now) { return now - armedAtMillis > 300_000L; }
    }

    private final Map<UUID, PendingCommit> pendingCommits = new HashMap<>();

    public BlockadeCommand(BlockadesHub hub, BlockadesManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§e[Blockades] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Blockades] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Blockades] " + msg); }
    private static String money(double v) { return String.format(Locale.US, "%.0f", v); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private FactionsHook.FactionInfo byName(String name) {
        for (FactionsHook.FactionInfo f : manager.factions().factions())
            if (f.name().equalsIgnoreCase(name)) return f;
        return null;
    }

    /**
     * FA-V1: the ports of one owner a typed name/id resolves to. An
     * exact port ID match collapses to that port alone (ids are
     * record-exact); otherwise every port carrying the name - port
     * names are NOT unique, so a name can resolve to several records
     * and the caller must refuse rather than take the first (the
     * PD-1 rule break already follows).
     */
    static List<NpcsHook.PortInfo> portCandidates(List<NpcsHook.PortInfo> ports, String nameOrId) {
        for (NpcsHook.PortInfo p : ports) if (p.id().equalsIgnoreCase(nameOrId)) return List.of(p);
        List<NpcsHook.PortInfo> out = new ArrayList<>();
        for (NpcsHook.PortInfo p : ports) if (p.name().equalsIgnoreCase(nameOrId)) out.add(p);
        return out;
    }

    /** FA-V1: open records of OURS closing a port (name or id) - the reinforce/recall candidate set. */
    static List<BlockadeRecord> oursCandidates(List<BlockadeRecord> openBy, String portNameOrId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : openBy)
            if (x.targetPortName.equalsIgnoreCase(portNameOrId) || x.targetPortId.equalsIgnoreCase(portNameOrId)) out.add(x);
        return out;
    }

    /** 1.0.7: the distinct port ids a candidate set spans, in encounter order. */
    static List<String> distinctPortIds(List<BlockadeRecord> candidates) {
        List<String> out = new ArrayList<>();
        for (BlockadeRecord x : candidates) if (!out.contains(x.targetPortId)) out.add(x.targetPortId);
        return out;
    }

    /** 1.0.7: the candidates the target-faction axis leaves - ours records held against that faction. */
    static List<BlockadeRecord> oursAxisMatches(List<BlockadeRecord> candidates, UUID targetFactionId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : candidates) if (x.targetFaction.equals(targetFactionId)) out.add(x);
        return out;
    }

    /** 1.0.7: the candidates the issuer axis leaves - records issued by that faction. */
    static List<BlockadeRecord> poolAxisMatches(List<BlockadeRecord> candidates, UUID issuerId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : candidates) if (x.blockader.equals(issuerId)) out.add(x);
        return out;
    }

    /**
     * FA-V1: resolve the ours candidate set to ONE record - the only
     * candidate, or the one held against targetFactionId. Null when
     * the set is empty or still ambiguous: a port name alone never
     * silently picks first/last.
     * 1.0.7 (re-audit 2, V1 tail): the faction axis alone is NOT
     * record-exact - one faction can hold TWO same-named ports, and
     * the named pick used to return the first of them silently. The
     * named pick now resolves only when its axis matches span ONE
     * port; several ports refuse (null) and the caller names them
     * by id - the commit/run rule, applied to every named-form
     * picker.
     */
    static BlockadeRecord pickOursTarget(List<BlockadeRecord> candidates, UUID targetFactionId) {
        if (targetFactionId != null) {
            List<BlockadeRecord> matches = oursAxisMatches(candidates, targetFactionId);
            return distinctPortIds(matches).size() == 1 ? matches.get(0) : null;
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    /** FA-V1: the distinct port ids a run name/id resolves to, in encounter order - one entry per PORT, however many fleets close it. */
    static List<String> runTargetPortIds(List<BlockadeRecord> records, String nameOrId) {
        List<String> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && (x.targetPortName.equalsIgnoreCase(nameOrId) || x.targetPortId.equalsIgnoreCase(nameOrId))
                    && !out.contains(x.targetPortId)) out.add(x.targetPortId);
        return out;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) hub.openHub(p);
            else info(sender, "Console: use /blockade admin status - the GUI needs a player.");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) return admin(sender, Arrays.copyOfRange(args, 1, args.length));
        if (!(sender instanceof Player p)) { err(sender, "That surface needs a player - console uses /blockade admin."); return true; }
        FactionsHook.FactionInfo f = factionOf(p);
        switch (sub) {
            case "help" -> help(sender);
            case "list" -> list(sender, f);
            case "commit" -> commit(sender, p, f, args);
            case "reinforce" -> reinforce(sender, p, f, args);
            case "recall" -> recall(sender, p, f, args);
            case "break" -> breakCmd(sender, p, f, args);
            case "buyoff" -> buyoff(sender, p, f, args);
            case "offers" -> offers(sender, p, f, args);
            case "run" -> run(sender, p, args);
            case "contribute" -> contribute(sender, p, f, args);
            case "withdraw" -> withdraw(sender, p, f, args);
            default -> { err(sender, "Unknown subcommand - /blockade help."); }
        }
        return true;
    }

    private void help(CommandSender s) {
        info(s, "/blockade - open the hub GUI");
        info(s, "/blockade list - ours + theirs, coalition pools and run targets, exact for us, fogged for them (B11)");
        info(s, "/blockade commit <faction> <port> <ship...> - prints the full bill (B3); repeat with 'confirm' appended to execute");
        info(s, "/blockade reinforce <port> [faction] <ship...> - add hulls to our blockade (B8.1); name the target faction when two of our blockades share a port name");
        info(s, "/blockade recall <port> [faction] - recall our fleet, free and dishonorless (B8.3); name the target faction when two of our blockades share a port name");
        info(s, "/blockade break <port> [blockader] - dispatch BREAK BLOCKADE against a port of ours (B8.1); name the blockader when several fleets close one port");
        info(s, "/blockade buyoff <faction> <port> <amount> - OFFER an indemnity for that port; acceptance is their free act (R68)");
        info(s, "/blockade offers [accept|decline|retract <id>] - the buy-off inbox (B8.4); retract withdraws YOUR standing offer");
        info(s, "/blockade run <port> <cargoValue> [tier] - stake cargo on an interception roll at a blockaded port, cargo only (R72) - resolved at once: through pays the premium, caught loses cargo, hull and freedom; tier defaults to 1");
        info(s, "/blockade commit ... pool - open the commitment as a coalition pool (R69): allies in the same war may add hulls");
        info(s, "/blockade contribute <port> [issuer] <ship...> - add your hulls to an ally's open pool at that port (R69); name the issuer when several pools close one port");
        info(s, "/blockade withdraw <port> [issuer] - withdraw your own hulls from a pool at that port, at will (R69); name the issuer when you contribute to several pools there");
    }

    private void list(CommandSender s, FactionsHook.FactionInfo f) {
        if (f != null) {
            List<BlockadeRecord> ours = manager.data().openBy(f.id());
            List<BlockadeRecord> theirs = manager.data().openAgainst(f.id());
            ok(s, "Our blockades: " + ours.size());
            for (BlockadeRecord r : ours)
                info(s, " - " + r.targetPortName + " vs " + manager.nameOf(r.targetFaction) + ": " + r.state
                        + (("TRANSIT".equals(r.state)) ? " - arrives day " + r.arrivalDay : "") // FA-V4: the GUI prints it; so does text
                        + ", hulls " + r.fundedShips() + "/" + r.ships.size()
                        + ", E " + String.format(Locale.US, "%.2f", manager.effectivenessOf(r))
                        + ", upkeep/day " + money(BlockadeMath.upkeepFor(r.fundedTiers(), manager.upkeepPerShip())));
            ok(s, "Blockades against us: " + theirs.size());
            for (BlockadeRecord r : theirs) {
                NpcsHook.PortInfo port = manager.npcs().portById(r.targetPortId);
                double base = port == null ? 0 : port.capacity();
                info(s, " - " + r.targetPortName + " closed by " + manager.nameOf(r.blockader)
                        + ": our capacity " + money(manager.effectiveCapacity(r.targetPortId, base)) + " of " + money(base)
                        + ", enemy fleet " + BlockadeMath.foggedFleetBand(r.fundedShips(), 0.4) + " hulls (fogged)");
            }
            // FA-V2: coalition pools - the text twin of the hub's pools panel (same query as BlockadesHub.poolsFor).
            List<BlockadeRecord> pools = poolPanelFor(manager, f);
            ok(s, "Coalition pools in our wars: " + pools.size());
            for (BlockadeRecord r : pools)
                info(s, " - Pool off " + r.targetPortName + " (issued by " + manager.nameOf(r.blockader) + "): pooled hulls "
                        + r.fundedShips() + "/" + r.ships.size() + " from " + r.contributors().size() + " ally fleets"
                        + (r.contributors().contains(f.id()) ? " - your hulls are in this pool" : ""));
        }
        // FA-V2: run targets - the text twin of the hub's run panel, open to all (B9 neutrals may run).
        Map<String, BlockadeRecord> seen = new java.util.LinkedHashMap<>();
        for (BlockadeRecord r : manager.data().blockades) if (r.open()) seen.putIfAbsent(r.targetPortId, r);
        ok(s, "Blockaded ports (run targets): " + seen.size());
        for (BlockadeRecord r : seen.values())
            info(s, " - " + r.targetPortName + ": port effectiveness "
                    + String.format(Locale.US, "%.2f", manager.portEffectiveness(r.targetPortId)));
        if (f == null) info(s, "You are not in a faction - ours, theirs and pools are war state (B1); run targets are open to all (B9).");
    }

    /** FA-V2: open coalition pools in wars the viewer's faction fights - the exact query behind BlockadesHub's pools panel. */
    static List<BlockadeRecord> poolPanelFor(BlockadesManager manager, FactionsHook.FactionInfo f) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : manager.data().blockades) {
            if (!r.open() || !r.pooled || r.blockader.equals(f.id())) continue;
            var war = manager.factions().warBetween(f.id(), r.targetFaction);
            if (war != null && war.warId().equals(r.warId)) out.add(r);
        }
        return out;
    }

    private void commit(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        // Trailing flags, either order: 'pool' opens a coalition pool (R69); 'confirm' executes an armed bill (V6).
        boolean confirm = false;
        boolean pool = false;
        int end = args.length;
        while (end > 1 && (args[end - 1].equalsIgnoreCase("confirm") || args[end - 1].equalsIgnoreCase("pool"))) {
            if (args[end - 1].equalsIgnoreCase("confirm")) confirm = true; else pool = true;
            end--;
        }
        if (end < 4) { err(s, "Usage: /blockade commit <faction> <port> <ship...> [pool] - prints the bill (B3); append 'confirm' to execute."); return; }
        FactionsHook.FactionInfo target = byName(args[1]);
        if (target == null) { err(s, "No faction named " + args[1] + "."); return; }
        // FA-V1: port names are not unique - a name matching several of the target's
        // ports refuses and names them (use the port id); an exact id is record-exact.
        List<NpcsHook.PortInfo> portMatches = portCandidates(manager.npcs().portsOf(target.id()), args[2]);
        if (portMatches.size() > 1) {
            List<String> names = new ArrayList<>();
            for (NpcsHook.PortInfo pm : portMatches) names.add(pm.name() + " (" + pm.id() + ")");
            err(s, target.name() + " holds " + portMatches.size() + " ports named " + args[2]
                    + " - commit by port id: " + String.join(", ", names) + ".");
            return;
        }
        NpcsHook.PortInfo port = portMatches.isEmpty() ? null : portMatches.get(0);
        String portId = port == null ? args[2] : port.id();
        List<String> shipIds = new ArrayList<>();
        List<NpcsHook.ShipInfo> berthed = manager.npcs().berthedArmedShips(f.id());
        for (int i = 3; i < end; i++) {
            String want = args[i];
            String id = want;
            for (NpcsHook.ShipInfo sh : berthed) if (sh.name().equalsIgnoreCase(want)) id = sh.id();
            shipIds.add(id);
        }
        if (confirm) {
            PendingCommit pc = pendingCommits.get(p.getUniqueId());
            if (pc == null || pc.expired(System.currentTimeMillis()) || !pc.matches(target.id(), portId, shipIds, pool)) {
                err(s, "No matching bill on file - run the command without 'confirm' to see the full bill first (B3).");
                return;
            }
            pendingCommits.remove(p.getUniqueId());
            var res = manager.commit(p.getUniqueId(), f, target.id(), portId, shipIds, pool);
            if (res.ok()) ok(s, res.message()); else err(s, res.message());
            return;
        }
        // Bill step (V6): the same numbers the GUI confirm screen shows - one computation, both surfaces.
        var bill = manager.commitBill(f, portId, shipIds);
        int guards = Math.max(0, manager.npcs().portGuards(portId));
        pendingCommits.put(p.getUniqueId(), new PendingCommit(target.id(), portId, List.copyOf(shipIds), pool, System.currentTimeMillis()));
        ok(s, "The bill for blockading " + (port == null ? args[2] : port.name()) + " (" + target.name() + "):");
        info(s, " Ships: " + String.join(", ", bill.shipNames()));
        info(s, " Crews: " + bill.crew() + " enlisted citizens");
        info(s, " Transit: " + bill.transitDays() + " day(s)");
        info(s, " Upkeep/day: " + money(bill.upkeepPerDay()));
        info(s, " Projected effectiveness vs " + guards + " posted guards: "
                + (bill.effectiveness() < 0 ? "no data" : String.format(Locale.US, "%.2f", bill.effectiveness())));
        if (pool) info(s, " Pool: OPEN as a coalition pool (R69) - allies in this same war may add hulls; you hold operational command.");
        info(s, "Repeat the same command with 'confirm' at the end (within 5 minutes) to commit - no commitment is ever a surprise invoice (B3).");
    }

    private void contribute(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 3) { err(s, "Usage: /blockade contribute <port> [issuer] <ship...>"); return; }
        List<BlockadeRecord> candidates = poolCandidates(manager.data().blockades, f.id(), args[1]);
        if (candidates.isEmpty()) { err(s, "No coalition pool is open against that port (R69)."); return; }
        // N1: with several pools at one port, an issuer name in the ship
        // position picks the record; otherwise the port alone must be
        // unambiguous - ambiguity refuses and names the candidates.
        int shipFrom = 2;
        UUID issuerId = null;
        FactionsHook.FactionInfo issuer = byName(args[2]);
        if (issuer != null && candidates.stream().anyMatch(x -> x.blockader.equals(issuer.id()))) {
            issuerId = issuer.id();
            shipFrom = 3;
        }
        BlockadeRecord r = pickPoolTarget(candidates, issuerId);
        if (r == null) {
            // 1.0.7: the named issuer's pools still span several PORTS -
            // refuse naming them by id (the faction axis is spent).
            if (issuerId != null) err(s, issuer.name() + " runs pools at more than one port by that name - contribute by port id: "
                    + portIdNames(poolAxisMatches(candidates, issuerId)) + ".");
            else err(s, "More than one coalition pool closes that port - name the issuer: /blockade contribute <port> <issuer> <ship...>. Pools: "
                    + poolCandidateNames(candidates) + ".");
            return;
        }
        if (shipFrom >= args.length) { err(s, "Usage: /blockade contribute <port> [issuer] <ship...>"); return; }
        List<String> shipIds = new ArrayList<>();
        List<NpcsHook.ShipInfo> berthed = manager.npcs().berthedArmedShips(f.id());
        for (int i = shipFrom; i < args.length; i++) {
            String id = args[i];
            for (NpcsHook.ShipInfo sh : berthed) if (sh.name().equalsIgnoreCase(args[i])) id = sh.id();
            shipIds.add(id);
        }
        var res = manager.contribute(p.getUniqueId(), f, r, shipIds);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void withdraw(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 2) { err(s, "Usage: /blockade withdraw <port> [issuer]"); return; }
        List<BlockadeRecord> candidates = withdrawCandidates(manager.data().blockades, f.id(), args[1]);
        if (candidates.isEmpty()) { err(s, "Your faction contributes no hulls to a pooled blockade of that port."); return; }
        // PD-3: an issuer name that resolves to NO faction refuses and
        // names the candidates - it never falls through to the
        // bare-port pick (the 1.0.4 silent drop). No name at all keeps
        // the unique-match path.
        boolean issuerNamed = args.length >= 3;
        FactionsHook.FactionInfo issuer = issuerNamed ? byName(args[2]) : null;
        UUID issuerId = issuer == null ? null : issuer.id();
        BlockadeRecord r = issuerNamed ? pickNamedTarget(candidates, issuerId) : pickPoolTarget(candidates, null);
        if (r == null) {
            if (issuerNamed && issuer == null) err(s, "No faction named " + args[2] + ". Pools: " + poolCandidateNames(candidates) + ".");
            // 1.0.7: the named issuer's pools still span several PORTS - refuse naming them by id.
            else if (issuerId != null && !poolAxisMatches(candidates, issuerId).isEmpty())
                err(s, "Your faction contributes to pools at more than one port by that name issued by " + issuer.name()
                        + " - withdraw by port id: " + portIdNames(poolAxisMatches(candidates, issuerId)) + ".");
            else if (issuerId != null) err(s, "Your faction contributes to no pool at that port issued by " + args[2] + ".");
            else err(s, "Your faction contributes to more than one pool at that port - name the issuer: /blockade withdraw <port> <issuer>. Pools: "
                    + poolCandidateNames(candidates) + ".");
            return;
        }
        var res = manager.withdrawContribution(p.getUniqueId(), f, r);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    /** N1: open coalition pools at a port (name or id), issued by another faction - the contribute candidate set. */
    static List<BlockadeRecord> poolCandidates(List<BlockadeRecord> records, UUID actorId, String portNameOrId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.pooled && !x.blockader.equals(actorId)
                    && (x.targetPortName.equalsIgnoreCase(portNameOrId) || x.targetPortId.equalsIgnoreCase(portNameOrId))) out.add(x);
        return out;
    }

    /** N1: open records at a port the actor's faction contributes hulls to without holding - the withdraw candidate set. */
    static List<BlockadeRecord> withdrawCandidates(List<BlockadeRecord> records, UUID actorId, String portNameOrId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.contributors().contains(actorId) && !x.blockader.equals(actorId)
                    && (x.targetPortName.equalsIgnoreCase(portNameOrId) || x.targetPortId.equalsIgnoreCase(portNameOrId))) out.add(x);
        return out;
    }

    /**
     * N1: resolve a candidate set to ONE record - the only candidate,
     * or the one issued by issuerId. Null when the set is empty or
     * still ambiguous: a port alone never silently picks first/last.
     * 1.0.7 (re-audit 2, NEW-1): the issuer axis gets the same
     * port-axis rule as pickOursTarget - one issuer can close two
     * same-named ports, so the named pick resolves only when its
     * matches span ONE port.
     */
    static BlockadeRecord pickPoolTarget(List<BlockadeRecord> candidates, UUID issuerId) {
        if (issuerId != null) {
            List<BlockadeRecord> matches = poolAxisMatches(candidates, issuerId);
            return distinctPortIds(matches).size() == 1 ? matches.get(0) : null;
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    /**
     * PD-3: resolve a candidate set when the caller TYPED a faction
     * name for it (withdraw's issuer, break's blockader). resolvedId
     * is the id that name resolved to, or null when it resolved to NO
     * faction at all - which is a refusal (null), never a fall-through
     * to the bare-port unique pick. Distinct from
     * pickPoolTarget(set, null), which means "no name was given" and
     * keeps the unique-match path.
     */
    static BlockadeRecord pickNamedTarget(List<BlockadeRecord> candidates, UUID resolvedId) {
        if (resolvedId == null) return null;
        return pickPoolTarget(candidates, resolvedId);
    }

    /** FA-V1: our same-named blockades named by target faction, for ambiguity refusals. */
    private String oursCandidateNames(List<BlockadeRecord> candidates) {
        List<String> parts = new ArrayList<>();
        for (BlockadeRecord x : candidates) parts.add(x.targetPortName + " vs " + manager.nameOf(x.targetFaction));
        return String.join(", ", parts);
    }

    /** Candidate pools named by issuer, for ambiguity refusals (N1). */
    private String poolCandidateNames(List<BlockadeRecord> candidates) {
        List<String> parts = new ArrayList<>();
        for (BlockadeRecord x : candidates) if (!parts.contains(manager.nameOf(x.blockader))) parts.add(manager.nameOf(x.blockader));
        return String.join(", ", parts);
    }

    /** 1.0.7: candidates named by port name AND id, for port-axis ambiguity refusals (the commit/run shape). */
    private String portIdNames(List<BlockadeRecord> candidates) {
        List<String> parts = new ArrayList<>();
        for (BlockadeRecord x : candidates) parts.add(x.targetPortName + " (" + x.targetPortId + ")");
        return String.join(", ", parts);
    }

    private void reinforce(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 3) { err(s, "Usage: /blockade reinforce <port> [faction] <ship...>"); return; }
        List<BlockadeRecord> candidates = oursCandidates(manager.data().openBy(f.id()), args[1]);
        if (candidates.isEmpty()) { err(s, "Your faction holds no blockade against that port."); return; }
        // FA-V1: two of our blockades can share a port name (different target
        // factions) - a target-faction name in the first ship position picks the
        // record (the N1 issuer pattern contribute uses); without it the port
        // name alone must be unambiguous, and ambiguity refuses naming them.
        int shipFrom = 2;
        UUID targetId = null;
        FactionsHook.FactionInfo target = byName(args[2]);
        if (target != null && candidates.stream().anyMatch(x -> x.targetFaction.equals(target.id()))) {
            targetId = target.id();
            shipFrom = 3;
        }
        BlockadeRecord r = pickOursTarget(candidates, targetId);
        if (r == null) {
            // 1.0.7: the named faction's blockades still span several PORTS -
            // refuse naming them by id (naming the faction again cannot help).
            if (targetId != null) err(s, target.name() + " holds more than one port by that name under our blockade - reinforce by port id: "
                    + portIdNames(oursAxisMatches(candidates, targetId)) + ".");
            else err(s, "More than one of our blockades closes a port by that name - name the target faction: /blockade reinforce <port> <faction> <ship...>. Blockades: "
                    + oursCandidateNames(candidates) + ".");
            return;
        }
        if (shipFrom >= args.length) { err(s, "Usage: /blockade reinforce <port> [faction] <ship...>"); return; }
        List<String> shipIds = new ArrayList<>();
        List<NpcsHook.ShipInfo> berthed = manager.npcs().berthedArmedShips(f.id());
        for (int i = shipFrom; i < args.length; i++) {
            String id = args[i];
            for (NpcsHook.ShipInfo sh : berthed) if (sh.name().equalsIgnoreCase(args[i])) id = sh.id();
            shipIds.add(id);
        }
        var res = manager.reinforce(p.getUniqueId(), f, r.targetPortId, shipIds);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void recall(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 2) { err(s, "Usage: /blockade recall <port> [faction]"); return; }
        List<BlockadeRecord> candidates = oursCandidates(manager.data().openBy(f.id()), args[1]);
        if (candidates.isEmpty()) { err(s, "Your faction holds no blockade against that port."); return; }
        // FA-V1: same rule as reinforce - a bare port name must be unambiguous,
        // a target-faction name picks the record, and a name resolving to NO
        // faction refuses (the PD-3 rule) instead of falling through.
        BlockadeRecord r;
        if (args.length >= 3) {
            FactionsHook.FactionInfo target = byName(args[2]);
            if (target == null) { err(s, "No faction named " + args[2] + ". Blockades: " + oursCandidateNames(candidates) + "."); return; }
            List<BlockadeRecord> matches = oursAxisMatches(candidates, target.id());
            if (matches.isEmpty()) { err(s, "We hold no blockade against a port by that name against " + target.name() + ". Blockades: " + oursCandidateNames(candidates) + "."); return; }
            r = pickOursTarget(candidates, target.id());
            if (r == null) {
                // 1.0.7: the named faction's blockades still span several PORTS - refuse naming them by id.
                err(s, target.name() + " holds more than one port by that name under our blockade - recall by port id: "
                        + portIdNames(matches) + ".");
                return;
            }
        } else {
            r = pickOursTarget(candidates, null);
            if (r == null) {
                err(s, "More than one of our blockades closes a port by that name - name the target faction: /blockade recall <port> <faction>. Blockades: "
                        + oursCandidateNames(candidates) + ".");
                return;
            }
        }
        var res = manager.recall(p.getUniqueId(), f, r.targetPortId);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void breakCmd(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 2) { err(s, "Usage: /blockade break <port> [blockader]"); return; }
        List<BlockadeRecord> candidates = breakCandidates(manager.data().blockades, f.id(), args[1]);
        if (candidates.isEmpty()) { err(s, "No blockade closes that port of yours."); return; }
        // PD-1: several fleets can close one port under different wars
        // (B2) - the bare port must be unambiguous, or the blockader's
        // name picks the record; a name resolving to no faction
        // refuses (PD-3 rule). Never a silent last match.
        BlockadeRecord r;
        if (args.length >= 3) {
            FactionsHook.FactionInfo blockader = byName(args[2]);
            r = pickNamedTarget(candidates, blockader == null ? null : blockader.id());
            if (r == null) {
                if (blockader == null) err(s, "No faction named " + args[2] + ". Blockaders at that port: " + poolCandidateNames(candidates) + ".");
                // 1.0.7: the named blockader still closes several of our PORTS by that name - refuse naming them by id.
                else if (!poolAxisMatches(candidates, blockader.id()).isEmpty())
                    err(s, "More than one of your ports by that name is closed by " + blockader.name() + " - break by port id: "
                            + portIdNames(poolAxisMatches(candidates, blockader.id())) + ".");
                else err(s, "That faction holds no blockade against that port. Blockaders: " + poolCandidateNames(candidates) + ".");
                return;
            }
        } else {
            r = pickPoolTarget(candidates, null);
            if (r == null) {
                err(s, "More than one fleet closes that port - name the blockader: /blockade break <port> <blockader>. Blockaders: "
                        + poolCandidateNames(candidates) + ".");
                return;
            }
        }
        int breakerShips = manager.npcs().berthedArmedShips(f.id()).size();
        var res = manager.breakBlockade(p.getUniqueId(), f, r, breakerShips,
                p.getUniqueId().equals(f.leader()), false);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    /** PD-1: open records closing one of the actor's OWN ports (name or id) - the break candidate set. */
    static List<BlockadeRecord> breakCandidates(List<BlockadeRecord> records, UUID actorId, String portNameOrId) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord x : records)
            if (x.open() && x.targetFaction.equals(actorId)
                    && (x.targetPortName.equalsIgnoreCase(portNameOrId) || x.targetPortId.equalsIgnoreCase(portNameOrId))) out.add(x);
        return out;
    }

    private void buyoff(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 3) { err(s, "Usage: /blockade buyoff <blockading faction> <port> <amount>"); return; }
        FactionsHook.FactionInfo blockader = byName(args[1]);
        if (blockader == null) { err(s, "No faction named " + args[1] + "."); return; }
        // V3: canonical form names the port (the GUI offers against the port you clicked).
        // The legacy 3-arg form resolves only when the blockader closes exactly one of our ports.
        String portArg = args.length >= 4 ? args[2] : null;
        String amountArg = args.length >= 4 ? args[3] : args[2];
        double amount;
        try { amount = Double.parseDouble(amountArg); } catch (NumberFormatException e) { err(s, "Amount must be a number."); return; }
        // 1.0.10 (audit NEW-1): parseDouble also accepts "NaN"/"Infinity" -
        // the same amountSane rule the GUI leg and the manager judge by.
        if (!BlockadeMath.amountSane(amount)) { err(s, "Amount must be a positive number."); return; }
        List<BlockadeRecord> against = manager.data().openAgainst(f.id());
        BlockadeRecord r = pickBuyoffTarget(against, blockader.id(), portArg);
        if (r == null) {
            long matches = against.stream().filter(x -> x.blockader.equals(blockader.id())).count();
            if (portArg == null && matches > 1) err(s, "That faction blockades " + matches + " of your ports - name the port: /blockade buyoff <faction> <port> <amount>.");
            else if (portArg != null) {
                // FA-V1: a port NAME matching several of our ports blockaded by this
                // faction is an ambiguity refusal naming them, not "no blockade".
                List<String> named = new ArrayList<>();
                for (BlockadeRecord x : against)
                    if (x.blockader.equals(blockader.id())
                            && (x.targetPortName.equalsIgnoreCase(portArg) || x.targetPortId.equalsIgnoreCase(portArg)))
                        named.add(x.targetPortName + " (" + x.targetPortId + ")");
                if (named.size() > 1) err(s, "That faction blockades " + named.size() + " of your ports by that name - buy off by port id: " + String.join(", ", named) + ".");
                else err(s, "That faction holds no blockade against that port.");
            }
            else err(s, "That faction holds no blockade against that port.");
            return;
        }
        var res = manager.offerBuyoff(f, blockader.id(), r.targetPortId, amount, false);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    /**
     * V3: pick the blockade a buy-off targets. With a port argument the
     * record is port-exact (the GUI's behaviour); without one, only an
     * unambiguous single match resolves - never the last record in a list.
     * FA-V1: a port argument that is an exact port ID is record-exact;
     * a port NAME matching several records is ambiguous and resolves
     * to null (the caller refuses and names them) - the old code
     * returned the LAST name match.
     */
    static BlockadeRecord pickBuyoffTarget(List<BlockadeRecord> openAgainst, UUID blockader, String portArg) {
        List<BlockadeRecord> matches = new ArrayList<>();
        for (BlockadeRecord x : openAgainst) {
            if (!x.blockader.equals(blockader)) continue;
            if (portArg != null && !(x.targetPortName.equalsIgnoreCase(portArg) || x.targetPortId.equalsIgnoreCase(portArg))) continue;
            matches.add(x);
        }
        if (portArg != null)
            for (BlockadeRecord x : matches) if (x.targetPortId.equalsIgnoreCase(portArg)) return x;
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private void offers(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length >= 3 && (args[1].equalsIgnoreCase("accept") || args[1].equalsIgnoreCase("decline")
                || args[1].equalsIgnoreCase("retract"))) {
            // 1.0.8 (S6): retract rides the offers function on both legs, like accept/decline.
            var res = args[1].equalsIgnoreCase("accept")
                    ? manager.acceptOffer(p.getUniqueId(), f, args[2])
                    : args[1].equalsIgnoreCase("decline")
                    ? manager.declineOffer(p.getUniqueId(), f, args[2])
                    : manager.retractOffer(p.getUniqueId(), f, args[2]);
            if (res.ok()) ok(s, res.message()); else err(s, res.message());
            return;
        }
        List<BuyoffOffer> offers = manager.offersFor(f.id());
        if (offers.isEmpty()) { info(s, "The buy-off inbox is empty."); return; }
        for (BuyoffOffer o : offers)
            info(s, " - " + o.id + ": " + money(o.amount) + " from " + manager.nameOf(o.fromFaction)
                    + " to " + manager.nameOf(o.toBlockader) + " for " + o.targetPortId
                    + " - " + o.status + ", expires day " + o.expiresDay);
    }

    private void run(CommandSender s, Player p, String[] args) {
        // FA-V3: the tier is optional on text exactly as in the hub's chat
        // capture - cargo alone defaults the tier to 1 (direction named in
        // the 1.0.6 SPEC entry: the GUI's accepted shape wins).
        if (args.length < 3) { err(s, "Usage: /blockade run <port> <cargoValue> [tier] - cargo only (R72); tier defaults to 1."); return; }
        // FA-V1: resolve the PORT, record-exactly - the old loop kept the LAST
        // record matching the name, so two same-named ports sent the runner
        // against whichever iterated last. Several fleets closing ONE port
        // are one target (the manager resolves by port); several PORTS
        // sharing a name refuse and are named.
        List<String> portIds = runTargetPortIds(manager.data().blockades, args[1]);
        if (portIds.isEmpty()) { err(s, "No blockade closes a port by that name."); return; }
        if (portIds.size() > 1) {
            List<String> names = new ArrayList<>();
            for (String pid : portIds)
                for (BlockadeRecord x : manager.data().blockades)
                    if (x.open() && x.targetPortId.equals(pid)) {
                        names.add(x.targetPortName + " (" + pid + ", held against " + manager.nameOf(x.targetFaction) + ")");
                        break;
                    }
            err(s, "More than one blockaded port answers to that name - run by port id: " + String.join(", ", names) + ".");
            return;
        }
        double cargo;
        int tier = 1;
        try { cargo = Double.parseDouble(args[2]); if (args.length >= 4) tier = Integer.parseInt(args[3]); }
        catch (NumberFormatException e) { err(s, "Cargo value and tier must be numbers."); return; }
        // 1.0.10 (audit NEW-1): "NaN" parses - judged by the shared rule.
        if (!BlockadeMath.amountSane(cargo)) { err(s, "Cargo value must be a positive number."); return; }
        var res = manager.resolveRun(p.getUniqueId().toString(), p.getName(), true, p.getUniqueId(), portIds.get(0), tier, cargo);
        ok(s, res.message());
    }

    /**
     * First match by port name/id among our open blockades. Since FA-V1
     * this serves ONLY the admin lift operator path (an in-addition
     * RCON surface, SPEC B11); every player path (reinforce, recall)
     * resolves a candidate set via oursCandidates/pickOursTarget and
     * refuses ambiguity instead of taking a match.
     */
    private BlockadeRecord findOurs(FactionsHook.FactionInfo f, String portNameOrId) {
        for (BlockadeRecord x : manager.data().openBy(f.id()))
            if (x.targetPortName.equalsIgnoreCase(portNameOrId) || x.targetPortId.equalsIgnoreCase(portNameOrId)) return x;
        return null;
    }

    // ------------------------------------------------------------ admin / RCON (in addition, never instead)

    private boolean admin(CommandSender s, String[] args) {
        if (s instanceof Player p && !p.hasPermission("argutusblockades.admin")) {
            err(s, "Admin surface needs argutusblockades.admin (console/RCON always allowed).");
            return true;
        }
        if (args.length == 0) { info(s, "/blockade admin status|lift <faction> <port>|cycle"); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> {
                if (args.length >= 2) {
                    FactionsHook.FactionInfo f = byName(args[1]);
                    if (f == null) { err(s, "No faction named " + args[1] + "."); return true; }
                    ok(s, f.name() + " - by: " + manager.data().openBy(f.id()).size()
                            + ", against: " + manager.data().openAgainst(f.id()).size()
                            + ", pressure " + String.format(Locale.US, "%.3f", manager.blockadePressureOf(f.id()))
                            + ", proposed Crown term/day " + String.format(Locale.US, "%.3f", manager.proposedExhaustionTerm(f.id())));
                    for (BlockadeRecord r : manager.data().openBy(f.id()))
                        info(s, " - BY " + r.id + " " + r.targetPortName + " " + r.state + " E=" + String.format(Locale.US, "%.2f", manager.effectivenessOf(r)));
                    for (BlockadeRecord r : manager.data().openAgainst(f.id()))
                        info(s, " - AGAINST " + r.id + " " + r.targetPortName + " by " + manager.nameOf(r.blockader) + " " + r.state);
                } else ok(s, manager.statusLine());
            }
            case "lift" -> {
                if (args.length < 3) { err(s, "Usage: /blockade admin lift <faction> <port>"); return true; }
                FactionsHook.FactionInfo f = byName(args[1]);
                if (f == null) { err(s, "No faction named " + args[1] + "."); return true; }
                BlockadeRecord r = findOurs(f, args[2]);
                boolean done = r != null && manager.adminLift(f.id(), r.targetPortId);
                if (done) ok(s, "Blockade lifted by operator override (logged, console as issuer).");
                else err(s, "No open blockade by that faction against that port.");
            }
            case "cycle" -> { manager.runDailyCycle(); ok(s, "Daily cycle run. " + manager.statusLine()); }
            default -> err(s, "Unknown admin subcommand - status|lift|cycle.");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p)) return out;
        FactionsHook.FactionInfo f = factionOf(p);
        if (args.length == 1) {
            List<String> all = new ArrayList<>(SUBCOMMANDS);
            all.add("help");
            if (p.hasPermission("argutusblockades.admin")) all.add("admin");
            for (String c : all) if (c.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(c);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("run")) {
            // Running needs no faction (B9) - complete it for factionless players too (V5/V7).
            if (args.length == 2) for (BlockadeRecord r : manager.data().blockades) if (r.open()) out.add(r.targetPortName);
            else if (args.length == 3) out.addAll(List.of("100", "500", "1000", "5000"));
            else if (args.length == 4) out.addAll(List.of("1", "2", "3"));
            String last = args[args.length - 1].toLowerCase(Locale.ROOT);
            out.removeIf(c -> !c.toLowerCase(Locale.ROOT).startsWith(last));
            return out;
        }
        if (f == null) return out;
        // FA-V5: the deeper admin completion obeys the first level's own rule -
        // admin words are offered only to argutusblockades.admin holders (the
        // parser refuses everyone else at execution; completion must not
        // offer what the executor will refuse).
        if (sub.equals("admin") && !p.hasPermission("argutusblockades.admin")) return out;
        switch (sub) {
            case "commit" -> {
                if (args.length == 2) {
                    for (FactionsHook.WarInfo w : manager.factions().wars()) {
                        if (!w.active()) continue;
                        UUID other = f.id().equals(w.a()) ? w.b() : f.id().equals(w.b()) ? w.a() : null;
                        if (other != null) out.add(manager.nameOf(other));
                    }
                } else if (args.length == 3) {
                    FactionsHook.FactionInfo target = byName(args[1]);
                    if (target != null) for (NpcsHook.PortInfo port : manager.npcs().portsOf(target.id())) out.add(port.name());
                } else {
                    for (NpcsHook.ShipInfo sh : manager.npcs().berthedArmedShips(f.id())) out.add(sh.name());
                    // FA-V6: the parser honours confirm/pool only as TRAILING flags
                    // after at least one ship - offer them only once a ship token
                    // is already in place (args.length >= 5), never at the first
                    // ship position, where they would parse as a ship name.
                    if (args.length >= 5) {
                        out.add("confirm");
                        out.add("pool");
                    }
                }
            }
            case "contribute" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().blockades)
                    if (r.open() && r.pooled && !r.blockader.equals(f.id())) out.add(r.targetPortName);
                else {
                    // N1: the issuer position completes the candidate pools' issuers; ships complete everywhere after.
                    if (args.length == 3) for (BlockadeRecord cand : poolCandidates(manager.data().blockades, f.id(), args[1]))
                        out.add(manager.nameOf(cand.blockader));
                    for (NpcsHook.ShipInfo sh : manager.npcs().berthedArmedShips(f.id())) out.add(sh.name());
                }
            }
            case "withdraw" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().blockades)
                    if (r.open() && r.contributors().contains(f.id()) && !r.blockader.equals(f.id())) out.add(r.targetPortName);
                else if (args.length == 3) for (BlockadeRecord cand : withdrawCandidates(manager.data().blockades, f.id(), args[1]))
                    out.add(manager.nameOf(cand.blockader));
            }
            case "reinforce", "recall" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openBy(f.id())) out.add(r.targetPortName);
                else if (sub.equals("reinforce")) for (NpcsHook.ShipInfo sh : manager.npcs().berthedArmedShips(f.id())) out.add(sh.name());
            }
            case "break" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openAgainst(f.id())) out.add(r.targetPortName);
                // PD-1: the blockader position completes the fleets closing that port - the names break accepts.
                else if (args.length == 3) for (BlockadeRecord cand : breakCandidates(manager.data().blockades, f.id(), args[1]))
                    out.add(manager.nameOf(cand.blockader));
            }
            case "buyoff" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openAgainst(f.id())) out.add(manager.nameOf(r.blockader));
                else if (args.length == 3) {
                    FactionsHook.FactionInfo blockader = byName(args[1]);
                    if (blockader != null) for (BlockadeRecord r : manager.data().openAgainst(f.id()))
                        if (r.blockader.equals(blockader.id())) out.add(r.targetPortName);
                }
                else if (args.length == 4) out.addAll(List.of("100", "500", "1000", "5000"));
            }
            case "offers" -> {
                if (args.length == 2) { out.add("accept"); out.add("decline"); out.add("retract"); }
                else if (args.length == 3) for (BuyoffOffer o : manager.offersFor(f.id()))
                    if ("PENDING".equals(o.status)) out.add(o.id);
            }
            case "admin" -> {
                if (args.length == 2) { out.add("status"); out.add("lift"); out.add("cycle"); }
                else if (args.length == 3 && args[1].equalsIgnoreCase("status") || args.length == 3 && args[1].equalsIgnoreCase("lift"))
                    for (FactionsHook.FactionInfo x : manager.factions().factions()) out.add(x.name());
                else if (args.length == 4 && args[1].equalsIgnoreCase("lift")) {
                    FactionsHook.FactionInfo x = byName(args[2]);
                    if (x != null) for (BlockadeRecord r : manager.data().openBy(x.id())) out.add(r.targetPortName);
                }
            }
            default -> {}
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(c -> !c.toLowerCase(Locale.ROOT).startsWith(last) && args.length > 1);
        return out;
    }
}
