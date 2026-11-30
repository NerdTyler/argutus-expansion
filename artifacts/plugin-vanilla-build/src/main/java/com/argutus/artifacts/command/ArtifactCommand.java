package com.argutus.artifacts.command;

import com.argutus.artifacts.ArtifactsManager;
import com.argutus.artifacts.gui.ArtifactHub;
import com.argutus.artifacts.hook.FactionsHook;
import com.argutus.artifacts.logic.ParityRules;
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
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
public final class ArtifactCommand implements CommandExecutor, TabCompleter, Listener {

    private final ArtifactHub hub;
    private final ArtifactsManager manager;

    /**
     * Armed rite confirmations: player -> [artifactId, templeLabel,
     * armedAtMillis] (1.0.9, GUI-flow re-audit N1). The text leg's
     * repeat-to-confirm for the rite — the twin of the GUI confirm
     * page (1.0.8 L1): the first /artifact rite only quotes the
     * price and arms; the identical repeat inside the window
     * begins it. In-memory only — relogging disarms, exactly as
     * the hub's chat captures do.
     */
    private final Map<UUID, String[]> riteArmed = new HashMap<>();

    /**
     * Armed theft-undisplay confirmations: player -> [pointId,
     * armedAtMillis] (1.0.11, shipped-code full-audit fix N1).
     * The text twin of the GUI's Undisplay Confirm page (1.0.8
     * S3): un-displaying a piece that is not rightfully yours is
     * the A8.1 theft act, so the first /artifact undisplay only
     * warns and arms; the identical repeat inside the window
     * commits it. The rightful take-down never arms — it stays
     * one-step, as the GUI's free branch does. In-memory only —
     * relogging disarms (see onQuit), exactly as the hub's chat
     * captures do.
     */
    private final Map<UUID, String[]> undisplayArmed = new HashMap<>();

