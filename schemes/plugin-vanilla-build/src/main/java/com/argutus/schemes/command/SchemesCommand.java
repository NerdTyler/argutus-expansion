package com.argutus.schemes.command;

import com.argutus.schemes.SchemesManager;
import com.argutus.schemes.gui.SchemesHub;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.logic.SchemeMath;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /schemes text command — INTERFACE LAW: full parity with the
 * SchemesHub GUI (SPEC §S13's text surface, adapted to this
 * plugin's own command root: the spec text names /f scheme … as
 * the Factions-tree surface; every subcommand, argument and act
 * below is §S13's, under /schemes scheme … and the shorter direct
 * forms). Every GUI action has its text twin and vice versa:
 * list, info, start (all four types + the R56 player-bribe path),
 * abort, execute (R59 confirm-at-ready), activate, hunt (named /
 * blind / off), suspicion, bribe (list/accept/refuse/report).
 * Admin/RCON in addition, never instead: /schemes admin schemes
 * (the god view — an operator tool, never a player surface),
 * admin scheme void, admin cycle, and the seam-bridge admin sets
 * (access / ci / notable / crownproject) that stand in for the
 * Phase 9 runtime reads until those seams are wired live.
 *
 * Replies are prefixed §5[Schemes] (results) / §c[Schemes] (errors).
 */
public final class SchemesCommand implements CommandExecutor, TabCompleter {

    private final SchemesHub hub;
    private final SchemesManager manager;

