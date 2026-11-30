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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /letter text command — INTERFACE LAW: full parity with the LettersHub
 * GUI. Every panel has a readout here and every button an equivalent
 * subcommand with the same manager call behind it: compose/send (§L4),
 * dispatch (§L11), inbox/outbox/transit/archive (§L14), read, deliver (§L5.2/§L6.4),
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

    private static String line(LetterRec r) { return LettersManager.describe(r); }

    /** The reader-facing line (§L8.2 fog, 1.0.4): the manager's fogged
     *  description — an intercepted-read letter lists as IN TRANSIT,
     *  never under its real state, exactly as the GUI board renders it. */
    private static String foggedLine(LetterRec r) { return LettersManager.describeFogged(r); }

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
            case "transit" -> { hub.openTransit(p); listWhere(p, "IN_TRANSIT", false); }
            case "archive" -> { hub.openArchive(p); listArchive(p); }
            case "send" -> send(p, args);
            case "dispatch" -> dispatchDraft(p, args);
            case "discard" -> discardDraftCmd(p, args);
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
        info(s, " compose · send <player|faction:name> [tier] [instrument] [via:<channel>] [escort:<0..1>] [seal|noseal] [final] [terms: ...] [body: ...] · inbox · outbox · transit · archive");
        info(s, " send target: a bare name reaches the player of that name first; faction:<name> always addresses the faction — its full name follows the prefix, spaces included.");
        info(s, " dispatch <id> [via:<channel>] [escort:<0..1>] [seal|noseal] · discard <id> · read <id> · deliver · seal [mark...] · mailbox · desk · countersign <id> · decline <id> · decoy <id>");
        info(s, " admin status|trace <id>|void <id>|deliver <id>|daily (op/RCON)");
        info(s, "Instant diplomacy is untouched (§L0): /f war stays instant; add 'letter' there for the carried form.");
    }

    // ------------------------------------------------------------ compose/send (§L4)

    /** /letter send <player|faction:name> [options] [your words...] — the FULL
     *  composer surface (§L14 parity, 1.0.2): tier, instrument, via:<channel>,
     *  escort:<0..1>, seal|noseal, final, terms:/body: word sinks (SendParse).
     *  Or, holding a written book, /letter send <target> adopts the book's
     *  text (§L4). Defaults match the composer's: NPC courier, no escort,
     *  sealed exactly when Tier 1+ forces it.
     *
     *  TARGET GRAMMAR (1.0.5, full-audit FA-1 — the pure TargetParse):
     *  a bare name resolves as it always has — an online player of that
     *  exact name first, else the faction of that exact name. The
     *  faction: form always addresses a faction, its name resolved by
     *  longest match over the following words (multi-word names work),
     *  so a faction named identically to an online player — unaddressable
     *  by text before, its letters silently delivered to the player — is
     *  reachable exactly as the GUI picker reaches it. A bare-name
     *  collision still delivers to the player, but no longer silently:
     *  the dispatch is followed by a notice naming the faction: syntax. */
    private void send(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter send <player|faction:name> [tier] [instrument] [via:<channel>] [escort:<0..1>] [seal|noseal] [final] [terms: ...] [body: ...]"); return; }
        String target = args[1];
        String recipientKey, recipientName;
        UUID recipientFaction = null;
        int optionsFrom = 2; // first args index the SendParse leg reads
        boolean collision = false; // bare name matched BOTH a player and a faction
        if (com.argutus.letters.logic.TargetParse.isFactionForm(target)) {
            // The faction form: the name may span words — longest match
            // over the real faction list consumes exactly the name's
            // words and leaves the rest as send options (TargetParse).
            List<String> words = new ArrayList<>();
            String first = com.argutus.letters.logic.TargetParse.prefixRemainder(target);
            boolean firstIsWord = !first.isEmpty();
            if (firstIsWord) words.add(first);
            for (int i = 2; i < args.length; i++) words.add(args[i]);
            FactionsHook.FactionInfo rf = null;
            int matched = 0;
            if (manager.factions().available() && !words.isEmpty()) {
                matched = com.argutus.letters.logic.TargetParse.matchWords(words,
                        n -> manager.factions().byName(n) != null);
                if (matched > 0) rf = manager.factions().byName(String.join(" ", words.subList(0, matched)));
            }
            if (rf == null) {
                err(p, words.isEmpty() ? "Usage: /letter send faction:<name> — the faction's full name follows the prefix."
                        : "No faction named '" + String.join(" ", words) + "'. (faction:<name> addresses a faction; a bare name reaches the player of that name first.)");
                return;
            }
            recipientKey = "faction:" + rf.id(); recipientName = rf.name(); recipientFaction = rf.id();
            // Name words live in args[1..matched] (or args[2..matched+1]
            // when the prefix stood alone) — options start after them.
            optionsFrom = firstIsWord ? matched + 1 : matched + 2;
        } else {
            Player rp = Bukkit.getPlayerExact(target);
            FactionsHook.FactionInfo rf = manager.factions().available() ? manager.factions().byName(target) : null;
            if (rp != null) { recipientKey = rp.getUniqueId().toString(); recipientName = rp.getName(); collision = rf != null; }
            else if (rf != null) { recipientKey = "faction:" + rf.id(); recipientName = rf.name(); recipientFaction = rf.id(); }
            else { err(p, "No player or faction named '" + target + "'."); return; }
        }
        com.argutus.letters.logic.SendParse.Result opt =
                com.argutus.letters.logic.SendParse.parse(List.of(args).subList(optionsFrom, args.length));
        StringBuilder words = new StringBuilder(opt.body());
        // §L3 gates FIRST (1.0.6, GUI-flow L2) — the manager's, shared
        // with the GUI leg: a refused send has consumed NOTHING.
        String gate = manager.composeRefusal(p, opt.tier(), opt.instrument(), recipientFaction);
        if (!gate.isEmpty()) { err(p, gate); return; }
        // §L4: handing a written book to the dispatch flow — its text
        // becomes the sender's words ONLY into a blank page, and the
        // book is consumed ONLY when adopted (LetterRules.
        // bookTextAdopted, 1.0.6). Typed words win; the book is kept.
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType() == org.bukkit.Material.WRITTEN_BOOK && manager.letterIdOf(hand).isEmpty()
                && hand.getItemMeta() instanceof org.bukkit.inventory.meta.BookMeta bm && !bm.getPages().isEmpty()) {
            String bookText = String.join("\n", bm.getPages());
            if (com.argutus.letters.logic.LetterRules.bookTextAdopted(words.toString(), bookText)) {
                words.append(bookText);
                hand.setAmount(hand.getAmount() - 1);
            } else {
                info(p, "Your typed words win — the held book is NOT consumed (§L4).");
            }
        }
        LetterRec rec = manager.createDraft(p, opt.tier(), opt.instrument(), opt.fin(), recipientKey, recipientName,
                recipientFaction, opt.terms(), words.toString());
        // §L11 (1.0.6, GUI-flow L3): a faction's Tier 2 instrument is
        // dispatched by its leader alone — a non-leader's send lands
        // in the outbox as a draft awaiting the leader, as the GUI
        // composer's does.
        if (manager.tier2LeaderGate(p, opt.tier())) {
            ok(p, "Drafted " + rec.id + " into the outbox — a Tier 2 instrument is dispatched by the faction's"
                    + " LEADER alone (§L11); it awaits them there.");
            return;
        }
        boolean sealed = Boolean.TRUE.equals(opt.sealed()) || opt.tier() >= 1;
        String carrier = opt.channel() == LetterMath.Channel.PLAYER_CARRIER ? p.getUniqueId().toString() : "";
        String e = manager.dispatch(p, rec, opt.channel(), carrier, sealed, opt.escort());
        if (!e.isEmpty()) { err(p, e); return; }
        if (opt.channel() == LetterMath.Channel.PLAYER_CARRIER) p.getInventory().addItem(manager.makeBook(rec));
        // The fee is named in the success line (1.0.6, GUI-flow L1),
        // and a hand-carried letter names its errand (S8).
        String feeNote = opt.channel() == LetterMath.Channel.CONTRACT_COURIER
                ? " Fee: " + com.argutus.letters.gui.LettersHub.fmtFee(manager.courierFeeFor(rec.distanceBlocks, rec.tier)) + " (§L5.3)." : "";
        ok(p, "Dispatched " + rec.id + " via " + rec.channel + " — expected " + LettersManager.when(rec.expectedMillis)
                + " (a band, not a promise, §L4)." + feeNote);
        if (opt.channel() == LetterMath.Channel.PLAYER_CARRIER)
            info(p, "The book is in your inventory — carry it yourself and right-click the recipient, an officer"
                    + " of their faction, their mailbox or their post desk to deliver (§L6.4).");
        // FA-1 (1.0.5): a bare name that also names a faction delivered
        // to the player, as it always has — but the collision is named,
        // with the syntax that reaches the faction, never silent.
        if (collision) info(p, "Note: a faction named '" + target + "' also exists — this letter went to the player. "
                + "/letter send faction:" + target + " addresses the faction.");
    }

    /** /letter dispatch <id> [via:<channel>] [escort:<0..1>] [seal|noseal] —
     *  the text twin of the GUI draft dispatch panel (§L11): a stored
     *  draft leaves by the carrier, seal and escort the sender
     *  chooses, through the identical manager call and the identical
     *  §L11 refusal the panel's dispatch runs (1.0.8, audit-fix
     *  NEW-3 — before this pass the text leg hard-wired the panel's
     *  starting values). With no options the defaults are those
     *  starting values: NPC courier, sealed exactly when the tier
     *  forces it, no escort. The option tokens are SendParse's — one
     *  token law for send and dispatch alike. */
    private void dispatchDraft(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter dispatch <id> [via:<channel>] [escort:<0..1>] [seal|noseal]"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null || !"DRAFT".equals(rec.state)) { err(p, "No draft under that id."); return; }
        // §L11 (1.0.6): the manager's one refusal rule — the dispatch
        // act is the sender's alone, and a Tier 2 instrument's is the
        // LEADER's — serves every dispatch surface.
        String gate = manager.dispatchRefusal(p, rec);
        if (!gate.isEmpty()) { err(p, gate); return; }
        com.argutus.letters.logic.SendParse.DispatchOptions opt =
                com.argutus.letters.logic.SendParse.dispatchOptions(List.of(args).subList(2, args.length));
        boolean sealed = Boolean.TRUE.equals(opt.sealed()) || rec.tier >= 1;
        String carrier = opt.channel() == LetterMath.Channel.PLAYER_CARRIER ? p.getUniqueId().toString() : "";
        String e = manager.dispatch(p, rec, opt.channel(), carrier, sealed, opt.escort());
        if (!e.isEmpty()) { err(p, e); return; }
        if (opt.channel() == LetterMath.Channel.PLAYER_CARRIER) p.getInventory().addItem(manager.makeBook(rec));
        // The fee and the hand-carry errand are named in the success
        // lines, exactly as at send and on the panel (1.0.6, L1/S8).
        String feeNote = opt.channel() == LetterMath.Channel.CONTRACT_COURIER
                ? " Fee: " + LettersHub.fmtFee(manager.courierFeeFor(rec.distanceBlocks, rec.tier)) + " (§L5.3)." : "";
        ok(p, "Dispatched " + rec.id + " via " + rec.channel + ". Expected " + LettersManager.when(rec.expectedMillis)
                + " — a band, not a promise (§L4)." + feeNote);
        if (opt.channel() == LetterMath.Channel.PLAYER_CARRIER)
            info(p, "The book is in your inventory — carry it yourself and right-click the recipient, an officer"
                    + " of their faction, their mailbox or their post desk to deliver (§L6.4).");
    }

    /** /letter discard <id> (1.0.6, GUI-flow S7): the text twin of the
     *  draft panel's discard — a stored draft is thrown away through
     *  the manager's one act, sender-party gated like dispatch. */
    private void discardDraftCmd(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter discard <id>"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null || !"DRAFT".equals(rec.state)) { err(p, "No draft under that id."); return; }
        String e = manager.discardDraft(p, rec);
        if (!e.isEmpty()) { err(p, e); return; }
        ok(p, "Draft " + rec.id + " discarded — it will never be sent.");
    }

    // ------------------------------------------------------------ reads

    // Party predicates are the manager's (§L14, 1.0.2) — this class keeps
    // no gate of its own. The list loops ask ONE GateView per list
    // (1.0.9): the same manager gates, with the viewer's faction ranks
    // read once per faction instead of twice per record (logic/RankMemo).

    private void listInbox(Player p) {
        LettersManager.GateView gates = manager.gateView(p);
        for (LetterRec r : manager.data().letters) {
            if (!"DELIVERED".equals(r.state) || !gates.isParty(r)) continue;
            // PD-4 (1.0.4): the delivered time and the answered status
            // ride the text line too — the same record reads the GUI
            // inbox lore prints (deliveredMillis, answered, canAnswer).
            String status = r.answered ? " · answered"
                    : r.tier == 2 ? (gates.canAnswer(r)
                            ? " · awaiting your countersign (/letter countersign " + r.id + ")"
                            : " · awaiting the recipient's countersign")
                    : "";
            info(p, line(r) + " · delivered " + LettersManager.when(r.deliveredMillis) + status);
        }
    }

    /** senderOnly lists the viewer's own dispatches/drafts (the Outbox —
     *  the `mine` parameter is honored since 1.0.2); otherwise any party. */
    private void listWhere(Player p, String state, boolean senderOnly) {
        LettersManager.GateView gates = manager.gateView(p);
        for (LetterRec r : manager.data().letters) {
            boolean match = r.state.equals(state) || (state.equals("IN_TRANSIT") && "INTERCEPTED_READ".equals(r.state));
            boolean visible = senderOnly ? gates.isSenderParty(r) : gates.isParty(r);
            // §L8.2 fog (1.0.4): an intercepted-read letter shows IN
            // TRANSIT, nothing more — the fogged line, as the GUI board
            // renders it; the verbatim line never prints here.
            if (match && visible)
                info(p, foggedLine(r) + ("IN_TRANSIT".equals(state) ? " · expected " + LettersManager.when(r.expectedMillis) : ""));
        }
    }

    private void listArchive(Player p) {
        // §L3 (1.0.8, audit-fix NEW-2): membership is the manager's
        // finished-record rule (inArchive) and the line is the FOGGED
        // one — the archive no longer lists a letter still on the
        // road, nor names an interception §L8.2 hides, on either leg.
        LettersManager.GateView gates = manager.gateView(p);
        for (LetterRec r : manager.data().letters)
            if (gates.inArchive(r)) info(p, foggedLine(r));
    }

    private void read(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter read <id>"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null) { err(p, "No live record under that id — a book without one is just a book (§L2)."); return; }
        // The read act itself — gates, seal-breaking, book claim, print —
        // is the manager's ONE implementation, shared with the GUI (§L14).
        manager.readLetter(p, rec);
    }

    // ------------------------------------------------------------ seal / mailbox / desk

    private void seal(Player p, String[] args) {
        if (args.length >= 2) {
            FactionsHook.FactionInfo f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
            String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
            String mark = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
            com.argutus.letters.model.SealRec old = manager.data().sealOf(ownerKey);
            manager.registerSeal(ownerKey, mark, "");
            // The replacement is reported, not silent (1.0.6, S11).
            if (old != null && !old.mark.isEmpty() && !old.mark.equals(mark))
                ok(p, "Seal registered (§L9.1): " + mark + " — replaces '" + old.mark
                        + "' for future letters; letters already sent keep the mark they carry.");
            else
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
        // The designation act — faction + officer gate included — is the
        // manager's, shared with the hub's Post desk button (§L14, 1.0.2).
        FactionsHook.FactionInfo f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
        String e = manager.designateDesk(p);
        if (!e.isEmpty()) { err(p, e); return; }
        ok(p, "Post desk designated for " + (f != null ? f.name() : "your faction") + " — deliveries land in that chest (§L6.4).");
    }

    // ------------------------------------------------------------ countersign / decline / decoy

    private void countersign(Player p, String[] args, boolean sign) {
        if (args.length < 2) { err(p, "Usage: /letter " + (sign ? "countersign" : "decline") + " <id>"); return; }
        LetterRec rec = manager.data().byId(args[1]);
        if (rec == null) { err(p, "No delivered instrument under that id."); return; }
        // The §L10.1 recipient gate lives in the manager (1.0.2) — this
        // leg and the GUI's instrument panel inherit the identical check.
        String e = sign ? manager.countersign(p, rec) : manager.decline(p, rec);
        if (e.isEmpty()) ok(p, (sign ? "Countersigned " : "Declined ") + rec.id + " — law reads the record (§L10.1).");
        else err(p, e);
    }

    private void decoy(Player p, String[] args) {
        if (args.length < 2) { err(p, "Usage: /letter decoy <dispatch-id>"); return; }
        LetterRec parent = manager.data().byId(args[1]);
        // The fee is computed before the act and named in the success
        // line (1.0.6, GUI-flow S10) — the decoy never surprises.
        double fee = parent != null ? manager.decoyFeePreview(p, parent) : 0;
        String e = manager.dispatchDecoy(p, parent);
        if (e.isEmpty()) ok(p, "Decoy dispatched — fee " + com.argutus.letters.gui.LettersHub.fmtFee(fee)
                + " (§L8.4). An intercept spent on it is spent.");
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
                ok(sender, line(rec) + " · dispatched " + LettersManager.when(rec.dispatchMillis) + " · expected " + LettersManager.when(rec.expectedMillis)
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
        List<String> subs = List.of("help", "compose", "send", "dispatch", "discard", "inbox", "outbox", "transit", "archive",
                "read", "deliver", "seal", "mailbox", "desk", "countersign", "decline", "decoy", "admin");
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : subs) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("read") || sub.equals("countersign") || sub.equals("decline")
                || sub.equals("decoy") || sub.equals("dispatch") || sub.equals("discard"))) {
            for (LetterRec r : manager.data().letters) if (r.id.startsWith(args[1])) out.add(r.id);
        }
        if (args.length == 2 && sub.equals("send")) {
            for (Player pl : Bukkit.getOnlinePlayers()) if (pl.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(pl.getName());
            if (manager.factions().available()) for (FactionsHook.FactionInfo f : manager.factions().factions()) {
                if (f.name().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(f.name());
                // FA-1 (1.0.5): the faction: form completes too — it is
                // the only text address for a faction whose name an
                // online player also carries, so it must be findable
                // here, both from a bare partial and past the prefix.
                String prefixed = com.argutus.letters.logic.TargetParse.FACTION_PREFIX + f.name();
                if (prefixed.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(prefixed);
            }
        }
        if (args.length == 2 && sub.equals("admin")) {
            for (String s : List.of("status", "trace", "void", "deliver", "daily")) if (s.startsWith(args[1])) out.add(s);
        }
        if (args.length == 3 && sub.equals("admin")) {
            for (LetterRec r : manager.data().letters) if (r.id.startsWith(args[2])) out.add(r.id);
        }
        // §L14 (1.0.8): the dispatch options complete after the id —
        // the draft-dispatch parser reads the same carrier / escort /
        // seal tokens as send (SendParse.dispatchOptions).
        if (args.length >= 3 && sub.equals("dispatch")) {
            String partial = args[args.length - 1].toLowerCase(Locale.ROOT);
            for (String s : com.argutus.letters.logic.SendParse.dispatchCompletions())
                if (s.toLowerCase(Locale.ROOT).startsWith(partial)) out.add(s);
        }
        // §L14 (1.0.2): the send parser is position-free, so its tokens
        // complete at EVERY option position — `final` included (V17).
        if (args.length >= 3 && sub.equals("send")) {
            String partial = args[args.length - 1].toLowerCase(Locale.ROOT);
            for (String s : com.argutus.letters.logic.SendParse.completions())
                if (s.toLowerCase(Locale.ROOT).startsWith(partial)) out.add(s);
        }
        return out;
    }
}
