package com.argutus.letters.gui;

import com.argutus.letters.LettersManager;
import com.argutus.letters.hook.FactionsHook;
import com.argutus.letters.logic.LetterMath;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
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
 * awaiting a leader's dispatch, §L11: the dispatch click is the
 * human's alone), the IN-TRANSIT board (own letters: state +
 * estimate band), the ARCHIVE (the faction's Tier 1+ record,
 * transcripts readable), the COMPOSER (tier picker -> terms pickers
 * for Tier 2 -> free page -> dispatch choices: carrier, seal,
 * escort), the SEAL registry view, and MAILBOX designation.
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
    /** Chat capture: player -> mode ("body", "sealmark", "terms", "recipient"). */
    private final Map<UUID, String> pendingInput = new HashMap<>();
    private final Map<UUID, Compose> composeOf = new HashMap<>();

    /** One in-progress composition (§L4: pickers for terms, a free page for the sender's words). */
    static final class Compose {
        int tier = 0;
        String instrument = "NONE";
        boolean finalUltimatum = false;
        String recipientKey = "", recipientName = "";
        UUID recipientFaction;
        String channel = "NPC_COURIER";
        boolean sealed = true;
        double escort = 0.0;
        String terms = "", body = "";
        String draftId = "";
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

    private static String when(long ms) {
        return ms <= 0 ? "—" : new SimpleDateFormat("MMM d HH:mm").format(new Date(ms));
    }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private boolean mine(LetterRec r, Player p) {
        return p.getUniqueId().toString().equals(r.senderKey)
                || (r.senderFaction != null && manager.factions().available()
                    && manager.factions().rankOf(r.senderFaction, p.getUniqueId()) >= 1);
    }

    private boolean addressedToMe(LetterRec r, Player p) {
        if (p.getUniqueId().toString().equals(r.recipientKey)) return true;
        return r.recipientFaction != null && manager.factions().available()
                && manager.factions().rankOf(r.recipientFaction, p.getUniqueId()) >= 2;
    }

    // ------------------------------------------------------------ panels

    public void openHub(Player p) {
        begin(p, "hub", 27, "Post & Instruments");
        FactionsHook.FactionInfo f = factionOf(p);
        put(p, 10, item(Material.WRITABLE_BOOK, "§eCompose a letter", "§7Tier picker, terms pickers, a free page (§L4)"), "compose");
        put(p, 11, item(Material.BOOK, "§eInbox", "§7Delivered letters — seal state shown, read in place"), "inbox");
        put(p, 12, item(Material.PAPER, "§eOutbox", "§7Drafts awaiting dispatch (the dispatch click is yours, §L11)"), "outbox");
        put(p, 13, item(Material.COMPASS, "§eIn transit", "§7Your letters on the road: state + estimate band"), "transit");
        put(p, 14, item(Material.CHEST, "§eArchive", "§7The faction's Tier 1+ record (§L3)"), "archive");
        put(p, 15, item(Material.WAXED_EXPOSED_COPPER, "§eSeal registry", "§7Your mark: " + manager.sealMarkFor(
                f != null ? "faction:" + f.id() : p.getUniqueId().toString(), f != null ? f.name() : p.getName())), "seal");
        put(p, 16, item(Material.ENDER_CHEST, "§eMailbox", "§7Designate the chest your mail lands in (§L6.4)"), "mailbox");
        if (f != null) put(p, 22, item(Material.SHIELD, "§7Faction: " + f.name(),
                "§7Tier 1+ sends in the faction's name with its seal (§L3)"), null);
    }

    public void openInbox(Player p) {
        begin(p, "inbox", 54, "Inbox");
        int slot = 0;
        for (LetterRec r : manager.data().letters) {
            if (!"DELIVERED".equals(r.state) || !addressedToMe(r, p)) continue;
            if (slot >= 45) break;
            String seal = switch (r.sealState) {
                case "INTACT" -> "§aseal intact"; case "BROKEN" -> "§cthe seal is broken";
                case "FORGED" -> "§cthe seal is forged"; default -> "§7unsealed";
            };
            List<String> lore = new ArrayList<>(List.of(
                    "§7From: " + r.senderName, "§7Tier " + r.tier + (r.tier == 2 ? " — " + r.instrument : ""),
                    "§7Delivered: " + when(r.deliveredMillis), seal,
                    r.answered ? "§7answered" : (r.tier == 2 ? "§eawaiting countersign — click to read, /letter countersign " + r.id : "§7click to read / claim the book")));
            put(p, slot++, item(r.tier == 2 ? Material.WRITTEN_BOOK : Material.BOOK, "§e" + r.id + " — " + r.recipientName, lore.toArray(new String[0])), "read:" + r.id);
        }
        if (slot == 0) put(p, 22, item(Material.PAPER, "§7Nothing delivered to you yet"), null);
        back(p, 49);
    }

    public void openOutbox(Player p) {
        begin(p, "outbox", 54, "Outbox");
        int slot = 0;
        for (LetterRec r : manager.data().letters) {
            if (!"DRAFT".equals(r.state) || !mine(r, p)) continue;
            if (slot >= 45) break;
            put(p, slot++, item(Material.PAPER, "§e" + r.id + " → " + r.recipientName,
                    "§7Tier " + r.tier + (r.tier == 2 ? " — " + r.instrument : ""),
                    "§7Click to dispatch by faction courier"), "dispatch:" + r.id);
        }
        if (slot == 0) put(p, 22, item(Material.PAPER, "§7No drafts. Compose one from the hub."), null);
        back(p, 49);
    }

    public void openTransit(Player p) {
        begin(p, "transit", 54, "In Transit");
        int slot = 0;
        for (LetterRec r : manager.data().letters) {
            boolean transit = "IN_TRANSIT".equals(r.state) || "INTERCEPTED_READ".equals(r.state);
            if (!transit || !mine(r, p)) continue;
            if (slot >= 45) break;
            // §L8.2 fog: INTERCEPTED_READ is invisible in the record the SENDER can see.
            put(p, slot++, item(Material.COMPASS, "§e" + r.id + " → " + r.recipientName,
                    "§7State: IN TRANSIT via " + r.channel,
                    "§7Expected: " + when(r.expectedMillis) + " (a band, not a promise, §L4)",
                    "§7Seal: " + r.sealState.toLowerCase(Locale.ROOT)), null);
        }
        if (slot == 0) put(p, 22, item(Material.PAPER, "§7Nothing of yours is on the road."), null);
        back(p, 49);
    }

    public void openArchive(Player p) {
        begin(p, "archive", 54, "Archive");
        int slot = 0;
        for (LetterRec r : manager.data().letters) {
            if (r.tier < 1 || !(mine(r, p) || addressedToMe(r, p))) continue;
            if (slot >= 45) break;
            put(p, slot++, item(Material.BOOK, "§7" + r.id + " — " + r.instrument,
                    "§7" + r.senderName + " → " + r.recipientName,
                    "§7State: " + r.state + " · seal " + r.sealState.toLowerCase(Locale.ROOT),
                    "§7Click to read the transcript (§L2)"), "read:" + r.id);
        }
        if (slot == 0) put(p, 22, item(Material.PAPER, "§7The archive is empty."), null);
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
        put(p, 10, item(Material.PAPER, "§eTier: " + c.tier, "§70 free · 1 official · 2 instrument of state (§L3)"), "tier");
        if (c.tier == 2) {
            put(p, 11, item(Material.IRON_SWORD, "§eInstrument: " + c.instrument,
                    "§7DECLARATION · ULTIMATUM · TREATY · PEACE_OFFER · RANSOM · ALLIANCE_RATIFICATION"), "instrument");
            if ("ULTIMATUM".equals(c.instrument))
                put(p, 12, item(Material.TNT, "§eFINAL ultimatum: " + (c.finalUltimatum ? "YES — also a declaration (§L10.2)" : "no")), "final");
            put(p, 13, item(Material.NAME_TAG, "§eTerms", "§7" + (c.terms.isEmpty() ? "(click, type in chat)" : c.terms)), "terms");
        }
        put(p, 14, item(Material.PLAYER_HEAD, "§eRecipient: " + (c.recipientName.isEmpty() ? "(click to pick)" : c.recipientName)), "recipient");
        put(p, 15, item(Material.WRITABLE_BOOK, "§eYour words", "§7" + (c.body.isEmpty() ? "(click, type in chat — appended verbatim, §L2)" : "written")), "body");
        put(p, 20, item(Material.SADDLE, "§eCarrier: " + c.channel,
                "§7NPC_COURIER · PLAYER_CARRIER · CONTRACT_COURIER · DIPLOMATIC_POUCH",
                "§cThe pouch is guaranteed — and earns ZERO bonuses (R61)"), "channel");
        put(p, 21, item(Material.WAXED_EXPOSED_COPPER, "§eSeal: " + (c.sealed ? "ON" : "off"),
                "§7Tier 2 requires the seal intact at delivery for its package (§L9.3)"), "sealtoggle");
        put(p, 22, item(Material.IRON_CHESTPLATE, "§eEscort strength: " + String.format(Locale.US, "%.1f", c.escort),
                "§7Escorts feed the intercept roll (§L8.4)"), "escort");
        put(p, 24, item(Material.LIME_DYE, "§aDISPATCH", "§7One act (§L4). The estimate band follows."), "send");
        back(p, 31);
    }

    public void openRecipientPicker(Player p) {
        begin(p, "recipient", 54, "Pick a recipient");
        int slot = 0;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (slot >= 36) break;
            put(p, slot++, item(Material.PLAYER_HEAD, "§e" + other.getName(), "§7A player (their mailbox / their hands)"),
                    "toplayer:" + other.getUniqueId() + ":" + other.getName());
        }
        if (manager.factions().available()) {
            for (FactionsHook.FactionInfo f : manager.factions().factions()) {
                if (slot >= 45) break;
                put(p, slot++, item(Material.SHIELD, "§eFaction: " + f.name(), "§7Its post desk (§L6.4)"),
                        "tofaction:" + f.id() + ":" + f.name());
            }
        }
        back(p, 49);
    }

    private void doDispatch(Player p) {
        Compose c = compose(p);
        if (c.recipientName.isEmpty()) { p.sendMessage("§c[Letters] Pick a recipient first."); return; }
        LetterRec rec;
        if (!c.draftId.isEmpty() && manager.data().byId(c.draftId) != null
                && "DRAFT".equals(manager.data().byId(c.draftId).state)) {
            rec = manager.data().byId(c.draftId);
        } else {
            rec = manager.createDraft(p, c.tier, c.instrument, c.finalUltimatum,
                    c.recipientFaction != null ? "faction:" + c.recipientFaction : c.recipientKey,
                    c.recipientName, c.recipientFaction, c.terms, c.body);
        }
        LetterMath.Channel channel;
        try { channel = LetterMath.Channel.valueOf(c.channel); }
        catch (IllegalArgumentException e) { channel = LetterMath.Channel.NPC_COURIER; }
        String carrier = channel == LetterMath.Channel.PLAYER_CARRIER ? p.getUniqueId().toString() : "";
        String err = manager.dispatch(p, rec, channel, carrier, c.sealed || c.tier >= 1, c.escort);
        if (!err.isEmpty()) { p.sendMessage("§c[Letters] " + err); return; }
        if (channel == LetterMath.Channel.PLAYER_CARRIER) p.getInventory().addItem(manager.makeBook(rec));
        p.sendMessage("§e[Letters] Dispatched " + rec.id + " via " + rec.channel
                + ". Expected " + when(rec.expectedMillis) + " — a band, not a promise (§L4).");
        composeOf.remove(p.getUniqueId());
        openTransit(p);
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
        act(p, action);
    }

    private void act(Player p, String action) {
        Compose c = compose(p);
        if (action.equals("hub")) { openHub(p); return; }
        if (action.equals("inbox")) { openInbox(p); return; }
        if (action.equals("outbox")) { openOutbox(p); return; }
        if (action.equals("transit")) { openTransit(p); return; }
        if (action.equals("archive")) { openArchive(p); return; }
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
        if (action.equals("escort")) { c.escort = c.escort >= 1.0 ? 0.0 : Math.round((c.escort + 0.25) * 100.0) / 100.0; openCompose(p); return; }
        if (action.equals("recipient")) { openRecipientPicker(p); return; }
        if (action.equals("send")) { doDispatch(p); return; }
        if (action.equals("terms") || action.equals("body")) {
            pendingInput.put(p.getUniqueId(), action);
            p.closeInventory();
            p.sendMessage("§e[Letters] Type the " + action + " in chat (or 'cancel').");
            return;
        }
        if (action.equals("sealset")) {
            pendingInput.put(p.getUniqueId(), "sealmark");
            p.closeInventory();
            p.sendMessage("§e[Letters] Type your seal's mark in chat (or 'cancel').");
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
        if (action.startsWith("dispatch:")) {
            LetterRec rec = manager.data().byId(action.substring("dispatch:".length()));
            if (rec == null) return;
            String err = manager.dispatch(p, rec, LetterMath.Channel.NPC_COURIER, "", rec.tier >= 1, 0);
            p.sendMessage(err.isEmpty()
                    ? "§e[Letters] Dispatched " + rec.id + ". Expected " + when(rec.expectedMillis) + "."
                    : "§c[Letters] " + err);
            openOutbox(p); return;
        }
        if (action.startsWith("read:")) {
            LetterRec rec = manager.data().byId(action.substring("read:".length()));
            if (rec == null) return;
            if ("DELIVERED".equals(rec.state)) manager.claimBook(p, rec);
            p.sendMessage("§e[Letters] " + rec.id + " — " + rec.senderName + " → " + rec.recipientName
                    + " · seal " + rec.sealState.toLowerCase(Locale.ROOT) + " · state " + rec.state);
            if (!rec.terms.isEmpty() && rec.tier == 2) p.sendMessage("§7" + rec.terms.replace("\n", " "));
            if (!rec.bodyText.isEmpty()) p.sendMessage("§f" + rec.bodyText);
            return;
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        String mode = pendingInput.remove(e.getPlayer().getUniqueId());
        if (mode == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        String text = e.getMessage();
        if (text.equalsIgnoreCase("cancel")) { p.sendMessage("§7[Letters] Cancelled."); return; }
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            Compose c = compose(p);
            switch (mode) {
                case "terms" -> { c.terms = text; openCompose(p); }
                case "body" -> { c.body = text; openCompose(p); }
                case "sealmark" -> {
                    FactionsHook.FactionInfo f = factionOf(p);
                    String ownerKey = f != null ? "faction:" + f.id() : p.getUniqueId().toString();
                    manager.registerSeal(ownerKey, text, "");
                    p.sendMessage("§e[Letters] Seal registered: " + text);
                    openSeal(p);
                }
                default -> {}
            }
        });
    }

    /** §L5.2/§L6.4: right-clicking a chest while holding your charged letter book is the deposit gesture. */
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!(e.getClickedBlock().getState() instanceof org.bukkit.block.Container)) return;
        Player p = e.getPlayer();
        String id = manager.letterIdOf(p.getInventory().getItemInMainHand());
        if (id.isEmpty()) return;
        LetterRec rec = manager.data().byId(id);
        if (rec == null || !"PLAYER_CARRIER".equals(rec.channel)) return;
        String err = manager.deliverHeldBook(p);
        p.sendMessage(err.isEmpty() ? "§e[Letters] Delivered " + id + " — the record has flipped (§L6.4)."
                : "§c[Letters] " + err);
    }
}
