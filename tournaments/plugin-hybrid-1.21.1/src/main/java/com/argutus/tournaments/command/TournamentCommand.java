package com.argutus.tournaments.command;

import com.argutus.tournaments.TournamentsManager;
import com.argutus.tournaments.gui.TournamentHub;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.logic.ArmMath;
import com.argutus.tournaments.logic.CallMath;
import com.argutus.tournaments.logic.GamblingGate;
import com.argutus.tournaments.logic.NameTokens;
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
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
public final class TournamentCommand implements CommandExecutor, TabCompleter, Listener {

    private final TournamentHub hub;
    private final TournamentsManager manager;
    /**
     * Text-leg arm state: the GUI's two-click arm/confirm, mirrored
     * (cancel since 1.0.3, audit V12; forfeit since 1.0.10,
     * flowtrain audit NEW-A). Each arm names its tournament and its
     * arming instant and confirms only inside the hub's 30-second
     * window (logic/ArmMath — 1.0.10, NEW-B: the pre-1.0.10 cancel
     * arm carried no timestamp, so an arm from an earlier sitting
     * fired on a single invocation). Both maps clear on quit.
     */
    private final Map<java.util.UUID, ArmMath.Arm> cancelArmed = new HashMap<>();
    private final Map<java.util.UUID, ArmMath.Arm> forfeitArmed = new HashMap<>();