    public ArtifactCommand(ArtifactHub hub, ArtifactsManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    /**
     * Relogging disarms every text-leg arming held here (1.0.11,
     * full-audit nit): the riteArmed doc has claimed this since
     * 1.0.9, but this class was not a listener and nothing cleared
     * the maps on quit — the 60-second windows bounded the gap to
     * harmlessness, and now the behaviour matches the comment.
     * Registered alongside the hub in ArgutusArtifacts.onEnable.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        riteArmed.remove(e.getPlayer().getUniqueId());
        undisplayArmed.remove(e.getPlayer().getUniqueId());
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

    /** The arming timestamp out of a riteArmed entry; unparseable reads as long-expired. */
    private static long parseArmedAt(String raw) {
        try { return Long.parseLong(raw); } catch (RuntimeException ex) { return 0L; }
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
            case "status" -> {
                // The hub's world-state readout, ungated (1.0.2 parity fix
                // V9 — the counts used to exist in text only inside the
                // admin-gated /artifact admin status).
                ok(p, manager.data().artifacts.size() + " artifact(s) on the books · you hold "
                        + manager.data().custodyOf(p.getUniqueId().toString()).size()
                        + " · " + manager.data().commissions.size() + " commission(s) on the board.");
                announceFoundingOffer(p);
            }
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
                if (args.length < 2) { info(p, "Usage: /artifact undisplay <point label> — a piece that is not rightfully yours is THEFT (A8.1) and asks twice"); return true; }
                DisplayPointRec point = findPoint(p, joinFrom(args, 1));
                if (point == null) { err(p, "No such display point."); return true; }
                // 1.0.11 (shipped-code full-audit fix N1): the THEFT
                // case gets the text twin of the GUI's Undisplay
                // Confirm page (1.0.8 S3) — repeat-to-confirm, the
                // rite's shape below. The theft is judged exactly as
                // the manager will judge it (the caller's own point,
                // a piece present, the caller not its rightful side);
                // the first call warns in the GUI page's own words
                // and arms, only the identical repeat inside the
                // window commits. Every other case — rightful
                // take-down, empty point, a point not yours — goes
                // straight to the manager, one step, as before.
                ArtifactRec shown = point.artifactId.isBlank() ? null : manager.data().byId(point.artifactId);
                boolean theft = shown != null && manager.canUsePoint(p, point)
                        && !manager.isRightfulSide(shown, p.getUniqueId().toString(), p.getUniqueId());
                if (theft) {
                    long now = System.currentTimeMillis();
                    String[] armed = undisplayArmed.get(p.getUniqueId());
                    boolean confirms = armed != null && armed.length == 2
                            && ParityRules.undisplayRepeatConfirms(armed[0], parseArmedAt(armed[1]), point.id, now);
                    if (!confirms) {
                        undisplayArmed.put(p.getUniqueId(), new String[]{point.id, Long.toString(now)});
                        err(p, shown.name + " is NOT rightfully yours. Taking it down is THEFT (A8.1): "
                                + "a STOLEN entry on its ledger and an aggravated-theft case filed with Justice, in your name.");
                        info(p, "Nothing is taken yet — repeat /artifact undisplay " + joinFrom(args, 1)
                                + " within 60 seconds to own the theft. Any other undisplay command re-arms instead.");
                        return true;
                    }
                    undisplayArmed.remove(p.getUniqueId());
                }
                ok(p, manager.undisplayArtifact(p, point));
            }
            case "displaypoint" -> displaypoint(p, args);
            case "claim-inheritance" -> ok(p, manager.claimInheritance(p));
            case "rite" -> {
                if (args.length < 3) {
                    info(p, "Usage: /artifact rite <artifact> <cathedral name> — the Rite of Preservation costs "
                            + manager.ritePriceLine() + ". The first call only quotes and arms; repeat it to begin.");
                    return true;
                }
                ArtifactRec r = manager.data().resolve(args[1]);
                if (r == null) { err(p, "No artifact named " + args[1] + "."); return true; }
                // Underscores read as spaces, the tab-completion convention
                // (the same one artifact resolution uses) — completion now
                // offers the cathedral names (1.0.2, V11).
                String temple = joinFrom(args, 2).replace('_', ' ');
                // 1.0.9 (GUI-flow re-audit N1): the text leg no longer
                // commits blind. The GUI leg got its price + confirm
                // page in 1.0.8 (L1); the text twin is REPEAT-TO-CONFIRM
                // (the deliberate step named for this leg — Crown's text
                // renounce uses the same shape): the first call prints
                // the full price from ritePriceLine — the accessors
                // startRite charges through — and arms the rite; only
                // the identical repeat inside the window begins it.
                long now = System.currentTimeMillis();
                String[] armed = riteArmed.get(p.getUniqueId());
                boolean confirms = armed != null && armed.length == 3
                        && ParityRules.riteRepeatConfirms(armed[0], armed[1], parseArmedAt(armed[2]), r.id, temple, now);
                if (confirms) {
                    riteArmed.remove(p.getUniqueId());
                    ok(p, manager.startRite(p, r, temple));
                } else {
                    riteArmed.put(p.getUniqueId(), new String[]{r.id, temple, Long.toString(now)});
                    info(p, "The Rite of Preservation for " + r.name + " at " + temple + " costs "
                            + manager.ritePriceLine() + ".");
                    info(p, "Nothing is consumed yet — repeat /artifact rite " + joinFrom(args, 1)
                            + " within 60 seconds to begin it. Any other rite command re-arms instead.");
                }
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
        info(p, "/artifact list [mine|faction|faith|all] [name fragment] · /artifact info <name> · /artifact provenance <name>");
        info(p, "/artifact status — the state of the world (the hub's readout, ungated)");
        info(p, "/artifact commission post <material> <class> <name...> · list · take <id> · cancel <id>");
        info(p, "/artifact gift <artifact> <player|faction> · /artifact giftaccept <artifact>");
        info(p, "/artifact ransom offer <artifact> [relation] [price] · list · accept <id> · decline <id>");
        info(p, "/artifact display <artifact> <point> · /artifact undisplay <point> — a piece that is not rightfully yours is THEFT (A8.1): the first call warns, the repeat owns it · /artifact displaypoint add <label> | list");
        info(p, "/artifact claim-inheritance · /artifact rite <artifact> <cathedral> — costs " + manager.ritePriceLine()
                + "; the first call quotes and arms, the identical repeat begins it");
        announceFoundingOffer(p);
    }

    /**
     * The founding-regalia catch-up offer, announced in text exactly
     * as the hub banner announces it in the GUI (1.0.2 parity fix
     * V8 — no text surface used to read foundingOffers at all, so a
     * text-only player was never told the seeded discount waits).
     */
    private void announceFoundingOffer(Player p) {
        var f = factionOf(p);
        if (f != null && manager.data().foundingOffers.contains(f.id().toString()))
            ok(p, "Founding regalia — catch-up offer: your faction has not yet minted its founding regalia. "
                    + "Post a REGALIA commission at the seeded discount (A1.4) — un-nagged, no penalties, it waits.");
    }

    private void list(Player p, String[] args) {
        // Grammar: list [scope] [name fragment...] — a first word that
        // is not a scope starts the fragment (scope all). The fragment
        // is the GUI registry search's twin (1.0.2 parity fix V7):
        // one filter test, ParityRules.matchesFilter, both legs.
        String scope = "all";
        int fragFrom = 1;
        if (args.length > 1) {
            String first = args[1].toLowerCase(Locale.ROOT);
            if (first.equals("mine") || first.equals("faction") || first.equals("faith") || first.equals("all")) {
                scope = first;
                fragFrom = 2;
            }
        }
        String fragment = args.length > fragFrom ? joinFrom(args, fragFrom) : "";
        var f = factionOf(p);
        List<ArtifactRec> out = new ArrayList<>();
        for (ArtifactRec r : manager.data().artifacts) {
            boolean take = switch (scope) {
                case "mine" -> r.custodianId.equals(p.getUniqueId().toString());
                case "faction" -> f != null && ParityRules.inFactionScope(r.boundId, r.custodianId, f.id().toString());
                case "faith" -> "RELIC".equals(r.clazz);
                default -> true;
            };
            if (take && ParityRules.matchesFilter(r.name, fragment)) out.add(r);
        }
        if (out.isEmpty()) { info(p, "Nothing in that scope."); return; }
        for (ArtifactRec r : out)
            info(p, r.name + " · " + r.clazz + " · fame " + manager.fameBand(r) + " · " + r.state
                    + (r.custodianLabel.isBlank() ? "" : " — " + r.custodianLabel));
    }

    private void commission(Player p, String[] args) {
        if (args.length < 2) {
            // The GUI rows' full field set (1.0.3 re-audit fix N3):
            // material and, while IN_PROGRESS, the days left — both
            // decide whether taking a commission is viable, and the
            // text list used to omit them.
            for (CommissionRec c : manager.data().commissions)
                info(p, c.id + " · " + c.nameWanted + " · " + c.classWanted + " · " + c.material + " · " + c.status
                        + ("IN_PROGRESS".equals(c.status) ? " · " + c.daysLeft + " day(s) left" : "")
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
            // The party set (1.0.6, pre-deploy audit PD-1): the same
            // offers the GUI Transfer page rows and the accept/decline
            // acts reach — payer, payee, or the rightful side.
            var offers = manager.ransomOffersFor(p);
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
                // 1.0.6 (pre-deploy audit PD-3): a non-numeric price is
                // REFUSED with the reason, never silently swallowed —
                // the GUI's capture says the same words. (A numeric but
                // non-positive price parses here and is refused by the
                // manager's own rule, ParityRules.validNamedPrice.)
                if (args.length > 4) {
                    try { price = Double.parseDouble(args[4]); }
                    catch (NumberFormatException ex) { err(p, "Not a number — name a price in coins, or leave it off and the anchor stands."); return; }
                }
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
        // Owner-scoped, like the GUI Display page (1.0.2 parity fix V4):
        // the player's own points, then their faction's — and NO
        // any-owner fallback (pointByLabel(null, ...) matched every
        // point on the server, so text could anchor into a stranger's
        // container the GUI would never even render).
        var f = factionOf(p);
        DisplayPointRec point = manager.data().pointByLabel(p.getUniqueId().toString(), label);
        if (point == null && f != null) point = manager.data().pointByLabel(f.id().toString(), label);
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
            "gift", "giftaccept", "ransom", "display", "undisplay", "displaypoint", "claim-inheritance", "rite", "status", "admin");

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
            case "list" -> {
                if (args.length == 2) for (String s : List.of("mine", "faction", "faith", "all")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                else if (args.length >= 3) addArtifactNames(out, args[args.length - 1]);
            }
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
                // The material argument completes too (1.0.2, V11) — it is
                // a Bukkit Material name in both legs; the GUI takes it as
                // free chat text, the names exist to offer.
                else if (args.length == 3 && args[1].equals("post")) {
                    String q = args[2].toUpperCase(Locale.ROOT);
                    for (org.bukkit.Material m : org.bukkit.Material.values())
                        if (m.name().startsWith(q)) out.add(m.name());
                }
                else if (args.length == 3 && (args[1].equals("take") || args[1].equals("cancel")))
                    for (CommissionRec c : manager.data().commissions) if (c.id.startsWith(args[2])) out.add(c.id);
                else if (args.length == 4 && args[1].equals("post"))
                    for (String cls : List.of("MASTERWORK", "REGALIA", "PRIZE")) if (cls.startsWith(args[3].toUpperCase(Locale.ROOT))) out.add(cls);
            }
            case "ransom" -> {
                if (args.length == 2) for (String s : List.of("offer", "list", "accept", "decline")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                else if (args.length == 3 && args[1].equals("offer")) addArtifactNames(out, args[2]);
                // Offer ids complete only for the offer's parties (1.0.2,
                // V3) — the completer used to hand every OPEN offer's
                // (sequential) id to any player, and decline had no gate.
                else if (args.length == 3) for (RansomOfferRec o : manager.data().ransoms) {
                    if (!"OPEN".equals(o.status) || !o.id.startsWith(args[2])) continue;
                    if (sender instanceof Player pl && !manager.isRansomParty(pl, o)) continue;
                    out.add(o.id);
                }
                else if (args.length == 4 && args[1].equals("offer"))
                    for (String rel : List.of("WAR_CAPTIVE", "LAWFUL_CAPTOR", "THIEF_FENCE")) if (rel.startsWith(args[3].toUpperCase(Locale.ROOT))) out.add(rel);
            }
            case "display" -> {
                if (args.length == 2) addArtifactNames(out, args[1]);
                else if (args.length == 3) addPointLabels(out, sender, args[2]);
            }
            case "undisplay" -> { if (args.length == 2) addPointLabels(out, sender, args[1]); }
            case "displaypoint" -> { if (args.length == 2) for (String dp : List.of("add", "list")) if (dp.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(dp); }
            case "rite" -> {
                if (args.length == 2) addArtifactNames(out, args[1]);
                // Cathedral names are Faith registry data — complete them
                // (1.0.2, V11), underscore-joined like artifact names.
                else if (args.length >= 3) {
                    String typed = joinFrom(args, 2).replace(' ', '_').toLowerCase(Locale.ROOT);
                    for (String label : manager.faith().cathedralLabels(""))
                        if (label.replace(' ', '_').toLowerCase(Locale.ROOT).startsWith(typed))
                            out.add(label.replace(' ', '_'));
                }
            }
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
        // Scoped to the sender's own + faction points (1.0.2, V4) — the
        // completer used to list every point label on the server.
        List<DisplayPointRec> points = manager.data().displayPoints;
        if (sender instanceof Player p) {
            var f = factionOf(p);
            points = manager.data().pointsOwnedBy(p.getUniqueId().toString(), f != null ? f.id().toString() : null);
        }
        for (DisplayPointRec pt : points)
            if (pt.label.toLowerCase(Locale.ROOT).startsWith(q)) out.add(pt.label.replace(' ', '_'));
    }
}
