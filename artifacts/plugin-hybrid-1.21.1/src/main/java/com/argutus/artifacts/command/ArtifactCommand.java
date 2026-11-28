package com.argutus.artifacts.command;

import com.argutus.artifacts.ArtifactsManager;
import com.argutus.artifacts.gui.ArtifactHub;
import com.argutus.artifacts.hook.FactionsHook;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.CommissionRec;
import com.argutus.artifacts.model.DisplayPointRec;
import com.argutus.artifacts.model.RansomOfferRec;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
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
 * /artifact text command — INTERFACE LAW: full parity with the
 * ArtifactHub GUI (SPEC A11.1). Every page has a readout here and
 * every button an equivalent subcommand with the same manager
 * call behind it: registry / info / provenance, commissions,
 * gifts with two-sided confirmation, ransom through escrow,
 * display anchor/un-anchor, inheritance claims, and the rite of
 * preservation. Admin subcommands (argutusartifacts.admin /
 * console) cover grant, audit, setstate, settle-inheritance and
 * status, in addition — never instead.
 *
 * Replies are prefixed §6[Artifacts] (results) / §c[Artifacts]
 * (errors), the Artifacts house voice.
 */
public final class ArtifactCommand implements CommandExecutor, TabCompleter {

    private final ArtifactHub hub;
    private final ArtifactsManager manager;

