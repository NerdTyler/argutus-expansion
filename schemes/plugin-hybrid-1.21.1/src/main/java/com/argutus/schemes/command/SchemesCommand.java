package com.argutus.schemes.command;

import com.argutus.schemes.SchemesManager;
import com.argutus.schemes.gui.SchemesHub;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.logic.ChatPrompt;
import com.argutus.schemes.logic.NameMatch;
import com.argutus.schemes.logic.SchemeMath;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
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

    private List<String> allFactionNames() {
        List<String> out = new ArrayList<>();
        for (var tf : manager.factions().allFactions()) out.add(tf.name());
        return out;
    }

    /**
     * The completion pool for start/hunt targets (parity law, pre-deploy
     * PD-2): the GUI pickers exclude the schemer's own faction and both
     * acts refuse it (validateInitiation's foreign-only rule; "A faction
     * does not hunt itself"), so completion never offers it either.
     * Parsing still resolves every name — the refusal stays the shared
     * rule's, with its reason; only the suggestion pool is scoped.
     */
    private List<String> targetNames(FactionsHook.FactionInfo own) {
        List<String> out = new ArrayList<>();
        for (var tf : manager.factions().allFactions())
            if (own == null || !tf.id().equals(own.id())) out.add(tf.name());
        return out;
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
        // The one list query (parity law): SchemesData.listedOf — the hub count and the GUI list read it too.
        List<SchemeRec> mine = manager.data().listedOf(f.id());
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

    /**
     * Target intelligence (parity law): the same readings the GUI pickers show —
     * per foreign faction, its government and your §25.11 access (start), or
     * whether a named hunt would ride suspicion-backed or blind (hunt).
     */
    private void targetIntel(Player p, FactionsHook.FactionInfo f, boolean huntMode) {
        boolean any = false;
        for (var tf : manager.factions().allFactions()) {
            if (tf.id().equals(f.id())) continue;
            any = true;
            if (huntMode) {
                boolean backed = manager.data().hasSuspicion(f.id(), tf.id());
                info(p, "Target " + tf.name() + " — a named hunt rides " + (backed ? "SUSPICION-BACKED (full pressure)" : "blind (no suspicion record, R60)"));
            } else {
                info(p, "Target " + tf.name() + " · government " + tf.governmentId() + " · your access: " + manager.accessOf(f.id(), tf.id()));
            }
        }
        if (!any) info(p, "No foreign factions exist to scheme against.");
    }

    private void start(Player p, FactionsHook.FactionInfo f, String[] args) {
        // /schemes start <type> <target faction> [object] [asset] [mode] [price] [ask]
        // The target name may span several tokens (PD-3): the longest run of
        // tokens from args[2] that exactly names a faction is the target, and
        // the tokens after it keep their positional meaning in the order above.
        if (args.length < 3) {
            info(p, "Usage: /schemes start <fabricate|sway|undermine|assassination> <target faction> [object: claim key (fabricate) | notable key — required for sway/assassination; undermine takes no object] [agent|personal] [confirm|preauthorized — preauthorized is assassination only] [bribe price] [defect|stand_down|listening_post]");
            targetIntel(p, f, false);
            return;
        }
        SchemeMath.Type type;
        try { type = SchemeMath.Type.valueOf(args[1].toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { err(p, "Unknown type. Types: fabricate, sway, undermine, assassination (hunt rides /schemes hunt)."); return; }
        if (type == SchemeMath.Type.HUNT) { err(p, "HUNT is a counter-scheme: /schemes hunt [faction]"); return; }
        int i = NameMatch.nameEnd(allFactionNames(), args, 2, args.length);
        var target = i < 0 ? null : factionByName(String.join(" ", Arrays.copyOfRange(args, 2, i)));
        if (target == null) { err(p, "No faction named '" + args[2] + "'."); targetIntel(p, f, false); return; }
        SchemesManager.StartRequest req = new SchemesManager.StartRequest();
        req.type = type;
        req.schemer = f;
        req.target = target;
        req.authorizerKey = p.getUniqueId().toString();
        req.authorizerName = p.getName();
        // The object position exists only for kinds that HAVE an object (parity law,
        // full-audit V3): the GUI wizard skips the object step for UNDERMINE entirely,
        // so the text grammar consumes no token for it either — the token after an
        // Undermine target is the ASSET, exactly the wizard's next step. (Fabricate's
        // object is its claim key; Sway/Assassination's is the notable key, required
        // and judged by the shared eligibility rule in the manager.)
        if (SchemeMath.takesObject(type) && i < args.length) {
            req.targetObject = args[i];
            NotableRec n = manager.data().notableByKey(args[i]);
            req.targetObjectName = n != null ? n.name : args[i];
            i++;
        }
        if (i < args.length) { req.assetKind = args[i].equalsIgnoreCase("personal") ? "PLAYER_PERSONAL" : "CITIZEN_AGENT"; i++; }
        req.assetKey = "PLAYER_PERSONAL".equals(req.assetKind) ? p.getUniqueId().toString() : "";
        req.assetName = "PLAYER_PERSONAL".equals(req.assetKind) ? p.getName() : "planted agent (§25.11)";
        if (i < args.length) { req.executionMode = args[i].equalsIgnoreCase("preauthorized") ? "PRE_AUTHORIZED" : "CONFIRM_AT_READY"; i++; }
        if (i < args.length) {
            // Bribe price (audit fix, 1.0.8): the GUI prompt re-asks on a
            // non-number; this leg refuses the line. A mistyped price used
            // to be swallowed by an empty catch and the offer signed at 0,
            // unflagged — and a parsed-but-insane price (negative, NaN,
            // Infinity) is judged by the shared rule, the same one the
            // manager applies at signing.
            double price;
            try { price = Double.parseDouble(args[i]); }
            catch (NumberFormatException e) {
                err(p, "'" + args[i] + "' is not a price — nothing was started. The bribe price is a number, 0 or more.");
                return;
            }
            String priceError = SchemeMath.bribePriceError(price);
            if (priceError != null) { err(p, priceError + " Nothing was started."); return; }
            req.bribePrice = price;
            i++;
        }
        if (i < args.length) {
            // Bribe ask (audit fix, 1.0.8): the shared parse the GUI chat
            // step uses (ChatPrompt.parseBribeAsk) — an unrecognized ask is
            // refused here, never stored raw. Before this, any token was
            // uppercased into the record: it printed verbatim in the
            // target's offer and silently behaved as DEFECT at accept —
            // the S9 silent default, alive on this leg after the GUI
            // killed it.
            String ask = ChatPrompt.parseBribeAsk(args[i]);
            if (ask == null) {
                err(p, "'" + args[i] + "' is not a bribe ask — asks are DEFECT, STAND_DOWN or LISTENING_POST. Nothing was started.");
                return;
            }
            req.bribeAsk = ask;
            i++;
        }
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
        // R59 gate (parity law): the one SchemeMath.mayExecute predicate — the GUI dispatch applies it too.
        if (!SchemeMath.mayExecute(r.authorizerKey, p.getUniqueId().toString(), manager.isLeader(f, p.getUniqueId()))) {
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
            if (hunts.isEmpty()) info(p, "No HUNT riding. Start one: /schemes hunt [faction] — or blind with no faction named.");
            for (SchemeRec r : hunts)
                info(p, r.id + " · HUNT vs " + r.targetName + " · " + (r.blind ? "BLIND standing" : "suspicion-backed")
                        + " · upkeep " + SchemeMath.huntUpkeep(r.blind, manager.settings()) + "/day · day " + (long) r.progress + " riding");
            targetIntel(p, f, true);
            return;
        }
        if (args[1].equalsIgnoreCase("blind")) {
            String[] idOut = new String[1];
            String e = manager.startHunt(f, null, p.getUniqueId().toString(), p.getName(), false, idOut);
            if (!e.isBlank()) { err(p, e); return; }
            ok(p, "Blind HUNT " + idOut[0] + " riding — standing paranoia, dearer and weaker (R60). Hunters don't announce (§S3.4).");
            return;
        }
        // The suspect name is the whole remaining line (PD-3): a hunt names
        // nothing after its target, so every token joins — the Faith cbs cure.
        String suspectName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        var suspect = factionByName(suspectName);
        if (suspect == null) { err(p, "No faction named '" + suspectName + "'. For a blind unspecified hunt: /schemes hunt blind"); return; }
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
        info(p, "/schemes start <fabricate|sway|undermine|assassination> <target faction> [object — claim key for fabricate, notable key required for sway/assassination, none for undermine] [agent|personal] [confirm|preauthorized — assassination only] [price] [ask]");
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
                else if (args.length >= 3) {
                    // The target name may span tokens (PD-3): resolve the longest
                    // COMPLETE name among the tokens before the one being typed;
                    // positions are counted from the end of that name, exactly as
                    // the parser reads them.
                    int last = args.length - 1;
                    int nameEnd = NameMatch.nameEnd(allFactionNames(), args, 2, last);
                    if (nameEnd < 0) {
                        // Still typing the name: offer the remainder of each name
                        // continuing the typed head (PD-2 pool: never own faction).
                        String head = String.join(" ", Arrays.copyOfRange(args, 2, last));
                        out.addAll(NameMatch.completions(targetNames(f), head, args[last]));
                    } else {
                        var target = factionByName(String.join(" ", Arrays.copyOfRange(args, 2, nameEnd)));
                        int pos = last - nameEnd; // 0 object · 1 asset · 2 mode · 3 price · 4 ask
                        String type = args[1].toLowerCase(Locale.ROOT);
                        // UNDERMINE has no object position (full-audit V3): the first token
                        // after its target is the asset, so every later position shifts by one.
                        if (type.equals("undermine")) pos++;
                        String partial = args[last].toLowerCase(Locale.ROOT);
                        if (pos == 0) {
                            if (type.equals("sway") || type.equals("assassination")) {
                                // Parity with the GUI picker + the manager's eligibility rule: only living
                                // notables OF the target faction already typed — nothing else can start.
                                if (target != null) for (NotableRec n : manager.data().notables)
                                    if (n.alive && n.faction != null && n.faction.equals(target.id()) && n.key.startsWith(args[last])) out.add(n.key);
                            }
                        } else if (pos == 1) for (String s1 : List.of("agent", "personal"))
                            if (s1.startsWith(partial)) out.add(s1);
                        else if (pos == 2) {
                            // The mode position (full-audit V5): confirm is every kind's default
                            // signature; preauthorized is offered only where it can lawfully be
                            // recorded — assassination (the manager refuses it for other kinds).
                            if ("confirm".startsWith(partial)) out.add("confirm");
                            if (type.equals("assassination") && "preauthorized".startsWith(partial)) out.add("preauthorized");
                        }
                        else if (pos == 4) for (String s3 : List.of("defect", "stand_down", "listening_post"))
                            if (s3.startsWith(partial)) out.add(s3);
                    }
                }
            }
            case "info", "abort", "execute", "activate" -> {
                // The actionable set per act (parity law, full-audit V4): info reads every
                // listed record, but abort/execute/activate each complete from the pool
                // their own manager predicate accepts (SchemesData's scoped pools) —
                // completion never suggests an id the chosen act will refuse.
                if (args.length == 2 && f != null) {
                    List<SchemeRec> pool = switch (sub) {
                        case "abort" -> manager.data().abortableOf(f.id());
                        case "execute" -> manager.data().executableOf(f.id());
                        case "activate" -> manager.data().activatableOf(f.id());
                        default -> manager.data().listedOf(f.id());
                    };
                    for (SchemeRec r : pool)
                        if (r.id.startsWith(args[1])) out.add(r.id);
                }
                if (args.length == 3 && sub.equals("activate"))
                    for (String s : List.of("defect", "listen", "sabotage"))
                        if (s.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(s);
            }
            case "hunt" -> {
                if (args.length == 2) {
                    if ("off".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add("off");
                    if ("blind".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add("blind");
                    // PD-2 pool: the player's own faction is never a hunt target.
                    out.addAll(NameMatch.completions(targetNames(f), "", args[1]));
                }
                if (args.length == 3 && args[1].equalsIgnoreCase("off") && f != null)
                    for (SchemeRec r : manager.data().schemes)
                        if (r.isHunt() && r.active() && f.id().equals(r.schemerFaction) && r.id.startsWith(args[2])) out.add(r.id);
                if (args.length >= 3 && !args[1].equalsIgnoreCase("off") && !args[1].equalsIgnoreCase("blind")) {
                    // Still typing a multi-word suspect name (PD-3): offer the
                    // remainder of each name continuing the typed head.
                    int last = args.length - 1;
                    String head = String.join(" ", Arrays.copyOfRange(args, 1, last));
                    out.addAll(NameMatch.completions(targetNames(f), head, args[last]));
                }
            }
            case "bribe" -> {
                if (args.length == 2) for (String s : List.of("list", "accept", "refuse", "report"))
                    if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                if (args.length == 3) {
                    // The actionable set per act (parity law): accept/refuse complete pending offers
                    // addressed to the player; report completes exactly the records reportBribe
                    // accepts — addressed to the player and still REFUSED or OFFERED.
                    String act = args[1].toLowerCase(Locale.ROOT);
                    List<SchemeRec> pool;
                    if (act.equals("accept") || act.equals("refuse")) pool = manager.bribeOffersFor(p.getUniqueId());
                    else if (act.equals("report")) pool = manager.data().schemes.stream()
                            .filter(r -> p.getUniqueId().toString().equals(r.bribeTargetPlayer)
                                    && ("REFUSED".equals(r.bribeState) || "OFFERED".equals(r.bribeState))).toList();
                    else pool = List.of();
                    for (SchemeRec r : pool) if (r.id.startsWith(args[2])) out.add(r.id);
                }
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
