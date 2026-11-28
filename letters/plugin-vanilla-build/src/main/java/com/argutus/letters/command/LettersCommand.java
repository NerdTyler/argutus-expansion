package com.argutus.letters.command;

import com.argutus.letters.LettersManager;
import com.argutus.letters.gui.LettersHub;
import com.argutus.letters.hook.FactionsHook;
import com.argutus.letters.logic.LetterMath;
import com.argutus.letters.model.LetterRec;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /letter text command — INTERFACE LAW: full parity with the LettersHub
 * GUI. Every panel has a readout here and every button an equivalent
 * subcommand with the same manager call behind it: compose/send (§L4),
 * inbox/outbox/transit/archive (§L14), read, deliver (§L5.2/§L6.4),
 * seal (§L9), mailbox + post desk (§L6.4), countersign/decline
 * (§L10.1), decoy (§L8.4). Admin subcommands (argutusletters.admin /
 * console, RCON) cover status, trace and void IN ADDITION — never
 * instead. An admin-forced delivery is logged and Annals-exempt,
 * flagged in the record as carried by the gods (§L14).
 *
 * Replies are prefixed §e[Letters] (results) / §c[Letters] (errors).
 */
public final class LettersCommand implements CommandExecutor, TabCompleter {

    private final LettersHub hub;
    private final LettersManager manager;

