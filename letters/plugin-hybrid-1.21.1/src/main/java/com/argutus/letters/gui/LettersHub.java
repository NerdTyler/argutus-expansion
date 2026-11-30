package com.argutus.letters.gui;

import com.argutus.letters.LettersManager;
import com.argutus.letters.hook.FactionsHook;
import com.argutus.letters.logic.LetterMath;
import com.argutus.letters.logic.LetterRules;
import com.argutus.letters.logic.SendParse;
import com.argutus.letters.model.LetterRec;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /letter GUI hub (SPEC §L14 + the INTERFACE LAW: the GUI is the
 * primary surface; the /letter text command carries full parity —
 * every panel here has a subcommand twin, every button a typed
 * equivalent; controller parity rides the GUI).
 *
 * Panels: the hub, INBOX (delivered letters, seal state shown, read
 * in place), OUTBOX (drafts — including Director-drafted instruments
 * awaiting a leader's dispatch, §L11: the dispatch act is the
 * human's alone), the DRAFT panel (a stored draft's dispatch
 * choices — carrier, seal, escort — and its discard, 1.0.6), the
 * IN-TRANSIT board (own letters: state + estimate band), the
 * ARCHIVE (the faction's Tier 1+ record, transcripts readable), the
 * COMPOSER (tier picker -> terms pickers for Tier 2 -> free page ->
 * dispatch choices: carrier, seal, escort), the INSTRUMENT panel
 * (a delivered Tier 2 instrument's read / countersign / decline
 * face, §L10.1), the READ panel (the letter rendered in place,
 * 1.0.6), the CONFIRM panel (every committing act — dispatch,
 * countersign, decline, decoy, discard — names itself, its
 * recipient and its price there first, 1.0.6), POST DESK
 * designation from the hub, and the held-book open gesture
 * (right-click on air — the read act, §L9.2 seal-break included),
 * the SEAL registry view, and MAILBOX designation.
 *
 * Structure mirrors JusticeHub: title prefix, viewOf / slotActions
 * maps, item()/begin()/act() helpers, a back button, chat capture
 * for free-text inputs. All state changes go through
 * LettersManager — this class renders and dispatches only.
 */
public final class LettersHub implements Listener {
    private static final String T = "§8Argutus Letters";
    private final LettersManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    /** List paging (1.0.4, the house pattern): per player, per panel —
     *  list panels page at 45 instead of silently truncating, and the
     *  page math is pure statics below so the test suite can pin it. */
    private final Map<UUID, Map<String, Integer>> listPages = new HashMap<>();
    /** Chat capture: player -> mode ("body", "sealmark", "terms", "recipient", "escort", "descort:<id>"). */
    private final Map<UUID, String> pendingInput = new HashMap<>();
    /** When each chat capture was armed (1.0.6): a capture EXPIRES —
     *  an armed prompt is a visible, bounded state, never a trap that
     *  eats a chat line minutes or a relog later (GUI-flow S6). */
    private final Map<UUID, Long> pendingInputAt = new HashMap<>();
    /** The confirmation panel's pending act + where Cancel returns to
     *  (1.0.6, GUI-flow L3): every committing act in the plugin —
     *  dispatch, countersign, decline, decoy, discard — passes
     *  through the one confirm panel, which names the act, the
     *  recipient and the price before anything moves. */
    private final Map<UUID, String> pendingConfirm = new HashMap<>();
    private final Map<UUID, String> confirmReturn = new HashMap<>();
    /** Where the read panel's Back returns to (1.0.6, GUI-flow S5). */
    private final Map<UUID, String> readReturn = new HashMap<>();
    private final Map<UUID, Compose> composeOf = new HashMap<>();
    /** Dispatch choices keyed by player AND draft (1.0.7, re-audit
     *  NEW-1): the 1.0.6 map was keyed by player alone, so carrier /
     *  seal / escort chosen for draft A were still in force when the
     *  same player opened draft B. Each draft now carries its OWN
     *  choices; a draft never touched starts from the defaults. */
    private final Map<UUID, Map<String, DraftSend>> draftSendOf = new HashMap<>();

    /** The choices for THIS player's THIS draft, created at the
     *  defaults on first touch. */
    private DraftSend draftSend(Player p, String draftId) {
        return draftSendIn(draftSendOf, p.getUniqueId(), draftId);
    }

    /** The choices for THIS player's THIS draft, or a throwaway
     *  default set when none were ever chosen (render / confirm
     *  paths must not create state by looking). */
    private DraftSend draftSendOrDefault(Player p, String draftId) {
        return draftSendPeekIn(draftSendOf, p.getUniqueId(), draftId);
    }

    /** Forget one draft's choices (it was dispatched or discarded). */
    private void clearDraftSend(Player p, String draftId) {
        draftSendClearIn(draftSendOf, p.getUniqueId(), draftId);
    }

    static DraftSend draftSendIn(Map<UUID, Map<String, DraftSend>> store, UUID player, String draftId) {
        return store.computeIfAbsent(player, k -> new HashMap<>())
                .computeIfAbsent(draftId, k -> new DraftSend());
    }

    static DraftSend draftSendPeekIn(Map<UUID, Map<String, DraftSend>> store, UUID player, String draftId) {
        Map<String, DraftSend> byDraft = store.get(player);
        DraftSend ds = byDraft == null ? null : byDraft.get(draftId);
        return ds != null ? ds : new DraftSend();
    }

    static void draftSendClearIn(Map<UUID, Map<String, DraftSend>> store, UUID player, String draftId) {
        Map<String, DraftSend> byDraft = store.get(player);
        if (byDraft != null) byDraft.remove(draftId);
    }

    /** Chat-capture lifetime (1.0.6): two minutes — long enough to
     *  type a page, short enough that a forgotten prompt frees the
     *  player's chat. Pure so the test suite can pin the boundary. */
    static final long INPUT_TTL_MILLIS = 120_000L;

    static boolean inputExpired(long armedAtMillis, long nowMillis) {
        return nowMillis - armedAtMillis > INPUT_TTL_MILLIS;
    }

    /** Whether the scheduled expiry wake-up for one armed capture
     *  should disarm it (1.0.7, re-audit NEW-2): only the SAME
     *  capture — same mode, same arming instant — and only once
     *  its TTL has truly lapsed. A capture consumed, cancelled or
     *  replaced by a newer one is never announced (or disarmed)
     *  by a stale wake-up. Pure so the test suite can pin it. */
    static boolean expiryApplies(String armedMode, long armedAt, String currentMode,
                                 long currentArmedAt, long nowMillis) {
        return armedMode != null && armedMode.equals(currentMode) && armedAt == currentArmedAt
                && inputExpired(armedAt, nowMillis);
    }

    /** One in-progress composition (§L4: pickers for terms, a free page for the sender's words). */
    static final class Compose {
        int tier = 0;
        String instrument = "NONE";
        boolean finalUltimatum = false;
        String recipientKey = "", recipientName = "";
        UUID recipientFaction;
        String channel = "NPC_COURIER";
        // §L3 no-choice default (1.0.3): a fresh composition starts
        // UNSEALED, exactly like a bare /letter send — the seal is
        // forced only at Tier 1+ (at dispatch) or chosen (sealtoggle).
        boolean sealed = false;
        double escort = 0.0;
        String terms = "", body = "";
        // 1.0.6: the old draftId field is GONE — it was read by the
        // dispatch path but assigned nowhere (dead code, GUI-flow
        // S7). Stored drafts are no longer loaded into the composer;
        // they get their own dispatch panel (openDraftDispatch),
        // where carrier / seal / escort are chosen honestly.
    }

    /** The dispatch choices for one stored draft (1.0.6): the Outbox
     *  dispatch is no longer hard-wired to NPC courier / tier-forced
     *  seal / no escort — the defaults ARE those values, and the
     *  draft panel lets the sender change them before confirming.
     *  One instance belongs to ONE draft (1.0.7): choices never
     *  carry over to another draft (re-audit NEW-1). */
    static final class DraftSend {
        String channel = "NPC_COURIER";
        boolean sealed = false;
        double escort = 0.0;
    }

    public LettersHub(LettersManager manager) { this.manager = manager; }

    // ------------------------------------------------------------ helpers (house idiom)

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) meta.setLore(List.of(lore));
        it.setItemMeta(meta);
        return it;
    }

    private void begin(Player p, String view, int size, String title) {
        Inventory inv = Bukkit.createInventory(null, size, T + " — " + title);
        p.openInventory(inv);
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
    }

    private void put(Player p, int slot, ItemStack it, String action) {
        p.getOpenInventory().getTopInventory().setItem(slot, it);
        if (action != null) slotActions.get(p.getUniqueId()).put(slot, action);
    }

    private void back(Player p, int slot) { put(p, slot, item(Material.ARROW, "§7Back"), "hub"); }

    /** Back to a named parent panel (1.0.6): most panels' parent IS
     *  the hub, but a panel opened from another panel returns THERE
     *  (the recipient picker returns to the composer, S4). */
    private void backTo(Player p, int slot, String action) { put(p, slot, item(Material.ARROW, "§7Back"), action); }

    /** A fee as the board prints it (1.0.6): exact, no trailing-zero
     *  noise — 17.5 reads "17.5", 15.0 reads "15". */
    public static String fmtFee(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    /** Arm a chat capture (1.0.6, GUI-flow S6): the prompt SAYS it is
     *  armed, how to cancel ('cancel' — the panel you came from
     *  reopens), and when it expires. Nothing armed survives a relog
     *  (onQuit clears it) or the TTL — and the TTL now ANNOUNCES
     *  itself when it lapses (1.0.7, re-audit NEW-2): a wake-up is
     *  scheduled with the arming, so the player is told at the
     *  moment of expiry instead of discovering it only after a
     *  line meant for the prompt has already gone to public chat. */
    private void armInput(Player p, String mode, String prompt) {
        long armedAt = System.currentTimeMillis();
        pendingInput.put(p.getUniqueId(), mode);
        pendingInputAt.put(p.getUniqueId(), armedAt);
        p.closeInventory();
        p.sendMessage("§e[Letters] " + prompt + " (or 'cancel' — you return to the panel; the prompt expires in 2 minutes).");
        scheduleCaptureExpiry(p, mode, armedAt);
    }

    /** The expiry wake-up (1.0.7): fires just past the capture's
     *  TTL and, if THAT capture is still the armed one (identity =
     *  mode + arming instant, judged by the pure expiryApplies),
     *  disarms it on the spot and tells the player — the notice
     *  never waits for the next chat line. A wake-up that lands a
     *  tick early re-arms itself; one for a capture already gone
     *  or replaced does nothing. onChat's lazy check remains only
     *  as a backstop for a wake-up somehow missed. */
    private void scheduleCaptureExpiry(Player p, String mode, long armedAt) {
        long remaining = armedAt + INPUT_TTL_MILLIS + 1 - System.currentTimeMillis();
        long ticks = Math.max(1L, remaining / 50L + 1L);
        Bukkit.getScheduler().runTaskLater(manager.plugin(), () -> {
            String currentMode = pendingInput.get(p.getUniqueId());
            long currentArmedAt = pendingInputAt.getOrDefault(p.getUniqueId(), 0L);
            if (expiryApplies(mode, armedAt, currentMode, currentArmedAt, System.currentTimeMillis())) {
                pendingInput.remove(p.getUniqueId());
                pendingInputAt.remove(p.getUniqueId());
                if (p.isOnline())
                    p.sendMessage("§7[Letters] That prompt expired (2 minutes) — nothing was captured; your chat is ordinary chat again.");
            } else if (mode.equals(currentMode) && currentArmedAt == armedAt) {
                // Same capture, wake-up landed before the boundary.
                scheduleCaptureExpiry(p, mode, armedAt);
            }
            // Otherwise the capture is gone or replaced: stay silent.
        }, ticks);
    }

    // ------------------------------------------------------------ list paging (house pattern, 1.0.4)

    /** Rows per list page — the 54-slot panel's item area (slots 0–44);
     *  the bottom row carries Previous (45), Back (49) and Next (53). */
    static final int PAGE_SIZE = 45;

    /** Pages needed for a list of this size — always at least one. */
    static int pageCount(int total) {
        return Math.max(1, (Math.max(0, total) + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** A stored page clamped into the list's real range, so a page
     *  remembered from a longer list never renders an empty panel. */
    static int clampedPage(int page, int total) {
        return Math.min(Math.max(0, page), pageCount(total) - 1);
    }

    private int pageOf(Player p, String view) {
        return listPages.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(view, 0);
    }

    private void setPageOf(Player p, String view, int pg) {
        listPages.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(view, Math.max(0, pg));
    }

    /** The current (clamped) page of a fully-built list. */
    private <T> List<T> pageSlice(List<T> all, Player p, String view) {
        int from = clampedPage(pageOf(p, view), all.size()) * PAGE_SIZE;
        return all.subList(from, Math.min(from + PAGE_SIZE, all.size()));
    }

    /** Previous/Next arrows on the bottom row, only where they lead somewhere. */
    private void pageButtons(Player p, String view, int total) {
        int pg = clampedPage(pageOf(p, view), total);
        if (pg > 0) put(p, 45, item(Material.ARROW, "§e← Previous page"), "page:" + view + ":prev");
        if (pg < pageCount(total) - 1) put(p, 53, item(Material.ARROW, "§eNext page →"), "page:" + view + ":next");
    }

    private void reopenList(Player p, String view) {
        switch (view) {
            case "inbox" -> openInbox(p);
            case "outbox" -> openOutbox(p);
            case "transit" -> openTransit(p);
            case "archive" -> openArchive(p);
            case "recipient" -> openRecipientPicker(p);
            default -> openHub(p);
        }
    }

    /** The escort strength as set, exactly (1.0.3): 0.25 reads "0.25",
     *  not the "0.3" a one-decimal format would claim. */
    private static String fmtEscort(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    // Party predicates are the manager's (§L14, 1.0.2) — this class keeps
    // no filter of its own, so a panel and its text readout cannot diverge.
    // List renders ask ONE GateView per panel (1.0.9): the same manager
    // gates, with the viewer's faction ranks read once per faction
    // instead of twice per record (logic/RankMemo).

    // ------------------------------------------------------------ panels

    public void openHub(Player p) {
        begin(p, "hub", 27, "Post & Instruments");
        FactionsHook.FactionInfo f = factionOf(p);
        put(p, 10, item(Material.WRITABLE_BOOK, "§eCompose a letter", "§7Tier picker, terms pickers, a free page (§L4)"), "compose");
        put(p, 11, item(Material.BOOK, "§eInbox", "§7Delivered letters — seal state shown, read in place"), "inbox");
        put(p, 12, item(Material.PAPER, "§eOutbox", "§7Drafts awaiting dispatch (the dispatch click is yours, §L11)"), "outbox");
        put(p, 13, item(Material.COMPASS, "§eIn transit", "§7Your letters on the road: state + estimate band",
                "§7The board shows IN TRANSIT — a letter read on the road looks exactly the same (§L8.2)"), "transit");
        put(p, 14, item(Material.CHEST, "§eArchive", "§7The faction's Tier 1+ record (§L3)"), "archive");
        put(p, 15, item(Material.WAXED_EXPOSED_COPPER, "§eSeal registry", "§7Your mark: " + manager.sealMarkFor(
                f != null ? "faction:" + f.id() : p.getUniqueId().toString(), f != null ? f.name() : p.getName())), "seal");
        put(p, 16, item(Material.ENDER_CHEST, "§eMailbox", "§7Designate the chest your mail lands in (§L6.4)"), "mailbox");
        if (f != null) {
            put(p, 22, item(Material.SHIELD, "§7Faction: " + f.name(),
                    "§7Tier 1+ sends in the faction's name with its seal (§L3)"), null);
            String desk = manager.data().deskChests.get(f.id().toString());
            put(p, 23, item(Material.CHEST, "§ePost desk",
                    "§7The chest faction deliveries land in (§L6.4)",
                    "§7Now: " + (desk == null ? "none designated" : desk),
                    "§7Officers: look at the chest, then click (§L5.1)"), "deskset");
        }
    }

    public void openInbox(Player p) {
        begin(p, "inbox", 54, "Inbox");
        // One filter for both legs (1.0.2): DELIVERED && party — the
        // same set /letter inbox prints (the sender's delivered mail
        // is here too; the read gate is the party gate either way).
        // The panel pages over the full set (1.0.4) — no silent cap.
        LettersManager.GateView gates = manager.gateView(p);
        List<LetterRec> rows = new ArrayList<>();
        for (LetterRec r : manager.data().letters)
            if ("DELIVERED".equals(r.state) && gates.isParty(r)) rows.add(r);
        int slot = 0;
        for (LetterRec r : pageSlice(rows, p, "inbox")) {
            String seal = switch (r.sealState) {
                case "INTACT" -> "§aseal intact"; case "BROKEN" -> "§cthe seal is broken";
                case "FORGED" -> "§cthe seal is forged"; default -> "§7unsealed";
            };
            boolean answerable = r.tier == 2 && gates.canAnswer(r);
            List<String> lore = new ArrayList<>(List.of(
                    "§7From: " + r.senderName, "§7Tier " + r.tier + (r.tier == 2 ? " — " + r.instrument : ""),
                    "§7Delivered: " + LettersManager.when(r.deliveredMillis), seal,
                    r.answered ? "§7answered" : (answerable
                            ? "§eawaiting countersign — click to open the instrument (or /letter countersign " + r.id + ")"
                            : (r.tier == 2 ? "§7awaiting the recipient's countersign" : "§7click to read / claim the book"))));
            put(p, slot++, item(r.tier == 2 ? Material.WRITTEN_BOOK : Material.BOOK, "§e" + r.id + " — " + r.recipientName, lore.toArray(new String[0])),
                    answerable ? "instrument:" + r.id : "read:" + r.id);
        }
        if (rows.isEmpty()) put(p, 22, item(Material.PAPER, "§7Nothing delivered to you yet"), null);
        pageButtons(p, "inbox", rows.size());
        back(p, 49);
    }

    /** The instrument panel (§L10.1, 1.0.2): a delivered Tier 2 instrument
     *  awaiting THIS player's answer — read it, countersign it, decline
     *  it, here. The gate is the manager's; this panel is only its face. */
    public void openInstrument(Player p, LetterRec r) {
        begin(p, "instrument", 27, "Instrument " + r.id);
        put(p, 4, item(Material.WRITTEN_BOOK, "§e" + r.id + " — " + r.instrument,
                "§7" + r.senderName + " → " + r.recipientName,
                "§7Seal: " + r.sealState.toLowerCase(Locale.ROOT) + " · delivered " + LettersManager.when(r.deliveredMillis),
                r.answered ? "§7answered" : "§7awaiting your answer (§L10.1)"), null);
        put(p, 12, item(Material.BOOK, "§eRead it"), "read:" + r.id);
        if (manager.canAnswer(p, r)) {
            // 1.0.6 (GUI-flow L3): countersign and decline are
            // irreversible legal acts — they confirm first, on the
            // one confirm panel, with the effect named.
            put(p, 14, item(Material.LIME_DYE, "§aCountersign…", "§7Your seal beside theirs — the instrument takes effect (§L10.1)", "§7Confirmed on the next panel before it binds"), "signask:" + r.id);
            put(p, 16, item(Material.RED_DYE, "§cDecline…", "§7Refuse it on the record (§L10.1)", "§7Confirmed on the next panel before it binds"), "declineask:" + r.id);
        }
        put(p, 22, item(Material.ARROW, "§7Back to the inbox"), "inbox");
    }

    /** The read panel (1.0.6, GUI-flow S5): "read in place" now reads
     *  IN PLACE. The click first runs the manager's one read act
     *  (party gate, book claim, §L9.2 seal-break, the chat record —
     *  unchanged), then this panel renders the letter itself: a party
     *  who may read contents (the manager's canReadContents — sender
     *  side at any state, recipient side once delivered, 1.0.8) sees
     *  terms and body here, in the menu they clicked in; a recipient-
     *  side party whose letter has not arrived sees the on-delivery
     *  notice, and a non-party the parties-alone notice — exactly
     *  what the read act told them. Long texts wrap
     *  and cap with a pointer to the chat record, never silently. */
    public void openRead(Player p, LetterRec r, String returnAction) {
        readReturn.put(p.getUniqueId(), returnAction);
        begin(p, "read", 27, "Letter " + r.id);
        List<String> lore = new ArrayList<>();
        lore.add("§7" + LettersManager.describeFogged(r));
        lore.add("§7Delivered: " + LettersManager.when(r.deliveredMillis));
        if (manager.canReadContents(p, r)) {
            if (r.tier == 2 && !r.terms.isEmpty())
                for (String line : wrap(r.terms.replace("\n", " "), 44)) lore.add("§7" + line);
            if (!r.bodyText.isEmpty())
                for (String line : wrap(r.bodyText.replace("\n", " "), 44)) lore.add("§f" + line);
            if (r.deadlineMillis > 0 && "ULTIMATUM".equals(r.instrument))
                lore.add("§7Deadline: " + LettersManager.when(r.deadlineMillis) + (r.finalUltimatum ? " (FINAL — §L10.2)" : ""));
        } else if (manager.isParty(p, r)) {
            // §L9.2 (1.0.8, audit-fix NEW-2): a party — but the letter
            // has not arrived, so its contents are still on the road.
            lore.add("§7Its contents open on delivery (§L9) — this letter has not arrived.");
        } else {
            lore.add("§7Its contents are for its parties alone (§L9).");
        }
        if (lore.size() > 24) {
            List<String> capped = new ArrayList<>(lore.subList(0, 23));
            capped.add("§7… the full text is in chat — the read printed it there too (§L14)");
            lore = capped;
        }
        put(p, 13, item(Material.WRITTEN_BOOK, "§e" + r.id + " — " + r.recipientName, lore.toArray(new String[0])), null);
        backTo(p, 22, "readback");
    }

    /** Greedy word wrap for lore rendering (pure; the read panel's cap is honest). */
    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                out.add(line.toString());
                line = new StringBuilder();
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    public void openOutbox(Player p) {
        begin(p, "outbox", 54, "Outbox");
        LettersManager.GateView gates = manager.gateView(p);
        List<LetterRec> rows = new ArrayList<>();
        for (LetterRec r : manager.data().letters)
            if ("DRAFT".equals(r.state) && gates.isSenderParty(r)) rows.add(r);
        int slot = 0;
        for (LetterRec r : pageSlice(rows, p, "outbox")) {
            List<String> lore = new ArrayList<>(List.of(
                    "§7Tier " + r.tier + (r.tier == 2 ? " — " + r.instrument : ""),
                    "§7Click: the dispatch panel — carrier, seal and escort are chosen there (1.0.6)"));
            // §L11 signposted at the row (1.0.6, GUI-flow L3/S9): a
            // faction's Tier 2 draft names its gate before the click.
            if (r.tier >= 2 && r.senderFaction != null)
                lore.add("§7A Tier 2 instrument is dispatched by the faction's LEADER alone (§L11)");
            put(p, slot++, item(Material.PAPER, "§e" + r.id + " → " + r.recipientName,
                    lore.toArray(new String[0])), "draft:" + r.id);
        }
        if (rows.isEmpty()) put(p, 22, item(Material.PAPER, "§7No drafts. Compose one from the hub."), null);
        pageButtons(p, "outbox", rows.size());
        back(p, 49);
    }

    /** The draft dispatch panel (1.0.6, GUI-flow S7): a stored draft's
     *  dispatch choices — carrier, seal, escort — chosen HERE, then
     *  confirmed on the one confirm panel (L3). This replaces both
     *  the old hard-wired Outbox click (NPC courier / tier-forced
     *  seal / no escort, unchangeable) and the composer's dead
     *  draft-resume branch. */
    public void openDraftDispatch(Player p, LetterRec rec) {
        if (rec == null || !"DRAFT".equals(rec.state)) { openOutbox(p); return; }
        DraftSend ds = draftSend(p, rec.id);
        begin(p, "draft", 36, "Dispatch " + rec.id);
        put(p, 4, item(Material.PAPER, "§e" + rec.id + " — " + rec.senderName + " → " + rec.recipientName,
                "§7Tier " + rec.tier + (rec.tier == 2 ? " — " + rec.instrument : "") + " · state DRAFT",
                rec.tier >= 2 && rec.senderFaction != null
                        ? "§7Dispatch is the faction LEADER's act (§L11)" : "§7Dispatch is the sender's act (§L11)"), null);
        put(p, 10, item(Material.SADDLE, "§eCarrier: " + ds.channel,
                "§7NPC_COURIER · PLAYER_CARRIER · CONTRACT_COURIER · DIPLOMATIC_POUCH",
                "§cThe pouch is guaranteed — and earns ZERO bonuses (R61)"), "dchannel:" + rec.id);
        boolean sealShown = ds.sealed || rec.tier >= 1;
        put(p, 11, item(Material.WAXED_EXPOSED_COPPER, "§eSeal: " + (sealShown ? "ON" : "off"),
                rec.tier >= 1 ? "§7Tier 1+ seals at dispatch (§L3) — the toggle cannot unseal it"
                        : "§7Click to toggle (§L9)"), "dseal:" + rec.id);
        put(p, 12, item(Material.IRON_CHESTPLATE, "§eEscort strength: " + fmtEscort(ds.escort),
                "§7Escorts feed the intercept roll (§L8.4)",
                "§7Click: cycle the presets — Shift-click: type an exact strength"), "descort:" + rec.id);
        List<String> sendLore = new ArrayList<>(List.of(
                "§7To: " + rec.recipientName + " · via " + ds.channel));
        if ("CONTRACT_COURIER".equals(ds.channel))
            sendLore.add("§7Fee: " + fmtFee(manager.previewCourierFee(p, rec.recipientFaction, rec.recipientKey, rec.tier))
                    + " (contract courier, §L5.3)");
        if ("PLAYER_CARRIER".equals(ds.channel))
            sendLore.add("§7You carry the book yourself — right-click the recipient, an officer, their mailbox or post desk to deliver (§L6.4)");
        put(p, 14, item(Material.LIME_DYE, "§aDISPATCH…", sendLore.toArray(new String[0])), "dsendask:" + rec.id);
        put(p, 16, item(Material.RED_DYE, "§cDiscard this draft",
                "§7Throws the draft away — it is never sent (the discard is confirmed first)"), "ddiscardask:" + rec.id);
        backTo(p, 31, "outbox");
    }

    public void openTransit(Player p) {
        begin(p, "transit", 54, "In Transit");
        // One filter for both legs (1.0.2): any party — your outgoing
        // AND your incoming mail, the set /letter transit prints.
        LettersManager.GateView gates = manager.gateView(p);
        List<LetterRec> rows = new ArrayList<>();
        for (LetterRec r : manager.data().letters) {
            boolean transit = "IN_TRANSIT".equals(r.state) || "INTERCEPTED_READ".equals(r.state);
            if (transit && gates.isParty(r)) rows.add(r);
        }
        int slot = 0;
        for (LetterRec r : pageSlice(rows, p, "transit")) {
            // §L8.2 fog: INTERCEPTED_READ is invisible in the record the SENDER can see.
            List<String> lore = new ArrayList<>(List.of(
                    "§7State: IN TRANSIT via " + r.channel,
                    "§7Expected: " + LettersManager.when(r.expectedMillis) + " (a band, not a promise, §L4)",
                    "§7Seal: " + r.sealState.toLowerCase(Locale.ROOT),
                    // §L8.2 stated on the board (1.0.6, GUI-flow S12):
                    // the fog's limit is part of the surface, not a
                    // surprise — a read letter changes nothing here.
                    "§7If this letter is read on the road, this board will not change (§L8.2)"));
            String act = null;
            // §L8.4 (1.0.2): the sender may ride a decoy off a live
            // dispatch from here too — the text leg's twin, same manager
            // call, same gate (the manager refuses non-senders). The
            // fee is PRINTED before the click (1.0.6, GUI-flow S10)
            // and the dispatch itself is confirmed (L3).
            if ("IN_TRANSIT".equals(r.state) && gates.isSenderParty(r)) {
                lore.add("§7Click to dispatch a decoy — fee "
                        + fmtFee(manager.decoyFeePreview(p, r)) + " (contract courier, §L8.4)");
                act = "decoyask:" + r.id;
            }
            put(p, slot++, item(Material.COMPASS, "§e" + r.id + " → " + r.recipientName,
                    lore.toArray(new String[0])), act);
        }
        if (rows.isEmpty()) put(p, 22, item(Material.PAPER, "§7Nothing of yours is on the road."), null);
        pageButtons(p, "transit", rows.size());
        back(p, 49);
    }

    public void openArchive(Player p) {
        begin(p, "archive", 54, "Archive");
        // §L3 (1.0.8, audit-fix NEW-2): membership is the manager's
        // finished-record rule — a draft or a letter still on the road
        // is never an archive row for either side — and the state
        // presents through the §L8.2 fog, as on every reader-facing
        // surface; the raw INTERCEPTED_READ no longer prints here.
        LettersManager.GateView gates = manager.gateView(p);
        List<LetterRec> rows = new ArrayList<>();
        for (LetterRec r : manager.data().letters)
            if (gates.inArchive(r)) rows.add(r);
        int slot = 0;
        for (LetterRec r : pageSlice(rows, p, "archive")) {
            put(p, slot++, item(Material.BOOK, "§7" + r.id + " — " + r.instrument,
                    "§7" + r.senderName + " → " + r.recipientName,
                    "§7State: " + LetterRules.presentedState(r.state) + " · seal " + r.sealState.toLowerCase(Locale.ROOT),
                    "§7Click to read the transcript (§L2)"), "read:" + r.id);
        }
        if (rows.isEmpty()) put(p, 22, item(Material.PAPER, "§7The archive is empty."), null);
        pageButtons(p, "archive", rows.size());
        back(p, 49);
    }

    public void openSeal(Player p) {
        begin(p, "seal", 27, "Seal Registry");
        FactionsHook.FactionInfo f = factionOf(p);
        String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
        String ownerName = f != null ? f.name() : p.getName();
        put(p, 13, item(Material.WAXED_EXPOSED_COPPER, "§eMark of " + ownerName,
                "§7" + manager.sealMarkFor(ownerKey, ownerName),
                "§7A seal is tamper EVIDENCE, not magic (§L9)"), null);
        put(p, 15, item(Material.NAME_TAG, "§eRegister a new mark", "§7Click, then type the mark in chat"), "sealset");
        back(p, 22);
    }

    public void openMailbox(Player p) {
        begin(p, "mailbox", 27, "Mailbox");
        String cur = manager.data().mailboxes.get(p.getUniqueId().toString());
        put(p, 13, item(Material.CHEST, "§eYour mailbox", "§7" + (cur == null ? "none designated" : cur),
                "§7One per player (§L6.4)"), null);
        put(p, 15, item(Material.ENDER_CHEST, "§eDesignate the chest you are looking at"), "mailboxset");
        back(p, 22);
    }

    // ------------------------------------------------------------ composer (§L4)

    private Compose compose(Player p) { return composeOf.computeIfAbsent(p.getUniqueId(), k -> new Compose()); }

    public void openCompose(Player p) {
        Compose c = compose(p);
        begin(p, "compose", 36, "Composer");
        // The §L3 gates are signposted ON the tier button (1.0.6,
        // GUI-flow S9) — a factionless player reads the rule where
        // they choose the tier, not in a refusal after writing.
        List<String> tierLore = new ArrayList<>(List.of(
                "§70 free · 1 official · 2 instrument of state (§L3)",
                "§7Tier 1+ is sent in a faction's name — factionless players send Tier 0 (§L3)"));
        if (c.tier == 2) {
            tierLore.add("§7Instruments address factions, not lone players (RANSOM excepted, §L3)");
            tierLore.add("§7A faction's Tier 2 dispatch is the LEADER's act (§L11) — a non-leader's dispatch lands in the outbox as a draft");
        }
        put(p, 10, item(Material.PAPER, "§eTier: " + c.tier, tierLore.toArray(new String[0])), "tier");
        if (c.tier == 2) {
            put(p, 11, item(Material.IRON_SWORD, "§eInstrument: " + c.instrument,
                    "§7DECLARATION · ULTIMATUM · TREATY · PEACE_OFFER · RANSOM · ALLIANCE_RATIFICATION",
                    "§7Addressed to a faction (§L3)"), "instrument");
            if ("ULTIMATUM".equals(c.instrument))
                put(p, 12, item(Material.TNT, "§eFINAL ultimatum: " + (c.finalUltimatum ? "YES — also a declaration (§L10.2)" : "no")), "final");
            put(p, 13, item(Material.NAME_TAG, "§eTerms", "§7" + (c.terms.isEmpty() ? "(click, type in chat)" : c.terms)), "terms");
        }
        List<String> recipLore = new ArrayList<>();
        if (c.tier == 2 && !c.recipientName.isEmpty() && c.recipientFaction == null
                && !"RANSOM".equals(c.instrument))
            recipLore.add("§cInstruments address factions — this recipient is a lone player (§L3)");
        put(p, 14, item(Material.PLAYER_HEAD, "§eRecipient: " + (c.recipientName.isEmpty() ? "(click to pick)" : c.recipientName),
                recipLore.toArray(new String[0])), "recipient");
        put(p, 15, item(Material.WRITABLE_BOOK, "§eYour words", "§7" + (c.body.isEmpty() ? "(click, type in chat — appended verbatim, §L2)" : "written"),
                "§7…or hold a written book at dispatch — its text is adopted when your page is blank;",
                "§7a written page wins and the book is kept (§L4)"), "body");
        // The contract fee is printed on the channel button itself
        // (1.0.6, GUI-flow L1) — computed live for this letter once a
        // recipient is picked; the formula stands here before that.
        List<String> channelLore = new ArrayList<>(List.of(
                "§7NPC_COURIER · PLAYER_CARRIER · CONTRACT_COURIER · DIPLOMATIC_POUCH",
                "§cThe pouch is guaranteed — and earns ZERO bonuses (R61)"));
        if (!c.recipientName.isEmpty())
            channelLore.add("§7Contract courier fee for this letter: "
                    + fmtFee(manager.previewCourierFee(p, c.recipientFaction, c.recipientKey, c.tier)) + " (§L5.3)");
        else
            channelLore.add("§7Contract courier fee: 10 + 5 per 1000 blocks (×2 at Tier 2, §L5.3) — pick a recipient for the exact price");
        put(p, 20, item(Material.SADDLE, "§eCarrier: " + c.channel, channelLore.toArray(new String[0])), "channel");
        put(p, 21, item(Material.WAXED_EXPOSED_COPPER, "§eSeal: " + (c.sealed ? "ON" : "off"),
                "§7Tier 2 requires the seal intact at delivery for its package (§L9.3)"), "sealtoggle");
        put(p, 22, item(Material.IRON_CHESTPLATE, "§eEscort strength: " + fmtEscort(c.escort),
                "§7Escorts feed the intercept roll (§L8.4)",
                "§7Click: cycle the presets — Shift-click: type an exact strength"), "escort");
        // DISPATCH names its price and its errand before the click
        // (1.0.6, GUI-flow L1/S8) — and the click itself opens the
        // confirm panel (L3); nothing moves from this button alone.
        List<String> sendLore = new ArrayList<>(List.of(
                "§7One act (§L4) — confirmed on the next panel before anything moves"));
        if (!c.recipientName.isEmpty()) sendLore.add("§7To: " + c.recipientName + " · via " + c.channel);
        if ("CONTRACT_COURIER".equals(c.channel) && !c.recipientName.isEmpty())
            sendLore.add("§7Fee: " + fmtFee(manager.previewCourierFee(p, c.recipientFaction, c.recipientKey, c.tier))
                    + " (contract courier, §L5.3)");
        if ("PLAYER_CARRIER".equals(c.channel))
            sendLore.add("§7You carry the book yourself — right-click the recipient, an officer, their mailbox or post desk to deliver (§L6.4)");
        put(p, 24, item(Material.LIME_DYE, "§aDISPATCH…", sendLore.toArray(new String[0])), "send");
        put(p, 25, item(Material.RED_DYE, "§cDiscard this composition",
                "§7Throws the whole composition away — recipient, terms and words (confirmed first)"), "discardask");
        back(p, 31);
    }

    public void openRecipientPicker(Player p) {
        begin(p, "recipient", 54, "Pick a recipient");
        // Players and factions form ONE list (1.0.4) that pages at 45 —
        // previously players silently stopped at 36 and factions shared
        // the ≤9 slots left, so most recipients were GUI-unpickable
        // while the text leg reached any of them by name.
        List<ItemStack> items = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        for (Player other : Bukkit.getOnlinePlayers()) {
            items.add(item(Material.PLAYER_HEAD, "§e" + other.getName(), "§7A player (their mailbox / their hands)"));
            actions.add("toplayer:" + other.getUniqueId() + ":" + other.getName());
        }
        if (manager.factions().available()) {
            for (FactionsHook.FactionInfo f : manager.factions().factions()) {
                items.add(item(Material.SHIELD, "§eFaction: " + f.name(), "§7Its post desk (§L6.4)"));
                actions.add("tofaction:" + f.id() + ":" + f.name());
            }
        }
        List<ItemStack> pageItems = pageSlice(items, p, "recipient");
        List<String> pageActions = pageSlice(actions, p, "recipient");
        for (int i = 0; i < pageItems.size(); i++) put(p, i, pageItems.get(i), pageActions.get(i));
        pageButtons(p, "recipient", items.size());
        // The picker is opened FROM the composer — its Back returns
        // there, not to the hub (1.0.6, GUI-flow S4).
        backTo(p, 49, "compose");
    }

    private void doDispatch(Player p) {
        Compose c = compose(p);
        if (c.recipientName.isEmpty()) { p.sendMessage("§c[Letters] Pick a recipient first."); openCompose(p); return; }
        // §L3 gates FIRST (1.0.6, GUI-flow L2) — the manager's, shared
        // with the text leg: no factionless Tier 1+, no instruments
        // addressed to a lone player. A refused composition has
        // consumed NOTHING when this returns.
        String gate = manager.composeRefusal(p, c.tier, c.instrument, c.recipientFaction);
        if (!gate.isEmpty()) { p.sendMessage("§c[Letters] " + gate); openCompose(p); return; }
        // §L4 book adoption (1.0.2, re-ordered 1.0.6): a plain written
        // book in the main hand lends its pages as the letter's words
        // — ONLY into a blank page, and the book is consumed ONLY
        // when its text was adopted (LetterRules.bookTextAdopted).
        // A written page wins and the book stays in hand, named.
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType() == Material.WRITTEN_BOOK && manager.letterIdOf(hand).isEmpty()
                && hand.getItemMeta() instanceof org.bukkit.inventory.meta.BookMeta bm && !bm.getPages().isEmpty()) {
            String bookText = String.join("\n", bm.getPages());
            if (LetterRules.bookTextAdopted(c.body, bookText)) {
                c.body = bookText;
                hand.setAmount(hand.getAmount() - 1);
            } else {
                p.sendMessage("§7[Letters] Your written page wins — the held book is NOT consumed (§L4).");
            }
        }
        LetterRec rec = manager.createDraft(p, c.tier, c.instrument, c.finalUltimatum,
                c.recipientFaction != null ? "faction:" + c.recipientFaction : c.recipientKey,
                c.recipientName, c.recipientFaction, c.terms, c.body);
        // §L11 (1.0.6, GUI-flow L3): a faction's Tier 2 instrument is
        // dispatched by its leader alone. A non-leader's composition
        // is not refused — it LANDS in the outbox as a draft awaiting
        // the leader, the draft→leader flow §L11 describes.
        if (manager.tier2LeaderGate(p, c.tier)) {
            p.sendMessage("§e[Letters] Drafted " + rec.id + " into the outbox — a Tier 2 instrument is dispatched"
                    + " by the faction's LEADER alone (§L11); it awaits them there.");
            composeOf.remove(p.getUniqueId());
            setPageOf(p, "outbox", 0);
            openOutbox(p);
            return;
        }
        LetterMath.Channel channel;
        try { channel = LetterMath.Channel.valueOf(c.channel); }
        catch (IllegalArgumentException e) { channel = LetterMath.Channel.NPC_COURIER; }
        String carrier = channel == LetterMath.Channel.PLAYER_CARRIER ? p.getUniqueId().toString() : "";
        String err = manager.dispatch(p, rec, channel, carrier, c.sealed || c.tier >= 1, c.escort);
        if (!err.isEmpty()) { p.sendMessage("§c[Letters] " + err); openCompose(p); return; }
        if (channel == LetterMath.Channel.PLAYER_CARRIER) p.getInventory().addItem(manager.makeBook(rec));
        // The success line names the price (1.0.6, GUI-flow L1) and,
        // for a hand-carried letter, the errand itself (S8).
        String feeNote = channel == LetterMath.Channel.CONTRACT_COURIER
                ? " Fee: " + fmtFee(manager.courierFeeFor(rec.distanceBlocks, rec.tier)) + " (§L5.3)." : "";
        p.sendMessage("§e[Letters] Dispatched " + rec.id + " via " + rec.channel
                + ". Expected " + LettersManager.when(rec.expectedMillis) + " — a band, not a promise (§L4)." + feeNote);
        if (channel == LetterMath.Channel.PLAYER_CARRIER)
            p.sendMessage("§7[Letters] The book is in your inventory — carry it yourself and right-click"
                    + " the recipient, an officer of their faction, their mailbox or their post desk to deliver (§L6.4).");
        composeOf.remove(p.getUniqueId());
        openTransit(p);
    }

    // ------------------------------------------------------------ the confirm panel (1.0.6, GUI-flow L3)

    /** The ONE confirmation panel: a summary of the act (what, to
     *  whom, at what price), CONFIRM and Cancel. Cancel returns to
     *  the panel the act was launched from; CONFIRM runs the pending
     *  act through executeConfirmed, which re-checks every gate at
     *  the manager — the panel is a pause, never a permission. */
    private void openConfirm(Player p, String title, ItemStack summary, String pendingAction, String returnAction) {
        begin(p, "confirm", 27, title);
        put(p, 4, summary, null);
        put(p, 11, item(Material.LIME_DYE, "§aCONFIRM", "§7The act runs — this is the commitment (§L10.1)"), "confirmgo");
        put(p, 15, item(Material.RED_DYE, "§cCancel", "§7Nothing moves; you return to the panel you came from"), "confirmcancel");
        pendingConfirm.put(p.getUniqueId(), pendingAction);
        confirmReturn.put(p.getUniqueId(), returnAction);
    }

    /** Reopen the panel an action string names (confirm-cancel and
     *  read-back share this map of returns). */
    private void reopenReturn(Player p, String ret) {
        if (ret == null) { openHub(p); return; }
        if (ret.equals("compose")) { openCompose(p); return; }
        if (ret.equals("transit")) { openTransit(p); return; }
        if (ret.equals("outbox")) { openOutbox(p); return; }
        if (ret.equals("inbox")) { openInbox(p); return; }
        if (ret.equals("archive")) { openArchive(p); return; }
        if (ret.startsWith("instrument:")) {
            LetterRec rec = manager.data().byId(ret.substring("instrument:".length()));
            if (rec != null) { openInstrument(p, rec); return; }
        }
        if (ret.startsWith("draft:")) {
            LetterRec rec = manager.data().byId(ret.substring("draft:".length()));
            if (rec != null) { openDraftDispatch(p, rec); return; }
        }
        openHub(p);
    }

    /** Run a confirmed act. Every branch re-checks its gate at the
     *  manager — a confirm clicked on a stale panel commits nothing
     *  the manager refuses. */
    private void executeConfirmed(Player p, String action) {
        if (action.equals("csend")) { doDispatch(p); return; }
        if (action.equals("discardcompose")) {
            composeOf.remove(p.getUniqueId());
            p.sendMessage("§7[Letters] Composition discarded — nothing was sent.");
            openCompose(p);
            return;
        }
        if (action.startsWith("dsend:")) {
            LetterRec rec = manager.data().byId(action.substring("dsend:".length()));
            if (rec == null) { openOutbox(p); return; }
            String gate = manager.dispatchRefusal(p, rec);
            if (!gate.isEmpty()) { p.sendMessage("§c[Letters] " + gate); openDraftDispatch(p, rec); return; }
            DraftSend ds = draftSendOrDefault(p, rec.id);
            LetterMath.Channel channel;
            try { channel = LetterMath.Channel.valueOf(ds.channel); }
            catch (IllegalArgumentException e) { channel = LetterMath.Channel.NPC_COURIER; }
            String carrier = channel == LetterMath.Channel.PLAYER_CARRIER ? p.getUniqueId().toString() : "";
            String err = manager.dispatch(p, rec, channel, carrier, ds.sealed || rec.tier >= 1, ds.escort);
            if (!err.isEmpty()) { p.sendMessage("§c[Letters] " + err); openDraftDispatch(p, rec); return; }
            if (channel == LetterMath.Channel.PLAYER_CARRIER) p.getInventory().addItem(manager.makeBook(rec));
            String feeNote = channel == LetterMath.Channel.CONTRACT_COURIER
                    ? " Fee: " + fmtFee(manager.courierFeeFor(rec.distanceBlocks, rec.tier)) + " (§L5.3)." : "";
            p.sendMessage("§e[Letters] Dispatched " + rec.id + " via " + rec.channel
                    + ". Expected " + LettersManager.when(rec.expectedMillis) + " — a band, not a promise (§L4)." + feeNote);
            if (channel == LetterMath.Channel.PLAYER_CARRIER)
                p.sendMessage("§7[Letters] The book is in your inventory — carry it yourself and right-click"
                        + " the recipient, an officer of their faction, their mailbox or their post desk to deliver (§L6.4).");
            clearDraftSend(p, rec.id);
            openOutbox(p);
            return;
        }
        if (action.startsWith("discarddraft:")) {
            LetterRec rec = manager.data().byId(action.substring("discarddraft:".length()));
            if (rec == null) { openOutbox(p); return; }
            String err = manager.discardDraft(p, rec);
            p.sendMessage(err.isEmpty() ? "§7[Letters] Draft " + rec.id + " discarded — it will never be sent."
                    : "§c[Letters] " + err);
            clearDraftSend(p, rec.id);
            openOutbox(p);
            return;
        }
        if (action.startsWith("sign:") || action.startsWith("decline:")) {
            boolean sign = action.startsWith("sign:");
            LetterRec rec = manager.data().byId(action.substring(action.indexOf(':') + 1));
            if (rec == null) { openInbox(p); return; }
            String err = sign ? manager.countersign(p, rec) : manager.decline(p, rec);
            p.sendMessage(err.isEmpty()
                    ? "§e[Letters] " + (sign ? "Countersigned " : "Declined ") + rec.id + " — law reads the record (§L10.1)."
                    : "§c[Letters] " + err);
            openInbox(p);
            return;
        }
        if (action.startsWith("decoy:")) {
            LetterRec rec = manager.data().byId(action.substring("decoy:".length()));
            if (rec == null) { openTransit(p); return; }
            double fee = manager.decoyFeePreview(p, rec);
            String err = manager.dispatchDecoy(p, rec);
            p.sendMessage(err.isEmpty()
                    ? "§e[Letters] Decoy dispatched — fee " + fmtFee(fee)
                            + " (§L8.4). An intercept spent on it is spent."
                    : "§c[Letters] " + err);
            openTransit(p);
            return;
        }
    }

    // ------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTitle() == null || !e.getView().getTitle().startsWith(T)) return;
        e.setCancelled(true);
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(e.getRawSlot());
        if (action == null) return;
        act(p, action, e.isShiftClick());
    }

    private void act(Player p, String action, boolean shiftClick) {
        Compose c = compose(p);
        if (action.startsWith("page:")) {
            String[] parts = action.split(":");
            setPageOf(p, parts[1], pageOf(p, parts[1]) + ("next".equals(parts[2]) ? 1 : -1));
            reopenList(p, parts[1]);
            return;
        }
        if (action.equals("hub")) { openHub(p); return; }
        // Entering a list panel starts it on its first page (1.0.4).
        if (action.equals("inbox")) { setPageOf(p, "inbox", 0); openInbox(p); return; }
        if (action.equals("outbox")) { setPageOf(p, "outbox", 0); openOutbox(p); return; }
        if (action.equals("transit")) { setPageOf(p, "transit", 0); openTransit(p); return; }
        if (action.equals("archive")) { setPageOf(p, "archive", 0); openArchive(p); return; }
        if (action.equals("seal")) { openSeal(p); return; }
        if (action.equals("mailbox")) { openMailbox(p); return; }
        if (action.equals("compose")) { openCompose(p); return; }
        if (action.equals("tier")) { c.tier = (c.tier + 1) % 3; if (c.tier < 1) c.sealed = false; openCompose(p); return; }
        if (action.equals("instrument")) {
            List<String> kinds = List.of("DECLARATION", "ULTIMATUM", "TREATY", "PEACE_OFFER", "RANSOM", "ALLIANCE_RATIFICATION");
            c.instrument = kinds.get((kinds.indexOf(c.instrument) + 1) % kinds.size());
            openCompose(p); return;
        }
        if (action.equals("final")) { c.finalUltimatum = !c.finalUltimatum; openCompose(p); return; }
        if (action.equals("channel")) {
            List<String> kinds = List.of("NPC_COURIER", "PLAYER_CARRIER", "CONTRACT_COURIER", "DIPLOMATIC_POUCH");
            c.channel = kinds.get((kinds.indexOf(c.channel) + 1) % kinds.size());
            openCompose(p); return;
        }
        if (action.equals("sealtoggle")) { c.sealed = !c.sealed; openCompose(p); return; }
        if (action.equals("escort")) {
            // §L8.4 (1.0.3): a plain click cycles the presets; Shift-click
            // types an exact strength in chat — the text leg's full 0..1
            // range (escort:<0..1>), read through SendParse.escortValue,
            // the same parse-and-clamp the token uses.
            if (shiftClick) {
                armInput(p, "escort", "Type the escort strength (0 to 1, e.g. 0.35) in chat");
                return;
            }
            c.escort = c.escort >= 1.0 ? 0.0 : Math.round((c.escort + 0.25) * 100.0) / 100.0;
            openCompose(p); return;
        }
        if (action.equals("recipient")) { setPageOf(p, "recipient", 0); openRecipientPicker(p); return; }
        if (action.equals("send")) {
            // DISPATCH confirms first (1.0.6, GUI-flow L3): the panel
            // names the recipient, the channel and the fee before
            // the act runs in executeConfirmed.
            if (c.recipientName.isEmpty()) { p.sendMessage("§c[Letters] Pick a recipient first."); return; }
            List<String> lore = new ArrayList<>(List.of(
                    "§7" + c.recipientName + " · Tier " + c.tier + (c.tier == 2 ? " — " + c.instrument : ""),
                    "§7Via " + c.channel + " · seal " + ((c.sealed || c.tier >= 1) ? "ON" : "off")
                            + " · escort " + fmtEscort(c.escort)));
            if ("CONTRACT_COURIER".equals(c.channel))
                lore.add("§7Fee: " + fmtFee(manager.previewCourierFee(p, c.recipientFaction, c.recipientKey, c.tier))
                        + " (contract courier, §L5.3)");
            if ("PLAYER_CARRIER".equals(c.channel))
                lore.add("§7You carry the book yourself — right-click the recipient, an officer, their mailbox or post desk to deliver (§L6.4)");
            if (manager.tier2LeaderGate(p, c.tier))
                lore.add("§7You are not the faction's leader: this lands in the outbox as a draft awaiting them (§L11)");
            openConfirm(p, "Confirm dispatch", item(Material.WRITABLE_BOOK, "§eDispatch to " + c.recipientName,
                    lore.toArray(new String[0])), "csend", "compose");
            return;
        }
        if (action.equals("discardask")) {
            openConfirm(p, "Discard composition", item(Material.WRITABLE_BOOK, "§cDiscard this composition?",
                    "§7Recipient: " + (c.recipientName.isEmpty() ? "(none picked)" : c.recipientName),
                    "§7Tier " + c.tier + (c.tier == 2 ? " — " + c.instrument : "")
                            + " · terms " + (c.terms.isEmpty() ? "none" : "written") + " · words " + (c.body.isEmpty() ? "none" : "written"),
                    "§7Nothing is sent; the composition is gone."), "discardcompose", "compose");
            return;
        }
        if (action.equals("confirmgo")) {
            String pending = pendingConfirm.remove(p.getUniqueId());
            confirmReturn.remove(p.getUniqueId());
            if (pending != null) executeConfirmed(p, pending);
            return;
        }
        if (action.equals("confirmcancel")) {
            pendingConfirm.remove(p.getUniqueId());
            reopenReturn(p, confirmReturn.remove(p.getUniqueId()));
            return;
        }
        if (action.equals("readback")) {
            reopenReturn(p, readReturn.remove(p.getUniqueId()));
            return;
        }
        if (action.equals("terms") || action.equals("body")) {
            armInput(p, action, "Type the " + action + " in chat");
            return;
        }
        if (action.equals("sealset")) {
            // The replacement is named BEFORE the typing starts
            // (1.0.6, GUI-flow S11): a new mark overwrites the old
            // for future letters; dispatched letters keep theirs.
            FactionsHook.FactionInfo f = factionOf(p);
            String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
            com.argutus.letters.model.SealRec cur = manager.data().sealOf(ownerKey);
            String warn = cur != null && !cur.mark.isEmpty()
                    ? " It REPLACES '" + cur.mark + "' for future letters — letters already sent keep the mark they carry (§L9.1)."
                    : "";
            armInput(p, "sealmark", "Type your seal's mark in chat." + warn);
            return;
        }
        if (action.equals("mailboxset")) {
            Block b = p.getTargetBlockExact(6);
            if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) {
                p.sendMessage("§c[Letters] Look at a chest within reach — that chest becomes your mailbox.");
                return;
            }
            manager.data().mailboxes.put(p.getUniqueId().toString(), LettersManager.locString(b.getLocation()));
            manager.save();
            p.sendMessage("§e[Letters] Mailbox designated (§L6.4).");
            openMailbox(p); return;
        }
        if (action.equals("deskset")) {
            // §L5.1/§L6.4 (1.0.2): the /letter desk act, in the hub — the
            // manager runs the faction + officer gate for both legs.
            String err = manager.designateDesk(p);
            p.sendMessage(err.isEmpty() ? "§e[Letters] Post desk designated (§L6.4)." : "§c[Letters] " + err);
            if (err.isEmpty()) openHub(p);
            return;
        }
        if (action.startsWith("toplayer:")) {
            String[] parts = action.split(":", 3);
            c.recipientKey = parts[1]; c.recipientName = parts[2]; c.recipientFaction = null;
            openCompose(p); return;
        }
        if (action.startsWith("tofaction:")) {
            String[] parts = action.split(":", 3);
            c.recipientFaction = UUID.fromString(parts[1]);
            c.recipientKey = "faction:" + parts[1]; c.recipientName = parts[2];
            openCompose(p); return;
        }
        if (action.startsWith("draft:")) {
            LetterRec rec = manager.data().byId(action.substring("draft:".length()));
            if (rec == null) return;
            openDraftDispatch(p, rec); return;
        }
        if (action.startsWith("dchannel:")) {
            LetterRec rec = manager.data().byId(action.substring("dchannel:".length()));
            if (rec == null) { openOutbox(p); return; }
            DraftSend ds = draftSend(p, rec.id);
            List<String> kinds = List.of("NPC_COURIER", "PLAYER_CARRIER", "CONTRACT_COURIER", "DIPLOMATIC_POUCH");
            ds.channel = kinds.get((kinds.indexOf(ds.channel) + 1) % kinds.size());
            openDraftDispatch(p, rec); return;
        }
        if (action.startsWith("dseal:")) {
            LetterRec rec = manager.data().byId(action.substring("dseal:".length()));
            if (rec == null) { openOutbox(p); return; }
            DraftSend ds = draftSend(p, rec.id);
            ds.sealed = !ds.sealed;
            openDraftDispatch(p, rec); return;
        }
        if (action.startsWith("descort:")) {
            LetterRec rec = manager.data().byId(action.substring("descort:".length()));
            if (rec == null) { openOutbox(p); return; }
            if (shiftClick) {
                armInput(p, "descort:" + rec.id, "Type the escort strength (0 to 1, e.g. 0.35) in chat");
                return;
            }
            DraftSend ds = draftSend(p, rec.id);
            ds.escort = ds.escort >= 1.0 ? 0.0 : Math.round((ds.escort + 0.25) * 100.0) / 100.0;
            openDraftDispatch(p, rec); return;
        }
        if (action.startsWith("dsendask:")) {
            LetterRec rec = manager.data().byId(action.substring("dsendask:".length()));
            if (rec == null) { openOutbox(p); return; }
            DraftSend ds = draftSendOrDefault(p, rec.id);
            List<String> lore = new ArrayList<>(List.of(
                    "§7" + rec.senderName + " → " + rec.recipientName,
                    "§7Tier " + rec.tier + (rec.tier == 2 ? " — " + rec.instrument : "") + " · via " + ds.channel
                            + " · seal " + ((ds.sealed || rec.tier >= 1) ? "ON" : "off") + " · escort " + fmtEscort(ds.escort)));
            if ("CONTRACT_COURIER".equals(ds.channel))
                lore.add("§7Fee: " + fmtFee(manager.previewCourierFee(p, rec.recipientFaction, rec.recipientKey, rec.tier))
                        + " (contract courier, §L5.3)");
            if ("PLAYER_CARRIER".equals(ds.channel))
                lore.add("§7You carry the book yourself — right-click the recipient, an officer, their mailbox or post desk to deliver (§L6.4)");
            openConfirm(p, "Confirm dispatch " + rec.id, item(Material.PAPER, "§eDispatch " + rec.id,
                    lore.toArray(new String[0])), "dsend:" + rec.id, "draft:" + rec.id);
            return;
        }
        if (action.startsWith("ddiscardask:")) {
            LetterRec rec = manager.data().byId(action.substring("ddiscardask:".length()));
            if (rec == null) { openOutbox(p); return; }
            openConfirm(p, "Discard draft " + rec.id, item(Material.PAPER, "§cDiscard draft " + rec.id + "?",
                    "§7" + rec.senderName + " → " + rec.recipientName + " · Tier " + rec.tier
                            + (rec.tier == 2 ? " — " + rec.instrument : ""),
                    "§7The draft is removed and never sent."), "discarddraft:" + rec.id, "draft:" + rec.id);
            return;
        }
        if (action.startsWith("instrument:")) {
            LetterRec rec = manager.data().byId(action.substring("instrument:".length()));
            if (rec == null) return;
            openInstrument(p, rec); return;
        }
        if (action.startsWith("signask:") || action.startsWith("declineask:")) {
            boolean sign = action.startsWith("signask:");
            LetterRec rec = manager.data().byId(action.substring(action.indexOf(':') + 1));
            if (rec == null) return;
            // §L10.1 acts confirm first (1.0.6, GUI-flow L3): the
            // panel names the instrument and the effect; the manager
            // gate re-runs when CONFIRM executes (executeConfirmed).
            openConfirm(p, sign ? "Countersign " + rec.id : "Decline " + rec.id,
                    item(Material.WRITTEN_BOOK, "§e" + (sign ? "Countersign " : "Decline ") + rec.id + " — " + rec.instrument,
                            "§7" + rec.senderName + " → " + rec.recipientName,
                            sign ? "§7Your seal beside theirs — the instrument TAKES EFFECT (§L10.1). This binds."
                                    : "§7Refused on the record (§L10.1). This binds."),
                    (sign ? "sign:" : "decline:") + rec.id, "instrument:" + rec.id);
            return;
        }
        if (action.startsWith("decoyask:")) {
            LetterRec rec = manager.data().byId(action.substring("decoyask:".length()));
            if (rec == null) return;
            // The decoy confirms with its fee printed (1.0.6, L3/S10).
            openConfirm(p, "Dispatch a decoy", item(Material.COMPASS, "§eDecoy off " + rec.id,
                    "§7A sealed Tier 0 look-alike rides another route (§L8.4)",
                    "§7Fee: " + fmtFee(manager.decoyFeePreview(p, rec)) + " (contract courier)"),
                    "decoy:" + rec.id, "transit");
            return;
        }
        if (action.startsWith("read:")) {
            LetterRec rec = manager.data().byId(action.substring("read:".length()));
            if (rec == null) return;
            // The read act is the manager's ONE implementation (§L14):
            // party gate, book claim, ultimatum deadline — and, for a
            // non-party opener of a sealed in-transit letter reached by
            // any surface, the §L9.2 seal-break. It runs first; the
            // read panel then renders the letter IN PLACE (1.0.6, S5),
            // returning to the panel the click came from.
            String view = viewOf.getOrDefault(p.getUniqueId(), "inbox");
            String ret = view.equals("instrument") ? "instrument:" + rec.id
                    : view.equals("archive") ? "archive" : "inbox";
            manager.readLetter(p, rec);
            openRead(p, rec, ret);
            return;
        }
    }

    /** Where a chat capture's panel reopens (1.0.6): cancel and
     *  completion alike return the player to the panel they came
     *  from — a capture never strands anyone in bare chat (S6). */
    private void reopenCaptureOrigin(Player p, String mode) {
        if (mode.startsWith("descort:")) {
            LetterRec rec = manager.data().byId(mode.substring("descort:".length()));
            if (rec != null) { openDraftDispatch(p, rec); return; }
            openOutbox(p);
            return;
        }
        if (mode.equals("sealmark")) { openSeal(p); return; }
        openCompose(p);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        String mode = pendingInput.get(p.getUniqueId());
        if (mode == null) return;
        // An EXPIRED capture is no capture (1.0.6): the line passes
        // as ordinary chat — the armed state is bounded, visible and
        // never a trap for a message typed minutes later. The expiry
        // is normally announced the moment it lapses by the wake-up
        // armed alongside the capture (1.0.7, NEW-2); this branch is
        // the backstop for a wake-up somehow missed (server lag),
        // and it carries the same notice — the line itself still
        // passes, unconsumed, exactly as 1.0.6 designed.
        long armedAt = pendingInputAt.getOrDefault(p.getUniqueId(), 0L);
        if (inputExpired(armedAt, System.currentTimeMillis())) {
            pendingInput.remove(p.getUniqueId());
            pendingInputAt.remove(p.getUniqueId());
            p.sendMessage("§7[Letters] That prompt had already expired — this line went to ordinary chat.");
            return;
        }
        pendingInput.remove(p.getUniqueId());
        pendingInputAt.remove(p.getUniqueId());
        e.setCancelled(true);
        String text = e.getMessage();
        if (text.equalsIgnoreCase("cancel")) {
            p.sendMessage("§7[Letters] Cancelled.");
            Bukkit.getScheduler().runTask(manager.plugin(), () -> reopenCaptureOrigin(p, mode));
            return;
        }
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            Compose c = compose(p);
            switch (mode) {
                case "terms" -> { c.terms = text; openCompose(p); }
                case "body" -> { c.body = text; openCompose(p); }
                case "escort" -> {
                    double v = SendParse.escortValue(text);
                    if (Double.isNaN(v)) {
                        p.sendMessage("§c[Letters] '" + text + "' is not a strength between 0 and 1 — escort unchanged.");
                    } else {
                        c.escort = v;
                        p.sendMessage("§e[Letters] Escort strength: " + fmtEscort(v) + " (§L8.4).");
                    }
                    openCompose(p);
                }
                case "sealmark" -> {
                    FactionsHook.FactionInfo f = factionOf(p);
                    String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
                    com.argutus.letters.model.SealRec old = manager.data().sealOf(ownerKey);
                    manager.registerSeal(ownerKey, text, "");
                    // The replacement is reported, not silent (S11).
                    if (old != null && !old.mark.isEmpty() && !old.mark.equals(text))
                        p.sendMessage("§e[Letters] Seal registered: " + text + " — replaces '" + old.mark
                                + "' for future letters; letters already sent keep the mark they carry (§L9.1).");
                    else
                        p.sendMessage("§e[Letters] Seal registered: " + text);
                    openSeal(p);
                }
                default -> {
                    if (mode.startsWith("descort:")) {
                        LetterRec rec = manager.data().byId(mode.substring("descort:".length()));
                        double v = SendParse.escortValue(text);
                        if (Double.isNaN(v)) {
                            p.sendMessage("§c[Letters] '" + text + "' is not a strength between 0 and 1 — escort unchanged.");
                        } else {
                            // Keyed by the id in the mode itself: rec may
                            // be gone (draft removed mid-capture) and the
                            // choice still belongs to that draft alone.
                            draftSend(p, mode.substring("descort:".length())).escort = v;
                            p.sendMessage("§e[Letters] Escort strength: " + fmtEscort(v) + " (§L8.4).");
                        }
                        if (rec != null) openDraftDispatch(p, rec); else openOutbox(p);
                    }
                }
            }
        });
    }

    /** Nothing armed survives a relog (1.0.6): captures, confirms and
     *  panel state are per-session; a player who leaves mid-prompt
     *  returns to plain chat and closed menus. (The composition
     *  itself is kept by design — §L4's silent keep, now with a
     *  Discard button on the composer, S7.) */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        pendingInput.remove(id);
        pendingInputAt.remove(id);
        pendingConfirm.remove(id);
        confirmReturn.remove(id);
        readReturn.remove(id);
        draftSendOf.remove(id);
        viewOf.remove(id);
        slotActions.remove(id);
        listPages.remove(id);
    }

    /** §L5.2/§L6.4: right-clicking a chest while holding your charged letter book is the deposit gesture. */
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        String id = manager.letterIdOf(p.getInventory().getItemInMainHand());
        if (id.isEmpty()) return;
        LetterRec rec = manager.data().byId(id);
        if (rec == null) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getState() instanceof org.bukkit.block.Container) {
            if (!"PLAYER_CARRIER".equals(rec.channel)) return;
            String err = manager.deliverHeldBook(p);
            p.sendMessage(err.isEmpty() ? "§e[Letters] Delivered " + id + " — the record has flipped (§L6.4)."
                    : "§c[Letters] " + err);
            return;
        }
        // §L9.2 (1.0.2): OPENING a held letter book — right-click on air
        // with the book in hand, a deliberate motion that collides with
        // no block use — is the read act, the GUI's twin of /letter
        // read. For a non-party holding a sealed in-transit letter (a
        // thief with stolen paper), opening it BREAKS THE SEAL: tamper
        // evidence, §L9.3 at delivery. The main hand only — the event
        // fires once per hand.
        if (e.getAction() == Action.RIGHT_CLICK_AIR
                && e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) {
            manager.readLetter(p, rec);
        }
    }
}
