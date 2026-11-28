package com.argutus.tournaments.command;

import com.argutus.tournaments.TournamentsManager;
import com.argutus.tournaments.gui.TournamentHub;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.logic.GamblingGate;
import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.RenownRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /tournament text command — INTERFACE LAW: full parity with the
 * TournamentHub GUI (§T14). Every panel has a readout here and
 * every button an equivalent subcommand with the same manager call
 * behind it: upcoming/board, the call wizard's fields as flags,
 * enter/withdraw, champion enter/withdraw, bracket, results, the
 * book (bet/bets), renown, host management (bar/invite/draw/start/
 * suspend/resume/cancel/forfeit) and the admin surface
 * (status/settle/void — Annals-recorded, a fire extinguisher, not
 * a steering wheel, §T14) in addition, never instead.
 *
 * A console caller of /tournament call acts as the DIRECTOR for an
 * NPC faction (R33): hosting is ordinary treasury business under
 * its Phase 9 mandate.
 *
 * Replies are prefixed §6[Tournaments] (results) / §c[Tournaments]
 * (errors), the Tournaments house voice.
 */
public final class TournamentCommand implements CommandExecutor, TabCompleter {

    private final TournamentHub hub;
    private final TournamentsManager manager;

    public TournamentCommand(TournamentHub hub, TournamentsManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§6[Tournaments] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Tournaments] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Tournaments] " + msg); }
    private static String money(double v) { return String.format(Locale.US, "%.0f", v); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private TournamentRec tournament(CommandSender s, String ref) {
        TournamentRec t = manager.data().tournamentByRef(ref);
        if (t == null) err(s, "No tournament '" + ref + "' (see /tournament upcoming).");
        return t;
    }

    private static Double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return null; }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) return admin(sender, args);
        if (args.length == 0) {
            if (sender instanceof Player p) { hub.openHub(p); return true; }
            info(sender, "Tournaments: " + manager.data().tournaments.size() + " called, "
                    + manager.data().active().size() + " active. Console: /tournament admin status, or /tournament call <faction> ... (Director, R33).");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("call")) return call(sender, args);
        if (!(sender instanceof Player p)) { info(sender, "Players use /tournament in game; console: /tournament admin status"); return true; }
        switch (sub) {
            case "help" -> help(p);
            case "upcoming", "board" -> upcoming(p);
            case "enter" -> {
                if (args.length < 3) { info(p, "Usage: /tournament enter <tournament> <format>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                String msg = manager.enterPlayer(t, args[2].toLowerCase(Locale.ROOT), p);
                if (msg.startsWith("Entered")) ok(p, msg); else err(p, msg);
            }
            case "withdraw" -> {
                if (args.length < 3) { info(p, "Usage: /tournament withdraw <tournament> <format>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                ok(p, manager.withdraw(t, args[2].toLowerCase(Locale.ROOT), p.getUniqueId().toString()));
            }
            case "champion" -> champion(p, args);
            case "bracket" -> {
                if (args.length < 2) { info(p, "Usage: /tournament bracket <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                bracket(p, t);
            }
            case "results" -> {
                if (args.length < 2) { info(p, "Usage: /tournament results <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                results(p, t);
            }
            case "bet" -> bet(p, args);
            case "bets" -> bets(p);
            case "renown" -> renown(p, args);
            case "bar", "invite" -> {
                if (args.length < 3) { info(p, "Usage: /tournament " + sub + " <tournament> <faction name>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> {
                    String name = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                    FactionsHook.FactionInfo target = findFaction(name);
                    if (target == null) { err(p, "No faction named '" + name + "'."); return; }
                    if (sub.equals("bar")) {
                        if (!t.barredFactions.contains(target.id().toString())) t.barredFactions.add(target.id().toString());
                        ok(p, target.name() + " barred from " + t.id + " (§T4).");
                    } else {
                        if (!t.invitedFactions.contains(target.id().toString())) t.invitedFactions.add(target.id().toString());
                        ok(p, target.name() + " invited to " + t.id + " under the truce (R28).");
                    }
                    manager.save();
                });
            }
            case "draw" -> {
                if (args.length < 2) { info(p, "Usage: /tournament draw <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> { for (String f : t.formats) ok(p, manager.drawBrackets(t, f)); });
            }
            case "start" -> {
                if (args.length < 2) { info(p, "Usage: /tournament start <tournament> — start the next bout on the card"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> {
                    BoutRec b = manager.nextBout(t);
                    if (b == null) err(p, "No pending bouts — draw the brackets first (§T6).");
                    else ok(p, manager.startBout(b));
                });
            }
            case "suspend" -> {
                if (args.length < 2) { info(p, "Usage: /tournament suspend <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> ok(p, manager.suspend(t, "host decision via command")));
            }
            case "resume" -> {
                if (args.length < 2) { info(p, "Usage: /tournament resume <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> ok(p, manager.resume(t)));
            }
            case "cancel" -> {
                if (args.length < 2) { info(p, "Usage: /tournament cancel <tournament>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> ok(p, manager.cancel(t, false, p.getName())));
            }
            case "forfeit" -> {
                if (args.length < 2) { info(p, "Usage: /tournament forfeit <tournament> — host forfeit after the first bout (§T7)"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> ok(p, manager.hostForfeit(t)));
            }
            default -> { err(p, "Unknown subcommand '" + sub + "' — /tournament help"); }
        }
        return true;
    }

    /** Host-leader gate for management subcommands (the GUI Manage panel's twin). */
    private void hostGate(Player p, TournamentRec t, Runnable action) {
        var f = factionOf(p);
        if (f == null || !f.id().equals(t.hostFaction) || !manager.isLeader(f, p.getUniqueId())) {
            err(p, "Only the host faction's leader can manage " + t.id + " (§T3).");
            return;
        }
        action.run();
    }

    private FactionsHook.FactionInfo findFaction(String name) {
        if (!manager.factions().available()) return null;
        for (var fi : manager.factions().allFactions()) if (fi.name().equalsIgnoreCase(name)) return fi;
        return null;
    }

    // ------------------------------------------------------------ subcommands

    private void help(Player p) {
        info(p, "— /tournament help —");
        info(p, "/tournament — the Tournament Board GUI (§T14)");
        info(p, "/tournament upcoming · board — every called tournament");
        info(p, "/tournament call <grounds> <formats…> [--seed N] [--fee] [--deathmatch] [--prize] [--kit HOST|OPEN] [--book SYSTEM|<company>] — leader (or console = Director, R33)");
        info(p, "/tournament enter <tournament> <format> · withdraw <tournament> <format>");
        info(p, "/tournament champion enter <citizen> <tournament> <format> · champion withdraw <citizen> <tournament> <format> — leader/Director");
        info(p, "/tournament bracket <tournament> · results <tournament>");
        info(p, "/tournament bet <tournament> <boutId|format> <entrant> <amount> · bets — the book (§T9)");
        info(p, "/tournament renown [person]");
        info(p, "Host: bar/invite <tournament> <faction> · draw · start · suspend · resume <tournament> · cancel · forfeit");
        info(p, "Admin/RCON: /tournament admin status|settle|void <…> (§T14)");
    }

    private void upcoming(Player p) {
        List<TournamentRec> active = manager.data().active();
        if (active.isEmpty()) { info(p, "No tournaments called. A faction leader can call one (§T3)."); return; }
        for (TournamentRec t : active) {
            double fees = manager.data().entrantsOf(t.id, null).stream()
                    .filter(e -> e.feeState.equals("ESCROWED")).mapToDouble(e -> e.feePaid).sum();
            info(p, t.id + " — " + t.hostName + " at " + t.groundsName + " · " + t.state + " · event "
                    + LocalDate.ofEpochDay(t.eventDay) + " · formats " + String.join(", ", t.formats)
                    + " · purse so far " + money(t.seedPerFormat * t.formats.size() + fees));
        }
    }

    /**
     * The call (§T3) as one command: /tournament call <grounds>
     * <formats…> with flags. A PLAYER caller must lead their
     * faction; a CONSOLE caller names the host faction and acts as
     * its Director (R33). The grounds is the caller's position
     * (players) or the faction's first claim centre (console).
     */
    private boolean call(CommandSender sender, String[] args) {
        if (args.length < 3) {
            info(sender, "Usage: /tournament call <grounds name> <formats…> [--seed N] [--fee] [--deathmatch] [--prize] [--kit HOST|OPEN] [--book SYSTEM|<company name>]"
                    + (sender instanceof Player ? "" : " [--faction <name>]"));
            return true;
        }
        String grounds = args[1];
        List<String> formats = new ArrayList<>();
        List<String> fee = new ArrayList<>(), death = new ArrayList<>(), prize = new ArrayList<>();
        boolean feeAll = false, deathAll = false, prizeAll = false;
        String kit = null, book = "SYSTEM", factionName = null;
        double seed = manager.plugin().getConfig().getDouble("tournaments.min-purse-seed", 250);
        for (int i = 2; i < args.length; i++) {
            String a = args[i];
            switch (a.toLowerCase(Locale.ROOT)) {
                case "--seed" -> { if (i + 1 < args.length) { Double v = parseDouble(args[++i]); if (v != null) seed = v; } }
                case "--fee" -> feeAll = true;
                case "--deathmatch" -> deathAll = true;
                case "--prize" -> prizeAll = true;
                case "--kit" -> { if (i + 1 < args.length) kit = args[++i]; }
                case "--book" -> { if (i + 1 < args.length) book = args[++i]; }
                case "--faction" -> { if (i + 1 < args.length) factionName = args[++i]; }
                default -> { if (TournamentsManager.FORMATS.contains(a.toLowerCase(Locale.ROOT))) formats.add(a.toLowerCase(Locale.ROOT)); }
            }
        }
        if (feeAll) fee.addAll(formats);
        if (deathAll) death.addAll(formats);
        if (prizeAll) prize.addAll(formats);
        if (!"SYSTEM".equalsIgnoreCase(book)) {
            var c = manager.companies().available() ? manager.companies().byName(book) : null;
            if (c == null) { err(sender, "No company named '" + book + "' to license the book to (§T9/R30)."); return true; }
            book = c.id().toString();
        }
        if (sender instanceof Player p) {
            var f = factionOf(p);
            if (f == null) { err(p, "You are not in a faction — a tournament's host is a faction (§T3)."); return true; }
            if (!manager.isLeader(f, p.getUniqueId())) { err(p, "Only your faction leader can call a tournament (§T3)."); return true; }
            ok(p, manager.callTournament(f, grounds, grounds, p.getLocation(), 1, formats, fee, death, prize, kit, seed, book, false));
            return true;
        }
        // Console = the Director calling for an NPC faction (R33).
        if (factionName == null) { err(sender, "Console calls name the host: --faction <name> (the Director hosts for NPC factions, R33)."); return true; }
        var f = findFaction(factionName);
        if (f == null) { err(sender, "No faction named '" + factionName + "'."); return true; }
        ok(sender, manager.callTournament(f, grounds, grounds, null, 1, formats, fee, death, prize, kit, seed, book, true));
        return true;
    }

    private void champion(Player p, String[] args) {
        // /tournament champion enter <citizen…> <tournament> <format> | withdraw …
        if (args.length < 5 || !(args[1].equalsIgnoreCase("enter") || args[1].equalsIgnoreCase("withdraw"))) {
            info(p, "Usage: /tournament champion enter <citizen> <tournament> <format> · champion withdraw <citizen> <tournament> <format>");
            return;
        }
        String format = args[args.length - 1].toLowerCase(Locale.ROOT);
        TournamentRec t = tournament(p, args[args.length - 2]);
        if (t == null) return;
        String citizen = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length - 2));
        var f = factionOf(p);
        if (args[1].equalsIgnoreCase("enter")) {
            if (f == null) { err(p, "Champions are entered by their faction (§T4)."); return; }
            if (!manager.isLeader(f, p.getUniqueId()) && !manager.isOfficerOrLeader(f, p.getUniqueId())) {
                err(p, "Only your faction leader (or the Director for NPC factions) enters champions (§T4).");
                return;
            }
            ok(p, manager.enterChampion(t, format, f, citizen));
        } else {
            String citizenId = manager.npcs().available()
                    ? (manager.npcs().citizenExists(citizen) ? citizen : manager.npcs().citizenIdByName(citizen)) : null;
            if (citizenId == null) { err(p, "No citizen '" + citizen + "'."); return; }
            ok(p, manager.withdraw(t, format, "npc:" + citizenId));
        }
    }

    private void bracket(Player p, TournamentRec t) {
        List<BoutRec> bouts = manager.data().boutsOf(t.id, null);
        if (bouts.isEmpty()) { info(p, t.id + ": brackets not drawn yet — they draw on the event day (§T6)."); return; }
        for (BoutRec b : bouts) {
            String state = switch (b.state) {
                case "LIVE" -> "LIVE";
                case "DONE" -> b.howDecided + (b.simmed ? " (simmed)" : "") + " — " + (b.winnerKey.equals(b.aKey) ? b.aName : b.bName);
                default -> "pending";
            };
            info(p, b.id + " · " + b.format + " R" + b.round + " · " + b.aName + " vs " + (b.bName.isBlank() ? "BYE" : b.bName) + " — " + state);
        }
    }

    private void results(Player p, TournamentRec t) {
        info(p, t.id + " — " + t.hostName + " at " + t.groundsName + " · " + LocalDate.ofEpochDay(t.eventDay) + " · " + t.state
                + " · book handle " + money(t.bookHandle));
        for (String format : t.formats) {
            List<EntrantRec> placed = new ArrayList<>();
            for (EntrantRec e : manager.data().entrantsOf(t.id, format)) if (e.placement > 0) placed.add(e);
            placed.sort((a, b) -> Integer.compare(a.placement, b.placement));
            for (EntrantRec e : placed) info(p, "  " + format + " #" + e.placement + " " + e.personName);
        }
        info(p, "The full record lives in the Annals (§T8) — in-game only (R31).");
    }

    private void bet(Player p, String[] args) {
        // /tournament bet <tournament> <boutId|format> <entrant> <amount>
        if (args.length < 5) { info(p, "Usage: /tournament bet <tournament> <boutId|format> <entrant name|key> <amount>"); return; }
        TournamentRec t = tournament(p, args[1]);
        if (t == null) return;
        Double amount = parseDouble(args[args.length - 1]);
        if (amount == null) { err(p, "The amount must be a number."); return; }
        String scopeRef = args[2];
        String targetRef = String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length - 1));
        BoutRec b = manager.data().boutById(scopeRef);
        if (b != null && b.tournamentId.equals(t.id)) {
            String targetKey = targetRef.equalsIgnoreCase(b.aName) || targetRef.equals(b.aKey) ? b.aKey
                    : targetRef.equalsIgnoreCase(b.bName) || targetRef.equals(b.bKey) ? b.bKey : targetRef;
            ok(p, manager.placeBet(p, t, "bout", b.id, targetKey, amount));
            return;
        }
        String format = scopeRef.toLowerCase(Locale.ROOT);
        EntrantRec target = null;
        for (EntrantRec e : manager.data().entrantsOf(t.id, format))
            if (e.personName.equalsIgnoreCase(targetRef) || e.personKey.equals(targetRef)) { target = e; break; }
        if (target == null) { err(p, "No entrant '" + targetRef + "' in " + format + " (team bets take the faction key)."); return; }
        ok(p, manager.placeBet(p, t, "format", format, target.personKey, amount));
    }

    private void bets(Player p) {
        List<StakeRec> mine = manager.data().stakesOfBettor(p.getUniqueId().toString());
        if (mine.isEmpty()) { info(p, "You hold no stakes. The book's ledger is public — read it in the hub (§T9)."); return; }
        for (StakeRec s : mine)
            info(p, s.id + " · " + s.tournamentId + " · " + money(s.amount) + " on " + s.targetName + " — " + s.state
                    + (s.state.equals("PAID") ? " (paid " + money(s.payout) + ")" : ""));
    }

    private void renown(Player p, String[] args) {
        RenownRec r;
        if (args.length >= 2) {
            String name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
            r = null;
            for (RenownRec x : manager.renown().records) if (x.personName.equalsIgnoreCase(name)) { r = x; break; }
            if (r == null) { info(p, "No renown record under '" + name + "' (§T8)."); return; }
        } else {
            r = manager.renownOf(p.getUniqueId().toString());
            if (r == null) { info(p, "You have no renown record yet — fight in a tournament and it begins (§T8)."); return; }
        }
        info(p, r.personName + (r.epithet.isBlank() ? "" : " — " + r.epithet));
        info(p, "Renown " + money(r.points) + " · bouts " + r.boutsWon + "W/" + r.boutsFought + " fought"
                + (r.draws > 0 ? " · " + r.draws + " draws" : "") + (r.forfeits > 0 ? " · " + r.forfeits + " forfeits" : "")
                + " · titles won " + r.titlesWon);
        if (!r.titles.isEmpty()) info(p, "Holding: " + String.join(", ", r.titles));
        for (String line : r.placements) info(p, "  " + line);
        info(p, "One record on both servers — the fame travels (R32).");
    }

    // ------------------------------------------------------------ admin (in addition, never instead)

    private boolean admin(CommandSender sender, String[] args) {
        if (sender instanceof Player p && !p.hasPermission("argutustournaments.admin")) {
            err(p, "Admin commands need argutustournaments.admin (§T14).");
            return true;
        }
        if (args.length < 2) { info(sender, "Usage: /tournament admin status|settle|void <tournament>"); return true; }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "status" -> {
                info(sender, "Tournaments: " + manager.data().tournaments.size() + " total, " + manager.data().active().size() + " active; "
                        + "entrants " + manager.data().entrants.size() + ", bouts " + manager.data().bouts.size()
                        + ", stakes " + manager.data().stakes.size() + ", referee flags " + manager.data().refereeFlags.size()
                        + ", renown records " + manager.renown().records.size() + " (shared store).");
                for (TournamentRec t : manager.data().active())
                    info(sender, "  " + t.id + " " + t.hostName + " @ " + t.groundsName + " — " + t.state + ", event " + LocalDate.ofEpochDay(t.eventDay));
            }
            case "settle" -> {
                if (args.length < 3) { info(sender, "Usage: /tournament admin settle <tournament> — force-settle completed placements (§T14)"); return true; }
                TournamentRec t = tournament(sender, args[2]); if (t == null) return true;
                ok(sender, manager.adminSettle(t, sender.getName()));
            }
            case "void" -> {
                if (args.length < 3) { info(sender, "Usage: /tournament admin void <tournament> — full-refund cancellation when a host cannot act (§T14)"); return true; }
                TournamentRec t = tournament(sender, args[2]); if (t == null) return true;
                ok(sender, manager.cancel(t, true, sender.getName()));
            }
            default -> info(sender, "Usage: /tournament admin status|settle|void <tournament>");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("help", "upcoming", "board", "call", "enter", "withdraw", "champion", "bracket",
                    "results", "bet", "bets", "renown", "bar", "invite", "draw", "start", "suspend", "resume", "cancel", "forfeit", "admin"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (sub.equals("admin")) {
                for (String s : List.of("status", "settle", "void")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                return out;
            }
            if (sub.equals("champion")) {
                for (String s : List.of("enter", "withdraw")) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
                return out;
            }
            if (sub.equals("renown")) {
                for (RenownRec r : manager.renown().records)
                    if (r.personName.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(r.personName);
                return out;
            }
            if (List.of("enter", "withdraw", "bracket", "results", "bet", "bar", "invite", "draw", "start",
                    "suspend", "resume", "cancel", "forfeit").contains(sub)) {
                for (TournamentRec t : manager.data().tournaments)
                    if (t.id.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(t.id);
                return out;
            }
        }
        if (args.length == 3 && (sub.equals("enter") || sub.equals("withdraw"))) {
            TournamentRec t = manager.data().tournamentByRef(args[1]);
            if (t != null) for (String f : t.formats) if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(f);
            return out;
        }
        if (args.length == 3 && sub.equals("admin")) {
            for (TournamentRec t : manager.data().tournaments)
                if (t.id.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(t.id);
            return out;
        }
        if (args.length == 3 && sub.equals("bet")) {
            TournamentRec t = manager.data().tournamentByRef(args[1]);
            if (t != null) {
                for (BoutRec b : manager.data().boutsOf(t.id, null))
                    if (b.state.equals("PENDING") && b.id.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(b.id);
                for (String f : t.formats) if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(f);
            }
            return out;
        }
        if (sub.equals("call")) {
            for (String f : TournamentsManager.FORMATS) if (f.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) out.add(f);
            for (String flag : List.of("--seed", "--fee", "--deathmatch", "--prize", "--kit", "--book", "--faction"))
                if (flag.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) out.add(flag);
            return out;
        }
        return out;
    }
}