    public LettersCommand(LettersHub hub, LettersManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    private static void ok(CommandSender s, String msg) { s.sendMessage("§e[Letters] " + msg); }
    private static void err(CommandSender s, String msg) { s.sendMessage("§c[Letters] " + msg); }
    private static void info(CommandSender s, String msg) { s.sendMessage("§7[Letters] " + msg); }

    private static String when(long ms) {
        return ms <= 0 ? "—" : new SimpleDateFormat("MMM d HH:mm").format(new Date(ms));
    }

    private static String line(LetterRec r) {
        return r.id + " · T" + r.tier + (r.tier == 2 ? " " + r.instrument : "") + " · "
                + r.senderName + " → " + r.recipientName + " · " + r.state
                + " · seal " + r.sealState.toLowerCase(Locale.ROOT) + " · via " + r.channel;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) hub.openHub(p);
            else help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) { err(sender, "That path is for players; console uses /letter admin ..."); return true; }
        switch (sub) {
            case "help" -> help(sender);
            case "compose" -> hub.openCompose(p);
            case "inbox" -> { hub.openInbox(p); listInbox(p); }
            case "outbox" -> { hub.openOutbox(p); listWhere(p, "DRAFT", true); }
            case "transit" -> { hub.openTransit(p); listWhere(p, "IN_TRANSIT", true); }
            case "archive" -> { hub.openArchive(p); listArchive(p); }
            case "send" -> send(p, args);
            case "read" -> read(p, args);
            case "deliver" -> { String e = manager.deliverHeldBook(p); if (e.isEmpty()) ok(p, "Delivered — the record has flipped (§L6.4)."); else err(p, e); }
            case "seal" -> seal(p, args);
            case "mailbox" -> mailbox(p);
            case "desk" -> desk(p);
            case "countersign" -> countersign(p, args, true);
            case "decline" -> countersign(p, args, false);
            case "decoy" -> decoy(p, args);
            default -> { err(p, "Unknown subcommand — /letter help."); }
        }
        return true;
    }

    private void help(CommandSender s) {
        info(s, "/letter — the hub (GUI). Text parity (§L14):");
        info(s, " compose · send <player|faction> [tier] [instrument] [words...] · inbox · outbox · transit · archive");
        info(s, " read <id> · deliver · seal [mark...] · mailbox · desk · countersign <id> · decline <id> · decoy <id>");
        info(s, " admin status|trace <id>|void <id>|deliver <id>|daily (op/RCON)");
        info(s, "Instant diplomacy is untouched (§L0): /f war stays instant; add 'letter' there for the carried form.");
    }

    // ------------------------------------------------------------ compose/send (§L4)

    /** /letter send <player|faction-name> [tier 0|1|2] [instrument] [your words...]
     *  — or, holding a written book, /letter send <target> adopts the book's text (§L4). */
    private void send(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter send <player|faction> [tier] [instrument] [words...]"); return; }
        String target = args[1];
        String recipientKey, recipientName;
        UUID recipientFaction = null;
        Player rp = Bukkit.getPlayerExact(target);
        FactionsHook.FactionInfo rf = manager.factions().available() ? manager.factions().byName(target) : null;
        if (rp != null) { recipientKey = rp.getUniqueId().toString(); recipientName = rp.getName(); }
        else if (rf != null) { recipientKey = "faction:" + rf.id(); recipientName = rf.name(); recipientFaction = rf.id(); }
        else { err(p, "No player or faction named '" + target + "'."); return; }
        int tier = 0; String instrument = "NONE"; boolean fin = false;
        StringBuilder words = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            String a = args[i];
            if (a.equals("0") || a.equals("1") || a.equals("2")) tier = Integer.parseInt(a);
            else if (a.equalsIgnoreCase("final")) fin = true;
            else if (List.of("DECLARATION", "ULTIMATUM", "TREATY", "PEACE_OFFER", "RANSOM", "ALLIANCE_RATIFICATION")
                    .contains(a.toUpperCase(Locale.ROOT))) { instrument = a.toUpperCase(Locale.ROOT); tier = 2; }
            else { if (words.length() > 0) words.append(' '); words.append(a); }
        }
        // §L4: handing a written book to the dispatch flow — its text becomes the sender's words.
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType() == org.bukkit.Material.WRITTEN_BOOK && manager.letterIdOf(hand).isEmpty()
                && hand.getItemMeta() instanceof org.bukkit.inventory.meta.BookMeta bm && !bm.getPages().isEmpty()) {
            if (words.length() == 0) words.append(String.join("\n", bm.getPages()));
            hand.setAmount(hand.getAmount() - 1);
        }
        if (tier >= 1 && manager.factions().available() && manager.factions().factionOf(p.getUniqueId()) == null) {
            err(p, "Tier 1+ is sent in a faction's name (§L3) — you are factionless.");
            return;
        }
        if (tier == 2 && recipientFaction == null && !"RANSOM".equals(instrument)) {
            err(p, "Instruments of state are addressed to factions (§L3).");
            return;
        }
        LetterRec rec = manager.createDraft(p, tier, instrument, fin, recipientKey, recipientName,
                recipientFaction, "", words.toString());
        LetterMath.Channel channel = tier == 2 ? LetterMath.Channel.NPC_COURIER : LetterMath.Channel.CONTRACT_COURIER;
        String e = manager.dispatch(p, rec, channel, "", tier >= 1, 0);
        if (!e.isEmpty()) { err(p, e); return; }
        ok(p, "Dispatched " + rec.id + " via " + rec.channel + " — expected " + when(rec.expectedMillis)
                + " (a band, not a promise, §L4). Fee/route per the board (§L5.3).");
    }

    // ------------------------------------------------------------ reads

    private boolean addressedOrMine(Player p, LetterRec r) {
        if (p.getUniqueId().toString().equals(r.recipientKey) || p.getUniqueId().toString().equals(r.senderKey)) return true;
        if (!manager.factions().available()) return false;
        if (r.recipientFaction != null && manager.factions().rankOf(r.recipientFaction, p.getUniqueId()) >= 2) return true;
        return r.senderFaction != null && manager.factions().rankOf(r.senderFaction, p.getUniqueId()) >= 1;
    }

    private void listInbox(Player p) {
        for (LetterRec r : manager.data().letters)
            if ("DELIVERED".equals(r.state) && addressedOrMine(p, r)) info(p, line(r));
    }

    private void listWhere(Player p, String state, boolean mine) {
        for (LetterRec r : manager.data().letters) {
            boolean match = r.state.equals(state) || (state.equals("IN_TRANSIT") && "INTERCEPTED_READ".equals(r.state));
            // §L8.2 fog: an intercepted-read letter shows its sender IN TRANSIT, nothing more.
            if (match && addressedOrMine(p, r))
                info(p, line(r) + ("IN_TRANSIT".equals(state) ? " · expected " + when(r.expectedMillis) : ""));
        }
    }

    private void listArchive(Player p) {
        for (LetterRec r : manager.data().letters)
            if (r.tier >= 1 && addressedOrMine(p, r)) info(p, line(r));
    }

    private void read(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter read <id>"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null) { err(p, "No live record under that id — a book without one is just a book (§L2)."); return; }
        boolean party = addressedOrMine(p, rec);
        // §L9.2: a non-party opening a sealed in-transit letter breaks the seal; the RECORD knows.
        if (!party && "INTACT".equals(rec.sealState)
                && ("IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state))) {
            manager.breakSeal(rec, p.getName());
            info(p, "You broke the seal. The record knows, and §L9.3 will run at delivery.");
        }
        if ("DELIVERED".equals(rec.state) && party) manager.claimBook(p, rec);
        ok(p, line(rec));
        if (rec.tier == 2 && !rec.terms.isEmpty()) info(p, rec.terms.replace("\n", " "));
        if (!rec.bodyText.isEmpty()) p.sendMessage("§f" + rec.bodyText);
        if (rec.deadlineMillis > 0 && "ULTIMATUM".equals(rec.instrument))
            info(p, "Deadline: " + when(rec.deadlineMillis) + (rec.finalUltimatum ? " (FINAL — §L10.2)" : ""));
    }

    // ------------------------------------------------------------ seal / mailbox / desk

    private void seal(Player p, String[] args) {
        if (args.length >= 2) {
            FactionsHook.FactionInfo f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
            String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
            String mark = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
            manager.registerSeal(ownerKey, mark, "");
            ok(p, "Seal registered (§L9.1): " + mark);
            return;
        }
        hub.openSeal(p);
        FactionsHook.FactionInfo f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
        info(p, "Your mark: " + manager.sealMarkFor(f != null ? "faction:" + f.id() : p.getUniqueId().toString(),
                f != null ? f.name() : p.getName()) + " — tamper evidence, not magic (§L9).");
    }

    private void mailbox(Player p) {
        Block b = p.getTargetBlockExact(6);
        if (b != null && b.getState() instanceof org.bukkit.block.Container) {
            manager.data().mailboxes.put(p.getUniqueId().toString(), LettersManager.locString(b.getLocation()));
            manager.save();
            ok(p, "Mailbox designated — one per player (§L6.4).");
        } else {
            hub.openMailbox(p);
            String cur = manager.data().mailboxes.get(p.getUniqueId().toString());
            info(p, "Mailbox: " + (cur == null ? "none — look at a chest and run this again." : cur));
        }
    }

    private void desk(Player p) {
        FactionsHook.FactionInfo f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
        if (f == null) { err(p, "Post desks belong to factions (§L5.1)."); return; }
        if (manager.factions().rankOf(f.id(), p.getUniqueId()) < 2) { err(p, "Officers designate the post desk."); return; }
        Block b = p.getTargetBlockExact(6);
        if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) {
            err(p, "Look at the chest that is your faction's post desk.");
            return;
        }
        manager.data().deskChests.put(f.id().toString(), LettersManager.locString(b.getLocation()));
        manager.save();
        ok(p, "Post desk designated for " + f.name() + " — deliveries land in that chest (§L6.4).");
    }

    // ------------------------------------------------------------ countersign / decline / decoy

    private void countersign(Player p, String[] args, boolean sign) {
        if (args.length < 2) { err(p, "Usage: /letter " + (sign ? "countersign" : "decline") + " <id>"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null || !"DELIVERED".equals(rec.state)) { err(p, "No delivered instrument under that id."); return; }
        if (!addressedOrMine(p, rec) || p.getUniqueId().toString().equals(rec.senderKey)) {
            err(p, "The countersign is the RECIPIENT's seal (§L10.1).");
            return;
        }
        String e = sign ? manager.countersign(p, rec) : manager.decline(p, rec);
        if (e.isEmpty()) ok(p, (sign ? "Countersigned " : "Declined ") + rec.id + " — law reads the record (§L10.1).");
        else err(p, e);
    }

    private void decoy(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter decoy <dispatch-id>"); return; }
        LetterRec parent = manager.data().byId(args[1]);
        String e = manager.dispatchDecoy(p, parent);
        if (e.isEmpty()) ok(p, "Decoy dispatched — an intercept spent on it is spent (§L8.4).");
        else err(p, e);
    }

    // ------------------------------------------------------------ admin / RCON (§L14)

    private boolean admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("argutusletters.admin") && !(sender instanceof org.bukkit.command.ConsoleCommandSender)) {
            err(sender, "Admin path is op/RCON only.");
            return true;
        }
        if (args.length < 2) { info(sender, "admin status|trace <id>|void <id>|deliver <id>|daily"); return true; }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "status" -> {
                long transit = manager.data().letters.stream()
                        .filter(r -> "IN_TRANSIT".equals(r.state) || "INTERCEPTED_READ".equals(r.state)).count();
                ok(sender, "letters=" + manager.data().letters.size() + " inTransit=" + transit
                        + " seals=" + manager.data().seals.size()
                        + " factionsHook=" + manager.factions().available()
                        + " crownHook=" + manager.crown().available()
                        + " faithHook=" + manager.faith().available()
                        + " npcsHook=" + manager.npcs().available()
                        + " lastDaily=" + manager.data().lastDailyDate);
            }
            case "trace" -> {
                if (args.length < 3) { err(sender, "Usage: /letter admin trace <id>"); return true; }
                LetterRec rec = manager.data().byId(args[2]);
                if (rec == null) { err(sender, "No record " + args[2]); return true; }
                ok(sender, line(rec) + " · dispatched " + when(rec.dispatchMillis) + " · expected " + when(rec.expectedMillis)
                        + " · route " + rec.routeSummary + " · " + String.format(Locale.US, "%.0f", rec.distanceBlocks) + " blocks"
                        + " · honorVoided=" + rec.honorVoided + " bonusGranted=" + rec.bonusGranted
                        + " adminForced=" + rec.adminForced + " warPair=" + rec.warPair);
            }
            case "void" -> {
                if (args.length < 3) { err(sender, "Usage: /letter admin void <id>"); return true; }
                LetterRec rec = manager.data().byId(args[2]);
                if (rec == null) { err(sender, "No record " + args[2]); return true; }
                if ("IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state)) rec.state = "LOST";
                rec.honorVoided = true;
                manager.data().appendLedger("ADMIN_VOID|" + rec.id + "|" + sender.getName());
                manager.save();
                ok(sender, rec.id + " voided (record kept — the law remembers a letter existed, §L2).");
            }
            case "deliver" -> {
                if (args.length < 3) { err(sender, "Usage: /letter admin deliver <id>"); return true; }
                LetterRec rec = manager.data().byId(args[2]);
                if (rec == null) { err(sender, "No record " + args[2]); return true; }
                // §L14: never a silent delivery — logged, Annals-exempt, flagged carried by the gods.
                boolean was = "IN_TRANSIT".equals(rec.state) || "INTERCEPTED_READ".equals(rec.state);
                if (!was) { err(sender, rec.id + " is not in transit."); return true; }
                rec.state = "IN_TRANSIT"; // deliver() runs the one legal step from here
                boolean done = manager.deliver(rec, true);
                manager.data().appendLedger("ADMIN_DELIVER|" + rec.id + "|" + sender.getName() + "|carried by the gods");
                manager.save();
                ok(sender, done ? rec.id + " delivered by staff hand — logged, Annals-exempt (§L14)." : "Delivery refused by the state machine.");
            }
            case "daily" -> { manager.runDaily(); manager.save(); ok(sender, "Daily cycle run (expiries, offer lapses)."); }
            default -> err(sender, "admin status|trace <id>|void <id>|deliver <id>|daily");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> subs = List.of("help", "compose", "send", "inbox", "outbox", "transit", "archive",
                "read", "deliver", "seal", "mailbox", "desk", "countersign", "decline", "decoy", "admin");
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : subs) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("read") || sub.equals("countersign") || sub.equals("decline") || sub.equals("decoy"))) {
            for (LetterRec r : manager.data().letters) if (r.id.startsWith(args[1])) out.add(r.id);
        }
        if (args.length == 2 && sub.equals("send")) {
            for (Player pl : Bukkit.getOnlinePlayers()) if (pl.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(pl.getName());
            if (manager.factions().available()) for (FactionsHook.FactionInfo f : manager.factions().factions())
                if (f.name().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(f.name());
        }
        if (args.length == 2 && sub.equals("admin")) {
            for (String s : List.of("status", "trace", "void", "deliver", "daily")) if (s.startsWith(args[1])) out.add(s);
        }
        if (args.length == 3 && sub.equals("admin")) {
            for (LetterRec r : manager.data().letters) if (r.id.startsWith(args[2])) out.add(r.id);
        }
        if (args.length == 3 && sub.equals("send")) {
            for (String s : List.of("0", "1", "2", "DECLARATION", "ULTIMATUM", "TREATY", "PEACE_OFFER", "RANSOM", "ALLIANCE_RATIFICATION"))
                if (s.startsWith(args[2].toUpperCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }
}