    public SchemesCommand(SchemesHub hub, SchemesManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§5[Schemes] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Schemes] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Schemes] " + msg); }

    private boolean requireAuthority(CommandSender s, Player p, FactionsHook.FactionInfo f) {
        if (f == null) { err(s, "You are not in a faction — a scheme is a faction act (§S1)."); return false; }
        if (!manager.hasSchemeAuthority(f, p.getUniqueId())) {
            err(s, "Schemes are visible to your faction's leader and scheme-authority officers only (§S2.4).");
            return false;
        }
        return true;
    }

    private FactionsHook.FactionInfo factionByName(String name) {
        for (var f : manager.factions().allFactions())
            if (f.name().equalsIgnoreCase(name)) return f;
        return null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) { info(sender, "Players use /schemes in game; console: /schemes admin schemes"); return true; }
        if (args.length == 0) { hub.openHub(p); return true; }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("scheme") && args.length > 1) { // §S13's literal /f scheme … shape, under this root
            String[] rest = new String[args.length - 1];
            System.arraycopy(args, 1, rest, 0, rest.length);
            return onCommand(sender, command, label, rest);
        }
        var f = factionOf(p);
        switch (sub) {
            case "help" -> help(p);
            case "list" -> { if (requireAuthority(sender, p, f)) list(p, f); }
            case "info" -> { if (requireAuthority(sender, p, f)) infoCmd(p, f, args); }
            case "start" -> { if (requireAuthority(sender, p, f)) start(p, f, args); }
            case "abort" -> { if (requireAuthority(sender, p, f)) abort(p, f, args); }
            case "execute" -> { if (requireAuthority(sender, p, f)) execute(p, f, args); }
            case "activate" -> { if (requireAuthority(sender, p, f)) activate(p, f, args); }
            case "hunt" -> { if (requireAuthority(sender, p, f)) hunt(p, f, args); }
            case "suspicion" -> { if (requireAuthority(sender, p, f)) suspicion(p, f); }
            case "bribe" -> bribe(p, args);
            default -> help(p);
        }
        return true;
    }

    // ------------------------------------------------------------ player subcommands

    private void list(Player p, FactionsHook.FactionInfo f) {
        List<SchemeRec> mine = manager.data().schemes.stream()
                .filter(r -> f.id().equals(r.schemerFaction) && (r.active() || "EXECUTED".equals(r.state) || "EXPOSED".equals(r.state)))
                .toList();
        if (mine.isEmpty()) { info(p, "No schemes on the books. Start one: /schemes start <type> <target faction> [object]"); return; }
        for (SchemeRec r : mine) {
            SchemeMath.Type t = SchemeMath.Type.valueOf(r.type);
            info(p, r.id + " · " + r.type + " vs " + r.targetName + (r.targetObjectName.isBlank() ? "" : " (" + r.targetObjectName + ")")
                    + " · " + r.state + " · stage " + (int) r.progress + "/" + (Double.isInfinite(manager.settings().thresholdFor(t)) ? "—" : String.valueOf((int) manager.settings().thresholdFor(t)))
                    + " · exposure " + SchemeMath.exposureBand(r.exposure, manager.settings().discoveryThresholdFor(t)));
        }
    }

    private void infoCmd(Player p, FactionsHook.FactionInfo f, String[] args) {
        if (args.length < 2) { info(p, "Usage: /schemes info <id>"); return; }
        SchemeRec r = manager.data().schemeById(args[1]);
        if (r == null || !f.id().equals(r.schemerFaction)) { err(p, "No such scheme of your faction."); return; }
        SchemeMath.Type t = SchemeMath.Type.valueOf(r.type);
        info(p, r.id + " · " + r.type + " vs " + r.targetName + (r.targetObjectName.isBlank() ? "" : " — " + r.targetObjectName));
        info(p, "State " + r.state + " · started day " + r.startedDay + " · stage " + r.progress + " · exposure band "
                + SchemeMath.exposureBand(r.exposure, manager.settings().discoveryThresholdFor(t)));
        info(p, "Asset " + r.assetKind + (r.assetBurned ? " (BURNED)" : "") + " · signed by " + r.authorizerName
                + " (" + r.executionMode + ", day " + r.signedDay + ")");
        info(p, "Upkeep " + (r.isHunt() ? SchemeMath.huntUpkeep(r.blind, manager.settings()) : manager.settings().upkeepFor(t)) + "/day · unpaid days " + r.unpaidDays);
        if (r.turned) info(p, "Officer TURNED — activate with /schemes activate " + r.id + " <defect|listen|sabotage>.");
        if (!r.claimQuality.isBlank()) info(p, "Forged claim quality " + r.claimQuality + " · claim " + r.mintedClaimId);
        if (!r.bribeState.isBlank()) info(p, "Bribe: " + r.bribeState + " · price " + r.bribePrice + " · ask " + r.bribeAsk);
        if (!r.endReason.isBlank()) info(p, "Ended: " + r.endReason + " (day " + r.endedDay + ")");
    }

    private void start(Player p, FactionsHook.FactionInfo f, String[] args) {
        // /schemes start <type> <target faction> [object] [asset] [mode] [price] [ask]
        if (args.length < 3) {
            info(p, "Usage: /schemes start <fabricate|sway|undermine|assassination> <target faction> [claim key | notable key] [agent|personal] [confirm|preauthorized] [bribe price] [defect|stand_down|listening_post]");
            return;
        }
        SchemeMath.Type type;
        try { type = SchemeMath.Type.valueOf(args[1].toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { err(p, "Unknown type. Types: fabricate, sway, undermine, assassination (hunt rides /schemes hunt)."); return; }
        if (type == SchemeMath.Type.HUNT) { err(p, "HUNT is a counter-scheme: /schemes hunt [faction]"); return; }
        var target = factionByName(args[2]);
        if (target == null) { err(p, "No faction named '" + args[2] + "'."); return; }
        SchemesManager.StartRequest req = new SchemesManager.StartRequest();
        req.type = type;
        req.schemer = f;
        req.target = target;
        req.authorizerKey = p.getUniqueId().toString();
        req.authorizerName = p.getName();
        if (args.length > 3) {
            req.targetObject = args[3];
            NotableRec n = manager.data().notableByKey(args[3]);
            req.targetObjectName = n != null ? n.name : args[3];
        }
        if (args.length > 4) req.assetKind = args[4].equalsIgnoreCase("personal") ? "PLAYER_PERSONAL" : "CITIZEN_AGENT";
        req.assetKey = "PLAYER_PERSONAL".equals(req.assetKind) ? p.getUniqueId().toString() : "";
        req.assetName = "PLAYER_PERSONAL".equals(req.assetKind) ? p.getName() : "planted agent (§25.11)";
        if (args.length > 5) req.executionMode = args[5].equalsIgnoreCase("preauthorized") ? "PRE_AUTHORIZED" : "CONFIRM_AT_READY";
        if (args.length > 6) { try { req.bribePrice = Double.parseDouble(args[6]); } catch (NumberFormatException ignored) {} }
        if (args.length > 7) req.bribeAsk = args[7].toUpperCase(Locale.ROOT);
        // targetIsPlayerFaction only gates NPC schemers (§S10); a player authorizer is never an NPC schemer.
        req.targetIsPlayerFaction = false;
        String[] idOut = new String[1];
        String errMsg = manager.startScheme(req, idOut);
        if (!errMsg.isBlank()) { err(p, errMsg); return; }
        ok(p, "Scheme " + idOut[0] + " signed and riding — " + type + " vs " + target.name()
                + ", upkeep " + manager.settings().upkeepFor(type) + "/day. It advances on the daily cycle; no chores (§S0).");
    }

    private void abort(Player p, FactionsHook.FactionInfo f, String[] args) {
        if (args.length < 2) { info(p, "Usage: /schemes abort <id>"); return; }
        SchemeRec r = manager.data().schemeById(args[1]);
        if (r == null || !f.id().equals(r.schemerFaction)) { err(p, "No such scheme of your faction."); return; }
        ok(p, manager.abortScheme(r, p.getName()));
    }

    private void execute(Player p, FactionsHook.FactionInfo f, String[] args) {
        if (args.length < 2) { info(p, "Usage: /schemes execute <id>"); return; }
        SchemeRec r = manager.data().schemeById(args[1]);
        if (r == null || !f.id().equals(r.schemerFaction)) { err(p, "No such scheme of your faction."); return; }
        if (!r.authorizerKey.equals(p.getUniqueId().toString()) && !manager.isLeader(f, p.getUniqueId())) {
            err(p, "The execution act belongs to the scheme's authorizer (or your faction leader).");
            return;
        }
        ok(p, manager.executeScheme(r, null));
    }

    private void activate(Player p, FactionsHook.FactionInfo f, String[] args) {
        if (args.length < 3) { info(p, "Usage: /schemes activate <id> <defect|listen|sabotage>"); return; }
        SchemeRec r = manager.data().schemeById(args[1]);
        if (r == null || !f.id().equals(r.schemerFaction)) { err(p, "No such scheme of your faction."); return; }
        ok(p, manager.executeScheme(r, args[2].toUpperCase(Locale.ROOT)));
    }

    private void hunt(Player p, FactionsHook.FactionInfo f, String[] args) {
        // /schemes hunt [faction] | hunt off [id]
        if (args.length > 1 && args[1].equalsIgnoreCase("off")) {
            if (args.length > 2) {
                SchemeRec r = manager.data().schemeById(args[2]);
                if (r == null || !r.isHunt() || !f.id().equals(r.schemerFaction)) { err(p, "No such hunt of your faction."); return; }
                ok(p, manager.abortScheme(r, p.getName()));
                return;
            }
            for (SchemeRec r : new ArrayList<>(manager.data().schemes))
                if (r.isHunt() && r.active() && f.id().equals(r.schemerFaction)) manager.abortScheme(r, p.getName());
            ok(p, "All hunts stood down.");
            return;
        }
        if (args.length == 1) {
            List<SchemeRec> hunts = manager.data().schemes.stream()
                    .filter(r -> r.isHunt() && r.active() && f.id().equals(r.schemerFaction)).toList();
            if (hunts.isEmpty()) { info(p, "No HUNT riding. Start one: /schemes hunt [faction] — or blind with no faction named."); return; }
            for (SchemeRec r : hunts)
                info(p, r.id + " · HUNT vs " + r.targetName + " · " + (r.blind ? "BLIND standing" : "suspicion-backed")
                        + " · upkeep " + SchemeMath.huntUpkeep(r.blind, manager.settings()) + "/day · day " + (long) r.progress + " riding");
            return;
        }
        if (args[1].equalsIgnoreCase("blind")) {
            String[] idOut = new String[1];
            String e = manager.startHunt(f, null, p.getUniqueId().toString(), p.getName(), false, idOut);
            if (!e.isBlank()) { err(p, e); return; }
            ok(p, "Blind HUNT " + idOut[0] + " riding — standing paranoia, dearer and weaker (R60). Hunters don't announce (§S3.4).");
            return;
        }
        var suspect = factionByName(args[1]);
        if (suspect == null) { err(p, "No faction named '" + args[1] + "'. For a blind unspecified hunt: /schemes hunt blind"); return; }
        String[] idOut = new String[1];
        String e = manager.startHunt(f, suspect, p.getUniqueId().toString(), p.getName(), false, idOut);
        if (!e.isBlank()) { err(p, e); return; }
        ok(p, "HUNT " + idOut[0] + " riding against " + suspect.name() + ". Hunters don't announce (§S3.4).");
    }

    private void suspicion(Player p, FactionsHook.FactionInfo f) {
        var list = manager.data().suspicionsOf(f.id());
        if (list.isEmpty()) { info(p, "Nothing has been discovered against you. That is not the same as nothing running (§S0)."); return; }
        for (var s : list)
            info(p, "Day " + s.day + " — a " + s.schemeType + " scheme was discovered against you ("
                    + (s.suspectFaction == null ? "no hand named" : "suspect on record") + ", via " + s.source + ").");
        if (manager.data().inoculated(f.id(), SchemesManager.today()))
            info(p, "Your officer corps is INOCULATED — sway exposure against your court is doubled (§S5).");
    }

    private void bribe(Player p, String[] args) {
        // /schemes bribe [list] | accept <id> | refuse <id> | report <id>
        String act = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        switch (act) {
            case "list" -> {
                var offers = manager.bribeOffersFor(p.getUniqueId());
                var held = manager.bribeRecordsHeldBy(p.getUniqueId());
                if (offers.isEmpty() && held.isEmpty()) { info(p, "No overt offers, no held records."); return; }
                for (SchemeRec r : offers)
                    info(p, "OFFER " + r.id + " from " + r.schemerName + ": " + r.bribePrice + " to " + r.bribeAsk
                            + " — /schemes bribe accept " + r.id + " · /schemes bribe refuse " + r.id);
                for (SchemeRec r : held)
                    info(p, "HELD RECORD " + r.id + ": " + r.schemerName + " offered " + r.bribePrice + " for " + r.bribeAsk
                            + " (" + r.bribeState + ") — /schemes bribe report " + r.id + " makes it attributed fact.");
            }
            case "accept", "refuse" -> {
                if (args.length < 3) { info(p, "Usage: /schemes bribe " + act + " <id>"); return; }
                SchemeRec r = manager.data().schemeById(args[2]);
                ok(p, manager.respondBribe(r, p, act.equals("accept")));
            }
            case "report" -> {
                if (args.length < 3) { info(p, "Usage: /schemes bribe report <id>"); return; }
                SchemeRec r = manager.data().schemeById(args[2]);
                ok(p, manager.reportBribe(r, p));
            }
            default -> info(p, "Usage: /schemes bribe [list|accept <id>|refuse <id>|report <id>]");
        }
    }

    private void help(Player p) {
        info(p, "§5Argutus Schemes (§S13 text surface) — every line below has a GUI twin in /schemes:");
        info(p, "/schemes list · /schemes info <id>");
        info(p, "/schemes start <fabricate|sway|undermine|assassination> <target faction> [object] [agent|personal] [confirm|preauthorized] [price] [ask]");
        info(p, "/schemes abort <id> · /schemes execute <id> · /schemes activate <id> <defect|listen|sabotage>");
        info(p, "/schemes hunt [faction|blind] · /schemes hunt off [id] · /schemes suspicion");
        info(p, "/schemes bribe [list|accept <id>|refuse <id>|report <id>] — the R56 overt-offer surface");
        info(p, "Admin/RCON: /schemes admin schemes · /schemes admin scheme void <id> · /schemes admin cycle");
    }

    // ------------------------------------------------------------ admin / RCON (§S13)

    private boolean admin(CommandSender sender, String[] args) {
        if (sender instanceof Player && !sender.hasPermission("argutusschemes.admin")) {
            err(sender, "Admin surface is argutusschemes.admin / console only.");
            return true;
        }
        if (args.length < 2) { info(sender, "Usage: /schemes admin schemes|scheme void <id>|cycle|status|access|ci|notable|crownproject"); return true; }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "schemes" -> {
                // The god view (§S13): all active schemes, schemers, targets, states — operator tool only.
                boolean any = false;
                for (SchemeRec r : manager.data().schemes) {
                    if (!r.active() && !"EXECUTED".equals(r.state)) continue;
                    any = true;
                    info(sender, r.id + " · " + r.type + " · " + r.schemerName + " -> " + r.targetName
                            + " · " + r.state + " · progress " + r.progress + " · exposure " + r.exposure
                            + " · authorizer " + r.authorizerName + " (" + r.executionMode + ")"
                            + (r.flavorOnly ? " · FLAVOR" : ""));
                }
                if (!any) info(sender, "No active schemes server-wide.");
            }
            case "scheme" -> {
                if (args.length >= 4 && args[2].equalsIgnoreCase("void")) {
                    SchemeRec r = manager.data().schemeById(args[3]);
                    ok(sender, manager.voidScheme(r));
                } else info(sender, "Usage: /schemes admin scheme void <id>");
            }
            case "cycle" -> ok(sender, manager.dailyCycle());
            case "status" -> info(sender, "ArgutusSchemes: " + manager.statusLine());
            case "access" -> {
                // Seam bridge: /schemes admin access <schemer faction uuid> <target faction uuid> <RESIDENT|WORKER|OFFICER|NONE>
                if (args.length >= 5) {
                    manager.data().accessGrants.put(args[2] + "->" + args[3], args[4].toUpperCase(Locale.ROOT));
                    manager.save();
                    ok(sender, "Access grant recorded (seam bridge for the §25.11 runtime read).");
                } else info(sender, "Usage: /schemes admin access <schemer uuid> <target uuid> <level>");
            }
            case "ci" -> {
                if (args.length >= 4) {
                    try {
                        manager.data().ciPosture.put(args[2], Double.parseDouble(args[3]));
                        manager.save();
                        ok(sender, "CI posture recorded (seam bridge).");
                    } catch (NumberFormatException e) { err(sender, "Posture must be 0..1."); }
                } else info(sender, "Usage: /schemes admin ci <faction uuid> <0..1>");
            }
            case "notable" -> {
                // Seam bridge for the §25.9 politics cast:
                // /schemes admin notable <key> <name> <faction uuid> <role> [player uuid] [kin] [ambassador] [hostage]
                if (args.length >= 6) {
                    NotableRec n = new NotableRec();
                    n.key = args[2];
                    n.name = args[3];
                    try { n.faction = UUID.fromString(args[4]); } catch (IllegalArgumentException e) { err(sender, "Bad faction uuid."); return true; }
                    n.roleClass = args[5].toUpperCase(Locale.ROOT);
                    if (args.length > 6 && !args[6].equals("-")) n.playerUuid = args[6];
                    if (args.length > 7) n.kinToAuthorizerLine = Boolean.parseBoolean(args[7]);
                    if (args.length > 8) n.accreditedAmbassador = Boolean.parseBoolean(args[8]);
                    if (args.length > 9) n.privilegedHostage = Boolean.parseBoolean(args[9]);
                    manager.data().notables.removeIf(x -> x.key.equals(n.key));
                    manager.data().notables.add(n);
                    manager.save();
                    ok(sender, "Notable registered: " + n.key + " (" + n.name + ", " + n.roleClass + (n.isPlayer() ? ", PLAYER" : "") + ").");
                } else info(sender, "Usage: /schemes admin notable <key> <name> <faction uuid> <LEADER|HEIR|OFFICER|NOTABLE|CIVILIAN> [player uuid|-] [kin] [ambassador] [hostage]");
            }
            case "crownproject" -> {
                // Seam bridge for the R58 XOR when Crown's fabrication store cannot be read.
                if (args.length >= 4) {
                    manager.data().crownProjects.put(args[2], args[3]);
                    manager.save();
                    ok(sender, "Crown §C2 project claim recorded for the R58 XOR (seam bridge).");
                } else info(sender, "Usage: /schemes admin crownproject <faction uuid> <claim key>");
            }
            default -> info(sender, "Usage: /schemes admin schemes|scheme void <id>|cycle|status|access|ci|notable|crownproject");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p)) {
            if (args.length == 1) out.add("admin");
            return out;
        }
        var f = factionOf(p);
        if (args.length == 1) {
            for (String s : List.of("help", "list", "info", "start", "abort", "execute", "activate", "hunt", "suspicion", "bribe", "admin"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("scheme")) { // /schemes scheme <sub> … mirrors one level down
            String[] rest = new String[args.length - 1];
            System.arraycopy(args, 1, rest, 0, rest.length);
            return onTabComplete(sender, command, alias, rest);
        }
        switch (sub) {
            case "start" -> {
                if (args.length == 2) for (String s : List.of("fabricate", "sway", "undermine", "assassination"))
                    if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                else if (args.length == 3) for (var tf : manager.factions().allFactions())
                    if (tf.name().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(tf.name());
                else if (args.length == 4) {
                    String type = args[1].toLowerCase(Locale.ROOT);
                    if (type.equals("sway") || type.equals("assassination"))
                        for (NotableRec n : manager.data().notables) if (n.key.startsWith(args[3])) out.add(n.key);
                } else if (args.length == 5) for (String s1 : List.of("agent", "personal"))
                    if (s1.startsWith(args[4].toLowerCase(Locale.ROOT))) out.add(s1);
                else if (args.length == 6) for (String s2 : List.of("confirm", "preauthorized"))
                    if (s2.startsWith(args[5].toLowerCase(Locale.ROOT))) out.add(s2);
                else if (args.length == 8) for (String s3 : List.of("defect", "stand_down", "listening_post"))
                    if (s3.startsWith(args[7].toLowerCase(Locale.ROOT))) out.add(s3);
            }
            case "info", "abort", "execute", "activate" -> {
                if (args.length == 2 && f != null)
                    for (SchemeRec r : manager.data().schemes)
                        if (f.id().equals(r.schemerFaction) && r.id.startsWith(args[1])) out.add(r.id);
                if (args.length == 3 && sub.equals("activate"))
                    for (String s : List.of("defect", "listen", "sabotage"))
                        if (s.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(s);
            }
            case "hunt" -> {
                if (args.length == 2) {
                    if ("off".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add("off");
                    if ("blind".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add("blind");
                    for (var tf : manager.factions().allFactions())
                        if (tf.name().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(tf.name());
                }
                if (args.length == 3 && args[1].equalsIgnoreCase("off") && f != null)
                    for (SchemeRec r : manager.data().schemes)
                        if (r.isHunt() && f.id().equals(r.schemerFaction) && r.id.startsWith(args[2])) out.add(r.id);
            }
            case "bribe" -> {
                if (args.length == 2) for (String s : List.of("list", "accept", "refuse", "report"))
                    if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                if (args.length == 3)
                    for (SchemeRec r : manager.data().schemes)
                        if (p.getUniqueId().toString().equals(r.bribeTargetPlayer) && r.id.startsWith(args[2])) out.add(r.id);
            }
            case "admin" -> {
                if (args.length == 2) for (String s : List.of("schemes", "scheme", "cycle", "status", "access", "ci", "notable", "crownproject"))
                    if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                if (args.length == 3 && args[1].equalsIgnoreCase("scheme")) out.add("void");
                if (args.length == 4 && args[1].equalsIgnoreCase("scheme"))
                    for (SchemeRec r : manager.data().schemes) if (r.id.startsWith(args[3])) out.add(r.id);
            }
            default -> {}
        }
        return out;
    }
}
