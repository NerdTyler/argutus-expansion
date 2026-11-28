package com.argutus.blockades.command;

import com.argutus.blockades.BlockadesManager;
import com.argutus.blockades.gui.BlockadesHub;
import com.argutus.blockades.hook.FactionsHook;
import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
            "list", "commit", "reinforce", "recall", "break", "buyoff", "offers", "run");

    private final BlockadesHub hub;
    private final BlockadesManager manager;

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

    private NpcsHook.PortInfo portByName(UUID owner, String name) {
        for (NpcsHook.PortInfo p : manager.npcs().portsOf(owner))
            if (p.name().equalsIgnoreCase(name) || p.id().equalsIgnoreCase(name)) return p;
        return null;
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
            default -> { err(sender, "Unknown subcommand - /blockade help."); }
        }
        return true;
    }

    private void help(CommandSender s) {
        info(s, "/blockade - open the hub GUI");
        info(s, "/blockade list - ours + theirs, exact for us, fogged for them (B11)");
        info(s, "/blockade commit <faction> <port> <ship...> - commit a fleet (B3)");
        info(s, "/blockade reinforce <port> <ship...> - add hulls to our blockade (B8.1)");
        info(s, "/blockade recall <port> - recall our fleet, free and dishonorless (B8.3)");
        info(s, "/blockade break <port> - dispatch BREAK BLOCKADE against a port of ours (B8.1)");
        info(s, "/blockade buyoff <faction> <amount> - OFFER an indemnity; acceptance is their free act (R68)");
        info(s, "/blockade offers [accept|decline <id>] - the buy-off inbox (B8.4)");
        info(s, "/blockade run <port> <cargoValue> <tier> - pilot a runner yourself, cargo only (R72)");
    }

    private void list(CommandSender s, FactionsHook.FactionInfo f) {
        if (f == null) { err(s, "You are not in a faction - a blockade is war state (B1)."); return; }
        List<BlockadeRecord> ours = manager.data().openBy(f.id());
        List<BlockadeRecord> theirs = manager.data().openAgainst(f.id());
        ok(s, "Our blockades: " + ours.size());
        for (BlockadeRecord r : ours)
            info(s, " - " + r.targetPortName + " vs " + manager.nameOf(r.targetFaction) + ": " + r.state
                    + ", hulls " + r.fundedShips() + "/" + r.ships.size()
                    + ", E " + String.format(Locale.US, "%.2f", manager.effectivenessOf(r))
                    + ", upkeep/day " + money(com.argutus.blockades.logic.BlockadeMath.upkeepFor(r.fundedTiers(), manager.upkeepPerShip())));
        ok(s, "Blockades against us: " + theirs.size());
        for (BlockadeRecord r : theirs) {
            NpcsHook.PortInfo port = manager.npcs().portById(r.targetPortId);
            double base = port == null ? 0 : port.capacity();
            info(s, " - " + r.targetPortName + " closed by " + manager.nameOf(r.blockader)
                    + ": our capacity " + money(manager.effectiveCapacity(r.targetPortId, base)) + " of " + money(base)
                    + ", enemy fleet " + com.argutus.blockades.logic.BlockadeMath.foggedFleetBand(r.fundedShips(), 0.4) + " hulls (fogged)");
        }
    }

    private void commit(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 4) { err(s, "Usage: /blockade commit <faction> <port> <ship...>"); return; }
        FactionsHook.FactionInfo target = byName(args[1]);
        if (target == null) { err(s, "No faction named " + args[1] + "."); return; }
        NpcsHook.PortInfo port = portByName(target.id(), args[2]);
        List<String> shipIds = new ArrayList<>();
        List<NpcsHook.ShipInfo> berthed = manager.npcs().berthedArmedShips(f.id());
        for (int i = 3; i < args.length; i++) {
            String want = args[i];
            String id = want;
            for (NpcsHook.ShipInfo sh : berthed) if (sh.name().equalsIgnoreCase(want)) id = sh.id();
            shipIds.add(id);
        }
        var res = manager.commit(p.getUniqueId(), f, target.id(), port == null ? args[2] : port.id(), shipIds, false);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void reinforce(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 3) { err(s, "Usage: /blockade reinforce <port> <ship...>"); return; }
        BlockadeRecord r = findOurs(f, args[1]);
        if (r == null) { err(s, "Your faction holds no blockade against that port."); return; }
        List<String> shipIds = new ArrayList<>();
        List<NpcsHook.ShipInfo> berthed = manager.npcs().berthedArmedShips(f.id());
        for (int i = 2; i < args.length; i++) {
            String id = args[i];
            for (NpcsHook.ShipInfo sh : berthed) if (sh.name().equalsIgnoreCase(args[i])) id = sh.id();
            shipIds.add(id);
        }
        var res = manager.reinforce(p.getUniqueId(), f, r.targetPortId, shipIds);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void recall(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 2) { err(s, "Usage: /blockade recall <port>"); return; }
        BlockadeRecord r = findOurs(f, args[1]);
        if (r == null) { err(s, "Your faction holds no blockade against that port."); return; }
        var res = manager.recall(p.getUniqueId(), f, r.targetPortId);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void breakCmd(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 2) { err(s, "Usage: /blockade break <port>"); return; }
        BlockadeRecord r = null;
        for (BlockadeRecord x : manager.data().openAgainst(f.id()))
            if (x.targetPortName.equalsIgnoreCase(args[1]) || x.targetPortId.equalsIgnoreCase(args[1])) r = x;
        if (r == null) { err(s, "No blockade closes that port of yours."); return; }
        int breakerShips = manager.npcs().berthedArmedShips(f.id()).size();
        var res = manager.breakBlockade(p.getUniqueId(), f, r.targetPortId, breakerShips,
                p.getUniqueId().equals(f.leader()), false);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void buyoff(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length < 3) { err(s, "Usage: /blockade buyoff <blockading faction> <amount>"); return; }
        FactionsHook.FactionInfo blockader = byName(args[1]);
        if (blockader == null) { err(s, "No faction named " + args[1] + "."); return; }
        double amount;
        try { amount = Double.parseDouble(args[2]); } catch (NumberFormatException e) { err(s, "Amount must be a number."); return; }
        BlockadeRecord r = null;
        for (BlockadeRecord x : manager.data().openAgainst(f.id())) if (x.blockader.equals(blockader.id())) r = x;
        if (r == null) { err(s, "That faction holds no blockade against your ports."); return; }
        var res = manager.offerBuyoff(f, blockader.id(), r.targetPortId, amount, false);
        if (res.ok()) ok(s, res.message()); else err(s, res.message());
    }

    private void offers(CommandSender s, Player p, FactionsHook.FactionInfo f, String[] args) {
        if (f == null) { err(s, "You are not in a faction."); return; }
        if (args.length >= 3 && (args[1].equalsIgnoreCase("accept") || args[1].equalsIgnoreCase("decline"))) {
            var res = args[1].equalsIgnoreCase("accept")
                    ? manager.acceptOffer(p.getUniqueId(), f, args[2])
                    : manager.declineOffer(p.getUniqueId(), f, args[2]);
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
        if (args.length < 4) { err(s, "Usage: /blockade run <port> <cargoValue> <tier> - cargo only (R72)."); return; }
        BlockadeRecord r = null;
        for (BlockadeRecord x : manager.data().blockades)
            if (x.open() && (x.targetPortName.equalsIgnoreCase(args[1]) || x.targetPortId.equalsIgnoreCase(args[1]))) r = x;
        if (r == null) { err(s, "No blockade closes a port by that name."); return; }
        double cargo;
        int tier;
        try { cargo = Double.parseDouble(args[2]); tier = Integer.parseInt(args[3]); }
        catch (NumberFormatException e) { err(s, "Cargo value and tier must be numbers."); return; }
        var res = manager.resolveRun(p.getUniqueId().toString(), p.getName(), true, p.getUniqueId(), r.targetPortId, tier, cargo);
        ok(s, res.message());
    }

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
        if (f == null) return out;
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
                }
            }
            case "reinforce", "recall" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openBy(f.id())) out.add(r.targetPortName);
                else if (sub.equals("reinforce")) for (NpcsHook.ShipInfo sh : manager.npcs().berthedArmedShips(f.id())) out.add(sh.name());
            }
            case "break" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openAgainst(f.id())) out.add(r.targetPortName);
            }
            case "buyoff" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().openAgainst(f.id())) out.add(manager.nameOf(r.blockader));
            }
            case "offers" -> {
                if (args.length == 2) { out.add("accept"); out.add("decline"); }
                else if (args.length == 3) for (BuyoffOffer o : manager.offersFor(f.id()))
                    if ("PENDING".equals(o.status)) out.add(o.id);
            }
            case "run" -> {
                if (args.length == 2) for (BlockadeRecord r : manager.data().blockades) if (r.open()) out.add(r.targetPortName);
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
        out.removeIf(c -> !c.toLowerCase(Locale.ROOT).startsWith(last) && args.length > 1 && !sub.equals("commit"));
        return out;
    }
}
