package com.argutus.tournaments.gui;

import com.argutus.tournaments.TournamentsManager;
import com.argutus.tournaments.hook.FactionsHook;
import com.argutus.tournaments.logic.BookMath;
import com.argutus.tournaments.logic.CallMath;
import com.argutus.tournaments.logic.GamblingGate;
import com.argutus.tournaments.logic.PromptMath;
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
import org.bukkit.event.player.PlayerQuitEvent;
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
    /** When each chat prompt was armed (1.0.8, GUI-flow S2): prompts expire and never survive a relog. */
    private final Map<UUID, Long> pendingInputAt = new HashMap<>();
    private final Map<UUID, String> selectedTournament = new HashMap<>();
    private final Map<UUID, CallDraft> callDrafts = new HashMap<>();
    /** Last wizard activity per player (1.0.8, GUI-flow S9): an untouched draft expires. */
    private final Map<UUID, Long> callDraftTouchedAt = new HashMap<>();
    private final Map<UUID, String> cancelArmed = new HashMap<>();
    private final Map<UUID, Long> cancelArmedAt = new HashMap<>();
    /** Forfeit gets the two-click arm Cancel already had (1.0.8, GUI-flow S4). */
    private final Map<UUID, String> forfeitArmed = new HashMap<>();
    private final Map<UUID, Long> forfeitArmedAt = new HashMap<>();
    /** Where Detail's Back returns to — the list the card was opened from (1.0.8, GUI-flow S1). */
    private final Map<UUID, String> detailFrom = new HashMap<>();
    /** Where Stakes/Ledger Back returns to — the Book, or the hub when entered from the hub (1.0.8, S1/S5). */
    private final Map<UUID, String> moneyFrom = new HashMap<>();

    /** Chat prompts die after a minute (1.0.8, S2) — the suite-wide prompt timeout. */
    private static final long PROMPT_TIMEOUT_MS = 60_000L;
    /** A two-click arm deliberates for thirty seconds, then lapses (1.0.8, S9). */
    private static final long ARM_TIMEOUT_MS = 30_000L;
    /** An untouched Call draft is dropped after fifteen minutes (1.0.8, S9). */
    private static final long DRAFT_TIMEOUT_MS = 15 * 60_000L;
    /** Appended to every chat prompt (1.0.8, S2): the way out is printed where the trap is set. */
    private static final String PROMPT_HINT = " Type 'cancel' to give up — the prompt expires in 60 seconds.";
    /** Book panel bout-list page (1.0.3, audit V6): every pending bout is reachable, 18 to a page. */
    private final Map<UUID, Integer> bookPage = new HashMap<>();
    /** List-panel pages (1.0.5, pre-deploy audit PD-06): per-view page state, the Book pattern generalised. */
    private final Map<UUID, Map<String, Integer>> listPages = new HashMap<>();
    /** The renown record a search focused, kept so paging the ranked list does not lose it (1.0.5, PD-06). */
    private final Map<UUID, RenownRec> renownFocus = new HashMap<>();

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
        begin(p, view, inv, "nav:HUB");
    }

    /**
     * Begin a panel whose Back returns to a named parent (1.0.8,
     * GUI-flow audit S1). Pre-1.0.8 every Back in the plugin ran to
     * the hub, flattening Detail → Book → Stakes into repeated
     * three-click trips; a panel now names the screen it was opened
     * from. The hub itself renders no Back — it is the root, and its
     * old Back button merely reopened itself.
     */
    private void begin(Player p, String view, Inventory inv, String backAction) {
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
        if (view.equals("HUB")) return;
        inv.setItem(inv.getSize() - 5, item(Material.ARROW, "§e← Back"));
        slotActions.get(p.getUniqueId()).put(inv.getSize() - 5, backAction);
    }

    /** Arm a chat prompt (1.0.8, S2): the mode plus its arming instant, for the expiry check. */
    private void armInput(Player p, String mode) {
        pendingInput.put(p.getUniqueId(), mode);
        pendingInputAt.put(p.getUniqueId(), System.currentTimeMillis());
    }

    /** A two-click arm is live only inside its deliberation window (1.0.8, S9). */
    private boolean armFresh(Map<UUID, Long> armedAt, UUID player) {
        Long at = armedAt.get(player);
        return at != null && !PromptMath.expired(at, System.currentTimeMillis(), ARM_TIMEOUT_MS);
    }

    private void act(Player p, Inventory inv, int slot, ItemStack it, String action) {
        inv.setItem(slot, it);
        slotActions.get(p.getUniqueId()).put(slot, action);
    }

    private TournamentRec selected(Player p) {
        String id = selectedTournament.get(p.getUniqueId());
        return id == null ? null : manager.data().tournamentById(id);
    }

    /** The host-leader gate, re-checked at execution time (1.0.3, audit V14) — the text leg's hostGate twin. */
    private boolean hostLeader(Player p, TournamentRec t) {
        var f = factionOf(p);
        return f != null && f.id().equals(t.hostFaction) && manager.isLeader(f, p.getUniqueId());
    }

    private int listPage(Player p, String view) {
        return listPages.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).getOrDefault(view, 0);
    }

    private void resetListPage(Player p, String view) {
        listPages.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(view, 0);
    }

    /**
     * Page slice + arrows for a 54-slot list panel (1.0.5, pre-deploy
     * audit PD-06): returns {from, to} over the panel's full collection
     * for the current page and renders the Book panel's arrow pattern
     * at slots 46/52 with the page count in the lore. Pre-1.0.5 seven
     * panels simply stopped at slot 44 — entries past the cap were
     * unreachable in the GUI while every text twin printed them all.
     * Now every entry is reachable by paging, and the arrows disclose
     * that more exists.
     */
    private int[] paginate(Player p, Inventory inv, String view, int total, int perPage) {
        int pages = Math.max(1, (total + perPage - 1) / perPage);
        int page = Math.min(listPage(p, view), pages - 1);
        if (page > 0) act(p, inv, 46, item(Material.ARROW, "§e← Earlier", "§7Page " + page + " of " + pages), "page:" + view + ":-1");
        if (page < pages - 1) act(p, inv, 52, item(Material.ARROW, "§eLater →", "§7Page " + (page + 2) + " of " + pages), "page:" + view + ":1");
        return new int[]{page * perPage, Math.min(total, (page + 1) * perPage)};
    }

    /** Display name for a company book operator id; the id itself when unresolvable. */
    private String bookOperatorName(String operatorId) {
        if (manager.companies().available()) {
            try {
                var c = manager.companies().byId(UUID.fromString(operatorId));
                if (c != null) return c.name();
            } catch (IllegalArgumentException ignored) {}
        }
        return operatorId;
    }

    // ------------------------------------------------------------ hub

    public void openHub(Player p) {
        Inventory inv = inv("Tournament Board", 27);
        begin(p, "HUB", inv);
        act(p, inv, 10, item(Material.CLOCK, "§6Upcoming", "§7Every called tournament: grounds, date,", "§7formats, purse so far (§T14)"), "nav:UPCOMING");
        act(p, inv, 11, item(Material.NAME_TAG, "§6Renown", "§7Your record — and anyone's, by search (§T8)"), "nav:RENOWN");
        act(p, inv, 12, item(Material.BOOK, "§6Results", "§7Past cards and their Annals entries (§T8)"), "nav:RESULTS");
        act(p, inv, 13, item(Material.GOLDEN_SWORD, "§6Champions", "§7Citizen champions in the field (§T4)"), "nav:CHAMPIONS");
        // 1.0.8 (GUI-flow audit S5): your money on the books gets a
        // hub-level door — Stakes and the Ledger are global panels and
        // no longer hang only off one card's Book.
        act(p, inv, 14, item(Material.GOLD_NUGGET, "§6My Stakes", "§7Every stake you hold, on every card (§T9)"), "nav:STAKES");
        act(p, inv, 16, item(Material.WRITTEN_BOOK, "§6Public Ledger", "§7Every stake, settlement and refund (§T9)"), "nav:LEDGER");
        var f = factionOf(p);
        if (f != null && manager.isLeader(f, p.getUniqueId()))
            act(p, inv, 15, item(Material.BELL, "§6Call a Tournament", "§7The host's wizard — grounds, formats, seed,", "§7entry mode, prize toggles (§T3)"), "nav:CALL");
        else
            // 1.0.8 (GUI-flow audit S6): the gate is SIGNPOSTED, not
            // silent — a non-leader sees the door and why it is shut,
            // in the Detail panel's closed-entry idiom.
            inv.setItem(15, item(Material.GRAY_DYE, "§7Call a Tournament — faction leaders only",
                    f == null ? "§7A tournament's host is a faction (§T3) — join or found one and lead it to call."
                            : "§7Only " + f.name() + "'s leader can call a tournament (§T3)."));
        p.openInventory(inv);
    }

    private void openUpcoming(Player p) {
        Inventory inv = inv("Upcoming", 54);
        begin(p, "UPCOMING", inv);
        List<TournamentRec> listed = new ArrayList<>();
        for (TournamentRec t : manager.data().tournaments)
            if (!t.state.equals("COMPLETED") && !t.state.equals("CANCELLED")) listed.add(t);
        int[] range = paginate(p, inv, "UPCOMING", listed.size(), 45);
        int slot = 0;
        for (int i = range[0]; i < range[1]; i++) {
            TournamentRec t = listed.get(i);
            double fees = manager.data().escrowedFees(t.id);
            act(p, inv, slot++, item(Material.PAPER, "§6" + t.id + " — " + t.hostName + " at " + t.groundsName,
                    "§7State: §f" + t.state + " §7· Event day: §f" + LocalDate.ofEpochDay(t.eventDay),
                    "§7Formats: §f" + String.join(", ", t.formats),
                    "§7Purse so far: §f" + TournamentsManager.money(t.seedPerFormat * t.formats.size() + fees),
                    "§eClick for the card — enter, bracket, book"), "open:" + t.id);
        }
        if (listed.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7No tournaments called", "§7A faction leader can call one from the hub (§T3)"));
        p.openInventory(inv);
    }

    private void openDetail(Player p, TournamentRec t) {
        selectedTournament.put(p.getUniqueId(), t.id);
        Inventory inv = inv(t.id + " · " + t.groundsName, 54);
        begin(p, "DETAIL", inv, detailFrom.getOrDefault(p.getUniqueId(), "nav:UPCOMING"));
        // 1.0.8 (GUI-flow audit S7): the purse rides the commitment
        // screen too — the same sum the Upcoming card prints (seed
        // plus escrowed fees), here where entry fees are committed.
        double feesIn = manager.data().escrowedFees(t.id);
        inv.setItem(4, item(Material.BOOK, "§6" + t.id + " — hosted by " + t.hostName,
                "§7Grounds: §f" + t.groundsName + " (tier " + t.groundsTier + ")",
                "§7Event day: §f" + LocalDate.ofEpochDay(t.eventDay) + " §7· State: §f" + t.state,
                "§7Purse so far: §f" + TournamentsManager.money(t.seedPerFormat * t.formats.size() + feesIn),
                // 1.0.5 (pre-deploy audit PD-02): the operator is NAMED, as the
                // text twin's bookLine names it — pre-1.0.5 the card said only
                // "licensed company book" and a GUI player could not learn
                // WHICH company runs the book from the card.
                "§7Kit: §f" + t.kitMode + " §7· Book: §f" + ("SYSTEM".equals(t.bookOperator) ? "grounds book (cut burned)" : "licensed company book — " + bookOperatorName(t.bookOperator))));
        int slot = 9;
        double fee = manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25);
        boolean entriesOpen = t.state.equals("UPCOMING");
        for (String format : t.formats) {
            if (slot > 17) break;
            EntrantRec mine = manager.data().entrantOf(t.id, format, p.getUniqueId().toString());
            String feeLine = t.feeCharged(format) ? "§7Entry fee: §f" + TournamentsManager.money(fee) + " (escrowed at entry)" : "§7Entry: §fFREE";
            String dm = t.deathmatch(format) ? "§cDEATHMATCH card — fights to actual death; opt in knowing it (R27)" : "§7To the yield — nobody dies in the pit (§T5)";
            // 1.0.5 (PD-02): the champion's-prize flag rides the format lore,
            // as the text twin's per-format line flags it (§T12).
            String prize = t.prizeEnabled(format) ? "§7Champion's prize (§T12)" : null;
            if (mine == null) {
                // 1.0.3 (audit V4): a finished/running card reached from Results
                // shows the format plainly — entry buttons belong to UPCOMING only.
                if (entriesOpen) {
                    List<String> lore = new ArrayList<>(List.of(feeLine, dm));
                    if (prize != null) lore.add(prize);
                    lore.add("§eClick to enter (§T4)");
                    act(p, inv, slot, item(Material.IRON_SWORD, "§aEnter: " + format, lore.toArray(new String[0])), "enter:" + format);
                } else {
                    List<String> lore = new ArrayList<>();
                    if (prize != null) lore.add(prize);
                    inv.setItem(slot, item(Material.GRAY_DYE, "§7" + format + " — entries closed (" + t.state + ")", lore.toArray(new String[0])));
                }
            } else if (mine.status.equals("ENTERED") || mine.status.equals("WAITLISTED")) {
                // 1.0.6 (full-audit FA-T2): the withdraw button is NOT
                // state-gated — the manager's withdraw judges only the
                // ENTRY's status, and post-draw withdrawal is the
                // designed FORFEIT path the text leg reaches in every
                // tournament state. Pre-1.0.6 the button vanished once
                // the card left UPCOMING, stranding GUI players in
                // READY/IN_PROGRESS/SUSPENDED fields. The lore keys
                // off the draw, the manager's own criterion.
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
        act(p, inv, 32, item(Material.WRITTEN_BOOK, "§6Results", "§7Every placement on this card, any state (§T8)"), "nav:TRESULTS");
        var f = factionOf(p);
        if (f != null && (manager.isLeader(f, p.getUniqueId()) || manager.isOfficerOrLeader(f, p.getUniqueId()))) {
            act(p, inv, 29, item(Material.VILLAGER_SPAWN_EGG, "§6Enter a Champion",
                    "§7Name one of your faction's citizens (§T4).", "§7Type the citizen's name in chat after clicking."), "championprompt");
            // 1.0.3 (audit V1): the champion-withdraw GUI leg — it existed only as text.
            act(p, inv, 30, item(Material.BONE, "§6Withdraw a Champion",
                    "§7Remove one of your faction's champions (§T4).", "§7Type the citizen's name + format in chat after clicking."), "championwithdrawprompt");
            if (f.id().equals(t.hostFaction) && manager.isLeader(f, p.getUniqueId()))
                act(p, inv, 31, item(Material.COMPARATOR, "§6Manage (Host)", "§7Barred list, invitations, suspend/resume,", "§7cancel, draw, start bouts (§T14)"), "nav:MANAGE");
        }
        p.openInventory(inv);
    }

    private void openBracket(Player p, TournamentRec t) {
        Inventory inv = inv("Bracket · " + t.id, 54);
        begin(p, "BRACKET", inv, "open:" + t.id);
        List<BoutRec> bouts = manager.data().boutsOf(t.id, null);
        int[] range = paginate(p, inv, "BRACKET", bouts.size(), 45);
        int slot = 0;
        for (int i = range[0]; i < range[1]; i++) {
            BoutRec b = bouts.get(i);
            String line = switch (b.state) {
                case "LIVE" -> "§cLIVE";
                case "DONE" -> "§a" + b.howDecided + (b.simmed ? " (simmed)" : "") + " — won by " + (b.winnerKey.equals(b.aKey) ? b.aName : b.bName);
                default -> "§7pending";
            };
            // 1.0.3 (audit V4): the bout id rides along — the text leg prints it and text betting needs it.
            String name = "§f" + b.format + " R" + b.round + " · " + b.aName + " vs " + (b.bName.isBlank() ? "BYE" : b.bName);
            // 1.0.8 (GUI-flow audit S8): a bettable bout is a door, not
            // a display — clicking lands in the Book on that bout's own
            // page, where its two back buttons wait. Decided and live
            // bouts have no pool to back and stay display-only.
            if (BookMath.boutPoolBettable(b.state, b.bKey))
                act(p, inv, slot++, item(Material.PAPER, name, line, "§7Bout §f" + b.id, "§eClick: back this bout in the Book (§T9)"), "gobook:" + b.id);
            else
                inv.setItem(slot++, item(Material.PAPER, name, line, "§7Bout §f" + b.id));
        }
        if (bouts.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7Brackets not drawn yet", "§7They draw on the event day's daily cycle (§T6)"));
        p.openInventory(inv);
    }

    private void openBook(Player p, TournamentRec t) {
        Inventory inv = inv("The Book · " + t.id, 54);
        begin(p, "BOOK", inv, "open:" + t.id);
        var verdict = manager.bookVerdict(t);
        // 1.0.5 (PD-02): a company book names its operator on the panel too.
        List<String> bookLore = new ArrayList<>(List.of(
                "§7Pari-mutuel pools; the ledger is public (§T9).",
                "§7House cut: §f" + (int) (manager.plugin().getConfig().getDouble("tournaments.book-house-cut", 0.10) * 100) + "%"
                        + ("SYSTEM".equals(t.bookOperator) ? " — BURNED" : " — kept by the licensed company (R30)")));
        if (!"SYSTEM".equals(t.bookOperator)) bookLore.add("§7Operator: §f" + bookOperatorName(t.bookOperator));
        inv.setItem(4, item(Material.WRITTEN_BOOK, "§6The Book — " + GamblingGate.reason(verdict), bookLore.toArray(new String[0])));
        if (GamblingGate.bookOpen(verdict)) {
            // 1.0.3 (audit V6): EVERY pending bout is offered — two buttons a bout,
            // 18 bouts a page, arrow keys walk the pages. The old layout spent a
            // 9-slot row per bout and silently stopped after 3.
            List<BoutRec> pending = new ArrayList<>();
            for (BoutRec b : manager.data().boutsOf(t.id, null))
                if (com.argutus.tournaments.logic.BookMath.boutPoolBettable(b.state, b.bKey)) pending.add(b);
            int perPage = 18;
            int pages = Math.max(1, (pending.size() + perPage - 1) / perPage);
            int page = Math.min(Math.max(0, bookPage.getOrDefault(p.getUniqueId(), 0)), pages - 1);
            int slot = 9;
            for (int i = page * perPage; i < Math.min(pending.size(), (page + 1) * perPage); i++) {
                BoutRec b = pending.get(i);
                act(p, inv, slot, item(Material.PAPER, "§fBack " + b.aName, "§7Bout " + b.id + " (" + b.format + ")", "§eClick, then type your stake in chat"), "betbout:" + b.id + ":" + b.aKey);
                act(p, inv, slot + 1, item(Material.PAPER, "§fBack " + b.bName, "§7Bout " + b.id + " (" + b.format + ")", "§eClick, then type your stake in chat"), "betbout:" + b.id + ":" + b.bKey);
                slot += 2;
            }
            if (page > 0) act(p, inv, 46, item(Material.ARROW, "§e← Earlier bouts", "§7Page " + page + " of " + pages), "bookpage:-1");
            if (page < pages - 1) act(p, inv, 52, item(Material.ARROW, "§eLater bouts →", "§7Page " + (page + 2) + " of " + pages), "bookpage:1");
            act(p, inv, 45, item(Material.GOLD_BLOCK, "§6Outright bet", "§7Pick a format's champion.", "§7Click, then type: <format> <entrant name|key> <amount>", "§7Team formats settle on the faction — its key works too (§T9)"), "betoutprompt");
        }
        // 1.0.3 (audit V8): stakes live on their own panel now — ALL of the
        // player's stakes on every card, the text `bets` scope, not this
        // tournament's first 7.
        long onThisCard = manager.data().stakesOfBettor(p.getUniqueId().toString()).stream()
                .filter(s -> s.tournamentId.equals(t.id)).count();
        act(p, inv, 47, item(Material.GOLD_NUGGET, "§6My stakes", "§7Every stake you hold, on every card (§T9).",
                "§7On this card: §f" + onThisCard), "nav:STAKES");
        // 1.0.3 (audit V5): the ledger this panel's lore calls public — now readable here.
        act(p, inv, 48, item(Material.WRITTEN_BOOK, "§6Public ledger", "§7Every stake, settlement and refund (§T9).",
                "§7Lines: §f" + manager.data().bookLedger.size()), "nav:LEDGER");
        p.openInventory(inv);
    }

    /** My stakes (1.0.3, audit V8): all of the player's stakes across all tournaments — the `bets` text scope. */
    private void openStakes(Player p) {
        Inventory inv = inv("My Stakes", 54);
        begin(p, "STAKES", inv, moneyFrom.getOrDefault(p.getUniqueId(), "nav:HUB"));
        List<StakeRec> stakes = manager.data().stakesOfBettor(p.getUniqueId().toString());
        int[] range = paginate(p, inv, "STAKES", stakes.size(), 45);
        int slot = 0;
        for (int i = range[0]; i < range[1]; i++) {
            StakeRec s = stakes.get(i);
            inv.setItem(slot++, item(Material.GOLD_NUGGET, "§f" + TournamentsManager.money(s.amount) + " on " + s.targetName,
                    "§7" + s.tournamentId + " · " + s.state + (s.state.equals("PAID") ? " — paid " + TournamentsManager.money(s.payout) : "")));
        }
        if (stakes.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7You hold no stakes", "§7The book's ledger is public — the Book panel, or /tournament ledger (§T9)"));
        p.openInventory(inv);
    }

    /** The public book ledger (1.0.3, audit V5): the same persisted lines the text `ledger` prints, latest 36 on this panel. */
    private void openLedger(Player p) {
        Inventory inv = inv("Book Ledger", 54);
        begin(p, "LEDGER", inv, moneyFrom.getOrDefault(p.getUniqueId(), "nav:HUB"));
        List<String> lines = manager.data().bookLedger;
        inv.setItem(4, item(Material.WRITTEN_BOOK, "§6The book's public ledger",
                "§7Every stake, settlement and refund, in order (§T9).",
                "§7Lines: §f" + lines.size() + (lines.size() > 36 ? " §7(showing the latest 36 — /tournament ledger prints all)" : "")));
        int slot = 9;
        for (String line : lines.subList(Math.max(0, lines.size() - 36), lines.size())) {
            if (slot > 44) break;
            inv.setItem(slot++, item(Material.PAPER, "§f" + line));
        }
        if (lines.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7The ledger is empty", "§7No stakes placed yet (§T9)"));
        p.openInventory(inv);
    }

    private void openRenown(Player p, RenownRec focus) {
        if (focus != null) renownFocus.put(p.getUniqueId(), focus);
        Inventory inv = inv("Renown", 54);
        begin(p, "RENOWN", inv);
        RenownRec mine = focus != null ? focus : manager.renownOf(p.getUniqueId().toString());
        if (mine != null) {
            // 1.0.3 (audit V3): the placements history rides the focus card — the
            // text leg printed it and the GUI never did. Latest 10 here; the full
            // list stays one command away, and the lore says so.
            List<String> lore = new ArrayList<>();
            lore.add("§7Renown: §f" + TournamentsManager.money(mine.points) + " §7· Bouts: §f" + mine.boutsWon + "W / " + mine.boutsFought + " fought"
                    + (mine.draws > 0 ? " · " + mine.draws + " draws" : "") + (mine.forfeits > 0 ? " · " + mine.forfeits + " forfeits" : "")
                    // 1.0.6 (full-audit FA-T7): the titles-WON count the
                    // text record prints — a counter, not the held list
                    // below: the two diverge once a title is stripped.
                    + " §7· Titles won: §f" + mine.titlesWon);
            lore.add("§7Titles: §f" + (mine.titles.isEmpty() ? "none held" : String.join(", ", mine.titles)));
            int from = Math.max(0, mine.placements.size() - 10);
            for (String line : mine.placements.subList(from, mine.placements.size())) lore.add("§7" + line);
            if (from > 0) lore.add("§7…and " + from + " earlier — /tournament renown " + mine.personName + " prints all");
            inv.setItem(4, item(Material.NAME_TAG, "§6" + mine.personName + (mine.epithet.isBlank() ? "" : " §e" + mine.epithet),
                    lore.toArray(new String[0])));
        } else inv.setItem(4, item(Material.NAME_TAG, "§7No renown record yet", "§7Fight in a tournament and the record begins (§T8)"));
        List<RenownRec> ranked = manager.renown().ranked();
        int[] range = paginate(p, inv, "RENOWN", ranked.size(), 36);
        int slot = 9;
        for (int i = range[0]; i < range[1]; i++) {
            RenownRec r = ranked.get(i);
            inv.setItem(slot++, item(Material.PLAYER_HEAD, "§f" + r.personName + (r.epithet.isBlank() ? "" : " §e" + r.epithet),
                    "§7Renown §f" + TournamentsManager.money(r.points) + " §7· " + r.boutsWon + " wins · " + r.titlesWon + " titles"));
        }
        act(p, inv, 45, item(Material.COMPASS, "§6Search a record", "§7Type a person's name in chat (§T8)"), "renownprompt");
        p.openInventory(inv);
    }

    private void openChampions(Player p) {
        Inventory inv = inv("Champions", 54);
        begin(p, "CHAMPIONS", inv);
        List<EntrantRec> citizens = new ArrayList<>();
        for (TournamentRec t : manager.data().active())
            for (EntrantRec e : manager.data().entrantsOf(t.id, null))
                if (e.citizen()) citizens.add(e);
        int[] range = paginate(p, inv, "CHAMPIONS", citizens.size(), 45);
        int slot = 0;
        for (int i = range[0]; i < range[1]; i++) {
            EntrantRec e = citizens.get(i);
            inv.setItem(slot++, item(Material.VILLAGER_SPAWN_EGG, "§f" + e.personName,
                    "§7" + e.tournamentId + " · " + e.format + " · " + e.status,
                    "§7Combat rating (rank ladder): §f" + e.rating));
        }
        if (citizens.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7No citizen champions in the field", "§7Leaders enter champions from a tournament's card (§T4)"));
        p.openInventory(inv);
    }

    private void openResults(Player p) {
        Inventory inv = inv("Results", 54);
        begin(p, "RESULTS", inv);
        List<TournamentRec> cards = new ArrayList<>();
        for (TournamentRec t : manager.data().tournaments)
            if (t.state.equals("COMPLETED") || t.state.equals("CANCELLED")) cards.add(t);
        int[] range = paginate(p, inv, "RESULTS", cards.size(), 45);
        int slot = 0;
        for (int ci = range[0]; ci < range[1]; ci++) {
            TournamentRec t = cards.get(ci);
            // 1.0.3 (audit V4): EVERY placement and the book handle — the text
            // `results` depth — and the card is clickable into its Detail, the
            // only GUI road a finished card had been missing.
            List<String> lore = new ArrayList<>();
            lore.add("§7" + t.hostName + " at " + t.groundsName + " · " + LocalDate.ofEpochDay(t.eventDay) + " · " + t.state);
            lore.add("§7Book handle: §f" + TournamentsManager.money(t.bookHandle));
            for (String format : t.formats) {
                List<EntrantRec> placed = new ArrayList<>();
                for (EntrantRec e : manager.data().entrantsOf(t.id, format)) if (e.placement > 0) placed.add(e);
                placed.sort((a, b) -> Integer.compare(a.placement, b.placement));
                for (EntrantRec e : placed)
                    lore.add(e.placement == 1 ? "§6" + format + " champion: §f" + e.personName
                            : "§7" + format + " #" + e.placement + " §f" + e.personName);
            }
            lore.add("§7Full record: the Annals (§T8) — in-game only (R31)");
            lore.add("§eClick for the card — detail, bracket, book");
            act(p, inv, slot++, item(Material.BOOK, "§6" + t.id, lore.toArray(new String[0])), "open:" + t.id);
        }
        if (cards.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7No completed cards yet"));
        p.openInventory(inv);
    }

    /** One card's results (1.0.3, audit V4): every placement, any state — the text `results <t>` twin. */
    private void openTournamentResults(Player p, TournamentRec t) {
        Inventory inv = inv("Results · " + t.id, 54);
        begin(p, "TRESULTS", inv, "open:" + t.id);
        inv.setItem(4, item(Material.BOOK, "§6" + t.id + " — " + t.hostName + " at " + t.groundsName,
                "§7" + LocalDate.ofEpochDay(t.eventDay) + " · " + t.state,
                "§7Book handle: §f" + TournamentsManager.money(t.bookHandle)));
        List<EntrantRec> placedAll = new ArrayList<>();
        for (String format : t.formats) {
            List<EntrantRec> placed = new ArrayList<>();
            for (EntrantRec e : manager.data().entrantsOf(t.id, format)) if (e.placement > 0) placed.add(e);
            placed.sort((a, b) -> Integer.compare(a.placement, b.placement));
            placedAll.addAll(placed);
        }
        int[] range = paginate(p, inv, "TRESULTS", placedAll.size(), 36);
        int slot = 9;
        for (int i = range[0]; i < range[1]; i++) {
            EntrantRec e = placedAll.get(i);
            inv.setItem(slot++, item(Material.PAPER, "§f" + e.format + " #" + e.placement + " " + e.personName, "§7" + e.status));
        }
        if (placedAll.isEmpty()) inv.setItem(22, item(Material.BARRIER, "§7No placements yet", "§7Placements land as formats complete (§T8)"));
        p.openInventory(inv);
    }

    /** The wizard calls at tier 1 — both legs do — so grand melee rides only at a capped size (§T2). */
    private boolean grandMeleeViable() {
        return CallMath.grandMeleeAllowed(1, manager.capFor("grand-melee"));
    }

    /** A draft worth discarding: any choice past the blank defaults (1.0.8, S9). */
    private static boolean draftHasContent(CallDraft d) {
        return !d.formats.isEmpty() || d.feeAll || d.deathAll || d.prizeAll
                || d.seed != 250 || !"HOST".equals(d.kitMode) || !"SYSTEM".equals(d.bookOperator)
                || !d.groundsName.isBlank();
    }

    private void openCall(Player p) {
        // 1.0.8 (GUI-flow audit S9): an untouched draft expires rather
        // than greeting the player forever; a live one is announced at
        // the hub door and can be discarded from the wizard itself.
        Long touched = callDraftTouchedAt.get(p.getUniqueId());
        if (touched != null && PromptMath.expired(touched, System.currentTimeMillis(), DRAFT_TIMEOUT_MS)) {
            callDrafts.remove(p.getUniqueId());
            callDraftTouchedAt.remove(p.getUniqueId());
        }
        CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
        callDraftTouchedAt.put(p.getUniqueId(), System.currentTimeMillis());
        Inventory inv = inv("Call a Tournament", 54);
        begin(p, "CALL", inv);
        boolean gmViable = grandMeleeViable();
        int slot = 9;
        for (String format : TournamentsManager.FORMATS) {
            boolean on = d.formats.contains(format);
            if (format.equals("grand-melee") && !gmViable && !on) {
                // 1.0.8 (GUI-flow audit L2) — NAMED CHOICE: the toggle
                // is GATED with the reason printed, not removed and
                // not left live. The manager refuses a full-size
                // grand melee at tier-1 grounds (§T2) and the wizard
                // calls at tier 1, so a normal toggle promised a card
                // that could never be called; gating on CallMath's
                // rule means the toggle lights up the moment the
                // configured cap makes the call viable.
                inv.setItem(slot++, item(Material.BARRIER, "§7grand-melee — unavailable",
                        "§cThe Grand Melee at full size (cap " + manager.capFor("grand-melee") + ") needs",
                        "§ctier-2 grounds (§T2); the wizard calls at tier 1.",
                        "§7Lower tournaments.caps.grand-melee to 16 or less",
                        "§7and it can be called from here."));
                continue;
            }
            List<String> lore = new ArrayList<>(List.of("§7Click to toggle this format on the card (§T5)"));
            if (format.equals("grand-melee") && !gmViable)
                lore.add("§cOn this draft from an earlier configuration — the call will refuse it (§T2)");
            act(p, inv, slot++, item(on ? Material.LIME_DYE : Material.GRAY_DYE, (on ? "§a" : "§7") + format,
                    lore.toArray(new String[0])), "callformat:" + format);
        }
        act(p, inv, 18, item(Material.CHEST, "§6Kit: " + d.kitMode, "§7HOST = identical kit, full renown. OPEN = own gear, half renown (§T5)"), "callkit");
        act(p, inv, 19, item(Material.GOLD_INGOT, "§6Seed per format: " + TournamentsManager.money(d.seed), "§7From your treasury into escrow at the call (§T3).", "§eClick, then type the amount in chat"), "callseed");
        act(p, inv, 20, item(Material.PAPER, "§6Entry fees: " + (d.feeAll ? "FEE (" + TournamentsManager.money(manager.plugin().getConfig().getDouble("tournaments.entry-fee", 25)) + ")" : "FREE"), "§7Applies to every format on the card (§T3)"), "callfee");
        act(p, inv, 21, item(d.deathAll ? Material.TNT : Material.GRAY_DYE, "§6Deathmatch: " + (d.deathAll ? "§cON — player-only, fights to death (R27)" : "§7OFF"), "§7Citizens can never be entered on a deathmatch card (§T5)"), "calldeath");
        act(p, inv, 22, item(Material.DIAMOND_SWORD, "§6Champion's prize: " + (d.prizeAll ? "ON" : "OFF"), "§7A named blade for each format's winner (§T12).", "§7Premium per format: §f" + TournamentsManager.money(manager.plugin().getConfig().getDouble("tournaments.prize.premium", 500))), "callprize");
        act(p, inv, 23, item(Material.BOOK, "§6Book operator: " + ("SYSTEM".equals(d.bookOperator) ? "Grounds book (cut burned)" : "Company " + bookOperatorName(d.bookOperator)), "§7Click to cycle system / your companies (§T9, R30)"), "callbook");
        act(p, inv, 24, item(Material.OAK_SIGN, "§6Grounds name: " + (d.groundsName.isBlank() ? "(type in chat)" : d.groundsName), "§7The grounds is WHERE YOU STAND — stand in your arena.", "§eClick, then type the grounds name in chat"), "callgrounds");
        // 1.0.7 (re-audit 2 NEW-1): the confirm's total is the SHARED
        // CallMath.escrowTotal — the sum the manager debits and the
        // text leg discloses. The inline copy this replaces was
        // numerically identical, but a second home for the arithmetic
        // is a silent divergence waiting for per-format prize picks.
        // The wizard's inputs map onto the sum's own terms: the prize
        // flag is all-or-nothing (the confirm handler passes prize =
        // every format or none), so the prize-format count is the
        // format count or zero; and the count keeps the wizard's
        // standing max(1, …) floor, so an unpicked draft still quotes
        // a one-format card exactly as it did (the call itself
        // refuses an empty card at execution).
        int callFormats = Math.max(1, d.formats.size());
        double total = CallMath.escrowTotal(d.seed, callFormats,
                manager.plugin().getConfig().getDouble("tournaments.prize.premium", 500),
                d.prizeAll ? callFormats : 0);
        act(p, inv, 40, item(Material.EMERALD, "§a§lCALL THE TOURNAMENT", "§7Total escrow from your treasury: §f" + TournamentsManager.money(total),
                // 1.0.3 (audit V15): the event day is computed in the MANAGER's zone —
                // LocalDate.now() read the JVM default zone and could promise a
                // different day than the one actually called, near midnight.
                "§7Event day: §f" + LocalDate.ofEpochDay(manager.todayEpochDay() + manager.plugin().getConfig().getInt("tournaments.lead-time-days", 3)),
                "§cConfirm only when the card is right (§T3)"), "callconfirm");
        // 1.0.8 (GUI-flow audit S9): a started draft can be dropped
        // deliberately, from the wizard itself.
        if (draftHasContent(d))
            act(p, inv, 41, item(Material.BARRIER, "§cDiscard draft", "§7Drop every choice on this card and start the wizard over (§T3)"), "calldiscard");
        p.openInventory(inv);
    }

    private void openManage(Player p, TournamentRec t) {
        Inventory inv = inv("Manage · " + t.id, 54);
        begin(p, "MANAGE", inv, "open:" + t.id);
        act(p, inv, 9, item(Material.LADDER, "§6Draw brackets now", "§7Seeding by renown; byes to the top seeds (§T6)"), "draw");
        act(p, inv, 10, item(Material.GOLDEN_SWORD, "§6Start next bout", "§7The card runs in published order (§T6)"), "startbout");
        if (t.state.equals("SUSPENDED")) act(p, inv, 11, item(Material.CLOCK, "§aResume", "§7Purses stayed escrowed through the pause (§T6)"), "resume");
        else act(p, inv, 11, item(Material.CLOCK, "§eSuspend", "§7A pause, never a cancellation (§T6)"), "suspend");
        // 1.0.8 (GUI-flow audit S9): an arm renders only while it is
        // fresh — a stale arm no longer greets a later sitting already
        // confirmed, which collapsed the two-click protection to one.
        boolean armed = t.id.equals(cancelArmed.get(p.getUniqueId())) && armFresh(cancelArmedAt, p.getUniqueId());
        if (!t.firstBoutFought) {
            double seedBack = t.seedPerFormat * t.formats.size();
            act(p, inv, 12, item(Material.BARRIER, armed ? "§c§lCONFIRM CANCEL" : "§cCancel tournament",
                    "§7Refunds: seed §f" + TournamentsManager.money(seedBack) + "§7 to your treasury, every fee", "§7to its entrant, every stake to its bettor (§T7)",
                    armed ? "§cClick again to confirm" : "§7Click once to arm, again to confirm"), "cancel");
        } else {
            // 1.0.8 (GUI-flow audit S4): Forfeit — the panel's most
            // destructive act — takes the same two-click arm Cancel
            // has always had, instead of firing on a single click.
            boolean fArmed = t.id.equals(forfeitArmed.get(p.getUniqueId())) && armFresh(forfeitArmedAt, p.getUniqueId());
            act(p, inv, 12, item(Material.BARRIER, fArmed ? "§c§lCONFIRM FORFEIT" : "§cForfeit as host",
                    "§7The seed stays in the purse and pays completed", "§7results; the rest escrows pending resume (§T7)",
                    fArmed ? "§cClick again to confirm — this cannot be undone" : "§7Click once to arm, again to confirm"), "forfeit");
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
                case "UPCOMING" -> { resetListPage(p, "UPCOMING"); openUpcoming(p); }
                case "RENOWN" -> { resetListPage(p, "RENOWN"); renownFocus.remove(p.getUniqueId()); openRenown(p, null); }
                case "RESULTS" -> { resetListPage(p, "RESULTS"); openResults(p); }
                case "CHAMPIONS" -> { resetListPage(p, "CHAMPIONS"); openChampions(p); }
                case "CALL" -> {
                    // 1.0.8 (GUI-flow audit S9): a restored draft says
                    // so at the door — it never greets the player silently.
                    CallDraft existing = callDrafts.get(p.getUniqueId());
                    Long touched = callDraftTouchedAt.get(p.getUniqueId());
                    if (existing != null && draftHasContent(existing) && touched != null
                            && !PromptMath.expired(touched, System.currentTimeMillis(), DRAFT_TIMEOUT_MS))
                        p.sendMessage("§7[Tournaments] Your unfinished call draft was restored — the wizard's Discard button drops it (§T3).");
                    openCall(p);
                }
                case "BRACKET" -> { if (t != null) { resetListPage(p, "BRACKET"); openBracket(p, t); } }
                case "BOOK" -> { if (t != null) { bookPage.put(p.getUniqueId(), 0); openBook(p, t); } }
                case "MANAGE" -> { if (t != null) openManage(p, t); }
                case "TRESULTS" -> { if (t != null) { resetListPage(p, "TRESULTS"); openTournamentResults(p, t); } }
                case "STAKES" -> { moneyFrom.put(p.getUniqueId(), view.equals("BOOK") ? "nav:BOOK" : "nav:HUB"); resetListPage(p, "STAKES"); openStakes(p); }
                case "LEDGER" -> { moneyFrom.put(p.getUniqueId(), view.equals("BOOK") ? "nav:BOOK" : "nav:HUB"); openLedger(p); }
            }
            return;
        }
        if (action.startsWith("page:")) {
            // 1.0.5 (PD-06): list-panel paging — the Book pattern, generalised.
            String[] parts = action.split(":");
            String pageView = parts[1];
            int next = Math.max(0, listPage(p, pageView) + Integer.parseInt(parts[2]));
            listPages.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(pageView, next);
            switch (pageView) {
                case "UPCOMING" -> openUpcoming(p);
                case "BRACKET" -> { if (t != null) openBracket(p, t); }
                case "CHAMPIONS" -> openChampions(p);
                case "RENOWN" -> openRenown(p, renownFocus.get(p.getUniqueId()));
                case "STAKES" -> openStakes(p);
                case "RESULTS" -> openResults(p);
                case "TRESULTS" -> { if (t != null) openTournamentResults(p, t); }
                default -> {}
            }
            return;
        }
        if (action.startsWith("bookpage:")) {
            int next = bookPage.getOrDefault(p.getUniqueId(), 0) + Integer.parseInt(action.substring(9));
            bookPage.put(p.getUniqueId(), Math.max(0, next));
            if (t != null) openBook(p, t);
            return;
        }
        if (action.startsWith("open:")) {
            TournamentRec x = manager.data().tournamentById(action.substring(5));
            if (x != null) {
                // 1.0.8 (GUI-flow audit S1): Detail remembers the list
                // it was opened from. Back-navigation INTO Detail (from
                // Bracket/Book/Manage/TResults) keeps the earlier
                // parent — only a fresh list click re-parents it.
                if (view.equals("UPCOMING") || view.equals("RESULTS"))
                    detailFrom.put(p.getUniqueId(), view.equals("RESULTS") ? "nav:RESULTS" : "nav:UPCOMING");
                openDetail(p, x);
            }
            return;
        }
        if (action.startsWith("gobook:")) {
            // 1.0.8 (GUI-flow audit S8): land in the Book on the page
            // holding this bout — the pending list is rebuilt in the
            // Book panel's own order and paging (18 to a page).
            if (t != null) {
                List<BoutRec> pending = new ArrayList<>();
                for (BoutRec b : manager.data().boutsOf(t.id, null))
                    if (BookMath.boutPoolBettable(b.state, b.bKey)) pending.add(b);
                int idx = -1;
                for (int i = 0; i < pending.size(); i++)
                    if (pending.get(i).id.equals(action.substring(7))) { idx = i; break; }
                bookPage.put(p.getUniqueId(), idx < 0 ? 0 : idx / 18);
                openBook(p, t);
            }
            return;
        }
        // 1.0.9 (GUI-flow re-audit NEW-1): the renown search needs
        // no selection (PromptMath.needsNoSelection) — the guard
        // must not swallow its click, or the Renown panel's only
        // interactive feature is dead until some card's Detail has
        // been opened once.
        if (t == null && !view.equals("CALL") && !PromptMath.needsNoSelection(action)) return;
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
            armInput(p, "champion:" + t.id);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type: <citizen name> <format> — e.g. 'Aldric melee'. Your faction's citizens only (§T4)." + PROMPT_HINT);
            return;
        }
        if (action.equals("championwithdrawprompt") && t != null) {
            armInput(p, "championwithdraw:" + t.id);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type: <citizen name> <format> — the champion your faction withdraws (§T4)." + PROMPT_HINT);
            return;
        }
        if (action.startsWith("betbout:")) {
            String[] parts = action.split(":");
            armInput(p, "betbout:" + parts[1] + ":" + parts[2]);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type your stake amount (pari-mutuel pool, §T9)." + PROMPT_HINT);
            return;
        }
        if (action.equals("betoutprompt")) {
            armInput(p, "betout:" + t.id);
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type: <format> <entrant name|key> <amount> — pick the champion; team formats take the faction key (§T9)." + PROMPT_HINT);
            return;
        }
        if (action.equals("renownprompt")) {
            armInput(p, "renown");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the person's name to read their renown record (§T8)." + PROMPT_HINT);
            return;
        }
        if (view.equals("CALL")) { handleCall(p, action); return; }
        if (view.equals("MANAGE") && t != null) { handleManage(p, t, action); }
    }

    private void handleCall(Player p, String action) {
        CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
        if (action.startsWith("callformat:")) {
            String f = action.substring(11);
            // 1.0.8 (GUI-flow audit L2): grand melee cannot be toggled
            // ON while the call would refuse it (the render gates it
            // too); toggling an inherited one OFF always works.
            if (f.equals("grand-melee") && !d.formats.contains(f) && !grandMeleeViable()) {
                p.sendMessage("§c[Tournaments] The Grand Melee at full size (cap " + manager.capFor("grand-melee")
                        + ") needs tier-2 grounds (§T2); the wizard calls at tier 1. Lower tournaments.caps.grand-melee to 16 or less to call it here.");
                openCall(p);
                return;
            }
            if (!d.formats.remove(f)) d.formats.add(f);
            openCall(p);
        } else if (action.equals("calldiscard")) {
            // 1.0.8 (GUI-flow audit S9): the deliberate drop.
            callDrafts.remove(p.getUniqueId());
            callDraftTouchedAt.remove(p.getUniqueId());
            p.sendMessage("§7[Tournaments] Draft discarded — the wizard starts over (§T3).");
            openCall(p);
        } else if (action.equals("callkit")) {
            d.kitMode = d.kitMode.equals("HOST") ? "OPEN" : "HOST";
            openCall(p);
        } else if (action.equals("callfee")) { d.feeAll = !d.feeAll; openCall(p); }
        else if (action.equals("calldeath")) { d.deathAll = !d.deathAll; openCall(p); }
        else if (action.equals("callprize")) { d.prizeAll = !d.prizeAll; openCall(p); }
        else if (action.equals("callseed")) {
            armInput(p, "callseed");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the purse seed per format (minimum "
                    + TournamentsManager.money(manager.plugin().getConfig().getDouble("tournaments.min-purse-seed", 250)) + ", §T3)." + PROMPT_HINT);
        } else if (action.equals("callgrounds")) {
            armInput(p, "callgrounds");
            p.closeInventory();
            p.sendMessage("§7[Tournaments] Type the grounds name. The grounds itself is where you stand when you confirm (§T2)." + PROMPT_HINT);
        } else if (action.equals("callbook")) {
            // Cycle SYSTEM -> each of YOUR companies -> SYSTEM (R30: both books exist).
            // 1.0.3 (audit V10): the cycle is scoped to the caller — companies the
            // player heads as CEO, the only ownership the Companies hook exposes.
            // It previously cycled EVERY company on the server while the lore said
            // "your companies", licensing the book (and its R30 cut) to strangers.
            List<String> ops = new ArrayList<>();
            ops.add("SYSTEM");
            if (manager.companies().available())
                for (var c : manager.companies().companies())
                    if (p.getUniqueId().equals(c.ceo())) ops.add(c.id().toString());
            int idx = ops.indexOf(d.bookOperator);
            d.bookOperator = ops.get((idx + 1) % ops.size());
            openCall(p);
        } else if (action.equals("callconfirm")) {
            var f = factionOf(p);
            if (f == null) { p.sendMessage("§c[Tournaments] You are not in a faction."); return; }
            // 1.0.3 (audit V14): the leader gate is re-checked at EXECUTION, as the
            // text leg does — a rank change between opening the wizard and
            // confirming must not slip a call through on a stale render.
            if (!manager.isLeader(f, p.getUniqueId())) { p.sendMessage("§c[Tournaments] Only your faction leader can call a tournament (§T3)."); return; }
            if (d.formats.isEmpty()) { p.sendMessage("§c[Tournaments] Pick at least one format (§T3)."); return; }
            List<String> formats = new ArrayList<>(d.formats);
            List<String> fee = d.feeAll ? formats : List.of();
            List<String> death = d.deathAll ? formats : List.of();
            List<String> prize = d.prizeAll ? formats : List.of();
            String groundsName = d.groundsName.isBlank() ? "Arena of " + f.name() : d.groundsName;
            // 1.0.8 (GUI-flow audit L1): a REFUSED call is not the end
            // of the wizard. The manager returns a line on success and
            // refusal alike, so the outcome is read off the board
            // (CallMath.callLanded): on success the draft is spent and
            // the board shows, exactly as before; on refusal the draft
            // survives untouched, the reason is attached, and the
            // player lands back in the wizard to fix the one thing.
            int before = manager.data().tournaments.size();
            String msg = manager.callTournament(f, groundsName, groundsName, p.getLocation(), 1,
                    formats, fee, death, prize, d.kitMode, d.seed, d.bookOperator, false, p.getUniqueId());
            if (CallMath.callLanded(before, manager.data().tournaments.size())) {
                p.sendMessage("§6[Tournaments] " + msg);
                callDrafts.remove(p.getUniqueId());
                callDraftTouchedAt.remove(p.getUniqueId());
                openUpcoming(p);
            } else {
                p.sendMessage("§c[Tournaments] The call was refused — your draft is unchanged: " + msg);
                openCall(p);
            }
        }
    }

    private void handleManage(Player p, TournamentRec t, String action) {
        // 1.0.3 (audit V14): execution-time re-check — the Manage buttons render
        // only for the host leader, but a rank/host change between render and
        // click must be honoured here exactly as the text leg's hostGate does.
        if (!hostLeader(p, t)) {
            p.sendMessage("§c[Tournaments] Only the host faction's leader can manage " + t.id + " (§T3).");
            openHub(p);
            return;
        }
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
            case "forfeit" -> {
                // 1.0.8 (GUI-flow audit S4): the two-click arm, as
                // Cancel — one click arms, the second (inside the
                // deliberation window) fires.
                if (t.id.equals(forfeitArmed.get(p.getUniqueId())) && armFresh(forfeitArmedAt, p.getUniqueId())) {
                    forfeitArmed.remove(p.getUniqueId());
                    forfeitArmedAt.remove(p.getUniqueId());
                    p.sendMessage("§6[Tournaments] " + manager.hostForfeit(t));
                    openManage(p, t);
                } else {
                    forfeitArmed.put(p.getUniqueId(), t.id);
                    forfeitArmedAt.put(p.getUniqueId(), System.currentTimeMillis());
                    openManage(p, t);
                }
            }
            case "cancel" -> {
                if (t.id.equals(cancelArmed.get(p.getUniqueId())) && armFresh(cancelArmedAt, p.getUniqueId())) {
                    cancelArmed.remove(p.getUniqueId());
                    cancelArmedAt.remove(p.getUniqueId());
                    p.sendMessage("§6[Tournaments] " + manager.cancel(t, false, p.getName()));
                    openUpcoming(p);
                } else {
                    cancelArmed.put(p.getUniqueId(), t.id);
                    cancelArmedAt.put(p.getUniqueId(), System.currentTimeMillis());
                    openManage(p, t);
                }
            }
            case "barprompt" -> {
                armInput(p, "bar:" + t.id);
                p.closeInventory();
                p.sendMessage("§7[Tournaments] Type the faction name to bar from entry (§T4)." + PROMPT_HINT);
            }
            case "inviteprompt" -> {
                armInput(p, "invite:" + t.id);
                p.closeInventory();
                p.sendMessage("§7[Tournaments] Type the enemy faction's name to invite under the truce (R28)." + PROMPT_HINT);
            }
            default -> {}
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player p = event.getPlayer();
        String mode = pendingInput.get(p.getUniqueId());
        if (mode == null) return;
        // 1.0.8 (GUI-flow audit S2): an EXPIRED prompt consumes
        // nothing — the message goes out as ordinary chat and the
        // stale capture is dropped.
        Long armedAt = pendingInputAt.get(p.getUniqueId());
        if (armedAt == null || PromptMath.expired(armedAt, System.currentTimeMillis(), PROMPT_TIMEOUT_MS)) {
            pendingInput.remove(p.getUniqueId());
            pendingInputAt.remove(p.getUniqueId());
            return;
        }
        event.setCancelled(true);
        pendingInput.remove(p.getUniqueId());
        pendingInputAt.remove(p.getUniqueId());
        String msg = event.getMessage().trim();
        if (PromptMath.isCancel(msg)) {
            // The cancel word is consumed (it was never chat) and the
            // player is returned to the panel the prompt came from.
            Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                p.sendMessage("§7[Tournaments] Prompt cancelled — nothing was entered.");
                reopenAfterPrompt(p, mode);
            });
            return;
        }
        Bukkit.getScheduler().runTask(manager.plugin(), () -> handleInput(p, mode, msg));
    }

    /** Nothing armed survives a relog (1.0.8, S2/S9): prompts and two-click arms die with the session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        pendingInput.remove(id);
        pendingInputAt.remove(id);
        cancelArmed.remove(id);
        cancelArmedAt.remove(id);
        forfeitArmed.remove(id);
        forfeitArmedAt.remove(id);
    }

    /** Where a cancelled prompt returns the player: the panel it was armed from (1.0.8, S2). */
    private void reopenAfterPrompt(Player p, String mode) {
        if (mode.equals("callseed") || mode.equals("callgrounds")) { openCall(p); return; }
        if (mode.equals("renown")) { openRenown(p, null); return; }
        if (mode.startsWith("champion:") || mode.startsWith("championwithdraw:")) {
            boolean withdraw = mode.startsWith("championwithdraw:");
            TournamentRec t = manager.data().tournamentById(mode.substring(withdraw ? 17 : 9));
            if (t != null) { openDetail(p, t); return; }
        }
        if (mode.startsWith("betbout:") || mode.startsWith("betout:")) {
            TournamentRec t = mode.startsWith("betout:")
                    ? manager.data().tournamentById(mode.substring(7)) : selected(p);
            if (t != null) { openBook(p, t); return; }
        }
        if (mode.startsWith("bar:") || mode.startsWith("invite:")) {
            boolean bar = mode.startsWith("bar:");
            TournamentRec t = manager.data().tournamentById(mode.substring(bar ? 4 : 7));
            if (t != null) { openManage(p, t); return; }
        }
        openHub(p);
    }

    private void handleInput(Player p, String mode, String msg) {
        if (mode.equals("callseed")) {
            CallDraft d = callDrafts.computeIfAbsent(p.getUniqueId(), k -> new CallDraft());
            double minSeed = manager.plugin().getConfig().getDouble("tournaments.min-purse-seed", 250);
            try {
                double v = Double.parseDouble(msg);
                // 1.0.8 (GUI-flow audit L1): the seed is judged where
                // it is typed, against the minimum the prompt itself
                // states (CallMath.seedAcceptable) — a bad seed keeps
                // the draft's old value instead of riding to a confirm
                // refusal. The manager re-checks at the call regardless.
                if (CallMath.seedAcceptable(v, minSeed)) {
                    d.seed = v;
                    p.sendMessage("§6[Tournaments] Seed per format set to " + TournamentsManager.money(d.seed) + ".");
                } else {
                    p.sendMessage("§c[Tournaments] The purse seed per format must be at least " + TournamentsManager.money(minSeed)
                            + " (§T3) — the draft keeps " + TournamentsManager.money(d.seed) + ".");
                }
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
            if (found == null) {
                p.sendMessage("§7[Tournaments] No renown record under that name (§T8).");
                // 1.0.9 (GUI-flow re-audit NEW-2): a failed search
                // returns to the Renown panel, as the cancel path
                // already does — not a panel-less dead end.
                openRenown(p, null);
            }
            else openRenown(p, found);
            return;
        }
        if (mode.startsWith("champion:") || mode.startsWith("championwithdraw:")) {
            boolean withdraw = mode.startsWith("championwithdraw:");
            TournamentRec t = manager.data().tournamentById(mode.substring(withdraw ? 17 : 9));
            var f = factionOf(p);
            // 1.0.9 (GUI-flow re-audit NEW-2): every failure branch
            // below returns to Detail, the panel the prompt came
            // from — the success path already ends there.
            // 1.0.10 (flowtrain audit NEW-C): a consumed line always
            // ANSWERS — the factionless case below reopened Detail
            // without a word about why nothing was entered.
            if (t == null || f == null) {
                if (t == null) {
                    p.sendMessage("§c[Tournaments] That tournament is gone — nothing was "
                            + (withdraw ? "withdrawn." : "entered."));
                } else {
                    p.sendMessage("§c[Tournaments] You are not in a faction — champions are "
                            + (withdraw ? "withdrawn" : "entered") + " by their faction (§T4).");
                    openDetail(p, t);
                }
                return;
            }
            // 1.0.3 (audit V14): the leader/officer gate is re-checked at execution,
            // not only when the Detail buttons rendered.
            if (!manager.isLeader(f, p.getUniqueId()) && !manager.isOfficerOrLeader(f, p.getUniqueId())) {
                p.sendMessage("§c[Tournaments] Only your faction leader (or the Director for NPC factions) "
                        + (withdraw ? "withdraws" : "enters") + " champions (§T4).");
                openDetail(p, t);
                return;
            }
            String[] parts = msg.split("\\s+");
            if (parts.length < 2) { p.sendMessage("§c[Tournaments] Type: <citizen name> <format>."); openDetail(p, t); return; }
            String format = parts[parts.length - 1].toLowerCase(Locale.ROOT);
            String citizen = msg.substring(0, msg.length() - parts[parts.length - 1].length()).trim();
            if (!withdraw) {
                p.sendMessage("§6[Tournaments] " + manager.enterChampion(t, format, f, citizen));
            } else {
                // 1.0.3 (audit V1): the GUI withdraw carries the text leg's gate —
                // the champion must be the caller's own faction's entry.
                String citizenId = manager.npcs().available()
                        ? (manager.npcs().citizenExists(citizen) ? citizen : manager.npcs().citizenIdByName(citizen)) : null;
                if (citizenId == null) { p.sendMessage("§c[Tournaments] No citizen '" + citizen + "'."); openDetail(p, t); return; }
                EntrantRec entry = manager.data().entrantOf(t.id, format, "npc:" + citizenId);
                if (entry == null) { p.sendMessage("§c[Tournaments] That citizen is not entered in " + format + " in " + t.id + "."); openDetail(p, t); return; }
                if (!f.id().equals(entry.faction)) {
                    p.sendMessage("§c[Tournaments] That champion fights for another faction — only its own faction can withdraw it (§T4).");
                    openDetail(p, t);
                    return;
                }
                p.sendMessage("§6[Tournaments] " + manager.withdraw(t, format, "npc:" + citizenId));
            }
            openDetail(p, t);
            return;
        }
        if (mode.startsWith("betbout:")) {
            String[] parts = mode.split(":");
            BoutRec b = manager.data().boutById(parts[1]);
            // The bout's own card, not merely the last selected one.
            TournamentRec t = b != null ? manager.data().tournamentById(b.tournamentId) : selected(p);
            try {
                double amount = Double.parseDouble(msg);
                // 1.0.10 (flowtrain audit NEW-C): a bout that no
                // longer resolves answers too — pre-1.0.10 the stake
                // line was parsed and swallowed in silence.
                if (b == null) p.sendMessage("§c[Tournaments] That bout is gone — no stake was placed.");
                else if (t != null) p.sendMessage("§6[Tournaments] " + manager.placeBet(p, t, "bout", b.id, parts[2], amount));
            } catch (NumberFormatException e) { p.sendMessage("§c[Tournaments] That is not a number."); }
            // 1.0.8 (GUI-flow audit S3): the betting loop reopens the
            // Book — a second bout is one click away, not a re-walk of
            // Hub → card → Book. Champion and bar/invite inputs
            // already returned to their panels; bets now do too.
            if (t != null) openBook(p, t);
            return;
        }
        if (mode.startsWith("betout:")) {
            TournamentRec t = manager.data().tournamentById(mode.substring(7));
            if (t == null) return;
            String[] parts = msg.split("\\s+");
            if (parts.length < 3) { p.sendMessage("§c[Tournaments] Type: <format> <entrant name> <amount>."); openBook(p, t); return; }
            try {
                double amount = Double.parseDouble(parts[parts.length - 1]);
                String format = parts[0].toLowerCase(Locale.ROOT);
                String name = msg.substring(parts[0].length(), msg.length() - parts[parts.length - 1].length()).trim();
                // 1.0.3 (audit V7): resolve by name OR personKey, and
                // accept a faction key for team formats. 1.0.6
                // (full-audit FA-T1): the walk itself is now the ONE
                // shared rule, EntryMath.resolveOutrightTarget — the
                // text parser walks it too, after its own copy refused
                // the faction key outright.
                List<com.argutus.tournaments.logic.EntryMath.EntrantRef> refs = new ArrayList<>();
                for (EntrantRec e : manager.data().entrantsOf(t.id, format))
                    refs.add(new com.argutus.tournaments.logic.EntryMath.EntrantRef(
                            e.personName, e.personKey, e.faction == null ? null : e.faction.toString()));
                String targetKey = com.argutus.tournaments.logic.EntryMath.resolveOutrightTarget(refs, name);
                if (targetKey == null) { p.sendMessage("§c[Tournaments] No entrant '" + name + "' in " + format + " (team bets take the faction key)."); openBook(p, t); return; }
                p.sendMessage("§6[Tournaments] " + manager.placeBet(p, t, "format", format, targetKey, amount));
            } catch (NumberFormatException e) { p.sendMessage("§c[Tournaments] The amount must be a number."); }
            // 1.0.8 (GUI-flow audit S3): back to the Book, as bout bets.
            openBook(p, t);
            return;
        }
        if (mode.startsWith("bar:") || mode.startsWith("invite:")) {
            boolean bar = mode.startsWith("bar:");
            TournamentRec t = manager.data().tournamentById(mode.substring(bar ? 4 : 7));
            if (t == null) return;
            // 1.0.3 (audit V14): host-leader re-check at execution, as in text.
            // 1.0.9 (GUI-flow re-audit NEW-2): both refusals return
            // to Manage, the panel the prompt came from.
            if (!hostLeader(p, t)) {
                p.sendMessage("§c[Tournaments] Only the host faction's leader can manage " + t.id + " (§T3).");
                openManage(p, t);
                return;
            }
            FactionsHook.FactionInfo target = null;
            if (manager.factions().available())
                for (var fi : manager.factions().allFactions()) if (fi.name().equalsIgnoreCase(msg)) { target = fi; break; }
            if (target == null) { p.sendMessage("§c[Tournaments] No faction named '" + msg + "'."); openManage(p, t); return; }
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
