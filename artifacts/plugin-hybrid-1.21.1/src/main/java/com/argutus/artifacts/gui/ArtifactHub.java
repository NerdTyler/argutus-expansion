package com.argutus.artifacts.gui;

import com.argutus.artifacts.ArtifactsManager;
import com.argutus.artifacts.hook.FactionsHook;
import com.argutus.artifacts.logic.ParityRules;
import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.CommissionRec;
import com.argutus.artifacts.model.DisplayPointRec;
import com.argutus.artifacts.model.RansomOfferRec;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The /artifact hub (SPEC A11.1 + the INTERFACE LAW: the GUI is
 * the primary surface and the controller-navigable one; the
 * /artifact text command carries full parity — every page here
 * has subcommand twins, every button a typed equivalent).
 *
 * Pages: the hub · REGISTRY (search/browse all known artifacts;
 * provenance readable by anyone who can hold the item or view
 * its display, and by faction officers for their own regalia) ·
 * MINE (your custody + inheritance awaiting claim) · PROVENANCE
 * (one artifact's full append-only ledger, its fame band and
 * current custody) · COMMISSION (the artifact-shaped window
 * onto the Companies board — the board is the system of record
 * where it exists, A3.1) · TRANSFER (gifts with two-sided
 * confirmation, ransom offers in/out) · DISPLAY (your display
 * points, what rests on them, anchor/un-anchor).
 *
 * Structure mirrors JusticeHub/CrownHub: title prefix, viewOf /
 * slotActions maps, begin()/act() helpers, a back button, chat
 * capture for free-text inputs. All state changes go through
 * ArtifactsManager — this class renders and dispatches.
 */
public final class ArtifactHub implements Listener {
    private static final String T = "§8Argutus Artifacts";
    private final ArtifactsManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    /** Chat capture: player -> mode ("comname", "commaterial", "gift:<id>", "ritename:<id>", "search", ...). */
    private final Map<UUID, String> pendingInput = new HashMap<>();
    /** When the capture was armed (1.0.8, S4): a capture EXPIRES — it must never eat a chat line an hour later. */
    private final Map<UUID, Long> pendingSince = new HashMap<>();
    /** Rite draft: player -> [artifactId, templeLabel] — the confirm page's state (1.0.8, L1). */
    private final Map<UUID, String[]> riteDraft = new HashMap<>();
    /** The display point whose un-display confirm page is open (1.0.8, S3). */
    private final Map<UUID, String> undisplayPoint = new HashMap<>();
    /** Chat-capture lifetime: long enough to type a name, short enough to forget safely. */
    private static final long PROMPT_TTL_MS = 60_000L;
    /** Commission draft: player -> [name, material, classWanted]. */
    private final Map<UUID, String[]> commissionDraft = new HashMap<>();
    /** Display flow: the artifact selected in the Display page, awaiting a point click. */
    private final Map<UUID, String> displaySelection = new HashMap<>();
    /** Registry search filter (chat-set). */
    private final Map<UUID, String> registryFilter = new HashMap<>();
    /** Registry scope: true = RELICs only (the text list's "faith" scope). */
    private final Map<UUID, Boolean> registryRelicOnly = new HashMap<>();
    /** List-page index per player, shared across the browsable pages (1.0.2, V5). */
    private final Map<UUID, Integer> pageOf = new HashMap<>();
    /** Ransom-offer draft: player -> [artifactId, relation, priceOrBlank, holderOpens]. */
    private final Map<UUID, String[]> ransomDraft = new HashMap<>();
    /** The artifact whose provenance page the player is paging (page turns re-open it). */
    private final Map<UUID, String> provenanceOf = new HashMap<>();

    public ArtifactHub(ArtifactsManager manager) { this.manager = manager; }

    // ------------------------------------------------------------ helpers (house idiom)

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

    // ------------------------------------------------------------ chat capture (1.0.8, S4)
    // The wave pattern, replacing bare pendingInput.put sites:
    // every capture is ARMED through here, so every prompt is
    // (a) VISIBLE — the arming message names the prompt, the
    // cancel word and the expiry; (b) CANCELLABLE — 'cancel'
    // abandons the flow and REOPENS the page it came from;
    // (c) EXPIRING — 60 seconds, after which the next chat line
    // is just chat again; (d) MORTAL — quitting clears it, so
    // nothing survives a relog armed. Before 1.0.8 a capture had
    // none of these (Search's 'clear' was the only documented
    // escape): click "New commission", answer a friend in chat,
    // and your sentence was an artifact's name.

    /** Arm a chat capture: close the GUI, print the prompt and the standing escape instructions. */
    private void armInput(Player p, String mode, String prompt) {
        pendingInput.put(p.getUniqueId(), mode);
        pendingSince.put(p.getUniqueId(), System.currentTimeMillis());
        p.closeInventory();
        p.sendMessage("§6[Artifacts] " + prompt);
        p.sendMessage("§7(This prompt takes your next chat message — type 'cancel' to abandon it; it expires in 60 seconds.)");
    }

    /** Abandon a capture: clear its flow state and reopen the page the flow came from. */
    private void cancelInput(Player p, String mode) {
        if (mode.equals("comname")) commissionDraft.remove(p.getUniqueId());
        p.sendMessage("§6[Artifacts] Prompt cancelled — nothing was charged or changed.");
        switch (mode.split(":", 2)[0]) {
            case "search" -> openRegistry(p);
            case "ransomprice" -> openRansomDraft(p);
            case "comname", "commaterial" -> openCommission(p);
            case "gift" -> openTransfer(p);
            case "ritename" -> openRiteConfirm(p);
            case "pointlabel" -> openDisplay(p);
            default -> openHub(p);
        }
    }

