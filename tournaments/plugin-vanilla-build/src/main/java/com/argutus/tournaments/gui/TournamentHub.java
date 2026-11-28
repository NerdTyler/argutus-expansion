package com.argutus.tournaments.gui;

import com.argutus.tournaments.TournamentsManager;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.logic.GamblingGate;
import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.EntrantRec;
import com.argutus.tournaments.model.RenownRec;
import com.argutus.tournaments.model.StakeRec;
import com.argutus.tournaments.model.TournamentRec;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /tournament GUI hub — the TOURNAMENT BOARD (SPEC §T14 + the
 * INTERFACE LAW: the GUI is the primary surface; the /tournament
 * text command carries full parity — every panel here has a
 * subcommand twin, every button a typed equivalent).
 *
 * Panels: Upcoming (every called tournament), the tournament
 * detail (Enter with fees shown before confirm, Champions,
 * Bracket live state, the Book, Results), Renown (your record;
 * any person's by search), the host's Call wizard (grounds, date,
 * formats, seed, entry mode, prize toggles — each step showing
 * its treasury cost before confirm) and Manage (barred list,
 * invitations, suspend/resume, cancel with its refund math shown
 * before confirm, start next bout, draw brackets).
 *
 * Structure mirrors JusticeHub/CrownHub: title prefix, viewOf /
 * slotActions maps, begin()/act() helpers, a back button, chat
 * capture for free-text inputs. All state changes go through
 * TournamentsManager — this class renders and dispatches.
 */
public final class TournamentHub implements Listener {
    private static final String T = "§8Argutus Tournaments";
    private final TournamentsManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    private final Map<UUID, String> pendingInput = new HashMap<>();
    private final Map<UUID, String> selectedTournament = new HashMap<>();
    private final Map<UUID, CallDraft> callDrafts = new HashMap<>();
    private final Map<UUID, String> cancelArmed = new HashMap<>();

    private static final class CallDraft {
        final Set<String> formats = new HashSet<>();
        boolean feeAll, deathAll, prizeAll;
        String kitMode = "HOST";
        double seed = 250;
        String bookOperator = "SYSTEM";
        String groundsName = "";
    }

    public TournamentHub(TournamentsManager manager) { this.manager = manager; }

    // ------------------------------------------------------------ helpers (Crown idiom)

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) { meta.setDisplayName(name); if (lore.length > 0) meta.setLore(List.of(lore)); it.setItemMeta(meta); }
        return it;
    }

    private static Inventory inv(String title, int size) { return Bukkit.createInventory(null, size, T + " · " + title); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private void begin(Player p, String view, Inventory inv) {
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
        inv.setItem(inv.getSize() - 5, item(Material.ARROW, "§e← Back"));
        slotActions.get(p.getUniqueId()).put(inv.getSize() - 5, "nav:HUB");
    }

    private void act(Player p, Inventory inv, int slot, ItemStack it, String action) {
        inv.setItem(slot, it);
        slotActions.get(p.getUniqueId()).put(slot, action);
    }

    private static String money(double v) { return String.format(Locale.US, "%.0f", v); }

    private TournamentRec selected(Player p) {
        String id = selectedTournament.get(p.getUniqueId());
        return id == null ? null : manager.data().tournamentById(id);
    }

    // ------------------------------------------------------------ hub

    public void openHub(Player p) {
        Inventory inv = inv("Tournament Board", 27);
        begin(p, "HUB", inv);
        act(p, inv, 10, item(Material.CLOCK, "§6Upcoming", "§7Every called tournament: grounds, date,", "§7formats, purse so far (§T14)"), "nav:UPCOMING");
        act(p, inv, 11, item(Material.NAME_TAG, "§6Renown", "§7Your record — and anyone's, by search (§T8)"), "nav:RENOWN");
        act(p, inv, 12, item(Material.BOOK, "§6Results", "§7Past cards and their Annals entries (§T8)"), "nav:RESULTS");
        act(p, inv, 13, item(Material.GOLDEN_SWORD, "§6Champions", "§7Citizen champions in the field (§T4)"), "nav:CHAMPIONS");
        var f = factionOf(p);
        if (f != null && manager.isLeader(f, p.getUniqueId()))
            act(p, inv, 15, item(Material.BELL, "§6Call a Tournament", "§7The host's wizard — grounds, formats, seed,", "§7entry mode, prize toggles (§T3)"), "nav:CALL");
        p.openInventory(inv);
    }

    private void openUpcoming(Player p) {
        Inventory inv = inv("Upcoming", 54);
        begin(p, "UPCOMING", inv);
        int slot = 0;
        for (TournamentRec t : manager.data().tournaments) {
            if (t.state.equals("COMPLETED") || t.state.equals("CANCELLED")) continue;
            if (slot > 44) break;
            double fees = manager.data().entrantsOf(t.id, null).stream()
                    .filter(e -> e.feeState.equals("ESCROWED")).mapToDouble(e -> e.feePaid).sum();
            act(p, inv, slot++, item(Material.PAPER, "§6" + t.id + " — " + t.hostName + " at " + t.groundsName,
                    "§7State: §f" + t.state + " §7· Event day: §f" + LocalDate.ofEpochDay(t.eventDay),
                    "§7Formats: §f" + String.join(", ", t.formats),
                    "§7Purse so far: §f" + money(t.seedPerFormat * t.formats.size() + fees),
                    "§eClick for the card — enter, bracket, book"), "open:" + t.id);
        }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "§7No tournaments called", "§7A faction leader can call one from the hub (§T3)"));
        p.openInventory(inv);
    }

    private void openDetail(Player p, TournamentRec t) {
        selectedTournament.put(p.getUniqueId(), t.id);
        Inventory inv = inv(t.id + " · " + t.groundsName, 54);
        begin(p, "DETAIL", inv);
        inv.setItem(4, item(Material.BOOK, "§6" + t.id + " — hosted by " + t.hostName,
                "§7Grounds: §f" + t.groundsName + " (tier " + t.groundsTier + ")",
                "§7Event day: §f" + LocalDate.ofEpochDay(t.eventDay) + " §7· State: §f" + t.state,
                "§7Kit: §f" + t.kitMode + " §7· Book: §f" + ("SYSTEM".equals(t.bookOperator) ? "grounds book (cut burned)" : "licensed company book")));
        int slot = 9;
        double fee = manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25);
        for (String format : t.formats) {
            if (slot > 17) break;
            EntrantRec mine = manager.data().entrantOf(t.id, format, p.getUniqueId().toString());
            String feeLine = t.feeCharged(format) ? "§7Entry fee: §f" + money(fee) + " (escrowed at entry)" : "§7Entry: §fFREE";
            String dm = t.deathmatch(format) ? "§cDEATHMATCH card — fights to actual death; opt in knowing it (R27)" : "§7To the yield — nobody dies in the pit (§T5)";
            if (mine == null) {
                act(p, inv, slot, item(Material.IRON_SWORD, "§aEnter: " + format, feeLine, dm, "§eClick to enter (§T4)"), "enter:" + format);
            } else if (mine.status.equals("ENTERED") || mine.status.equals("WAITLISTED")) {
                act(p, inv, slot, item(Material.REDSTONE, "§cWithdraw: " + format,
                        "§7You are " + mine.status + ".",
                        t.drawnFormats.contains(format) ? "§cBracket drawn — withdrawal is a FORFEIT (fee lost, §T4)" : "§7Before the draw: fee refunds in full (§T4)"), "withdraw:" + format);
            } else {
                inv.setItem(slot, item(Material.GRAY_DYE, "§7" + format + " — " + mine.status));
            }
            slot++;
        }
        act(p, inv, 27, item(Material.LADDER, "§6Bracket", "§7The live card, bout by bout (§T6)"), "nav:BRACKET");
        act(p, inv, 28, item(Material.GOLD_INGOT, "§6The Book", "§7Pools, your stakes, settlements (§T9)"), "nav:BOOK");
        var f = factionOf(p);
        if (f != null && (manager.isLeader(f, p.getUniqueId()) || manager.isOfficerOrLeader(f, p.getUniqueId()))) {
            act(p, inv, 29, item(Material.VILLAGER_SPAWN_EGG, "§6Enter a Champion",
                    "§7Name one of your faction's citizens (§T4).", "§7Type the citizen's name in chat after clicking."), "championprompt");
            if (f.id().equals(t.hostFaction) && manager.isLeader(f, p.getUniqueId()))
                act(p, inv, 30, item(Material.COMPARATOR, "§6Manage (Host)", "§7Barred list, invitations, suspend/resume,", "§7cancel, draw, start bouts (§T14)"), "nav:MANAGE");
        }
        p.openInventory(inv);
    }

    private void openBracket(Player p, TournamentRec t) {
        Inventory inv = inv("Bracket · " + t.id, 54);
        begin(p, "BRACKET", inv);
        int slot = 0;
        for (BoutRec b : manager.data().boutsOf(t.id, null)) {
            if (slot > 44) break;
            String line = switch (b.state) {
                case "LIVE" -> "§cLIVE";
                case "DONE" -> "§a" + b.howDecided + (b.simmed ? " (simmed)" : "") + " — won by " + (b.winnerKey.equals(b.aKey) ? b.aName : b.bName);
                default -> "§7pending";
            };
            inv.setItem(slot++, item(Material.PAPER, "§f" + b.format + " R" + b.round + " · " + b.aName + " vs " + (b.bName.isBlank() ? "BYE" : b.bName), line));
        }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "§7Brackets not drawn yet", "§7They draw on the event day's daily cycle (§T6)"));
        p.openInventory(inv);
    }

    private void openBook(Player p, TournamentRec t) {
        Inventory inv = inv("The Book · " + t.id, 54);
        begin(p, "BOOK", inv);
        var verdict = manager.bookVerdict(t);
        inv.setItem(4, item(Material.WRITTEN_BOOK, "§6The Book — " + GamblingGate.reason(verdict),
                "§7Pari-mutuel pools; the ledger is public (§T9).",
                "§7House cut: §f" + (int) (manager.plugin().getConfig().getDouble("tournaments.book-house-cut", 0.10) * 100) + "%"
                        + ("SYSTEM".equals(t.bookOperator) ? " — BURNED" : " — kept by the licensed company (R30)")));
        int slot = 9;
        if (GamblingGate.bookOpen(verdict)) {
            for (BoutRec b : manager.data().boutsOf(t.id, null)) {
                if (slot > 35) break;
                if (!b.state.equals("PENDING") || b.bKey.isBlank()) continue;
                act(p, inv, slot, item(Material.PAPER, "§fBack " + b.aName, "§7Bout " + b.id + " (" + b.format + ")", "§eClick, then type your stake in chat"), "betbout:" + b.id + ":" + b.aKey);
                act(p, inv, slot + 1, item(Material.PAPER, "§fBack " + b.bName, "§7Bout " + b.id + " (" + b.format + ")", "§eClick, then type your stake in chat"), "betbout:" + b.id + ":" + b.bKey);
                slot += 9;
            }
            act(p, inv, 45, item(Material.GOLD_BLOCK, "§6Outright bet", "§7Pick a format's champion.", "§7Click, then type: <format> <entrant name> <amount>"), "betoutprompt");
        }
        int s2 = 47;
        for (StakeRec s : manager.data().stakesOfBettor(p.getUniqueId().toString())) {
            if (s2 > 53) break;
            if (!s.tournamentId.equals(t.id)) continue;
            inv.setItem(s2++, item(Material.GOLD_NUGGET, "§f" + money(s.amount) + " on " + s.targetName,
                    "§7" + s.state + (s.state.equals("PAID") ? " — paid " + money(s.payout) : "")));
        }
        p.openInventory(inv);
    }

    private void openRenown(Player p, RenownRec focus) {
        Inventory inv = inv("Renown", 54);
        begin(p, "RENOWN", inv);
        RenownRec mine = focus != null ? focus : manager.renownOf(p.getUniqueId().toString());
        if (mine != null) {
            inv.setItem(4, item(Material.NAME_TAG, "§6" + mine.personName + (mine.epithet.isBlank() ? "" : " §e" + mine.epithet),
                    "§7Renown: §f" + money(mine.points) + " §7· Bouts: §f" + mine.boutsWon + "W / " + mine.boutsFought + " fought"
                            + (mine.draws > 0 ? " · " + mine.draws + " draws" : "") + (mine.forfeits > 0 ? " · " + mine.forfeits + " forfeits" : ""),
                    "§7Titles: §f" + (mine.titles.isEmpty() ? "none held" : String.join(", ", mine.titles))));
        } else inv.setItem(4, item(Material.NAME_TAG, "§7No renown record yet", "§7Fight in a tournament and the record begins (§T8)"));
        int slot = 9;
        for (RenownRec r : manager.renown().ranked()) {
            if (slot > 44) break;
            inv.setItem(slot++, item(Material.PLAYER_HEAD, "§f" + r.personName + (r.epithet.isBlank() ? "" : " §e" + r.epithet),
                    "§7Renown §f" + money(r.points) + " §7· " + r.boutsWon + " wins · " + r.titlesWon + " titles"));
        }
        act(p, inv, 45, item(Material.COMPASS, "§6Search a record", "§7Type a person's name in chat (§T8)"), "renownprompt");
        p.openInventory(inv);
    }

    private void openChampions(Player p) {
        Inventory inv = inv("Champions", 54);
        begin(p, "CHAMPIONS", inv);
        int slot = 0;
        for (TournamentRec t : manager.data().active())
            for (EntrantRec e : manager.data().entrantsOf(t.id, null)) {
                if (slot > 44) break;
                if (!e.citizen()) continue;
                inv.setItem(slot++, item(Material.VILLAGER_SPAWN_EGG, "§f" + e.personName,
                        "§7" + t.id + " · " + e.format + " · " + e.status,
                        "§7Combat rating (rank ladder): §f" + e.rating));
            }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "§7No citizen champions in the field", "§7Leaders enter champions from a tournament's card (§T4)"));
        p.openInventory(inv);
    }

    private void openResults(Player p) {
        Inventory inv = inv("Results", 54);
        begin(p, "RESULTS", inv);
        int slot = 0;
        for (TournamentRec t : manager.data().tournaments) {
            if (slot > 44) break;
            if (!t.state.equals("COMPLETED") && !t.state.equals("CANCELLED")) continue;
            List<String> lore = new ArrayList<>();
            lore.add("§7" + t.hostName + " at " + t.groundsName + " · " + LocalDate.ofEpochDay(t.eventDay) + " · " + t.state);
            for (String format : t.formats)
                for (EntrantRec e : manager.data().entrantsOf(t.id, format))
                    if (e.placement == 1) lore.add("§6" + format + " champion: §f" + e.personName);
            lore.add("§7Full record: the Annals (§T8) — in-game only (R31)");
            inv.setItem(slot++, item(Material.BOOK, "§6" + t.id, lore.toArray(new String[0])));
        }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "§7No completed cards yet"));
        p.openInventory(inv);
    }

    private void openCall(Player p) {
        CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
        Inventory inv = inv("Call a Tournament", 54);
        begin(p, "CALL", inv);
        int slot = 9;
        for (String format : TournamentsManager.FORMATS) {
            boolean on = d.formats.contains(format);
            act(p, inv, slot++, item(on ? Material.LIME_DYE : Material.GRAY_DYE, (on ? "§a" : "§7") + format,
                    "§7Click to toggle this format on the card (§T5)"), "callformat:" + format);
        }
        act(p, inv, 18, item(Material.CHEST, "§6Kit: " + d.kitMode, "§7HOST = identical kit, full renown. OPEN = own gear, half renown (§T5)"), "callkit");
        act(p, inv, 19, item(Material.GOLD_INGOT, "§6Seed per format: " + money(d.seed), "§7From your treasury into escrow at the call (§T3).", "§eClick, then type the amount in chat"), "callseed");
        act(p, inv, 20, item(Material.PAPER, "§6Entry fees: " + (d.feeAll ? "FEE (" + money(manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25)) + ")" : "FREE"), "§7Applies to every format on the card (§T3)"), "callfee");
        act(p, inv, 21, item(d.deathAll ? Material.TNT : Material.GRAY_DYE, "§6Deathmatch: " + (d.deathAll ? "§cON — player-only, fights to death (R27)" : "§7OFF"), "§7Citizens can never be entered on a deathmatch card (§T5)"), "calldeath");
        act(p, inv, 22, item(Material.DIAMOND_SWORD, "§6Champion's prize: " + (d.prizeAll ? "ON" : "OFF"), "§7A named blade for each format's winner (§T12).", "§7Premium per format: §f" + money(manager.plugin().getConfig().getDouble("tournaments.prize.premium", 500))), "callprize");
        act(p, inv, 23, item(Material.BOOK, "§6Book operator: " + ("SYSTEM".equals(d.bookOperator) ? "Grounds book (cut burned)" : "Company " + d.bookOperator), "§7Click to cycle system / your companies (§T9, R30)"), "callbook");
        act(p, inv, 24, item(Material.OAK_SIGN, "§6Grounds name: " + (d.groundsName.isBlank() ? "(type in chat)" : d.groundsName), "§7The grounds is WHERE YOU STAND — stand in your arena.", "§eClick, then type the grounds name in chat"), "callgrounds");
        double total = d.seed * Math.max(1, d.formats.size()) + (d.prizeAll ? manager.plugin().getConfig().getDouble("tournaments.prize.premium", 500) * Math.max(1, d.formats.size()) : 0);
        act(p, inv, 40, item(Material.EMERALD, "§a§lCALL THE TOURNAMENT", "§7Total escrow from your treasury: §f" + money(total),
                "§7Event day: §f" + LocalDate.now().plusDays(manager.plugin().getConfig().getInt("tournaments.lead-time-days", 3)),
                "§cConfirm only when the card is right (§T3)"), "callconfirm");
        p.openInventory(inv);
    }

    private void openManage(Player p, TournamentRec t) {
        Inventory inv = inv("Manage · " + t.id, 54);
        begin(p, "MANAGE", inv);
        act(p, inv, 9, item(Material.LADDER, "§6Draw brackets now", "§7Seeding by renown; byes to the top seeds (§T6)"), "draw");
        act(p, inv, 10, item(Material.GOLDEN_SWORD, "§6Start next bout", "§7The card runs in published order (§T6)"), "startbout");
        if (t.state.equals("SUSPENDED")) act(p, inv, 11, item(Material.CLOCK, "§aResume", "§7Purses stayed escrowed through the pause (§T6)"), "resume");
        else act(p, inv, 11, item(Material.CLOCK, "§eSuspend", "§7A pause, never a cancellation (§T6)"), "suspend");
        boolean armed = t.id.equals(cancelArmed.get(p.getUniqueId()));
        if (!t.firstBoutFought) {
            double seedBack = t.seedPerFormat * t.formats.size();
            act(p, inv, 12, item(Material.BARRIER, armed ? "§c§lCONFIRM CANCEL" : "§cCancel tournament",
                    "§7Refunds: seed §f" + money(seedBack) + "§7 to your treasury, every fee", "§7to its entrant, every stake to its bettor (§T7)",
                    armed ? "§cClick again to confirm" : "§7Click once to arm, again to confirm"), "cancel");
        } else {
            act(p, inv, 12, item(Material.BARRIER, "§cForfeit as host", "§7The seed stays in the purse and pays completed", "§7results; the rest escrows pending resume (§T7)"), "forfeit");
        }
        act(p, inv, 18, item(Material.IRON_BARS, "§6Bar a faction", "§7Type the faction name in chat (§T4)", "§7Barred now: §f" + (t.barredFactions.isEmpty() ? "none" : t.barredFactions.size() + " faction(s)")), "barprompt");
        act(p, inv, 19, item(Material.WRITABLE_BOOK, "§6Invite a war enemy", "§7War enemies enter ONLY by explicit invitation (R28).", "§7Type the faction name in chat"), "inviteprompt");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) return;
        String view = viewOf.get(p.getUniqueId());
        if (view == null || event.getView().getTitle() == null || !event.getView().getTitle().startsWith(T)) return;
        event.setCancelled(true);
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(event.getRawSlot());
        if (action == null) return;
        handle(p, view, action);
    }

    private void handle(Player p, String view, String action) {
        TournamentRec t = selected(p);
        if (action.startsWith("nav:")) {
            switch (action.substring(4)) {
                case "HUB" -> openHub(p);
                case "UPCOMING" -> openUpcoming(p);
                case "RENOWN" -> openRenown(p, null);
                case "RESULTS" -> openResults(p);
                case "CHAMPIONS" -> openChampions(p);
                case "CALL" -> openCall(p);
                case "BRACKET" -> { if (t != null) openBracket(p, t); }
                case "BOOK" -> { if (t != null) openBook(p, t); }
                case "MANAGE" -> { if (t != null) openManage(p, t); }
            }
            return;
        }
        if (action.startsWith("open:")) {
            TournamentRec x = manager.data().tournamentById(action.substring(5));
            if (x != null) openDetail(p, x);
            return;
        }
        if (t == null && !view.equals("CALL")) return;
        if (action.startsWith("enter:") && t != null) {
            String msg = manager.enterPlayer(t, action.substring(6), p);
            p.sendMessage((msg.startsWith("Entered") ? "§6" : "§c") + "[Tournaments] " + msg);
            openDetail(p, t);
            return;
        }
        if (action.startsWith("withdraw:") && t != null) {
            String msg = manager.withdraw(t, action.substring(9), p.getUniqueId().toString());
            p.sendMessage("§6[Tournaments] " + msg);
            openDetail(p, t);
            return;
        }
        if (action.equals("championprompt") && t != null) {
            pendingInput.put(p.getUniqueId(), "champion:" + t.id);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type: <citizen name> <format> — e.g. 'Aldric melee'. Your faction's citizens only (§T4).");
            return;
        }
        if (action.startsWith("betbout:")) {
            String[] parts = action.split(":");
            pendingInput.put(p.getUniqueId(), "betbout:" + parts[1] + ":" + parts[2]);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type your stake amount (pari-mutuel pool, §T9).");
            return;
        }
        if (action.equals("betoutprompt")) {
            pendingInput.put(p.getUniqueId(), "betout:" + t.id);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type: <format> <entrant name> <amount> — pick the champion (§T9).");
            return;
        }
        if (action.equals("renownprompt")) {
            pendingInput.put(p.getUniqueId(), "renown");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the person's name to read their renown record (§T8).");
            return;
        }
        if (view.equals("CALL")) { handleCall(p, action); return; }
        if (view.equals("MANAGE") && t != null) { handleManage(p, t, action); }
    }

    private void handleCall(Player p, String action) {
        CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
        if (action.startsWith("callformat:")) {
            String f = action.substring(11);
            if (!d.formats.remove(f)) d.formats.add(f);
            openCall(p);
        } else if (action.equals("callkit")) {
            d.kitMode = d.kitMode.equals("HOST") ? "OPEN" : "HOST";
            openCall(p);
        } else if (action.equals("callfee")) { d.feeAll = !d.feeAll; openCall(p); }
        else if (action.equals("calldeath")) { d.deathAll = !d.deathAll; openCall(p); }
        else if (action.equals("callprize")) { d.prizeAll = !d.prizeAll; openCall(p); }
        else if (action.equals("callseed")) {
            pendingInput.put(p.getUniqueId(), "callseed");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the purse seed per format (minimum "
                    + money(manager.plugin().getConfig().getDouble("tournaments.min-purse-seed", 250)) + ", §T3).");
        } else if (action.equals("callgrounds")) {
            pendingInput.put(p.getUniqueId(), "callgrounds");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the grounds name. The grounds itself is where you stand when you confirm (§T2).");
        } else if (action.equals("callbook")) {
            // Cycle SYSTEM -> each licensed company -> SYSTEM (R30: both books exist).
            List<String> ops = new ArrayList<>();
            ops.add("SYSTEM");
            if (manager.companies().available())
                for (var c : manager.companies().companies()) ops.add(c.id().toString());
            int idx = ops.indexOf(d.bookOperator);
            d.bookOperator = ops.get((idx + 1) % ops.size());
            openCall(p);
        } else if (action.equals("callconfirm")) {
            var f = factionOf(p);
            if (f == null) { p.sendMessage("§c[Tournaments] You are not in a faction."); return; }
            if (d.formats.isEmpty()) { p.sendMessage("§c[Tournaments] Pick at least one format (§T3)."); return; }
            List<String> formats = new ArrayList<>(d.formats);
            List<String> fee = d.feeAll ? formats : List.of();
            List<String> death = d.deathAll ? formats : List.of();
            List<String> prize = d.prizeAll ? formats : List.of();
            String groundsName = d.groundsName.isBlank() ? "Arena of " + f.name() : d.groundsName;
            String msg = manager.callTournament(f, groundsName, groundsName, p.getLocation(), 1,
                    formats, fee, death, prize, d.kitMode, d.seed, d.bookOperator, false);
            p.sendMessage("§6[Tournaments] " + msg);
            callDrafts.remove(p.getUniqueId());
            openUpcoming(p);
        }
    }

    private void handleManage(Player p, TournamentRec t, String action) {
        switch (action) {
            case "draw" -> {
                for (String format : t.formats) p.sendMessage("§6[Tournaments] " + manager.drawBrackets(t, format));
                openManage(p, t);
            }
            case "startbout" -> {
                BoutRec b = manager.nextBout(t);
                p.sendMessage(b == null ? "§7[Tournaments] No pending bouts — draw the brackets first (§T6)."
                        : "§6[Tournaments] " + manager.startBout(b));
                openManage(p, t);
            }
            case "suspend" -> { p.sendMessage("§6[Tournaments] " + manager.suspend(t, "host decision")); openManage(p, t); }
            case "resume" -> { p.sendMessage("§6[Tournaments] " + manager.resume(t)); openManage(p, t); }
            case "forfeit" -> { p.sendMessage("§6[Tournaments] " + manager.hostForfeit(t)); openManage(p, t); }
            case "cancel" -> {
                if (t.id.equals(cancelArmed.get(p.getUniqueId()))) {
                    cancelArmed.remove(p.getUniqueId());
                    p.sendMessage("§6[Tournaments] " + manager.cancel(t, false, p.getName()));
                    openUpcoming(p);
                } else {
                    cancelArmed.put(p.getUniqueId(), t.id);
                    openManage(p, t);
                }
            }
            case "barprompt" -> {
                pendingInput.put(p.getUniqueId(), "bar:" + t.id);
                p.closeInventory();
                p.sendMessage("§7[Tournaments] Type the faction name to bar from entry (§T4).");
            }
            case "inviteprompt" -> {
                pendingInput.put(p.getUniqueId(), "invite:" + t.id);
                p.closeInventory();
                p.sendMessage("§7[Tournaments] Type the enemy faction's name to invite under the truce (R28).");
            }
            default -> {}
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player p = event.getPlayer();
        String mode = pendingInput.remove(p.getUniqueId());
        if (mode == null) return;
        event.setCancelled(true);
        String msg = event.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> handleInput(p, mode, msg));
    }

    private void handleInput(Player p, String mode, String msg) {
        if (mode.equals("callseed")) {
            try {
                CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
                d.seed = Double.parseDouble(msg);
                p.sendMessage("§6[Tournaments] Seed per format set to " + money(d.seed) + ".");
            } catch (NumberFormatException e) { p.sendMessage("§c[Tournaments] That is not a number."); }
            openCall(p);
            return;
        }
        if (mode.equals("callgrounds")) {
            CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
            d.groundsName = msg;
            p.sendMessage("§6[Tournaments] Grounds named '" + msg + "'.");
            openCall(p);
            return;
        }
        if (mode.equals("renown")) {
            RenownRec found = null;
            for (RenownRec r : manager.renown().records)
                if (r.personName.equalsIgnoreCase(msg)) { found = r; break; }
            if (found == null) p.sendMessage("§7[Tournaments] No renown record under that name (§T8).");
            else openRenown(p, found);
            return;
        }
        if (mode.startsWith("champion:")) {
            TournamentRec t = manager.data().tournamentById(mode.substring(9));
            var f = factionOf(p);
            if (t == null || f == null) return;
            String[] parts = msg.split("\\s+");
            if (parts.length < 2) { p.sendMessage("§c[Tournaments] Type: <citizen name> <format>."); return; }
            String format = parts[parts.length - 1].toLowerCase(Locale.ROOT);
            String citizen = msg.substring(0, msg.length() - parts[parts.length - 1].length()).trim();
            p.sendMessage("§6[Tournaments] " + manager.enterChampion(t, format, f, citizen));
            openDetail(p, t);
            return;
        }
        if (mode.startsWith("betbout:")) {
            String[] parts = mode.split(":");
            TournamentRec t = selected(p);
            try {
                double amount = Double.parseDouble(msg);
                BoutRec b = manager.data().boutById(parts[1]);
                if (b != null && t != null) p.sendMessage("§6[Tournaments] " + manager.placeBet(p, t, "bout", b.id, parts[2], amount));
            } catch (NumberFormatException e) { p.sendMessage("§c[Tournaments] That is not a number."); }
            return;
        }
        if (mode.startsWith("betout:")) {
            TournamentRec t = manager.data().tournamentById(mode.substring(7));
            if (t == null) return;
            String[] parts = msg.split("\\s+");
            if (parts.length < 3) { p.sendMessage("§c[Tournaments] Type: <format> <entrant name> <amount>."); return; }
            try {
                double amount = Double.parseDouble(parts[parts.length - 1]);
                String format = parts[0].toLowerCase(Locale.ROOT);
                String name = msg.substring(parts[0].length(), msg.length() - parts[parts.length - 1].length()).trim();
                EntrantRec target = null;
                for (EntrantRec e : manager.data().entrantsOf(t.id, format))
                    if (e.personName.equalsIgnoreCase(name)) { target = e; break; }
                if (target == null) { p.sendMessage("§c[Tournaments] No entrant named '" + name + "' in " + format + "."); return; }
                p.sendMessage("§6[Tournaments] " + manager.placeBet(p, t, "format", format, target.personKey, amount));
            } catch (NumberFormatException e) { p.sendMessage("§c[Tournaments] The amount must be a number."); }
            return;
        }
        if (mode.startsWith("bar:") || mode.startsWith("invite:")) {
            boolean bar = mode.startsWith("bar:");
            TournamentRec t = manager.data().tournamentById(mode.substring(bar ? 4 : 7));
            if (t == null) return;
            FactionsHook.FactionInfo target = null;
            if (manager.factions().available())
                for (var fi : manager.factions().allFactions()) if (fi.name().equalsIgnoreCase(msg)) { target = fi; break; }
            if (target == null) { p.sendMessage("§c[Tournaments] No faction named '" + msg + "'."); return; }
            if (bar) {
                if (!t.barredFactions.contains(target.id().toString())) t.barredFactions.add(target.id().toString());
                p.sendMessage("§6[Tournaments] " + target.name() + " is barred from " + t.id + " (§T4).");
            } else {
                if (!t.invitedFactions.contains(target.id().toString())) t.invitedFactions.add(target.id().toString());
                p.sendMessage("§6[Tournaments] " + target.name() + " is invited to " + t.id + " under the truce (R28).");
            }
            manager.save();
            openManage(p, t);
        }
    }
}