    public ArtifactCommand(ArtifactHub hub, ArtifactsManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§6[Artifacts] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Artifacts] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Artifacts] " + msg); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private static String joinFrom(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length)).trim();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) { info(sender, "Players use /artifact in game; console: /artifact admin status"); return true; }
        if (args.length == 0) { hub.openHub(p); return true; }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(p);
            case "list" -> list(p, args);
            case "info" -> {
                ArtifactRec r = resolve(sender, args, 1);
                if (r != null) printInfo(p, r);
            }
            case "provenance" -> {
                ArtifactRec r = resolve(sender, args, 1);
                if (r != null) {
                    printInfo(p, r);
                    for (int i = r.provenance.size() - 1; i >= 0; i--) {
                        var e = r.provenance.get(i);
                        info(p, "  day " + e.day + " · " + e.kind + (e.actor.isBlank() ? "" : " · " + e.actor)
                                + (e.detail.isBlank() ? "" : " — " + e.detail));
                    }
                }
            }
            case "commission" -> commission(p, args);
            case "gift" -> gift(p, args);
            case "giftaccept" -> {
                ArtifactRec r = resolve(sender, args, 1);
                if (r != null) ok(p, manager.acceptGift(p, r));
            }
            case "ransom" -> ransom(p, args);
            case "display" -> display(p, args);
            case "undisplay" -> {
                if (args.length < 2) { info(p, "Usage: /artifact undisplay <point label>"); return true; }
                DisplayPointRec point = findPoint(p, joinFrom(args, 1));
                if (point == null) { err(p, "No such display point."); return true; }
                ok(p, manager.undisplayArtifact(p, point));
            }
            case "displaypoint" -> displaypoint(p, args);
            case "claim-inheritance" -> ok(p, manager.claimInheritance(p));
            case "rite" -> {
                if (args.length < 3) { info(p, "Usage: /artifact rite <artifact> <cathedral name>"); return true; }
                ArtifactRec r = manager.data().resolve(args[1]);
                if (r == null) { err(p, "No artifact named " + args[1] + "."); return true; }
                ok(p, manager.startRite(p, r, joinFrom(args, 2)));
            }
            default -> { err(p, "Unknown subcommand — /artifact help"); }
        }
        return true;
    }

    private ArtifactRec resolve(CommandSender s, String[] args, int idx) {
        if (args.length <= idx) { info(s, "Name an artifact (tab-completion knows them all)."); return null; }
        ArtifactRec r = manager.data().resolve(joinFrom(args, idx));
        if (r == null) err(s, "No artifact by that name or id.");
        return r;
    }

    private void printInfo(Player p, ArtifactRec r) {
        ok(p, r.name + " — " + r.clazz + " · fame " + manager.fameBand(r) + " (" + (long) manager.fameScore(r) + ")"
                + " · prestige weight " + manager.prestigeWeight(r));
        info(p, "State: " + r.state + " — " + r.custodianLabel);
        info(p, "Minted by " + r.mintedBy + " for " + r.mintedFor + " (" + r.mintPath + ", day " + r.mintDay + ")"
                + " · bound: " + r.boundKind + (r.boundId.isBlank() ? "" : " " + manager.labelOf(r.boundId)));
        if (r.sanctified) info(p, "Preserved by the rite of preservation — indestructible, still stealable.");
        if (r.trophy) info(p, "Displayed as a TROPHY by its captor — its own class is unchanged, which is the humiliation.");
        if (!r.rightfulCustody && !"DESTROYED".equals(r.state)) info(p, "Held UNRIGHTFULLY — stolen or captured. Ransom, war or a thief are its roads home.");
        info(p, "Ledger: " + r.provenance.size() + " entries · holders so far: " + r.holders.size()
                + " · ransom anchor " + (long) manager.ransomPrice(r, "LAWFUL_CAPTOR"));
    }

    private void help(Player p) {
        info(p, "/artifact — the hub (Registry · Mine · Provenance · Commission · Transfer · Display · Rite)");
        info(p, "/artifact list [mine|faction|faith|all] · /artifact info <name> · /artifact provenance <name>");
        info(p, "/artifact commission post <material> <class> <name...> · list · take <id> · cancel <id>");
        info(p, "/artifact gift <artifact> <player|faction> · /artifact giftaccept <artifact>");
        info(p, "/artifact ransom offer <artifact> [relation] [price] · list · accept <id> · decline <id>");
        info(p, "/artifact display <artifact> <point> · /artifact undisplay <point> · /artifact displaypoint add <label> | list");
        info(p, "/artifact claim-inheritance · /artifact rite <artifact> <cathedral>");
    }

    private void list(Player p, String[] args) {
        String scope = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "all";
        var f = factionOf(p);
        List<ArtifactRec> out = new ArrayList<>();
        for (ArtifactRec r : manager.data().artifacts) {
            boolean take = switch (scope) {
                case "mine" -> r.custodianId.equals(p.getUniqueId().toString());
                case "faction" -> f != null && (r.boundId.equals(f.id().toString()) || r.custodianId.equals(f.id().toString()));
                case "faith" -> "RELIC".equals(r.clazz);
                default -> true;
            };
            if (take) out.add(r);
        }
        if (out.isEmpty()) { info(p, "Nothing in that scope."); return; }
        for (ArtifactRec r : out)
            info(p, r.name + " · " + r.clazz + " · fame " + manager.fameBand(r) + " · " + r.state
                    + (r.custodianLabel.isBlank() ? "" : " — " + r.custodianLabel));
    }

    private void commission(Player p, String[] args) {
        if (args.length < 2) {
            for (CommissionRec c : manager.data().commissions)
                info(p, c.id + " · " + c.nameWanted + " · " + c.classWanted + " · " + c.status
                        + " · escrow " + (long) c.cost + " · poster " + c.posterName
                        + (c.smithName.isBlank() ? "" : " · smith " + c.smithName));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "post" -> {
                if (args.length < 5) { info(p, "Usage: /artifact commission post <material> <MASTERWORK|REGALIA|PRIZE> <name...>"); return; }
                String cls = args[3].toUpperCase(Locale.ROOT);
                var f = factionOf(p);
                boolean forFaction = f != null && ("REGALIA".equals(cls));
                ok(p, manager.postCommission(p, f, joinFrom(args, 4), args[2], cls, forFaction));
            }
            case "take" -> {
                if (args.length < 3) { info(p, "Usage: /artifact commission take <id>"); return; }
                CommissionRec c = manager.data().commissionById(args[2]);
                if (c == null) { err(p, "No such commission."); return; }
                ok(p, manager.takeCommission(p.getUniqueId().toString(), p.getName(), 1, c));
            }
            case "cancel" -> {
                if (args.length < 3) { info(p, "Usage: /artifact commission cancel <id>"); return; }
                CommissionRec c = manager.data().commissionById(args[2]);
                if (c == null) { err(p, "No such commission."); return; }
                ok(p, manager.cancelCommission(p, c));
            }
            case "list" -> commission(p, new String[]{"commission"});
            default -> info(p, "Usage: /artifact commission [post|list|take|cancel] ...");
        }
    }

    private void gift(Player p, String[] args) {
        if (args.length < 3) { info(p, "Usage: /artifact gift <artifact> <player name|faction>"); return; }
        ArtifactRec r = manager.data().resolve(args[1]);
        if (r == null) { err(p, "No artifact named " + args[1] + "."); return; }
        String to = joinFrom(args, 2);
        if (to.equalsIgnoreCase("faction")) {
            var f = factionOf(p);
            if (f == null) { err(p, "You are not in a faction."); return; }
            ok(p, manager.giftArtifact(p, r, f.id().toString(), f.name(), false));
            return;
        }
        Player target = Bukkit.getPlayerExact(to);
        if (target == null) { err(p, "No online player named " + to + "."); return; }
        ok(p, manager.giftArtifact(p, r, target.getUniqueId().toString(), target.getName(), true));
    }

    private void ransom(Player p, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var offers = manager.data().openRansomsFor(p.getUniqueId().toString());
            if (offers.isEmpty()) { info(p, "No open ransom offers touch you."); return; }
            for (RansomOfferRec o : offers) {
                ArtifactRec r = manager.data().byId(o.artifactId);
                info(p, o.id + " · " + (r == null ? "?" : r.name) + " · " + (long) o.price + " · " + o.relation
                        + " · payer " + o.payerName + " → " + o.payeeName);
            }
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "offer" -> {
                if (args.length < 3) { info(p, "Usage: /artifact ransom offer <artifact> [WAR_CAPTIVE|LAWFUL_CAPTOR|THIEF_FENCE] [price]"); return; }
                ArtifactRec r = manager.data().resolve(args[2]);
                if (r == null) { err(p, "No artifact named " + args[2] + "."); return; }
                String relation = args.length > 3 ? args[3].toUpperCase(Locale.ROOT) : null;
                Double price = null;
                if (args.length > 4) { try { price = Double.parseDouble(args[4]); } catch (NumberFormatException ignored) {} }
                boolean holderOpens = r.custodianId.equals(p.getUniqueId().toString());
                ok(p, manager.openRansom(p, r, relation, price, holderOpens));
            }
            case "accept" -> {
                if (args.length < 3) { info(p, "Usage: /artifact ransom accept <offer id>"); return; }
                RansomOfferRec o = manager.data().ransomById(args[2]);
                if (o == null) { err(p, "No such offer."); return; }
                ok(p, manager.acceptRansom(p, o));
            }
            case "decline" -> {
                if (args.length < 3) { info(p, "Usage: /artifact ransom decline <offer id>"); return; }
                RansomOfferRec o = manager.data().ransomById(args[2]);
                if (o == null) { err(p, "No such offer."); return; }
                ok(p, manager.declineRansom(p, o));
            }
            default -> info(p, "Usage: /artifact ransom [offer|list|accept|decline] ...");
        }
    }

    private void display(Player p, String[] args) {
        if (args.length < 3) { info(p, "Usage: /artifact display <artifact> <point label>"); return; }
        ArtifactRec r = manager.data().resolve(args[1]);
        if (r == null) { err(p, "No artifact named " + args[1] + "."); return; }
        DisplayPointRec point = findPoint(p, joinFrom(args, 2));
        if (point == null) { err(p, "No such display point."); return; }
        ok(p, manager.displayArtifact(p, r, point));
    }

    private DisplayPointRec findPoint(Player p, String label) {
        var f = factionOf(p);
        DisplayPointRec point = manager.data().pointByLabel(f != null ? f.id().toString() : p.getUniqueId().toString(), label);
        if (point == null) point = manager.data().pointByLabel(null, label);
        return point;
    }

    private void displaypoint(Player p, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var f = factionOf(p);
            for (DisplayPointRec point : manager.data().displayPoints) {
                boolean mine = point.ownerKey.equals(p.getUniqueId().toString())
                        || (f != null && point.ownerKey.equals(f.id().toString()));
                if (!mine) continue;
                ArtifactRec r = point.artifactId.isBlank() ? null : manager.data().byId(point.artifactId);
                info(p, point.label + " · " + point.locationKey() + " · " + (r == null ? "empty" : "holds " + r.name));
            }
            return;
        }
        if (args[1].equalsIgnoreCase("add")) {
            if (args.length < 3) { info(p, "Usage: /artifact displaypoint add <label> — while looking at a container block"); return; }
            Block b = p.getTargetBlockExact(6);
            if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) {
                err(p, "You must be looking at a container block (chest/barrel) within 6 blocks.");
                return;
            }
            var f = factionOf(p);
            DisplayPointRec point = manager.addPoint(joinFrom(args, 2),
                    f != null ? f.id().toString() : p.getUniqueId().toString(),
                    f != null ? f.name() : p.getName(), "", b);
            ok(p, "Display point '" + point.label + "' registered at " + point.locationKey() + ".");
            return;
        }
        info(p, "Usage: /artifact displaypoint [add <label>|list]");
    }

    // ------------------------------------------------------------ admin (A11.4)

    private boolean admin(CommandSender sender, String[] args) {
        if (sender instanceof Player p && !p.hasPermission("argutusartifacts.admin")) {
            err(sender, "Admin commands need argutusartifacts.admin.");
            return true;
        }
        if (args.length < 2) { info(sender, "Usage: /artifact admin [grant|audit|setstate|settle-inheritance|status]"); return true; }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "grant" -> {
                // /artifact admin grant <class> <material> <player> <name...>
                if (args.length < 6) { info(sender, "Usage: /artifact admin grant <REGALIA|RELIC|MASTERWORK|PRIZE> <material> <player> <name...>"); return true; }
                Player target = Bukkit.getPlayerExact(args[4]);
                if (target == null) { err(sender, "No online player named " + args[4] + "."); return true; }
                ArtifactRec r = manager.adminGrant(args[2].toUpperCase(Locale.ROOT), joinFrom(args, 5),
                        args[3], target.getUniqueId(), sender.getName());
                ok(sender, "Granted " + r.name + " (" + r.id + ") to " + target.getName() + " — ledgered ADMIN-GRANTED; provenance never lies about an OOC mint.");
            }
            case "audit" -> ok(sender, manager.audit());
            case "setstate" -> {
                if (args.length < 4) { info(sender, "Usage: /artifact admin setstate <artifact id> <HELD|VAULTED|DISPLAYED|IN_TRANSIT|ESCROW|LOST|DESTROYED>"); return true; }
                ArtifactRec r = manager.data().byId(args[2]);
                if (r == null) { err(sender, "No artifact with that id."); return true; }
                String before = r.state;
                r.state = args[3].toUpperCase(Locale.ROOT);
                r.addEntry("ADMIN-GRANTED", ArtifactsManager.today(), sender.getName(),
                        "state corrected " + before + " -> " + r.state + " by admin (story correction)");
                manager.save();
                ok(sender, r.name + " state: " + before + " -> " + r.state + " (ledgered).");
            }
            case "settle-inheritance" -> {
                if (args.length < 3) { info(sender, "Usage: /artifact admin settle-inheritance <holder key> [faction uuid]"); return true; }
                var lines = manager.settleInheritance(args[2], null, null, args.length > 3 ? args[3] : "");
                if (lines.isEmpty()) info(sender, "Nothing in that holder's custody.");
                else lines.forEach(l -> ok(sender, l));
            }
            case "status" -> {
                long byClass = manager.data().artifacts.size();
                ok(sender, "ArgutusArtifacts: " + byClass + " artifacts, " + manager.data().commissions.size()
                        + " commissions, " + manager.data().displayPoints.size() + " display points. "
                        + manager.audit());
            }
            default -> info(sender, "Usage: /artifact admin [grant|audit|setstate|settle-inheritance|status]");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    private static final List<String> SUBS = List.of("help", "list", "info", "provenance", "commission",
            "gift", "giftaccept", "ransom", "display", "undisplay", "displaypoint", "claim-inheritance", "rite", "admin");

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBS) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) return adminTab(args);
        switch (sub) {
            case "list" -> { for (String s : List.of("mine", "faction", "faith", "all")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s); }
            case "info", "provenance", "giftaccept" -> addArtifactNames(out, args[args.length - 1]);
            case "gift" -> {
                if (args.length == 2) addArtifactNames(out, args[1]);
                else if (args.length == 3) {
                    for (Player pl : Bukkit.getOnlinePlayers()) if (pl.getName().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(pl.getName());
                    out.add("faction");
                }
            }
            case "commission" -> {
                if (args.length == 2) for (String s : List.of("post", "list", "take", "cancel")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                else if (args.length == 3 && (args[1].equals("take") || args[1].equals("cancel")))
                    for (CommissionRec c : manager.data().commissions) if (c.id.startsWith(args[2])) out.add(c.id);
                else if (args.length == 4 && args[1].equals("post"))
                    for (String cls : List.of("MASTERWORK", "REGALIA", "PRIZE")) if (cls.startsWith(args[3].toUpperCase(Locale.ROOT))) out.add(cls);
            }
            case "ransom" -> {
                if (args.length == 2) for (String s : List.of("offer", "list", "accept", "decline")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                else if (args.length == 3 && args[1].equals("offer")) addArtifactNames(out, args[2]);
                else if (args.length == 3) for (RansomOfferRec o : manager.data().ransoms) if ("OPEN".equals(o.status) && o.id.startsWith(args[2])) out.add(o.id);
                else if (args.length == 4 && args[1].equals("offer"))
                    for (String rel : List.of("WAR_CAPTIVE", "LAWFUL_CAPTOR", "THIEF_FENCE")) if (rel.startsWith(args[3].toUpperCase(Locale.ROOT))) out.add(rel);
            }
            case "display" -> {
                if (args.length == 2) addArtifactNames(out, args[1]);
                else if (args.length == 3) addPointLabels(out, sender, args[2]);
            }
            case "undisplay" -> { if (args.length == 2) addPointLabels(out, sender, args[1]); }
            case "displaypoint" -> { if (args.length == 2) for (String dp : List.of("add", "list")) if (dp.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(dp); }
            case "rite" -> { if (args.length == 2) addArtifactNames(out, args[1]); }
            default -> {}
        }
        return out;
    }

    private List<String> adminTab(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            for (String s : List.of("grant", "audit", "setstate", "settle-inheritance", "status"))
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 3 && args[1].equals("grant")) {
            for (String s : List.of("REGALIA", "RELIC", "MASTERWORK", "PRIZE")) if (s.startsWith(args[2].toUpperCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 3 && args[1].equals("setstate")) {
            for (ArtifactRec r : manager.data().artifacts) if (r.id.startsWith(args[2])) out.add(r.id);
        } else if (args.length == 4 && args[1].equals("setstate")) {
            for (String s : List.of("HELD", "VAULTED", "DISPLAYED", "IN_TRANSIT", "ESCROW", "LOST", "DESTROYED"))
                if (s.startsWith(args[3].toUpperCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }

    private void addArtifactNames(List<String> out, String prefix) {
        String q = prefix.toLowerCase(Locale.ROOT);
        for (ArtifactRec r : manager.data().artifacts)
            if (r.name.toLowerCase(Locale.ROOT).startsWith(q)) out.add(r.name.replace(' ', '_'));
    }

    private void addPointLabels(List<String> out, CommandSender sender, String prefix) {
        String q = prefix.toLowerCase(Locale.ROOT);
        for (DisplayPointRec pt : manager.data().displayPoints)
            if (pt.label.toLowerCase(Locale.ROOT).startsWith(q)) out.add(pt.label.replace(' ', '_'));
    }
}