    /** A capture never survives its player (1.0.8, S4): quitting disarms it. */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pendingInput.remove(e.getPlayer().getUniqueId());
        pendingSince.remove(e.getPlayer().getUniqueId());
    }

    private static Material materialOf(ArtifactRec r) {
        Material m = Material.matchMaterial(r.material);
        return m == null ? Material.IRON_SWORD : m;
    }

    // ------------------------------------------------------------ pagination (1.0.2, V5)

    /** One browsable row: the item to render and its click action (null = inert display row). */
    private record Row(ItemStack item, String action) {}

    /**
     * Render one page of a page's FULL row list into slots
     * [0, cap), with Previous/Next controls at 45/47 and a page
     * indicator at 46 whenever more than one page exists. Before
     * 1.0.2 every list page silently stopped at a hard slot cap
     * while its text twin printed the whole collection — rows
     * past the cap were simply unreachable in the GUI.
     */
    private void renderPage(Player p, Inventory inv, List<Row> rows, int cap) {
        int page = ParityRules.clampPage(pageOf.getOrDefault(p.getUniqueId(), 0), rows.size(), cap);
        pageOf.put(p.getUniqueId(), page);
        int from = page * cap, to = Math.min(rows.size(), from + cap);
        for (int i = from; i < to; i++) {
            Row row = rows.get(i);
            if (row.action() == null) inv.setItem(i - from, row.item());
            else act(p, inv, i - from, row.item(), row.action());
        }
        int pages = ParityRules.pageCount(rows.size(), cap);
        if (pages > 1) pageControls(p, inv, page, pages,
                "§7" + rows.size() + " in all — the text lists print every one");
    }

    /**
     * The pagination furniture at 45/46/47 — Previous, the page
     * indicator, Next — shared by renderPage and the provenance
     * ledger (1.0.12: one home; the two renders were hand-copies).
     * The indicator's second line is the caller's own: each page
     * names its text twin, and the wordings differ on purpose.
     */
    private void pageControls(Player p, Inventory inv, int page, int pages, String indicatorLore) {
        if (page > 0) act(p, inv, 45, item(Material.ARROW, "§e← Previous page"), "page:-1");
        inv.setItem(46, item(Material.PAPER, "§7Page " + (page + 1) + " of " + pages, indicatorLore));
        if (page < pages - 1) act(p, inv, 47, item(Material.ARROW, "§eNext page →"), "page:1");
    }

    /** Reopen the player's current list view after a page turn. */
    private void reopenCurrent(Player p) {
        switch (viewOf.getOrDefault(p.getUniqueId(), "HUB")) {
            case "REGISTRY" -> openRegistry(p);
            case "MINE" -> openMine(p);
            case "COMMISSION" -> openCommission(p);
            case "TRANSFER" -> openTransfer(p);
            case "DISPLAY" -> openDisplay(p);
            case "RITE" -> openRite(p);
            case "PROV" -> {
                ArtifactRec r = manager.data().byId(provenanceOf.getOrDefault(p.getUniqueId(), ""));
                if (r != null) openProvenance(p, r); else openRegistry(p);
            }
            default -> openHub(p);
        }
    }

    private ItemStack artifactItem(ArtifactRec r, String... extraLore) {
        // One figures pass per row (1.0.12): band, score, prestige
        // weight and ransom anchor share a single fame evaluation
        // inside the manager (displayFigures).
        ArtifactsManager.DisplayFigures fig = manager.displayFigures(r);
        List<String> lore = new ArrayList<>();
        lore.add("§7" + r.clazz + " · fame " + fig.band() + " (" + (long) fig.score() + ")");
        // The full text readout's field set (1.0.2 parity fix V10): the
        // GUI header used to omit prestige weight and the ransom anchor.
        lore.add("§7Prestige weight: " + fig.prestigeWeight()
                + " · ransom anchor: " + (long) fig.ransomAnchor());
        lore.add("§7Custody: " + r.state.toLowerCase(Locale.ROOT).replace('_', ' ')
                + (r.custodianLabel.isBlank() ? "" : " — " + r.custodianLabel));
        if (r.sanctified) lore.add("§bPreserved by rite — indestructible, still stealable");
        if (r.trophy) lore.add("§cDisplayed as a TROPHY by its captor");
        if (!r.rightfulCustody && !"DESTROYED".equals(r.state)) lore.add("§cHeld unrightfully — stolen or captured");
        lore.addAll(List.of(extraLore));
        return item(materialOf(r), "§6" + r.name, lore.toArray(new String[0]));
    }

    // ------------------------------------------------------------ pages

    public void openHub(Player p) {
        Inventory inv = inv("Artifacts", 54);
        begin(p, "HUB", inv);
        var f = factionOf(p);
        act(p, inv, 10, item(Material.BOOK, "§eRegistry", "§7Every known artifact, its class and custody.",
                "§7Provenance is history — read it."), "nav:REGISTRY");
        act(p, inv, 12, item(Material.CHEST, "§eMine", "§7Your custody: held, vaulted, displayed,",
                "§7and inheritances awaiting your claim."), "nav:MINE");
        act(p, inv, 14, item(Material.ANVIL, "§eCommission", "§7Post and track forging commissions.",
                "§7The Companies board is the record; this is its window."), "nav:COMMISSION");
        act(p, inv, 16, item(Material.EMERALD, "§eTransfer", "§7Gifts (confirmed on both sides),",
                "§7ransom offers in and out — escrow moves both or neither."), "nav:TRANSFER");
        act(p, inv, 28, item(Material.ITEM_FRAME, "§eDisplay", "§7Your display points and what rests on them.",
                "§7An anchored artifact is removed only by a deliberate act."), "nav:DISPLAY");
        act(p, inv, 30, item(Material.AMETHYST_SHARD, "§eRite of preservation", "§7Make ONE artifact indestructible at a cathedral",
                "§7(A9.3): " + manager.ritePriceLine() + ".",
                "§7It can still be stolen, captured, ransomed and lost."), "nav:RITE");
        if (f != null && manager.data().foundingOffers.contains(f.id().toString())) {
            // 1.0.8 (L3): the banner opens a commission draft PRESET
            // to REGALIA — before, it navigated to the generic page
            // whose draft starts MASTERWORK, and the promised
            // discount was reachable only via an undocumented chat
            // prefix. The promise and the flow now agree.
            act(p, inv, 32, item(Material.GOLDEN_HELMET, "§6Founding regalia — catch-up offer",
                    "§7Your faction has not yet minted its founding regalia.",
                    "§7Click: start a REGALIA commission at the seeded discount (A1.4) —",
                    "§7escrow " + (long) manager.commissionQuote(f, "REGALIA", true) + " instead of "
                            + (long) manager.commissionQuote(f, "REGALIA", false) + ".",
                    "§7Un-nagged, no penalties — it waits."), "founding");
        }
        List<ArtifactRec> mine = manager.data().custodyOf(p.getUniqueId().toString());
        inv.setItem(31, item(Material.PAPER, "§7The state of the world",
                "§7" + manager.data().artifacts.size() + " artifact(s) on the books · you hold " + mine.size(),
                "§7Published prestige is a fact other systems read —",
                "§7artifacts grant no buffs and no scores (A0.4)."));
        // 1.0.8 (S1): the hub IS the top level — the Back button
        // begin() placed here navigated to the hub itself, a no-op
        // control. Remove it; every other page keeps its Back.
        inv.setItem(inv.getSize() - 5, null);
        slotActions.get(p.getUniqueId()).remove(inv.getSize() - 5);
        p.openInventory(inv);
    }

    public void openRegistry(Player p) {
        Inventory inv = inv("Registry", 54);
        begin(p, "REGISTRY", inv);
        String filter = registryFilter.getOrDefault(p.getUniqueId(), "");
        boolean relicOnly = registryRelicOnly.getOrDefault(p.getUniqueId(), false);
        List<Row> rows = new ArrayList<>();
        for (ArtifactRec r : manager.data().artifacts) {
            if (relicOnly && !"RELIC".equals(r.clazz)) continue;
            // The same fragment test the text list applies (ParityRules).
            if (!ParityRules.matchesFilter(r.name, filter)) continue;
            rows.add(new Row(artifactItem(r, "§8Click: its provenance"), "prov:" + r.id));
        }
        renderPage(p, inv, rows, 45);
        // 1.0.8 (S2): an empty registry — or a filter that matches
        // nothing — explains itself instead of rendering a blank grid.
        if (rows.isEmpty()) {
            if (filter.isBlank()) inv.setItem(22, item(Material.PAPER, "§7The registry is empty.",
                    "§7No artifact has been minted yet — commissions, relics and finds will appear here."));
            else inv.setItem(22, item(Material.PAPER, "§7No artifact matches “" + filter + "”.",
                    "§7Search again, or type 'clear' as the search text to see the whole registry."));
        }
        // 1.0.8 (S1): Search sat on slot 49 — the Back button's slot —
        // and silently overwrote it. It lives at 48 now; Back survives.
        act(p, inv, 48, item(Material.COMPASS, "§eSearch the registry",
                "§7Click, then type a name fragment in chat.",
                filter.isBlank() ? "§7(no filter)" : "§7Filter: " + filter + " — type 'clear' to reset"), "search");
        // The text list's "faith" scope has its GUI twin here (1.0.2, V6).
        act(p, inv, 50, item(Material.TOTEM_OF_UNDYING, "§eScope: " + (relicOnly ? "Relics (faith)" : "All artifacts"),
                "§7Click: toggle between every artifact and the RELICs",
                "§7— the same scopes /artifact list knows."), "scope");
        p.openInventory(inv);
    }

    public void openProvenance(Player p, ArtifactRec r) {
        if (r == null) { openRegistry(p); return; }
        provenanceOf.put(p.getUniqueId(), r.id);
        Inventory inv = inv("Provenance", 54);
        begin(p, "PROV", inv);
        inv.setItem(0, artifactItem(r,
                "§7Minted by " + r.mintedBy + " for " + r.mintedFor + " · day " + r.mintDay,
                "§7Bound: " + r.boundKind + (r.boundId.isBlank() ? "" : " " + manager.labelOf(r.boundId)),
                "§7Holders so far: " + r.holders.size() + " · ledger entries: " + r.provenance.size()));
        // The ledger pages like every other list (1.0.3 re-audit fix
        // N2): entries newest-first, 36 to a page under the header —
        // before 1.0.3 this page alone still stopped at slot 54 and
        // entries past the 45th were unreachable here, while
        // /artifact provenance prints the whole ledger.
        final int cap = 36;
        int page = ParityRules.clampPage(pageOf.getOrDefault(p.getUniqueId(), 0), r.provenance.size(), cap);
        pageOf.put(p.getUniqueId(), page);
        int newest = r.provenance.size() - 1 - page * cap;
        int slot = 9;
        for (int i = newest; i >= 0 && slot < 9 + cap; i--) {
            var e = r.provenance.get(i);
            inv.setItem(slot++, item(Material.PAPER, "§e" + e.kind,
                    "§7Day " + e.day + (e.actor.isBlank() ? "" : " · " + e.actor),
                    "§7" + (e.detail.isBlank() ? "—" : e.detail)));
        }
        int pages = ParityRules.pageCount(r.provenance.size(), cap);
        if (pages > 1) pageControls(p, inv, page, pages,
                "§7" + r.provenance.size() + " entries in all — /artifact provenance prints every one");
        p.openInventory(inv);
    }

    public void openMine(Player p) {
        Inventory inv = inv("Mine", 54);
        begin(p, "MINE", inv);
        List<Row> rows = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (ArtifactRec r : manager.data().custodyOf(p.getUniqueId().toString())) {
            shown.add(r.id);
            rows.add(new Row(artifactItem(r, "§8Click: its provenance"), "prov:" + r.id));
        }
        var f = factionOf(p);
        if (f != null) {
            // The faction scope is bound-OR-custodied — the SAME filter
            // /artifact list faction applies (1.0.2 parity fix V6; this
            // section used to show faction-custodied pieces only, so a
            // faction-bound piece in a member's hands never appeared).
            for (ArtifactRec r : manager.data().factionScope(f.id().toString())) {
                if (!shown.add(r.id)) continue;
                boolean custodied = r.custodianId.equals(f.id().toString());
                rows.add(new Row(artifactItem(r, custodied ? "§7(faction custody)" : "§7(bound to your faction)",
                        "§8Click: its provenance"), "prov:" + r.id));
            }
        }
        renderPage(p, inv, rows, 36);
        boolean pending = manager.data().inheritancePending.containsValue(p.getUniqueId().toString());
        if (pending) act(p, inv, 40, item(Material.WRITABLE_BOOK, "§6Claim your inheritance",
                "§7An artifact of your line awaits your claim (A7.2)."), "claim");
        if (rows.isEmpty() && !pending)
            inv.setItem(22, item(Material.PAPER, "§7You hold no artifacts.",
                    "§7Commission one, win one, inherit one — or find a lost one."));
        p.openInventory(inv);
    }

    public void openCommission(Player p) {
        Inventory inv = inv("Commission", 54);
        begin(p, "COMMISSION", inv);
        List<Row> rows = new ArrayList<>();
        List<Row> shelved = new ArrayList<>();
        for (CommissionRec c : manager.data().commissions) {
            boolean mine = c.posterKey.equals(p.getUniqueId().toString());
            List<String> lore = new ArrayList<>(List.of(
                    "§7" + c.classWanted + " · " + c.material + " · escrow " + (long) c.cost,
                    "§7Status: " + c.status + (c.status.equals("IN_PROGRESS") ? " · " + c.daysLeft + " day(s) left" : ""),
                    "§7Poster: " + c.posterName + (c.smithName.isBlank() ? "" : " · smith: " + c.smithName)));
            if ("OPEN".equals(c.status) || "IN_PROGRESS".equals(c.status)) {
                // 1.0.8 (S5): taking your OWN commission is a distinct,
                // signposted thing now — the row used to wear the same
                // lore as a stranger's work.
                if ("OPEN".equals(c.status))
                    lore.add(mine ? "§7Your own commission — §aClick: take it to the anvil yourself"
                            : "§aClick: take it to the anvil yourself (player smith)");
                if (mine) lore.add("§cShift-click: cancel + refund");
                rows.add(new Row(item(Material.ANVIL, "§e" + c.nameWanted + " §8(" + c.id + ")", lore.toArray(new String[0])),
                        "com:" + c.id));
            } else {
                // 1.0.8 (S5): finished work is SHELVED — rendered after
                // the live rows, greyed and inert. Before, DELIVERED and
                // CANCELLED rows stayed live buttons whose only answer
                // was a refusal in chat, and the board grew forever.
                lore.add("§8Finished — the board keeps its history; finished work takes no clicks.");
                shelved.add(new Row(item(Material.ANVIL, "§8" + c.nameWanted + " §8(" + c.id + ")", lore.toArray(new String[0])),
                        null));
            }
        }
        rows.addAll(shelved);
        renderPage(p, inv, rows, 36);
        // 1.0.8 (S2): an empty board explains itself.
        if (manager.data().commissions.isEmpty())
            inv.setItem(22, item(Material.PAPER, "§7No commissions on the board.",
                    "§7Post the first below — a smith (player or citizen) takes it from this page."));
        String[] draft = commissionDraft.get(p.getUniqueId());
        if (draft == null) {
            act(p, inv, 40, item(Material.PAPER, "§eNew commission",
                    "§7Click, then type the artifact's NAME in chat.",
                    "§7You will be asked for its material next,",
                    "§7and its class is chosen on this page."), "comnew");
        } else if (draft[1] == null) {
            // 1.0.8 (S4): the draft's material step is re-armable by
            // click — a cancelled or expired prompt used to leave the
            // draft silently waiting for a capture that no longer existed.
            act(p, inv, 40, item(Material.PAPER, "§eDraft: “" + (draft[0] == null ? "…" : draft[0]) + "”",
                    draft[0] == null ? "§7It needs its NAME first." : "§7It needs its MATERIAL (e.g. NETHERITE_SWORD).",
                    "§aClick: be asked for it in chat."), "comresume");
            act(p, inv, 41, item(Material.BARRIER, "§cScrap the draft"), "comscrap");
        } else {
            var f = factionOf(p);
            boolean forFaction = f != null && "REGALIA".equals(draft[2]);
            double quote = manager.commissionQuote(f, draft[2], forFaction);
            boolean founding = forFaction && manager.foundingEligible(f);
            act(p, inv, 40, item(Material.ANVIL, "§aPost: " + draft[0],
                    "§7" + draft[2] + " · " + draft[1],
                    "§7Escrow on posting: " + (long) quote + (founding ? " (the founding discount, A1.4)" : "")
                            + " — refunded whole on cancel.",
                    "§7Click to post it."), "compost");
            act(p, inv, 41, item(Material.BARRIER, "§cScrap the draft"), "comscrap");
            // 1.0.8 (L3): the class is set IN THE GUI — three buttons,
            // the current one lit. The chat-prefix convention survives
            // as a shortcut at the material step, but no promise (the
            // founding banner's above all) depends on it any more.
            String[] classes = {"MASTERWORK", "REGALIA", "PRIZE"};
            for (int i = 0; i < classes.length; i++) {
                boolean current = classes[i].equals(draft[2]);
                act(p, inv, 37 + i, item(current ? Material.EMERALD : Material.PAPER,
                        (current ? "§a" : "§e") + "Class: " + classes[i].toLowerCase(Locale.ROOT),
                        current ? "§7The draft's class" : "§7Click: make the draft a " + classes[i].toLowerCase(Locale.ROOT)),
                        "comclass:" + classes[i]);
            }
        }
        p.openInventory(inv);
    }

    public void openTransfer(Player p) {
        Inventory inv = inv("Transfer", 54);
        begin(p, "TRANSFER", inv);
        String myKey = p.getUniqueId().toString();
        List<Row> rows = new ArrayList<>();
        // Gifts addressed TO this player (1.0.2 parity fix V1): acceptance
        // lives on the recipient's page — it used to render only over the
        // GIVER's custody, where the click self-accepted the gift.
        for (ArtifactRec r : manager.data().artifacts) {
            if (!myKey.equals(manager.pendingGiftRecipient(r.id))) continue;
            rows.add(new Row(artifactItem(r,
                    "§6" + manager.labelOf(manager.pendingGiftGiver(r.id)) + " offers you this as a gift",
                    "§aClick: accept it — a gift confirms on the recipient's side (A7.1)"),
                    "giftaccept:" + r.id));
        }
        // Every offer the viewer is a PARTY to (1.0.6, pre-deploy
        // audit PD-1): the manager's party set, not a payer/payee-only
        // filter — a rightful-side party (a faction officer on a
        // faction-keyed offer) gets their row here, as text gives them
        // the act. Display only; accept/decline gate in the manager.
        for (RansomOfferRec o : manager.ransomOffersFor(p)) {
            ArtifactRec r = manager.data().byId(o.artifactId);
            if (r == null) continue;
            // 1.0.11 (full-audit fix N3): the direction line is
            // computed for the ACTUAL viewer by the pure rule — a
            // rightful-side party who is neither payer nor payee
            // (a faction officer on a faction-keyed offer) no
            // longer reads "<payer> pays you".
            // 1.0.8 (L2): an offer the VIEWER opened renders as theirs
            // to await, never as theirs to accept — the manager now
            // refuses the self-accept outright, and the row no longer
            // invites it. Decline (withdrawal, in effect) stays.
            // 1.0.10: the accept invitation is keyed on the manager's
            // own gate (ParityRules.ransomAcceptRefused over the same
            // derived opener), so render and gate can never disagree.
            // A pre-stamp legacy offer derives NO opener — the gate
            // fails closed on it (1.0.9) — so its row says so instead
            // of inviting a click that would only be refused.
            String openerKey = manager.ransomOpenerKey(o);
            boolean iOpened = myKey.equals(openerKey);
            boolean openerUnknown = openerKey == null || openerKey.isBlank();
            List<String> lore = new ArrayList<>(List.of(
                    "§7" + (long) o.price + " · " + o.relation.replace('_', ' ').toLowerCase(Locale.ROOT),
                    "§7" + ParityRules.transferDirection(myKey, o.payerKey, o.payeeKey, o.payerName, o.payeeName)));
            if (openerUnknown) lore.add("§7This offer cannot be answered — who opened it is not recorded (a pre-stamp offer). Decline it and open a fresh one.");
            else if (iOpened) lore.add("§7Your offer — acceptance is the other side's act; it stands until they answer.");
            else if (!ParityRules.ransomAcceptRefused(myKey, openerKey)) lore.add("§aClick: accept (money + item move together)");
            lore.add("§cShift-click: decline — free and final");
            rows.add(new Row(item(Material.EMERALD, "§eRansom: " + r.name, lore.toArray(new String[0])), "ransom:" + o.id));
        }
        // The viewer's own custody, bucketed by state in ONE scan
        // (1.0.12): the three row groups below each used to walk
        // custodyOf(myKey) — a full registry scan and list
        // allocation apiece. One scan, three buckets; the groups
        // render in the same order with the same rows.
        List<ArtifactRec> heldMine = new ArrayList<>(), escrowMine = new ArrayList<>(), anchoredMine = new ArrayList<>();
        for (ArtifactRec r : manager.data().custodyOf(myKey)) {
            switch (r.state) {
                case "HELD" -> heldMine.add(r);
                case "ESCROW" -> escrowMine.add(r);
                case "DISPLAYED", "VAULTED" -> anchoredMine.add(r);
                default -> { }
            }
        }
        for (ArtifactRec r : heldMine) {
            List<String> lore = new ArrayList<>();
            if (manager.hasPendingGift(r.id))
                lore.add("§eYou offered this as a gift — " + manager.labelOf(manager.pendingGiftRecipient(r.id))
                        + " must confirm it; a gift is not yours to accept");
            lore.add("§aClick: gift it (type the recipient's name in chat)");
            lore.add("§eShift-click: open a ransom offer for it");
            rows.add(new Row(artifactItem(r, lore.toArray(new String[0])), "held:" + r.id));
        }
        // In escrow to you (1.0.7, full-audit fix FA-1): a ransom
        // accepted while its receiver was offline lands in ESCROW
        // custody under the receiver's key (acceptRansom). The
        // manager's open gate admits the custodian in any custody
        // state and the text leg honours that — but the rows
        // around this one are the exact complement of the case
        // (held: is HELD-only; ransomfor: requires the custodian
        // to be someone else), so the receiver had no GUI path
        // to an act they may perform. This row carries the same
        // draft page the held: shift-click opens; the manager
        // derives the recorded direction from the caller's
        // actual role, as everywhere (opensAsHolder).
        for (ArtifactRec r : escrowMine) {
            rows.add(new Row(artifactItem(r,
                    "§7Yours — in escrow: ransomed, and awaiting you as its receiver",
                    "§eClick: open a ransom offer for it — the holder's direction, at your terms"),
                    "escrow:" + r.id));
        }
        // Your own custody, displayed or vaulted (1.0.8, S6): the
        // manager's open gate is custodian-based in ANY custody
        // state, but the rows above reach only HELD and ESCROW —
        // a displayed trophy or a vaulted piece had no GUI ransom
        // door and had to be un-displayed first. This row opens
        // the same draft page, holder direction.
        for (ArtifactRec r : anchoredMine) {
            rows.add(new Row(artifactItem(r,
                    "§7Yours — " + ("DISPLAYED".equals(r.state) ? "on display" : "in a vault container"),
                    "§eClick: open a ransom offer for it — the holder's direction, at your terms"),
                    "ownransom:" + r.id));
        }
        // Yours, held by others (1.0.2 parity fix V2): the rightful owner
        // opens the price-for-return offer from here — the GUI used to
        // expose only the holder's direction, at the default price.
        for (ArtifactRec r : manager.data().artifacts) {
            if ("DESTROYED".equals(r.state) || myKey.equals(r.custodianId)) continue;
            if (!manager.isRightfulSide(r, myKey, p.getUniqueId())) continue;
            if (manager.rightfulOwnerKey(r).isBlank()) continue;
            rows.add(new Row(artifactItem(r,
                    "§7Yours — " + (r.custodianLabel.isBlank() ? "held by another" : r.custodianLabel),
                    "§8Click: its provenance",
                    "§eShift-click: open a ransom offer — your price for its return"),
                    "ransomfor:" + r.id));
        }
        renderPage(p, inv, rows, 45);
        // 1.0.8 (S2): an empty Transfer page explains itself.
        if (rows.isEmpty())
            inv.setItem(22, item(Material.PAPER, "§7Nothing is waiting on you here.",
                    "§7Gifts offered to you, ransom offers you are a party to,",
                    "§7and your own artifacts — held, in escrow, displayed or vaulted —",
                    "§7appear on this page when they exist."));
        p.openInventory(inv);
    }

    /**
     * The ransom-offer draft page (1.0.2, V2): relation and price are
     * the opener's to choose, in either direction — the manager has
     * always supported every combination; the GUI used to hard-wire
     * holder-opens at LAWFUL_CAPTOR and the anchor price.
     */
    public void openRansomDraft(Player p) {
        String[] d = ransomDraft.get(p.getUniqueId());
        ArtifactRec r = d == null ? null : manager.data().byId(d[0]);
        if (r == null) { openTransfer(p); return; }
        Inventory inv = inv("Ransom Offer", 54);
        begin(p, "RANSOMDRAFT", inv);
        boolean holderOpens = Boolean.parseBoolean(d[3]);
        double anchor = manager.ransomPrice(r, d[1]);
        double price = d[2].isBlank() ? anchor : Double.parseDouble(d[2]);
        inv.setItem(4, artifactItem(r,
                "§7" + (holderOpens ? "You hold it — you offer its return for a price"
                        : "You are its rightful owner — you offer a price for its return"),
                "§7Relation: " + d[1].replace('_', ' ').toLowerCase(Locale.ROOT)
                        + " · price: " + (long) price + (d[2].isBlank() ? " (the anchor)" : " (your price)")));
        String[] relations = {"LAWFUL_CAPTOR", "WAR_CAPTIVE", "THIEF_FENCE"};
        int[] relSlots = {10, 12, 14};
        for (int i = 0; i < relations.length; i++) {
            boolean current = relations[i].equals(d[1]);
            act(p, inv, relSlots[i], item(current ? Material.EMERALD : Material.PAPER,
                    (current ? "§a" : "§e") + relations[i].replace('_', ' ').toLowerCase(Locale.ROOT),
                    "§7Anchor at this relation: " + (long) manager.ransomPrice(r, relations[i])),
                    "ransomrel:" + relations[i]);
        }
        act(p, inv, 28, item(Material.GOLD_INGOT, "§eName your own price",
                "§7Click, then type the price in chat.",
                "§7Now: " + (d[2].isBlank() ? "the anchor, " + (long) anchor : (long) price)), "ransomcustom");
        act(p, inv, 30, item(Material.WRITABLE_BOOK, "§aOpen the offer",
                "§7" + (long) price + " · " + d[1].replace('_', ' ').toLowerCase(Locale.ROOT),
                "§7Acceptance moves money and item together, through escrow."), "ransomopen");
        p.openInventory(inv);
    }

    public void openDisplay(Player p) {
        Inventory inv = inv("Display", 54);
        begin(p, "DISPLAY", inv);
        String selected = displaySelection.get(p.getUniqueId());
        String myKey = p.getUniqueId().toString();
        var f = factionOf(p);
        List<Row> rows = new ArrayList<>();
        // Only the player's and their faction's points — the same scope
        // the text leg resolves in (ParityRules.pointInScope).
        for (DisplayPointRec point : manager.data().pointsOwnedBy(myKey, f != null ? f.id().toString() : null)) {
            if (point.artifactId.isBlank()) {
                rows.add(new Row(item(Material.ITEM_FRAME, "§e" + point.label,
                        "§7Empty point" + (point.buildingLabel.isBlank() ? "" : " · " + point.buildingLabel),
                        // 1.0.8 (S7): points and held artifacts share ONE
                        // pagination — the selection may live on another
                        // page, and it is remembered while you turn pages.
                        selected == null ? "§7Select a held artifact first — on any page; your selection is remembered"
                                : "§aClick: display the selected artifact here"),
                        "point:" + point.id));
            } else {
                ArtifactRec r = manager.data().byId(point.artifactId);
                rows.add(new Row(item(Material.GLOW_ITEM_FRAME, "§e" + point.label,
                        "§7Holds: " + (r == null ? "?" : r.name),
                        "§cClick: un-display… (a confirm page follows — if it is not yours, that is THEFT, A8.1)"),
                        "undisplay:" + point.id));
            }
        }
        for (ArtifactRec r : manager.data().custodyOf(myKey)) {
            if (!"HELD".equals(r.state)) continue;
            boolean sel = r.id.equals(selected);
            rows.add(new Row(artifactItem(r, sel ? "§aSelected — click an empty point on any page" : "§8Click: select for display"),
                    "select:" + r.id));
        }
        renderPage(p, inv, rows, 45);
        // 1.0.8 (S2): no points and nothing held — the page explains itself.
        if (rows.isEmpty())
            inv.setItem(22, item(Material.PAPER, "§7You have no display points, and hold nothing to display.",
                    "§7Register a point below, then select a held artifact and click the point."));
        // 1.0.8 (S1): Register-a-point sat on slot 49 — the Back
        // button's slot — and silently overwrote it. It lives at 48.
        act(p, inv, 48, item(Material.TARGET, "§eRegister a display point",
                "§7Click, and the block you are looking at (a container:",
                "§7chest or barrel) becomes a point with a typed label."), "addpoint");
        // 1.0.8 (S7): the standing selection is always in view, on every page.
        if (selected != null) {
            ArtifactRec sel = manager.data().byId(selected);
            if (sel != null) inv.setItem(50, item(Material.PAPER, "§aSelected: " + sel.name,
                    "§7Click an empty point — on any page — to display it there."));
        }
        p.openInventory(inv);
    }

    public void openRite(Player p) {
        Inventory inv = inv("Rite of Preservation", 54);
        begin(p, "RITE", inv);
        List<Row> rows = new ArrayList<>();
        for (ArtifactRec r : manager.data().custodyOf(p.getUniqueId().toString())) {
            if (!"HELD".equals(r.state)) continue;
            if (r.sanctified) {
                rows.add(new Row(artifactItem(r, "§bAlready preserved — the rite is one-way and done"), null));
                continue;
            }
            if (!r.rightfulCustody) {
                rows.add(new Row(artifactItem(r, "§cA thief cannot sanctify stolen goods"), null));
                continue;
            }
            // 1.0.8 (L1): the price is on the row, before any click —
            // and the click opens a CONFIRM page, not the altar. Before,
            // this row led straight to a chat prompt and startRite
            // consumed the full cost with the amounts first disclosed
            // in the result message.
            rows.add(new Row(artifactItem(r, "§7The rite consumes " + manager.ritePriceLine(),
                    "§aClick: review the rite — price and confirm page first"),
                    "rite:" + r.id));
        }
        renderPage(p, inv, rows, 45);
        if (rows.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7You hold nothing the rite can take.",
                "§7The lawful holder presents the artifact at a cathedral of its faith."));
        p.openInventory(inv);
    }

    /**
     * The rite's confirm page (1.0.8, L1) — the Ransom Draft's
     * shape applied to the plugin's most expensive, irreversible
     * act: the full price (money + materials + preparation days,
     * read from the same accessors startRite charges through)
     * is printed BEFORE anything is consumed, the cathedral is
     * named into the draft, and only the explicit Begin button
     * on this page calls startRite.
     */
    public void openRiteConfirm(Player p) {
        String[] d = riteDraft.get(p.getUniqueId());
        ArtifactRec r = d == null ? null : manager.data().byId(d[0]);
        if (r == null) { openRite(p); return; }
        Inventory inv = inv("Rite of Preservation", 54);
        begin(p, "RITECONFIRM", inv);
        inv.setItem(4, artifactItem(r,
                "§7The rite of preservation (A9.3) — one-way: preserved is forever",
                "§7It can still be stolen, captured, ransomed and lost"));
        inv.setItem(20, item(Material.PAPER, "§eThe price, consumed when the rite begins",
                "§7" + manager.ritePriceLine(),
                "§7Nothing is consumed on this page — only Begin takes it"));
        if (d[1] == null || d[1].isBlank()) {
            act(p, inv, 24, item(Material.AMETHYST_SHARD, "§eName the cathedral",
                    "§7Click, then type the cathedral's name in chat",
                    "§7(as Faith's registry knows it). You confirm again after."), "ritename");
        } else {
            inv.setItem(22, item(Material.PAPER, "§7Cathedral: §f" + d[1],
                    "§7Click Name the cathedral again to change it"));
            act(p, inv, 24, item(Material.AMETHYST_SHARD, "§eName the cathedral",
                    "§7Click, then type a different name in chat."), "ritename");
            act(p, inv, 30, item(Material.WRITABLE_BOOK, "§aBegin the rite",
                    "§7Consume " + manager.ritePriceLine(),
                    "§7at " + d[1] + " — this click is the commitment."), "ritebegin");
        }
        act(p, inv, 32, item(Material.BARRIER, "§cScrap — no rite"), "ritescrap");
        p.openInventory(inv);
    }

    /**
     * The un-display confirm page (1.0.8, S3): every other
     * consequential act in this plugin has a draft page or a
     * two-sided confirmation; un-display was a single click —
     * including the A8.1 THEFT case, which writes a STOLEN entry
     * and files a Justice case. The page names which of the two
     * acts this click is before it happens.
     */
    public void openUndisplayConfirm(Player p) {
        DisplayPointRec point = manager.data().pointById(undisplayPoint.getOrDefault(p.getUniqueId(), ""));
        ArtifactRec r = point == null ? null : manager.data().byId(point.artifactId);
        if (point == null || r == null) { openDisplay(p); return; }
        Inventory inv = inv("Un-display", 54);
        begin(p, "UNDISPLAY", inv);
        boolean rightful = manager.isRightfulSide(r, p.getUniqueId().toString(), p.getUniqueId());
        inv.setItem(4, artifactItem(r, "§7Resting at: " + point.label));
        if (rightful) {
            inv.setItem(20, item(Material.PAPER, "§7Your piece, on your point.",
                    "§7Taking it down returns it to your hands — free, and final until you display it again."));
            act(p, inv, 24, item(Material.LIME_DYE, "§aTake it down"), "undisplaygo");
        } else {
            inv.setItem(20, item(Material.PAPER, "§cThis artifact is NOT rightfully yours.",
                    "§cTaking it down is THEFT (A8.1): a STOLEN entry on its ledger",
                    "§cand an aggravated-theft case filed with Justice, in your name."));
            act(p, inv, 24, item(Material.RED_DYE, "§cTake it down — and own the theft"), "undisplaygo");
        }
        act(p, inv, 28, item(Material.BARRIER, "§eLeave it displayed"), "undisplayback");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ click + chat dispatch

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTitle() == null || !e.getView().getTitle().startsWith(T)) return;
        e.setCancelled(true);
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(e.getRawSlot());
        if (action == null) return;
        boolean shift = e.isShiftClick();
        String[] parts = action.split(":", 2);
        switch (parts[0]) {
            case "nav" -> {
                pageOf.put(p.getUniqueId(), 0);
                switch (parts[1]) {
                    case "REGISTRY" -> openRegistry(p);
                    case "MINE" -> openMine(p);
                    case "COMMISSION" -> openCommission(p);
                    case "TRANSFER" -> openTransfer(p);
                    case "DISPLAY" -> openDisplay(p);
                    case "RITE" -> openRite(p);
                    default -> openHub(p);
                }
            }
            case "page" -> {
                int delta = parts[1].startsWith("-") ? -1 : 1;
                pageOf.merge(p.getUniqueId(), delta, Integer::sum);
                reopenCurrent(p);
            }
            case "scope" -> {
                registryRelicOnly.merge(p.getUniqueId(), true, (a, b) -> !a);
                pageOf.put(p.getUniqueId(), 0);
                openRegistry(p);
            }
            case "giftaccept" -> {
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r != null) p.sendMessage("§6[Artifacts] " + manager.acceptGift(p, r));
                openTransfer(p);
            }
            case "ransomfor" -> {
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openTransfer(p); return; }
                if (shift) {
                    ransomDraft.put(p.getUniqueId(), new String[]{r.id, "LAWFUL_CAPTOR", "", "false"});
                    openRansomDraft(p);
                } else { pageOf.put(p.getUniqueId(), 0); openProvenance(p, r); }
            }
            case "ransomrel" -> {
                String[] d = ransomDraft.get(p.getUniqueId());
                if (d != null) { d[1] = parts[1]; d[2] = ""; }
                openRansomDraft(p);
            }
            case "ransomcustom" -> armInput(p, "ransomprice", "Type the ransom price (a number — or 'anchor' for the default):");
            case "ransomopen" -> {
                String[] d = ransomDraft.remove(p.getUniqueId());
                ArtifactRec r = d == null ? null : manager.data().byId(d[0]);
                if (r != null) {
                    Double price = d[2].isBlank() ? null : Double.parseDouble(d[2]);
                    p.sendMessage("§6[Artifacts] " + manager.openRansom(p, r, d[1], price, Boolean.parseBoolean(d[3])));
                }
                openTransfer(p);
            }
            case "prov" -> { ArtifactRec r = manager.data().byId(parts[1]); if (r != null) { pageOf.put(p.getUniqueId(), 0); openProvenance(p, r); } }
            case "search" -> armInput(p, "search", "Type a name fragment (or 'clear'):");
            case "claim" -> { p.sendMessage("§6[Artifacts] " + manager.claimInheritance(p)); openMine(p); }
            case "comnew" -> { commissionDraft.put(p.getUniqueId(), new String[]{null, null, "MASTERWORK"}); armInput(p, "comname", "Name the piece:"); }
            case "founding" -> {
                // 1.0.8 (L3): the banner's draft is PRESET to REGALIA —
                // the class the discount is promised on — instead of
                // the generic MASTERWORK start the old nav:COMMISSION
                // click produced.
                commissionDraft.put(p.getUniqueId(), new String[]{null, null, "REGALIA"});
                armInput(p, "comname", "Founding regalia at the seeded discount — name the piece:");
            }
            case "comresume" -> {
                String[] d = commissionDraft.get(p.getUniqueId());
                if (d == null) { openCommission(p); return; }
                if (d[0] == null) armInput(p, "comname", "Name the piece:");
                else armInput(p, "commaterial", "Its material (e.g. NETHERITE_SWORD, GOLDEN_HELMET):");
            }
            case "comclass" -> {
                String[] d = commissionDraft.get(p.getUniqueId());
                if (d != null && ParityRules.isCommissionClass(parts[1])) d[2] = parts[1];
                openCommission(p);
            }
            case "com" -> {
                CommissionRec c = manager.data().commissionById(parts[1]);
                if (c == null) { openCommission(p); return; }
                if (shift) p.sendMessage("§6[Artifacts] " + manager.cancelCommission(p, c));
                else p.sendMessage("§6[Artifacts] " + manager.takeCommission(p.getUniqueId().toString(), p.getName(), 1, c));
                openCommission(p);
            }
            case "compost" -> {
                String[] d = commissionDraft.remove(p.getUniqueId());
                if (d != null) {
                    var f = factionOf(p);
                    boolean forFaction = f != null && "REGALIA".equals(d[2]);
                    p.sendMessage("§6[Artifacts] " + manager.postCommission(p, f, d[0], d[1], d[2], forFaction));
                }
                openCommission(p);
            }
            case "comscrap" -> { commissionDraft.remove(p.getUniqueId()); openCommission(p); }
            case "ransom" -> {
                RansomOfferRec o = manager.data().ransomById(parts[1]);
                if (o == null) { openTransfer(p); return; }
                p.sendMessage("§6[Artifacts] " + (shift ? manager.declineRansom(p, o) : manager.acceptRansom(p, o)));
                openTransfer(p);
            }
            case "held" -> {
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openTransfer(p); return; }
                if (shift) {
                    // The draft page (V2): relation + price are chosen,
                    // not hard-wired to LAWFUL_CAPTOR at the anchor.
                    ransomDraft.put(p.getUniqueId(), new String[]{r.id, "LAWFUL_CAPTOR", "", "true"});
                    openRansomDraft(p);
                } else if (manager.hasPendingGift(r.id)) {
                    // The artifact sits in the GIVER's custody — a pending
                    // gift here is one this player OFFERED. Acceptance is
                    // the recipient's act, on the recipient's page (V1);
                    // this click used to self-accept the giver's own gift.
                    p.sendMessage("§6[Artifacts] A gift of " + r.name + " is awaiting "
                            + manager.labelOf(manager.pendingGiftRecipient(r.id))
                            + "'s confirmation — it is theirs to accept, from their Transfer page or /artifact giftaccept.");
                    openTransfer(p);
                } else {
                    armInput(p, "gift:" + r.id, "Gift " + r.name + " to whom? Type a player name, or 'faction' for your faction:");
                }
            }
            case "ownransom" -> {
                // 1.0.8 (S6): own DISPLAYED/VAULTED custody opens the
                // same draft page the held shift-click opens, holder
                // direction — the manager re-derives the recorded
                // direction from the caller's actual role.
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openTransfer(p); return; }
                ransomDraft.put(p.getUniqueId(), new String[]{r.id, "LAWFUL_CAPTOR", "", "true"});
                openRansomDraft(p);
            }
            case "escrow" -> {
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openTransfer(p); return; }
                // FA-1 (1.0.7): the escrow custodian opens as the
                // holder — the same draft the held: shift-click
                // opens. The manager re-derives the recorded
                // direction from the caller's actual role, so the
                // flag here is a starting hint, never a credential.
                ransomDraft.put(p.getUniqueId(), new String[]{r.id, "LAWFUL_CAPTOR", "", "true"});
                openRansomDraft(p);
            }
            case "select" -> { displaySelection.put(p.getUniqueId(), parts[1]); openDisplay(p); }
            case "point" -> {
                DisplayPointRec point = manager.data().pointById(parts[1]);
                String sel = displaySelection.remove(p.getUniqueId());
                ArtifactRec r = sel == null ? null : manager.data().byId(sel);
                if (point != null && r != null) p.sendMessage("§6[Artifacts] " + manager.displayArtifact(p, r, point));
                else p.sendMessage("§6[Artifacts] Select a held artifact first.");
                openDisplay(p);
            }
            case "undisplay" -> {
                // 1.0.8 (S3): the click opens the confirm page — the
                // removal itself (and the A8.1 theft, when it is one)
                // happens only on that page's explicit button.
                DisplayPointRec point = manager.data().pointById(parts[1]);
                if (point == null) { openDisplay(p); return; }
                undisplayPoint.put(p.getUniqueId(), point.id);
                openUndisplayConfirm(p);
            }
            case "undisplaygo" -> {
                DisplayPointRec point = manager.data().pointById(undisplayPoint.remove(p.getUniqueId()));
                if (point != null) p.sendMessage("§6[Artifacts] " + manager.undisplayArtifact(p, point));
                openDisplay(p);
            }
            case "undisplayback" -> { undisplayPoint.remove(p.getUniqueId()); openDisplay(p); }
            case "addpoint" -> armInput(p, "pointlabel", "Look at the container block, then type the point's label:");
            case "rite" -> {
                // 1.0.8 (L1): the click opens the confirm page with
                // the price printed; nothing is armed or consumed here.
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openRite(p); return; }
                riteDraft.put(p.getUniqueId(), new String[]{r.id, ""});
                openRiteConfirm(p);
            }
            case "ritename" -> {
                String[] d = riteDraft.get(p.getUniqueId());
                if (d == null) { openRite(p); return; }
                armInput(p, "ritename:" + d[0], "Name the cathedral (as Faith's registry knows it):");
            }
            case "ritebegin" -> {
                String[] d = riteDraft.remove(p.getUniqueId());
                ArtifactRec r = d == null ? null : manager.data().byId(d[0]);
                if (r != null && d[1] != null && !d[1].isBlank())
                    p.sendMessage("§6[Artifacts] " + manager.startRite(p, r, d[1]));
                openRite(p);
            }
            case "ritescrap" -> { riteDraft.remove(p.getUniqueId()); openRite(p); }
            default -> {}
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        String mode = pendingInput.get(id);
        if (mode == null) return;
        // 1.0.8 (S4): an EXPIRED capture does not consume the
        // message — the line is just chat again, and the player is
        // told the prompt lapsed rather than silently fed to it.
        Long since = pendingSince.get(id);
        if (since != null && System.currentTimeMillis() - since > PROMPT_TTL_MS) {
            pendingInput.remove(id);
            pendingSince.remove(id);
            e.getPlayer().sendMessage("§7[Artifacts] That prompt had expired — your message went to chat as normal.");
            return;
        }
        pendingInput.remove(id);
        pendingSince.remove(id);
        e.setCancelled(true);
        Player p = e.getPlayer();
        String msg = e.getMessage().trim();
        // 1.0.8 (S4): 'cancel' abandons EVERY capture (Search's
        // 'clear' used to be the only documented escape) and
        // returns the player to the page the flow came from.
        if (msg.equalsIgnoreCase("cancel")) {
            Bukkit.getScheduler().runTask(manager.plugin(), () -> cancelInput(p, mode));
            return;
        }
        Bukkit.getScheduler().runTask(manager.plugin(), () -> handleInput(p, mode, msg));
    }

    private void handleInput(Player p, String mode, String msg) {
        if (mode.equals("search")) {
            if (msg.equalsIgnoreCase("clear")) registryFilter.remove(p.getUniqueId());
            else registryFilter.put(p.getUniqueId(), msg.toLowerCase(Locale.ROOT));
            pageOf.put(p.getUniqueId(), 0);
            openRegistry(p);
            return;
        }
        if (mode.equals("ransomprice")) {
            String[] d = ransomDraft.get(p.getUniqueId());
            if (d != null) {
                if (msg.equalsIgnoreCase("anchor")) d[2] = "";
                else {
                    try {
                        double v = Double.parseDouble(msg);
                        if (v > 0) d[2] = String.valueOf(v);
                        else p.sendMessage("§c[Artifacts] A price must be positive — the anchor stands.");
                    } catch (NumberFormatException ex) {
                        p.sendMessage("§c[Artifacts] Not a number — the anchor price stands.");
                    }
                }
            }
            openRansomDraft(p);
            return;
        }
        if (mode.equals("comname")) {
            String[] d = commissionDraft.computeIfAbsent(p.getUniqueId(), k -> new String[]{null, null, "MASTERWORK"});
            d[0] = msg;
            pendingInput.put(p.getUniqueId(), "commaterial");
            pendingSince.put(p.getUniqueId(), System.currentTimeMillis());
            p.sendMessage("§6[Artifacts] Now its material (e.g. NETHERITE_SWORD, GOLDEN_HELMET). The class is chosen with the buttons on the Commission page — or prefix the material with REGALIA: or PRIZE: here. (Type 'cancel' to abandon.)");
            return;
        }
        if (mode.equals("commaterial")) {
            String[] d = commissionDraft.computeIfAbsent(p.getUniqueId(), k -> new String[]{null, null, "MASTERWORK"});
            String mat = msg.toUpperCase(Locale.ROOT);
            if (mat.startsWith("REGALIA:")) { d[2] = "REGALIA"; mat = mat.substring("REGALIA:".length()).trim(); }
            if (mat.startsWith("PRIZE:")) { d[2] = "PRIZE"; mat = mat.substring("PRIZE:".length()).trim(); }
            d[1] = mat.isBlank() ? "IRON_SWORD" : mat;
            openCommission(p);
            return;
        }
        if (mode.startsWith("gift:")) {
            ArtifactRec r = manager.data().byId(mode.substring("gift:".length()));
            if (r == null) return;
            if (msg.equalsIgnoreCase("faction")) {
                var f = factionOf(p);
                if (f == null) { p.sendMessage("§c[Artifacts] You are not in a faction."); return; }
                p.sendMessage("§6[Artifacts] " + manager.giftArtifact(p, r, f.id().toString(), f.name(), false));
                return;
            }
            Player target = Bukkit.getPlayerExact(msg);
            if (target == null) { p.sendMessage("§c[Artifacts] No online player named " + msg + "."); return; }
            p.sendMessage("§6[Artifacts] " + manager.giftArtifact(p, r, target.getUniqueId().toString(), target.getName(), true));
            return;
        }
        if (mode.startsWith("ritename:")) {
            // 1.0.8 (L1): the cathedral name lands in the DRAFT —
            // the confirm page reopens with the price and the venue
            // side by side, and only its Begin button calls
            // startRite. The name alone no longer consumes anything.
            String[] d = riteDraft.get(p.getUniqueId());
            if (d == null || !d[0].equals(mode.substring("ritename:".length()))) { openRite(p); return; }
            d[1] = msg;
            openRiteConfirm(p);
            return;
        }
        if (mode.equals("pointlabel")) {
            Block b = p.getTargetBlockExact(6);
            if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) {
                p.sendMessage("§c[Artifacts] You must be looking at a container block (chest/barrel) within 6 blocks.");
                return;
            }
            var f = factionOf(p);
            String ownerKey = f != null ? f.id().toString() : p.getUniqueId().toString();
            String ownerLabel = f != null ? f.name() : p.getName();
            DisplayPointRec point = manager.addPoint(msg, ownerKey, ownerLabel, "", b);
            p.sendMessage("§6[Artifacts] Display point '" + point.label + "' registered. Display and vault custody read from its container.");
            openDisplay(p);
        }
    }
}
