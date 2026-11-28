package com.argutus.artifacts.gui;

import com.argutus.artifacts.ArtifactsManager;
import com.argutus.artifacts.hook.FactionsHook;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    /** Chat capture: player -> mode ("comname", "commaterial", "gift:<id>", "rite:<id>", "search"). */
    private final Map<UUID, String> pendingInput = new HashMap<>();
    /** Commission draft: player -> [name, material, classWanted]. */
    private final Map<UUID, String[]> commissionDraft = new HashMap<>();
    /** Display flow: the artifact selected in the Display page, awaiting a point click. */
    private final Map<UUID, String> displaySelection = new HashMap<>();
    /** Registry search filter (chat-set). */
    private final Map<UUID, String> registryFilter = new HashMap<>();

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

    private static Material materialOf(ArtifactRec r) {
        Material m = Material.matchMaterial(r.material);
        return m == null ? Material.IRON_SWORD : m;
    }

    private ItemStack artifactItem(ArtifactRec r, String... extraLore) {
        List<String> lore = new ArrayList<>();
        lore.add("§7" + r.clazz + " · fame " + manager.fameBand(r) + " (" + (long) manager.fameScore(r) + ")");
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
                "§7(A9.3): heavy consumed cost, days of preparation.",
                "§7It can still be stolen, captured, ransomed and lost."), "nav:RITE");
        if (f != null && manager.data().foundingOffers.contains(f.id().toString())) {
            act(p, inv, 32, item(Material.GOLDEN_HELMET, "§6Founding regalia — catch-up offer",
                    "§7Your faction has not yet minted its founding regalia.",
                    "§7Post a REGALIA commission at the seeded discount (A1.4).",
                    "§7Un-nagged, no penalties — it waits."), "nav:COMMISSION");
        }
        List<ArtifactRec> mine = manager.data().custodyOf(p.getUniqueId().toString());
        inv.setItem(31, item(Material.PAPER, "§7The state of the world",
                "§7" + manager.data().artifacts.size() + " artifact(s) on the books · you hold " + mine.size(),
                "§7Published prestige is a fact other systems read —",
                "§7artifacts grant no buffs and no scores (A0.4)."));
        p.openInventory(inv);
    }

    public void openRegistry(Player p) {
        Inventory inv = inv("Registry", 54);
        begin(p, "REGISTRY", inv);
        String filter = registryFilter.getOrDefault(p.getUniqueId(), "");
        int slot = 0;
        for (ArtifactRec r : manager.data().artifacts) {
            if (slot >= 45) break;
            if (!filter.isBlank() && !r.name.toLowerCase(Locale.ROOT).contains(filter)) continue;
            act(p, inv, slot++, artifactItem(r, "§8Click: its provenance"), "prov:" + r.id);
        }
        act(p, inv, 49, item(Material.COMPASS, "§eSearch the registry",
                "§7Click, then type a name fragment in chat.",
                filter.isBlank() ? "§7(no filter)" : "§7Filter: " + filter + " — type 'clear' to reset"), "search");
        p.openInventory(inv);
    }

    public void openProvenance(Player p, ArtifactRec r) {
        if (r == null) { openRegistry(p); return; }
        Inventory inv = inv("Provenance", 54);
        begin(p, "PROV", inv);
        inv.setItem(0, artifactItem(r,
                "§7Minted by " + r.mintedBy + " for " + r.mintedFor + " · day " + r.mintDay,
                "§7Bound: " + r.boundKind + (r.boundId.isBlank() ? "" : " " + manager.labelOf(r.boundId)),
                "§7Holders so far: " + r.holders.size() + " · ledger entries: " + r.provenance.size()));
        int slot = 9;
        for (int i = r.provenance.size() - 1; i >= 0 && slot < 54; i--) {
            var e = r.provenance.get(i);
            inv.setItem(slot++, item(Material.PAPER, "§e" + e.kind,
                    "§7Day " + e.day + (e.actor.isBlank() ? "" : " · " + e.actor),
                    "§7" + (e.detail.isBlank() ? "—" : e.detail)));
        }
        p.openInventory(inv);
    }

    public void openMine(Player p) {
        Inventory inv = inv("Mine", 54);
        begin(p, "MINE", inv);
        int slot = 0;
        for (ArtifactRec r : manager.data().custodyOf(p.getUniqueId().toString())) {
            if (slot >= 36) break;
            act(p, inv, slot++, artifactItem(r, "§8Click: its provenance"), "prov:" + r.id);
        }
        var f = factionOf(p);
        if (f != null) {
            for (ArtifactRec r : manager.data().custodyOf(f.id().toString())) {
                if (slot >= 36) break;
                act(p, inv, slot++, artifactItem(r, "§7(faction custody)", "§8Click: its provenance"), "prov:" + r.id);
            }
        }
        boolean pending = manager.data().inheritancePending.containsValue(p.getUniqueId().toString());
        if (pending) act(p, inv, 40, item(Material.WRITABLE_BOOK, "§6Claim your inheritance",
                "§7An artifact of your line awaits your claim (A7.2)."), "claim");
        if (slot == 0 && !pending)
            inv.setItem(22, item(Material.PAPER, "§7You hold no artifacts.",
                    "§7Commission one, win one, inherit one — or find a lost one."));
        p.openInventory(inv);
    }

    public void openCommission(Player p) {
        Inventory inv = inv("Commission", 54);
        begin(p, "COMMISSION", inv);
        int slot = 0;
        for (CommissionRec c : manager.data().commissions) {
            if (slot >= 36) break;
            boolean mine = c.posterKey.equals(p.getUniqueId().toString());
            List<String> lore = new ArrayList<>(List.of(
                    "§7" + c.classWanted + " · " + c.material + " · escrow " + (long) c.cost,
                    "§7Status: " + c.status + (c.status.equals("IN_PROGRESS") ? " · " + c.daysLeft + " day(s) left" : ""),
                    "§7Poster: " + c.posterName + (c.smithName.isBlank() ? "" : " · smith: " + c.smithName)));
            if ("OPEN".equals(c.status)) lore.add("§aClick: take it to the anvil yourself (player smith)");
            if (mine && ("OPEN".equals(c.status) || "IN_PROGRESS".equals(c.status))) lore.add("§cShift-click: cancel + refund");
            act(p, inv, slot++, item(Material.ANVIL, "§e" + c.nameWanted + " §8(" + c.id + ")", lore.toArray(new String[0])),
                    "com:" + c.id);
        }
        String[] draft = commissionDraft.get(p.getUniqueId());
        if (draft == null) {
            act(p, inv, 40, item(Material.PAPER, "§eNew commission",
                    "§7Click, then type the artifact's NAME in chat.",
                    "§7You will be asked for its material next."), "comnew");
        } else if (draft[1] == null) {
            inv.setItem(40, item(Material.PAPER, "§7Draft: “" + draft[0] + "”",
                    "§7Type its MATERIAL in chat (e.g. NETHERITE_SWORD)."));
        } else {
            act(p, inv, 40, item(Material.ANVIL, "§aPost: " + draft[0],
                    "§7" + draft[2] + " · " + draft[1],
                    "§7Escrow is taken on posting; refunded whole on cancel.",
                    "§7Click to post it."), "compost");
            act(p, inv, 41, item(Material.BARRIER, "§cScrap the draft"), "comscrap");
        }
        p.openInventory(inv);
    }

    public void openTransfer(Player p) {
        Inventory inv = inv("Transfer", 54);
        begin(p, "TRANSFER", inv);
        int slot = 0;
        for (RansomOfferRec o : manager.data().openRansomsFor(p.getUniqueId().toString())) {
            if (slot >= 27) break;
            ArtifactRec r = manager.data().byId(o.artifactId);
            if (r == null) continue;
            boolean iPay = o.payerKey.equals(p.getUniqueId().toString());
            act(p, inv, slot++, item(Material.EMERALD, "§eRansom: " + r.name,
                    "§7" + (long) o.price + " · " + o.relation.replace('_', ' ').toLowerCase(Locale.ROOT),
                    "§7" + (iPay ? "You pay " + o.payeeName : o.payerName + " pays you"),
                    "§aClick: accept (money + item move together)",
                    "§cShift-click: decline — free and final"), "ransom:" + o.id);
        }
        for (ArtifactRec r : manager.data().custodyOf(p.getUniqueId().toString())) {
            if (slot >= 45) break;
            if (!"HELD".equals(r.state)) continue;
            List<String> lore = new ArrayList<>();
            if (manager.hasPendingGift(r.id)) lore.add("§eA gift of this is awaiting confirmation");
            lore.add("§aClick: gift it (type the recipient's name in chat)");
            lore.add("§eShift-click: open a ransom offer for it");
            act(p, inv, slot++, artifactItem(r, lore.toArray(new String[0])), "held:" + r.id);
        }
        p.openInventory(inv);
    }

    public void openDisplay(Player p) {
        Inventory inv = inv("Display", 54);
        begin(p, "DISPLAY", inv);
        String selected = displaySelection.get(p.getUniqueId());
        int slot = 0;
        String myKey = p.getUniqueId().toString();
        var f = factionOf(p);
        for (DisplayPointRec point : manager.data().displayPoints) {
            if (slot >= 27) break;
            boolean mine = point.ownerKey.equals(myKey) || (f != null && point.ownerKey.equals(f.id().toString()));
            if (!mine) continue;
            if (point.artifactId.isBlank()) {
                act(p, inv, slot++, item(Material.ITEM_FRAME, "§e" + point.label,
                        "§7Empty point" + (point.buildingLabel.isBlank() ? "" : " · " + point.buildingLabel),
                        selected == null ? "§7Select a held artifact below first" : "§aClick: display the selected artifact here"),
                        "point:" + point.id);
            } else {
                ArtifactRec r = manager.data().byId(point.artifactId);
                act(p, inv, slot++, item(Material.GLOW_ITEM_FRAME, "§e" + point.label,
                        "§7Holds: " + (r == null ? "?" : r.name),
                        "§cClick: un-display — if it is not yours, that is THEFT (A8.1)"),
                        "undisplay:" + point.id);
            }
        }
        for (ArtifactRec r : manager.data().custodyOf(myKey)) {
            if (slot >= 45) break;
            if (!"HELD".equals(r.state)) continue;
            boolean sel = r.id.equals(selected);
            act(p, inv, slot++, artifactItem(r, sel ? "§aSelected — click an empty point above" : "§8Click: select for display"), "select:" + r.id);
        }
        act(p, inv, 49, item(Material.TARGET, "§eRegister a display point",
                "§7Click, and the block you are looking at (a container:",
                "§7chest or barrel) becomes a point with a typed label."), "addpoint");
        p.openInventory(inv);
    }

    public void openRite(Player p) {
        Inventory inv = inv("Rite of Preservation", 54);
        begin(p, "RITE", inv);
        int slot = 0;
        for (ArtifactRec r : manager.data().custodyOf(p.getUniqueId().toString())) {
            if (slot >= 45) break;
            if (!"HELD".equals(r.state)) continue;
            if (r.sanctified) {
                inv.setItem(slot++, artifactItem(r, "§bAlready preserved — the rite is one-way and done"));
                continue;
            }
            if (!r.rightfulCustody) {
                inv.setItem(slot++, artifactItem(r, "§cA thief cannot sanctify stolen goods"));
                continue;
            }
            act(p, inv, slot++, artifactItem(r, "§aClick: begin the rite — type the cathedral's name in chat"),
                    "rite:" + r.id);
        }
        if (slot == 0) inv.setItem(22, item(Material.PAPER, "§7You hold nothing the rite can take.",
                "§7The lawful holder presents the artifact at a cathedral of its faith."));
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
            case "prov" -> { ArtifactRec r = manager.data().byId(parts[1]); if (r != null) openProvenance(p, r); }
            case "search" -> { pendingInput.put(p.getUniqueId(), "search"); p.closeInventory(); p.sendMessage("§6[Artifacts] Type a name fragment (or 'clear'):"); }
            case "claim" -> { p.sendMessage("§6[Artifacts] " + manager.claimInheritance(p)); openMine(p); }
            case "comnew" -> { commissionDraft.put(p.getUniqueId(), new String[]{null, null, "MASTERWORK"}); pendingInput.put(p.getUniqueId(), "comname"); p.closeInventory(); p.sendMessage("§6[Artifacts] Name the piece:"); }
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
                    p.sendMessage("§6[Artifacts] " + manager.openRansom(p, r, null, null, true));
                    openTransfer(p);
                } else if (manager.hasPendingGift(r.id)) {
                    p.sendMessage("§6[Artifacts] " + manager.acceptGift(p, r));
                    openTransfer(p);
                } else {
                    pendingInput.put(p.getUniqueId(), "gift:" + r.id);
                    p.closeInventory();
                    p.sendMessage("§6[Artifacts] Gift " + r.name + " to whom? Type a player name, or 'faction' for your faction:");
                }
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
                DisplayPointRec point = manager.data().pointById(parts[1]);
                if (point != null) p.sendMessage("§6[Artifacts] " + manager.undisplayArtifact(p, point));
                openDisplay(p);
            }
            case "addpoint" -> { pendingInput.put(p.getUniqueId(), "pointlabel"); p.closeInventory(); p.sendMessage("§6[Artifacts] Look at the container block, then type the point's label:"); }
            case "rite" -> {
                ArtifactRec r = manager.data().byId(parts[1]);
                if (r == null) { openRite(p); return; }
                pendingInput.put(p.getUniqueId(), "rite:" + r.id);
                p.closeInventory();
                p.sendMessage("§6[Artifacts] Name the cathedral (as Faith's registry knows it):");
            }
            default -> {}
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        String mode = pendingInput.remove(e.getPlayer().getUniqueId());
        if (mode == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        String msg = e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> handleInput(p, mode, msg));
    }

    private void handleInput(Player p, String mode, String msg) {
        if (mode.equals("search")) {
            if (msg.equalsIgnoreCase("clear")) registryFilter.remove(p.getUniqueId());
            else registryFilter.put(p.getUniqueId(), msg.toLowerCase(Locale.ROOT));
            openRegistry(p);
            return;
        }
        if (mode.equals("comname")) {
            String[] d = commissionDraft.computeIfAbsent(p.getUniqueId(), k -> new String[]{null, null, "MASTERWORK"});
            d[0] = msg;
            pendingInput.put(p.getUniqueId(), "commaterial");
            p.sendMessage("§6[Artifacts] Now its material (e.g. NETHERITE_SWORD, GOLDEN_HELMET) — prefix with REGALIA: or PRIZE: to change the class:");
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
        if (mode.startsWith("rite:")) {
            ArtifactRec r = manager.data().byId(mode.substring("rite:".length()));
            if (r == null) return;
            p.sendMessage("§6[Artifacts] " + manager.startRite(p, r, msg));
            openRite(p);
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