    /** Nothing armed survives a relog (1.0.10, NEW-B): the hub has swept its arms on quit since 1.0.8; the text leg's arms now sweep too. */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancelArmed.remove(e.getPlayer().getUniqueId());
        forfeitArmed.remove(e.getPlayer().getUniqueId());
    }

    public TournamentCommand(TournamentHub hub, TournamentsManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§6[Tournaments] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Tournaments] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Tournaments] " + msg); }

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
            case "past" -> past(p);
            case "enter" -> {
                if (args.length < 3) { info(p, "Usage: /tournament enter <tournament> <format>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                String format = args[2].toLowerCase(Locale.ROOT);
                if (!t.formats.contains(format)) { err(p, format + " is not on the card for " + t.id + "."); return true; }
                // 1.0.3 parity (audit V9): the GUI card discloses the fee and the
                // DEATHMATCH warning in lore BEFORE the click commits — the text
                // leg discloses the same, before the fee escrows.
                double fee = manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25);
                info(p, t.feeCharged(format) ? "Entry fee: " + TournamentsManager.money(fee) + " — escrowed at entry (§T4)." : "Entry in " + format + " is FREE (§T4).");
                if (t.deathmatch(format)) err(p, "DEATHMATCH card — fights to actual death; opt in knowing it (R27).");
                else info(p, "To the yield — nobody dies in the pit (§T5).");
                String msg = manager.enterPlayer(t, format, p);
                if (msg.startsWith("Entered")) ok(p, msg); else err(p, msg);
            }
            case "withdraw" -> {
                if (args.length < 3) { info(p, "Usage: /tournament withdraw <tournament> <format>"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                ok(p, manager.withdraw(t, args[2].toLowerCase(Locale.ROOT), p.getUniqueId().toString()));
            }
            case "champion" -> champion(p, args);
            case "champions" -> champions(p);
            case "leaderboard" -> leaderboard(p);
            case "ledger" -> ledger(p);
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
            case "info", "view", "detail" -> {
                if (args.length < 2) { info(p, "Usage: /tournament info <tournament> — the card in full (the Detail panel's twin)"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                detail(p, t);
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
                hostGate(p, t, () -> {
                    // 1.0.3 parity (audit V12): the GUI arms, shows the refund math,
                    // then confirms — the text leg does the same in two invocations.
                    // (Once the first bout is fought, cancel refuses and points at
                    // forfeit in both legs, so no arm is offered.)
                    // 1.0.10 (flowtrain audit NEW-B): the arm is TIMESTAMPED and
                    // confirms only inside the hub's 30-second window (ArmMath) —
                    // pre-1.0.10 a bare tournament id sat in the map forever, so
                    // an arm from an earlier sitting fired on one invocation.
                    if (!t.firstBoutFought && !ArmMath.fresh(cancelArmed.get(p.getUniqueId()), t.id, System.currentTimeMillis())) {
                        cancelArmed.put(p.getUniqueId(), new ArmMath.Arm(t.id, System.currentTimeMillis()));
                        info(p, "Cancelling " + t.id + " refunds: seed " + TournamentsManager.money(t.seedPerFormat * t.formats.size())
                                + " to your treasury, every fee to its entrant, every stake to its bettor (§T7).");
                        info(p, "Run /tournament cancel " + t.id + " again within 30 seconds to confirm.");
                        return;
                    }
                    cancelArmed.remove(p.getUniqueId());
                    ok(p, manager.cancel(t, false, p.getName()));
                });
            }
            case "forfeit" -> {
                if (args.length < 2) { info(p, "Usage: /tournament forfeit <tournament> — host forfeit after the first bout (§T7)"); return true; }
                TournamentRec t = tournament(p, args[1]); if (t == null) return true;
                hostGate(p, t, () -> {
                    // 1.0.10 (flowtrain audit NEW-A): forfeit takes the
                    // two-invocation arm cancel already had — pre-1.0.10
                    // it fired on ONE invocation. And the arm DISCLOSES
                    // which act it will be before the confirming
                    // invocation: before the first bout the manager's
                    // hostForfeit IS the full-refund cancellation (§T7),
                    // so the arm says so, refund math included; after
                    // the first bout it is the suspension whose escrowed
                    // purse pays completed placements and whose seed
                    // does not come back.
                    if (!ArmMath.fresh(forfeitArmed.get(p.getUniqueId()), t.id, System.currentTimeMillis())) {
                        forfeitArmed.put(p.getUniqueId(), new ArmMath.Arm(t.id, System.currentTimeMillis()));
                        if (!t.firstBoutFought) {
                            info(p, "No bout has been fought in " + t.id + " — forfeiting now CANCELS the card outright (§T7): seed "
                                    + TournamentsManager.money(seedBack(t)) + " returns to your treasury, every fee to its entrant, every stake to its bettor.");
                        } else {
                            info(p, "Forfeiting " + t.id + " suspends the card (§T7): completed placements pay out on the escrowed purse, "
                                    + "the rest stays escrowed pending resume — the seed does not come back.");
                        }
                        info(p, "Run /tournament forfeit " + t.id + " again within 30 seconds to confirm.");
                        return;
                    }
                    forfeitArmed.remove(p.getUniqueId());
                    ok(p, manager.hostForfeit(t));
                });
            }
            default -> { err(p, "Unknown subcommand '" + sub + "' — /tournament help"); }
        }
        return true;
    }

    /** The seed a cancellation returns to the host treasury: per-format seed plus the §T12 premium per prize format — the manager's own cancel sum (TournamentsManager.cancel). */
    private static double seedBack(TournamentRec t) {
        return t.seedPerFormat * t.formats.size()
                + (t.prizeFormats.isEmpty() ? 0 : t.artifactPremiumPerFormat * t.prizeFormats.size());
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
        info(p, "/tournament past — completed and cancelled cards (the Results panel's index; results <id> reads one)");
        info(p, "/tournament call <grounds> <formats…> [--seed N] [--fee] [--deathmatch] [--prize] [--kit HOST|OPEN] [--book SYSTEM|<company>] — leader (or console = Director, R33)");
        info(p, "/tournament enter <tournament> <format> · withdraw <tournament> <format>");
        info(p, "/tournament champion enter <citizen> <tournament> <format> · champion withdraw <citizen> <tournament> <format> — leader/Director");
        info(p, "/tournament champions — every citizen champion in the field (§T4)");
        info(p, "/tournament bracket <tournament> · results <tournament>");
        info(p, "/tournament info <tournament> — the card in full: grounds tier, kit mode, book operator (the Detail panel's twin)");
        info(p, "/tournament bet <tournament> <boutId|format> <entrant> <amount> · bets — the book (§T9)");
        info(p, "/tournament ledger — the book's public ledger (§T9)");
        info(p, "/tournament renown [person] · leaderboard — the ranked renown table (§T8)");
        info(p, "Host: bar/invite <tournament> <faction> · draw · start · suspend · resume <tournament> · cancel · forfeit");
        info(p, "Admin/RCON: /tournament admin status|settle|void <…> (§T14)");
    }

    private void upcoming(Player p) {
        List<TournamentRec> active = manager.data().active();
        if (active.isEmpty()) { info(p, "No tournaments called. A faction leader can call one (§T3)."); return; }
        for (TournamentRec t : active) {
            double fees = manager.data().escrowedFees(t.id);
            info(p, t.id + " — " + t.hostName + " at " + t.groundsName + " · " + t.state + " · event "
                    + LocalDate.ofEpochDay(t.eventDay) + " · formats " + String.join(", ", t.formats)
                    + " · purse so far " + TournamentsManager.money(t.seedPerFormat * t.formats.size() + fees));
        }
    }

    /**
     * Past cards (1.0.6, full-audit FA-T4): every COMPLETED or
     * CANCELLED tournament — the GUI Results panel's index, which
     * had no text enumeration (text `results <id>` worked only for
     * a reader who already knew the id). NAMED CHOICE: the verb is
     * `past`, not a `results` overload — `results` keeps its
     * per-card meaning on both legs.
     */
    private void past(Player p) {
        List<TournamentRec> cards = new ArrayList<>();
        for (TournamentRec t : manager.data().tournaments)
            if (t.state.equals("COMPLETED") || t.state.equals("CANCELLED")) cards.add(t);
        if (cards.isEmpty()) { info(p, "No completed cards yet (§T8)."); return; }
        for (TournamentRec t : cards)
            info(p, t.id + " — " + t.hostName + " at " + t.groundsName + " · " + LocalDate.ofEpochDay(t.eventDay)
                    + " · " + t.state + " · book handle " + TournamentsManager.money(t.bookHandle)
                    + " — /tournament results " + t.id + " for the placements");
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
        // 1.0.5 (pre-deploy audit PD-05): the grounds and the --book company
        // are WHOLE-STRING values in the GUI (the wizard's chat capture and
        // its operator cycle), so multi-word grounds and company names
        // exist in the world — the text grammar takes them whole too. The
        // grounds spans every token up to the first known format or flag
        // (CallMath.groundsTokenCount); a --book value spans every token
        // up to the next flag or format token.
        int groundsSpan = CallMath.groundsTokenCount(
                java.util.Arrays.asList(args).subList(1, args.length), TournamentsManager.FORMATS);
        String grounds = String.join(" ", java.util.Arrays.copyOfRange(args, 1, 1 + groundsSpan));
        List<String> formats = new ArrayList<>();
        List<String> fee = new ArrayList<>(), death = new ArrayList<>(), prize = new ArrayList<>();
        boolean feeAll = false, deathAll = false, prizeAll = false;
        String kit = null, book = "SYSTEM", factionName = null;
        double seed = manager.plugin().getConfig().getDouble("tournaments.min-purse-seed", 250);
        for (int i = 1 + groundsSpan; i < args.length; i++) {
            String a = args[i];
            switch (a.toLowerCase(Locale.ROOT)) {
                case "--seed" -> { if (i + 1 < args.length) { Double v = parseDouble(args[++i]); if (v != null) seed = v; } }
                case "--fee" -> feeAll = true;
                case "--deathmatch" -> deathAll = true;
                case "--prize" -> prizeAll = true;
                case "--kit" -> { if (i + 1 < args.length) kit = args[++i]; }
                case "--book" -> {
                    List<String> name = new ArrayList<>();
                    while (i + 1 < args.length && !args[i + 1].startsWith("--")
                            && !TournamentsManager.FORMATS.contains(args[i + 1].toLowerCase(Locale.ROOT)))
                        name.add(args[++i]);
                    if (!name.isEmpty()) book = String.join(" ", name);
                }
                case "--faction" -> {
                    // 1.0.6 (full-audit FA-T6): a faction name is a
                    // WHOLE-STRING value, like --book's — completion
                    // offers full names, which arrive as several
                    // tokens. Consume every token up to the next flag
                    // or format token; pre-1.0.6 one token was taken
                    // and findFaction failed on any multi-word name.
                    List<String> name = new ArrayList<>();
                    while (i + 1 < args.length && !args[i + 1].startsWith("--")
                            && !TournamentsManager.FORMATS.contains(args[i + 1].toLowerCase(Locale.ROOT)))
                        name.add(args[++i]);
                    if (!name.isEmpty()) factionName = String.join(" ", name);
                }
                default -> { if (TournamentsManager.FORMATS.contains(a.toLowerCase(Locale.ROOT))) formats.add(a.toLowerCase(Locale.ROOT)); }
            }
        }
        if (feeAll) fee.addAll(formats);
        if (deathAll) death.addAll(formats);
        if (prizeAll) prize.addAll(formats);
        if (!"SYSTEM".equalsIgnoreCase(book)) {
            var c = manager.companies().available() ? manager.companies().byName(book) : null;
            if (c == null) { err(sender, "No company named '" + book + "' to license the book to (§T9/R30)."); return true; }
            // 1.0.4 parity (re-audit V10): the offer scope is the GUI's — the
            // caller's OWN companies. The manager enforces the same scope at
            // execution; resolving to the same refusal here keeps the text
            // leg's answer identical instead of a late validation error.
            if (!(sender instanceof Player bp)) {
                err(sender, "A Director call runs the grounds book (SYSTEM) — there is no caller to head a company book (§T9/R30).");
                return true;
            }
            if (!bp.getUniqueId().equals(c.ceo())) {
                err(sender, "You can license the book only to a company you head as CEO (§T9/R30).");
                return true;
            }
            book = c.id().toString();
        }
        // 1.0.6 (full-audit FA-T5): PRE-COMMIT disclosure, the V9
        // pattern from text enter — the GUI confirm shows the total
        // escrow (seed + §T12 premium) before the click commits, so
        // the text leg states the same total before the manager
        // debits it. The sum is CallMath.escrowTotal, the manager's
        // own arithmetic.
        {
            double premium = prize.isEmpty() ? 0 : manager.plugin().getConfig().getDouble("tournaments.prize.premium", 500);
            double total = CallMath.escrowTotal(seed, formats.size(), premium, prize.size());
            info(sender, "Escrow at the call: purse seed " + TournamentsManager.money(seed) + " × " + formats.size() + " format(s)"
                    + (prize.isEmpty() ? "" : " + champion's-prize premium " + TournamentsManager.money(premium) + " × " + prize.size() + " prize format(s) (§T12)")
                    + " = " + TournamentsManager.money(total) + " from the host treasury (§T3).");
        }
        if (sender instanceof Player p) {
            var f = factionOf(p);
            if (f == null) { err(p, "You are not in a faction — a tournament's host is a faction (§T3)."); return true; }
            if (!manager.isLeader(f, p.getUniqueId())) { err(p, "Only your faction leader can call a tournament (§T3)."); return true; }
            ok(p, manager.callTournament(f, grounds, grounds, p.getLocation(), 1, formats, fee, death, prize, kit, seed, book, false, p.getUniqueId()));
            return true;
        }
        // Console = the Director calling for an NPC faction (R33).
        if (factionName == null) { err(sender, "Console calls name the host: --faction <name> (the Director hosts for NPC factions, R33)."); return true; }
        var f = findFaction(factionName);
        if (f == null) { err(sender, "No faction named '" + factionName + "'."); return true; }
        ok(sender, manager.callTournament(f, grounds, grounds, null, 1, formats, fee, death, prize, kit, seed, book, true, null));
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
        // 1.0.5 (pre-deploy audit PD-04): completion and parser share ONE
        // name convention (logic/NameTokens). The joined words resolve
        // LITERALLY first — a name typed with spaces, and a name containing
        // a literal underscore, both resolve as themselves. Only when the
        // literal form names no citizen is the underscored completion
        // token's alternate form tried (underscores read as the spaces
        // they stand for). Pre-1.0.5 a blanket replace('_',' ') ran first
        // and corrupted literal-underscore names on every path.
        String citizen = resolveCitizenRef(String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length - 2)));
        var f = factionOf(p);
        if (args[1].equalsIgnoreCase("enter")) {
            if (f == null) { err(p, "Champions are entered by their faction (§T4)."); return; }
            if (!manager.isLeader(f, p.getUniqueId()) && !manager.isOfficerOrLeader(f, p.getUniqueId())) {
                err(p, "Only your faction leader (or the Director for NPC factions) enters champions (§T4).");
                return;
            }
            ok(p, manager.enterChampion(t, format, f, citizen));
        } else {
            // 1.0.3 parity (audit V1): withdraw carries the SAME gate as enter —
            // the caller's faction, leader or officer, and the champion must be
            // that faction's own entry. Pre-1.0.3 any player could withdraw any
            // faction's champion, forfeit consequences and all.
            if (f == null) { err(p, "Champions are withdrawn by their faction (§T4)."); return; }
            if (!manager.isLeader(f, p.getUniqueId()) && !manager.isOfficerOrLeader(f, p.getUniqueId())) {
                err(p, "Only your faction leader (or the Director for NPC factions) withdraws champions (§T4).");
                return;
            }
            String citizenId = manager.npcs().available()
                    ? (manager.npcs().citizenExists(citizen) ? citizen : manager.npcs().citizenIdByName(citizen)) : null;
            if (citizenId == null) { err(p, "No citizen '" + citizen + "'."); return; }
            EntrantRec entry = manager.data().entrantOf(t.id, format, "npc:" + citizenId);
            if (entry == null) { err(p, "That citizen is not entered in " + format + " in " + t.id + "."); return; }
            if (!f.id().equals(entry.faction)) {
                err(p, "That champion fights for another faction — only its own faction can withdraw it (§T4).");
                return;
            }
            ok(p, manager.withdraw(t, format, "npc:" + citizenId));
        }
    }

    /**
     * Resolve a typed champion reference under the shared name
     * convention (1.0.5, PD-04): the literal string when it names a
     * citizen (by id or by name), else its underscored-token
     * alternate form when that names one, else the literal string
     * unchanged (the manager's own "no citizen" refusal then speaks
     * for both legs).
     */
    private String resolveCitizenRef(String typed) {
        if (!manager.npcs().available()) return typed;
        if (manager.npcs().citizenExists(typed) || manager.npcs().citizenIdByName(typed) != null) return typed;
        String alt = NameTokens.alternateForm(typed);
        if (alt != null && (manager.npcs().citizenExists(alt) || manager.npcs().citizenIdByName(alt) != null)) return alt;
        return typed;
    }

    /** Champions in the field (1.0.3, audit V2): the Champions panel's text twin. */
    private void champions(Player p) {
        boolean any = false;
        for (TournamentRec t : manager.data().active())
            for (EntrantRec e : manager.data().entrantsOf(t.id, null)) {
                if (!e.citizen()) continue;
                any = true;
                info(p, e.personName + " — " + t.id + " · " + e.format + " · " + e.status
                        + " · combat rating " + e.rating);
            }
        if (!any) info(p, "No citizen champions in the field (§T4).");
    }

    /** The ranked renown table (1.0.3, audit V3): the Renown panel's leaderboard, in text. */
    private void leaderboard(Player p) {
        List<RenownRec> ranked = manager.renown().ranked();
        if (ranked.isEmpty()) { info(p, "No renown records yet — fight in a tournament and the table begins (§T8)."); return; }
        int rank = 1;
        for (RenownRec r : ranked)
            info(p, "#" + (rank++) + " " + r.personName + (r.epithet.isBlank() ? "" : " — " + r.epithet)
                    + " · renown " + TournamentsManager.money(r.points) + " · " + r.boutsWon + " wins · " + r.titlesWon + " titles");
    }

    /** The book's public ledger (1.0.3, audit V5): every line, oldest first — the Book panel's twin. */
    private void ledger(Player p) {
        List<String> lines = manager.data().bookLedger;
        if (lines.isEmpty()) { info(p, "The book's ledger is empty — no stakes placed yet (§T9)."); return; }
        info(p, "— The book's public ledger (" + lines.size() + " lines, §T9) —");
        for (String line : lines) info(p, line);
    }

    /**
     * The Detail card's text twin (1.0.4, re-audit V4): the header's full
     * field set — host, grounds + tier, event day, state, kit mode, book
     * operator — plus the per-format fee/deathmatch/prize lines the card
     * renders and the viewer's own entry status per format (1.0.5,
     * pre-deploy audit PD-01), all read from the same record fields the GUI header reads
     * (TournamentHub.openDetail). Pre-1.0.4 no text readout anywhere
     * printed grounds tier, kit mode or the book operator.
     */
    private void detail(Player p, TournamentRec t) {
        info(p, t.id + " — hosted by " + t.hostName);
        info(p, "Grounds: " + t.groundsName + " (tier " + t.groundsTier + ")");
        info(p, "Event day: " + LocalDate.ofEpochDay(t.eventDay) + " · State: " + t.state);
        info(p, "Kit: " + t.kitMode + " · Book: " + bookLine(t));
        double fee = manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25);
        for (String format : t.formats) {
            String feeLine = t.feeCharged(format) ? "Entry fee: " + TournamentsManager.money(fee) + " (escrowed at entry)" : "Entry: FREE";
            String dm = t.deathmatch(format) ? "DEATHMATCH card — fights to actual death (R27)" : "To the yield — nobody dies in the pit (§T5)";
            // 1.0.5 (pre-deploy audit PD-01): the viewer's OWN entry status —
            // the one Detail field the 1.0.4 twin missed. The GUI card reads
            // entrantOf for the viewer per format (TournamentHub.openDetail);
            // this twin reads the same record the same way.
            EntrantRec mine = manager.data().entrantOf(t.id, format, p.getUniqueId().toString());
            String own = mine == null ? "" : " · your entry: " + mine.status;
            info(p, "  " + format + " — " + feeLine + " · " + dm + (t.prizeEnabled(format) ? " · champion's prize (§T12)" : "") + own);
        }
    }

    /** The Detail header's book field: SYSTEM is the grounds book; a company id names its operator. */
    private String bookLine(TournamentRec t) {
        if ("SYSTEM".equals(t.bookOperator)) return "SYSTEM — grounds book (cut burned)";
        String name = t.bookOperator;
        if (manager.companies().available()) {
            try {
                var c = manager.companies().byId(java.util.UUID.fromString(t.bookOperator));
                if (c != null) name = c.name();
            } catch (IllegalArgumentException ignored) {}
        }
        return name + " — licensed company book";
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
                + " · book handle " + TournamentsManager.money(t.bookHandle));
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
            // 1.0.6 (full-audit FA-T3): the grand-melee FIELD bout has
            // no two-fighter pool and no settlement path ever pays
            // one — refused here with the reason named (the manager's
            // placeBet gate enforces the same rule at execution).
            if (b.bKey.isBlank()) {
                err(p, "That bout has no two-fighter pool — grand melee stakes ride the outright pool; bet the format (§T9).");
                return;
            }
            String targetKey = targetRef.equalsIgnoreCase(b.aName) || targetRef.equals(b.aKey) ? b.aKey
                    : targetRef.equalsIgnoreCase(b.bName) || targetRef.equals(b.bKey) ? b.bKey : targetRef;
            ok(p, manager.placeBet(p, t, "bout", b.id, targetKey, amount));
            return;
        }
        String format = scopeRef.toLowerCase(Locale.ROOT);
        // 1.0.6 (full-audit FA-T1): ONE outright resolution for both
        // legs (EntryMath.resolveOutrightTarget — the rule the GUI
        // chat input walks): name or personKey to the entrant, else
        // a faction key to itself. Pre-1.0.6 this leg stopped at the
        // entrant match and refused the team bet completion offered.
        List<com.argutus.tournaments.logic.EntryMath.EntrantRef> refs = new ArrayList<>();
        for (EntrantRec e : manager.data().entrantsOf(t.id, format))
            refs.add(new com.argutus.tournaments.logic.EntryMath.EntrantRef(
                    e.personName, e.personKey, e.faction == null ? null : e.faction.toString()));
        String targetKey = com.argutus.tournaments.logic.EntryMath.resolveOutrightTarget(refs, targetRef);
        if (targetKey == null) { err(p, "No entrant '" + targetRef + "' in " + format + " (team bets take the faction key)."); return; }
        ok(p, manager.placeBet(p, t, "format", format, targetKey, amount));
    }

    private void bets(Player p) {
        List<StakeRec> mine = manager.data().stakesOfBettor(p.getUniqueId().toString());
        if (mine.isEmpty()) { info(p, "You hold no stakes. The book's ledger is public — /tournament ledger, or the Book panel in the hub (§T9)."); return; }
        for (StakeRec s : mine)
            info(p, s.id + " · " + s.tournamentId + " · " + TournamentsManager.money(s.amount) + " on " + s.targetName + " — " + s.state
                    + (s.state.equals("PAID") ? " (paid " + TournamentsManager.money(s.payout) + ")" : ""));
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
        info(p, "Renown " + TournamentsManager.money(r.points) + " · bouts " + r.boutsWon + "W/" + r.boutsFought + " fought"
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

    private static boolean prefix(String candidate, String typed) {
        return candidate.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT));
    }

    private void tournamentIds(List<String> out, String typed) {
        for (TournamentRec t : manager.data().tournaments) if (prefix(t.id, typed)) out.add(t.id);
    }

    private void factionNames(List<String> out, String typed) {
        if (!manager.factions().available()) return;
        for (var fi : manager.factions().allFactions()) if (prefix(fi.name(), typed)) out.add(fi.name());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            // 1.0.5 (pre-deploy audit PD-07): the info aliases the parser
            // accepts (view/detail) complete too — completion tells the
            // whole truth the parser does.
            for (String s : List.of("help", "upcoming", "board", "past", "call", "enter", "withdraw", "champion", "champions", "bracket",
                    "results", "info", "view", "detail", "bet", "bets", "ledger", "renown", "leaderboard", "bar", "invite", "draw", "start", "suspend", "resume", "cancel", "forfeit", "admin"))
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
            if (List.of("enter", "withdraw", "bracket", "results", "info", "view", "detail", "bet", "bar", "invite", "draw", "start",
                    "suspend", "resume", "cancel", "forfeit").contains(sub)) {
                tournamentIds(out, args[1]);
                return out;
            }
        }
        if (args.length == 3 && (sub.equals("enter") || sub.equals("withdraw"))) {
            TournamentRec t = manager.data().tournamentByRef(args[1]);
            if (t != null) for (String f : t.formats) if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(f);
            return out;
        }
        if (args.length == 3 && sub.equals("admin")) {
            tournamentIds(out, args[2]);
            return out;
        }
        if (args.length == 3 && sub.equals("bet")) {
            TournamentRec t = manager.data().tournamentByRef(args[1]);
            if (t != null) {
                // 1.0.6 (FA-T3): only bouts with a bettable two-fighter
                // pool are offered — the grand-melee FIELD bout's id
                // completed into a stake the book can never settle.
                for (BoutRec b : manager.data().boutsOf(t.id, null))
                    if (com.argutus.tournaments.logic.BookMath.boutPoolBettable(b.state, b.bKey)
                            && b.id.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(b.id);
                for (String f : t.formats) if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(f);
            }
            return out;
        }
        // 1.0.3 (audit V13): the positions the old completer never reached.
        if (sub.equals("champion")) {
            // args: champion <enter|withdraw> <citizen> <tournament> <format>.
            // 1.0.4 (re-audit V13): citizen names complete from the NPCs hook's
            // enumeration of the CALLER's faction (citizenNames — an optional
            // reflective method that degrades to an empty list on NPCs builds
            // without it, so the completion stays honest). Names are offered
            // UNDERSCORED, the stack's token convention: one argument per name
            // however many words it has. 1.0.5 (PD-04): the parser no longer
            // blanket-converts underscores back — it resolves the literal
            // form first and the underscored alternate only as fallback
            // (NameTokens), and the positions past the name complete by
            // following the input rather than assuming fixed slots.
            if (args.length == 3) {
                if (sender instanceof Player cp) {
                    var cf = factionOf(cp);
                    if (cf != null && manager.npcs().available())
                        for (String n : manager.npcs().citizenNames(cf.id())) {
                            String token = NameTokens.encode(n);
                            if (prefix(token, args[2])) out.add(token);
                        }
                }
                return out;
            }
            if (args.length >= 4) {
                // 1.0.5 (pre-deploy audit PD-04): the parser is END-ANCHORED
                // and variable-length, so completion follows the input, not
                // fixed positions. When the penultimate committed token
                // names a tournament, this position is the FORMAT. Otherwise
                // the citizen may still be mid-name: offer the next word of
                // any of the caller's citizens the committed words continue
                // (NameTokens.continuation over the shared word sequence —
                // spaced words and the underscored token read alike). Only
                // when no citizen continues is this the
                // TOURNAMENT position. Pre-1.0.5 fixed positions offered
                // tournament ids against a spaced name's second word and
                // no format completion after a naturally typed name.
                TournamentRec tPrev = manager.data().tournamentByRef(args[args.length - 2]);
                if (tPrev != null) {
                    for (String f : tPrev.formats) if (prefix(f, args[args.length - 1])) out.add(f);
                    return out;
                }
                if (sender instanceof Player cp) {
                    var cf = factionOf(cp);
                    if (cf != null && manager.npcs().available()) {
                        List<String> committed = java.util.Arrays.asList(args).subList(2, args.length - 1);
                        List<String> committedWords = new ArrayList<>();
                        for (String tok : committed) committedWords.addAll(NameTokens.words(tok));
                        java.util.Set<String> offered = new java.util.LinkedHashSet<>();
                        for (String n : manager.npcs().citizenNames(cf.id())) {
                            String cand = NameTokens.continuation(NameTokens.words(n), committedWords, args[args.length - 1]);
                            if (cand != null) offered.add(cand);
                        }
                        out.addAll(offered);
                    }
                }
                if (!out.isEmpty()) return out;
                tournamentIds(out, args[args.length - 1]);
                return out;
            }
            return out;
        }
        if (args.length == 3 && (sub.equals("bar") || sub.equals("invite"))) {
            factionNames(out, args[2]);
            return out;
        }
        if (args.length >= 4 && (sub.equals("bar") || sub.equals("invite"))) {
            // 1.0.10 (flowtrain audit NEW-D): the parser joins every
            // token after the tournament id into the faction name, so
            // a multi-word name completes word by word — the
            // NameTokens continuation the champion completer already
            // uses. Pre-1.0.10 nothing was offered past the first
            // word, so completion stopped short of what the act
            // accepts.
            List<String> committedWords = new ArrayList<>();
            for (String tok : java.util.Arrays.asList(args).subList(2, args.length - 1))
                committedWords.addAll(NameTokens.words(tok));
            if (manager.factions().available()) {
                java.util.Set<String> offered = new java.util.LinkedHashSet<>();
                for (var fi : manager.factions().allFactions()) {
                    String cand = NameTokens.continuation(NameTokens.words(fi.name()), committedWords, args[args.length - 1]);
                    if (cand != null) offered.add(cand);
                }
                out.addAll(offered);
            }
            return out;
        }
        if (args.length == 4 && sub.equals("bet")) {
            // The entrant position: bout fighters when arg 3 named a bout, else the
            // format's entrants by name AND key — team bets take the faction key.
            TournamentRec t = manager.data().tournamentByRef(args[1]);
            if (t != null) {
                BoutRec b = manager.data().boutById(args[2]);
                if (b != null && b.tournamentId.equals(t.id)) {
                    if (prefix(b.aName, args[3])) out.add(b.aName);
                    if (!b.bName.isBlank() && prefix(b.bName, args[3])) out.add(b.bName);
                    // 1.0.6 (full-audit FA-T8): the fighter KEYS complete
                    // too — the parser accepts a bout target by name OR
                    // key (aKey/bKey, incl. npc: citizen ids), and the
                    // format scope already offered name AND key.
                    if (prefix(b.aKey, args[3]) && !out.contains(b.aKey)) out.add(b.aKey);
                    if (!b.bKey.isBlank() && prefix(b.bKey, args[3]) && !out.contains(b.bKey)) out.add(b.bKey);
                } else {
                    String format = args[2].toLowerCase(Locale.ROOT);
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (EntrantRec e : manager.data().entrantsOf(t.id, format)) {
                        if (prefix(e.personName, args[3]) && seen.add(e.personName)) out.add(e.personName);
                        if (prefix(e.personKey, args[3]) && seen.add(e.personKey)) out.add(e.personKey);
                        if (e.faction != null && prefix(e.faction.toString(), args[3]) && seen.add(e.faction.toString())) out.add(e.faction.toString());
                    }
                }
            }
            return out;
        }
        if (sub.equals("call")) {
            // Arg 2 is the GROUNDS NAME — free text, no completions (the old
            // completer wrongly offered formats/flags there, audit V13).
            if (args.length == 2) return out;
            String last = args[args.length - 1];
            String prev = args[args.length - 2].toLowerCase(Locale.ROOT);
            if (prev.equals("--kit")) {
                for (String k : List.of("HOST", "OPEN")) if (prefix(k, last)) out.add(k);
                return out;
            }
            // Inside a --book value (the flag itself, or mid-name past it):
            // the parser now joins the value's tokens (1.0.5, PD-05), so a
            // multi-word company name completes word by word from the
            // caller's own companies, the same continuation rule as names.
            int bookIdx = -1;
            for (int i = 0; i < args.length - 1; i++) if (args[i].equalsIgnoreCase("--book")) bookIdx = i;
            if (bookIdx >= 0) {
                List<String> committed = java.util.Arrays.asList(args).subList(bookIdx + 1, args.length - 1);
                boolean inValue = committed.stream().noneMatch(tok -> tok.startsWith("--")
                        || TournamentsManager.FORMATS.contains(tok.toLowerCase(Locale.ROOT)));
                if (inValue) {
                    if (committed.isEmpty()) {
                        if (prefix("SYSTEM", last)) out.add("SYSTEM");
                        // 1.0.4 (re-audit V10): only the caller's OWN companies
                        // are offered — the scope the call now enforces. Console
                        // callers (the Director) get SYSTEM only, as their calls do.
                        if (sender instanceof Player bp && manager.companies().available())
                            for (var c : manager.companies().companies())
                                if (bp.getUniqueId().equals(c.ceo()) && prefix(c.name(), last)) out.add(c.name());
                    } else if (sender instanceof Player bp && manager.companies().available()) {
                        for (var c : manager.companies().companies()) {
                            if (!bp.getUniqueId().equals(c.ceo())) continue;
                            String cand = NameTokens.continuation(NameTokens.words(c.name()), committed, last);
                            if (cand != null && !out.contains(cand)) out.add(cand);
                        }
                    }
                    return out;
                }
            }
            if (prev.equals("--faction")) { factionNames(out, last); return out; }
            if (prev.equals("--seed")) return out;
            for (String f : TournamentsManager.FORMATS) if (f.startsWith(last.toLowerCase(Locale.ROOT))) out.add(f);
            for (String flag : List.of("--seed", "--fee", "--deathmatch", "--prize", "--kit", "--book", "--faction"))
                if (flag.startsWith(last.toLowerCase(Locale.ROOT))) out.add(flag);
            return out;
        }
        return out;
    }
}
