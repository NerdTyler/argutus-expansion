package com.argutus.schemes.gui;

import com.argutus.schemes.SchemesManager;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.logic.SchemeMath;
import com.argutus.schemes.model.NotableRec;
import com.argutus.schemes.model.SchemeRec;
import com.argutus.schemes.model.SuspicionRec;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /schemes GUI hub (SPEC §S13 + the INTERFACE LAW: the GUI is the
 * primary surface; the /schemes text command carries full parity —
 * every panel here has a subcommand twin, every button a typed
 * equivalent).
 *
 * This is the §S13 SCHEMES page as a standalone plugin surface (the
 * spec's home inside /f is the coordinator's Factions-tree wiring;
 * the page content, gating and flows are §S13's exactly):
 *   - visibility: leader + scheme-authority ranks ONLY (§S2.4) —
 *     for other ranks the page does not exist (not greyed: absent);
 *     the one exception is the R56 bribe panel, which belongs to
 *     the bribed player personally, whatever their rank.
 *   - my faction's schemes with stage bars and exposure BANDS
 *     (never numbers, §S13), start-a-scheme flow (type -> target ->
 *     object -> asset -> [execution mode] -> confirm with upkeep
 *     quote), abort, assassination execution confirmation at READY
 *     (R59 CONFIRM-AT-READY), the incoming-suspicion page and HUNT
 *     start/status (both postures, R60).
 *   - NO BlueMap layer exists or ever will (§S13).
 *
 * All state changes go through SchemesManager — this class renders
 * and dispatches, it never mutates records itself.
 */
public final class SchemesHub implements Listener {
    private static final String T = "§8Argutus Schemes";
    private final SchemesManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    private final Map<UUID, String> pendingInput = new HashMap<>();
    private final Map<UUID, StartFlow> flows = new HashMap<>();

    /** The start-a-scheme wizard state (§S13 flow). */
    static final class StartFlow {
        String type, targetId, targetName, objectKey = "", objectName = "", assetKind = "CITIZEN_AGENT";
        String executionMode = "CONFIRM_AT_READY", bribeAsk = "DEFECT";
        double bribePrice = 0;
    }

    public SchemesHub(SchemesManager manager) { this.manager = manager; }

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

    private static String bar(double progress, double threshold) {
        if (Double.isInfinite(threshold)) return "§7standing";
        int filled = (int) Math.max(0, Math.min(10, progress / threshold * 10));
        return "§a" + "■".repeat(filled) + "§7" + "■".repeat(10 - filled);
    }

    private String bandOf(SchemeRec r) {
        SchemeMath.Type t = SchemeMath.Type.valueOf(r.type);
        return SchemeMath.exposureBand(r.exposure, manager.settings().discoveryThresholdFor(t));
    }

    private boolean authority(Player p) {
        var f = factionOf(p);
        return f != null && manager.hasSchemeAuthority(f, p.getUniqueId());
    }

    // ------------------------------------------------------------ entry

    public void openHub(Player p) {
        if (!authority(p)) {
            if (!manager.bribeOffersFor(p.getUniqueId()).isEmpty()) { openBribe(p); return; }
            p.sendMessage("§c[Schemes] Your rank does not see this page — schemes are visible to your faction's leader and scheme-authority officers only (§S2.4).");
            return;
        }
        Inventory inv = inv("Schemes", 27);
        begin(p, "HUB", inv);
        var f = factionOf(p);
        List<SchemeRec> mine = manager.data().activeOf(f.id());
        act(p, inv, 10, item(Material.SPYGLASS, "§eMy faction's schemes (" + mine.size() + ")",
                "§7Stage bars and exposure bands — secrets stay secret (§S13)"), "nav:SCHEMES");
        act(p, inv, 12, item(Material.WRITABLE_BOOK, "§eStart a scheme",
                "§7Fabricate Claim · Sway/Turn · Undermine · Assassination"), "nav:START_TYPE");
        act(p, inv, 14, item(Material.COMPASS, "§eHUNT — counter-scheme",
                "§7Suspicion-backed or blind standing (R60)"), "nav:HUNT");
        act(p, inv, 16, item(Material.PAPER, "§eIncoming suspicion",
                "§7Discoveries without attribution against us (§S3.2)"), "nav:SUSPICION");
        if (!manager.bribeOffersFor(p.getUniqueId()).isEmpty())
            act(p, inv, 22, item(Material.GOLD_INGOT, "§6An overt offer awaits you",
                    "§7A bribe offer, shown openly — your decision (R56)"), "nav:BRIBE");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ panels

    private void openSchemes(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("My Schemes", 54);
        begin(p, "SCHEMES", inv);
        int slot = 0;
        for (SchemeRec r : manager.data().schemes) {
            if (!f.id().equals(r.schemerFaction)) continue;
            if (!r.active() && !"EXECUTED".equals(r.state) && !"EXPOSED".equals(r.state)) continue;
            if (slot >= 44) break;
            String stage = r.isHunt() ? "§7standing hunt" : bar(r.progress, manager.settings().thresholdFor(SchemeMath.Type.valueOf(r.type)));
            act(p, inv, slot++, item(r.isHunt() ? Material.COMPASS : Material.SPYGLASS,
                    "§e" + r.id + " · " + r.type + " §7vs §f" + r.targetName,
                    "§7State: §f" + r.state, "§7Stage: " + stage,
                    "§7Exposure: §f" + bandOf(r) + " §7(band, never a number)",
                    "§7Authorizer: §f" + r.authorizerName, "§eClick for detail / abort / execute"), "detail:" + r.id);
        }
        if (slot == 0) inv.setItem(22, item(Material.PAPER, "§7No schemes on the books", "§7Start one from the hub — started once, ridden daily (§S0)"));
        p.openInventory(inv);
    }

    private void openDetail(Player p, String id) {
        SchemeRec r = manager.data().schemeById(id);
        if (r == null) { openSchemes(p); return; }
        Inventory inv = inv("Scheme " + r.id, 36);
        begin(p, "DETAIL", inv);
        SchemeMath.Type t = SchemeMath.Type.valueOf(r.type);
        List<String> lore = new ArrayList<>(List.of(
                "§7Type: §f" + r.type, "§7Target: §f" + r.targetName + (r.targetObjectName.isBlank() ? "" : " — " + r.targetObjectName),
                "§7State: §f" + r.state, "§7Stage: " + bar(r.progress, manager.settings().thresholdFor(t)),
                "§7Exposure band: §f" + bandOf(r),
                "§7Asset: §f" + r.assetKind + (r.assetBurned ? " §c(BURNED)" : ""),
                "§7Signed: §f" + r.authorizerName + " · " + r.executionMode + " · day " + r.signedDay,
                "§7Upkeep: §f" + (r.isHunt() ? SchemeMath.huntUpkeep(r.blind, manager.settings()) : manager.settings().upkeepFor(t)) + "/day"));
        if (r.turned) lore.add("§aOfficer TURNED — a dormant asset awaits activation.");
        if (!r.claimQuality.isBlank()) lore.add("§7Forged claim quality: §f" + r.claimQuality);
        inv.setItem(13, item(Material.SPYGLASS, "§e" + r.id + " · " + r.type, lore.toArray(new String[0])));
        if (r.active()) act(p, inv, 29, item(Material.BARRIER, "§cAbort scheme", "§7Progress lost; small exposure residue (§S1)"), "abort:" + r.id);
        if ("READY".equals(r.state) && (t == SchemeMath.Type.FABRICATE || t == SchemeMath.Type.ASSASSINATION))
            act(p, inv, 31, item(Material.IRON_SWORD, "§4EXECUTE", "§7The signed act — your hand, this moment (R59)"), "execute:" + r.id);
        if (r.turned && "EXECUTED".equals(r.state)) {
            act(p, inv, 30, item(Material.ENDER_PEARL, "§eActivate: DEFECT", "§7The officer joins your faction"), "activate:" + r.id + ":DEFECT");
            act(p, inv, 32, item(Material.BOOK, "§eActivate: LISTENING POST", "§7Held as a §25.11 agent asset"), "activate:" + r.id + ":LISTEN");
            act(p, inv, 33, item(Material.TNT, "§eActivate: SABOTAGE", "§7One cycle of garrison stand-down, then flight or capture"), "activate:" + r.id + ":SABOTAGE");
        }
        p.openInventory(inv);
    }

    private void openStartType(Player p) {
        Inventory inv = inv("Start a Scheme", 36);
        begin(p, "START_TYPE", inv);
        flows.put(p.getUniqueId(), new StartFlow());
        act(p, inv, 10, item(Material.PAPER, "§eFabricate Claim", "§7WORKER access · upkeep " + manager.settings().fabricateUpkeep + "/day",
                "§7A forged pedigree in Crown's claim store (§S4)"), "start-type:FABRICATE");
        act(p, inv, 12, item(Material.GOLD_INGOT, "§eSway / Turn", "§7DESK access · upkeep " + manager.settings().swayUpkeep + "/day",
                "§7Buy an officer — or overtly bribe a player (R56)"), "start-type:SWAY");
        act(p, inv, 14, item(Material.FERMENTED_SPIDER_EYE, "§eUndermine", "§7RESIDENT access · upkeep " + manager.settings().undermineUpkeep + "/day",
                "§7Slow legitimacy weather against a rival (§S6)"), "start-type:UNDERMINE");
        act(p, inv, 16, item(Material.IRON_SWORD, "§4Assassination", "§7DESK access · upkeep " + manager.settings().assassinationUpkeep + "/day",
                "§7Citizens only. Never players. A signed act (§S7)"), "start-type:ASSASSINATION");
        p.openInventory(inv);
    }

    private void openStartTarget(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        var mine = factionOf(p);
        Inventory inv = inv("Target Faction", 54);
        begin(p, "START_TARGET", inv);
        int slot = 0;
        for (var tf : manager.factions().allFactions()) {
            if (mine != null && tf.id().equals(mine.id())) continue;
            if (slot >= 44) break;
            act(p, inv, slot++, item(Material.SHIELD, "§e" + tf.name(),
                    "§7Government: §f" + tf.governmentId(), "§7Access: §f" + manager.accessOf(mine.id(), tf.id())), "start-target:" + tf.id());
        }
        if (slot == 0) inv.setItem(22, item(Material.PAPER, "§7No foreign factions exist to scheme against."));
        p.openInventory(inv);
    }

    private void openStartObject(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        if ("FABRICATE".equals(fl.type)) {
            p.closeInventory();
            pendingInput.put(p.getUniqueId(), "claimkey");
            p.sendMessage("§5[Schemes] Type the claim key to forge (world:x:z) in chat — or 'cancel'. (Text twin: /schemes start fabricate <faction> <claim key>)");
            return;
        }
        if ("UNDERMINE".equals(fl.type)) { openStartAsset(p); return; }
        Inventory inv = inv("Target Person", 54);
        begin(p, "START_OBJECT", inv);
        int slot = 0;
        for (NotableRec n : manager.data().notables) {
            if (n.faction == null || !n.faction.toString().equals(fl.targetId) || !n.alive) continue;
            if (slot >= 44) break;
            List<String> lore = new ArrayList<>(List.of("§7Role: §f" + n.roleClass));
            if (n.isPlayer()) lore.add("§6PLAYER — " + ("SWAY".equals(fl.type) ? "overt bribe path (R56)" : "§cINVALID TARGET (§S7.1)"));
            if (SchemeMath.swayImmune(n.kinToAuthorizerLine, n.accreditedAmbassador, n.privilegedHostage)) lore.add("§cIMMUNE (§S5)");
            act(p, inv, slot++, item(n.isPlayer() ? Material.PLAYER_HEAD : Material.VILLAGER_SPAWN_EGG,
                    "§e" + n.name, lore.toArray(new String[0])), "start-object:" + n.key);
        }
        if (slot == 0) inv.setItem(22, item(Material.PAPER, "§7No registered notables in that faction",
                "§7The §25.9 politics cast registers through the admin seam (see report)."));
        p.openInventory(inv);
    }

    private void openStartAsset(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        Inventory inv = inv("Agent Asset", 27);
        begin(p, "START_ASSET", inv);
        act(p, inv, 11, item(Material.VILLAGER_SPAWN_EGG, "§ePlanted citizen agent",
                "§7Rides your §25.11 access; the agent is the one caught if exposed (§S2.2)"), "start-asset:CITIZEN_AGENT");
        act(p, inv, 15, item(Material.PLAYER_HEAD, "§eMyself, personally",
                "§7Faster (x" + manager.settings().personalProgressFactor + ") and far more dangerous (exposure x"
                        + manager.settings().personalExposureFactor + ", attributed to YOU)"), "start-asset:PLAYER_PERSONAL");
        p.openInventory(inv);
    }

    private void openStartMode(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        if (!"ASSASSINATION".equals(fl.type)) { openStartConfirm(p); return; }
        Inventory inv = inv("Execution Signature (R59)", 27);
        begin(p, "START_MODE", inv);
        act(p, inv, 11, item(Material.WRITABLE_BOOK, "§eCONFIRM-AT-READY (default)",
                "§7The scheme holds at READY until you confirm the execution"), "start-mode:CONFIRM_AT_READY");
        act(p, inv, 15, item(Material.ENCHANTED_BOOK, "§ePRE-AUTHORIZED",
                "§7You sign now; it fires the cycle it reaches READY"), "start-mode:PRE_AUTHORIZED");
        p.openInventory(inv);
    }

    private void openStartConfirm(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        SchemeMath.Type t = SchemeMath.Type.valueOf(fl.type);
        Inventory inv = inv("Confirm Scheme", 27);
        begin(p, "START_CONFIRM", inv);
        inv.setItem(13, item(Material.PAPER, "§e" + fl.type + " §7vs §f" + fl.targetName,
                "§7Object: §f" + (fl.objectName.isBlank() ? "—" : fl.objectName),
                "§7Asset: §f" + fl.assetKind,
                "§7Upkeep quote: §f" + manager.settings().upkeepFor(t) + "/day from your faction treasury",
                "§7Threshold: §f" + manager.settings().thresholdFor(t) + " progress · rides the daily cycle, no daily chores (§S0)",
                "§7Signature: §f" + p.getName() + " · " + fl.executionMode));
        act(p, inv, 22, item(Material.LIME_CONCRETE, "§aSIGN & START", "§7Deniability is outward-facing only — inside the faction, someone signed (§S2.4)"), "start-confirm");
        p.openInventory(inv);
    }

    private void openHunt(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("HUNT", 45);
        begin(p, "HUNT", inv);
        int slot = 0;
        for (SchemeRec r : manager.data().schemes) {
            if (!r.isHunt() || !f.id().equals(r.schemerFaction) || !r.active()) continue;
            act(p, inv, slot++, item(Material.COMPASS, "§eHunting: §f" + r.targetName,
                    "§7Posture: §f" + (r.blind ? "BLIND standing (x" + manager.settings().huntBlindCostMult + " cost, x"
                            + manager.settings().huntBlindPressureMult + " pressure)" : "Suspicion-backed"),
                    "§7Upkeep: §f" + SchemeMath.huntUpkeep(r.blind, manager.settings()) + "/day"), "hunt-off:" + r.id);
        }
        act(p, inv, 36, item(Material.TARGET, "§eHunt a named suspect", "§7Pick the suspected schemer faction"), "nav:HUNT_TARGET");
        act(p, inv, 38, item(Material.ENDER_EYE, "§eHunt BLIND / unspecified", "§7Standing paranoia — lawful with no suspicion at all (R60)",
                "§7Presses every schemer, weaker and dearer"), "hunt-blind");
        inv.setItem(40, item(Material.PAPER, "§7Click a riding hunt above to stand it down."));
        p.openInventory(inv);
    }

    private void openHuntTarget(Player p) {
        var mine = factionOf(p);
        Inventory inv = inv("Hunt Suspect", 54);
        begin(p, "HUNT_TARGET", inv);
        int slot = 0;
        for (var tf : manager.factions().allFactions()) {
            if (mine != null && tf.id().equals(mine.id())) continue;
            if (slot >= 44) break;
            boolean backed = manager.data().hasSuspicion(mine.id(), tf.id());
            act(p, inv, slot++, item(Material.SHIELD, "§e" + tf.name(),
                    backed ? "§aSuspicion-backed — full pressure" : "§7No suspicion record — this hunt rides blind (R60)"), "hunt-start:" + tf.id());
        }
        p.openInventory(inv);
    }

    private void openSuspicion(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("Incoming Suspicion", 45);
        begin(p, "SUSPICION", inv);
        int slot = 0;
        for (SuspicionRec s : manager.data().suspicionsOf(f.id())) {
            if (slot >= 35) break;
            inv.setItem(slot++, item(Material.PAPER, "§eDay " + s.day + " — a " + s.schemeType + " scheme was discovered",
                    "§7The wound, not the hand: " + (s.suspectFaction == null ? "no schemer named" : "suspect on record"),
                    "§7Source: §f" + s.source));
        }
        if (manager.data().inoculated(f.id(), SchemesManager.today()))
            inv.setItem(40, item(Material.SHIELD, "§aOfficer corps INOCULATED", "§7Sway exposure against your court is doubled (§S5)"));
        if (slot == 0) inv.setItem(22, item(Material.PAPER, "§7Nothing has been discovered against you.", "§7That is not the same as nothing running (§S0)."));
        p.openInventory(inv);
    }

    public void openBribe(Player p) {
        Inventory inv = inv("Overt Offers", 45);
        begin(p, "BRIBE", inv);
        int slot = 0;
        for (SchemeRec r : manager.bribeOffersFor(p.getUniqueId())) {
            act(p, inv, slot, item(Material.GOLD_INGOT, "§6Offer from " + r.schemerName,
                    "§7Price: §f" + r.bribePrice, "§7Ask: §f" + r.bribeAsk, "§7Your decision is a free act (R56)"), "bribe-view:" + r.id);
            act(p, inv, slot + 9, item(Material.LIME_CONCRETE, "§aACCEPT"), "bribe-accept:" + r.id);
            act(p, inv, slot + 18, item(Material.RED_CONCRETE, "§cREFUSE", "§7Spends the scheme; you keep the record"), "bribe-refuse:" + r.id);
            slot++;
            if (slot >= 5) break;
        }
        int row = 27;
        for (SchemeRec r : manager.bribeRecordsHeldBy(p.getUniqueId())) {
            if (row >= 44) break;
            act(p, inv, row++, item(Material.WRITTEN_BOOK, "§7Held record: " + r.schemerName + " (" + r.bribeState + ")",
                    "§7Report it and the approach becomes attributed fact in your court"), "bribe-report:" + r.id);
        }
        if (slot == 0 && row == 27) inv.setItem(22, item(Material.PAPER, "§7No offers, no held records."));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String view = viewOf.get(p.getUniqueId());
        if (view == null || e.getView().getTitle() == null || !e.getView().getTitle().startsWith(T)) return;
        e.setCancelled(true);
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(e.getRawSlot());
        if (action == null) return;
        dispatch(p, action);
    }

    private void dispatch(Player p, String action) {
        var f = factionOf(p);
        if (action.startsWith("nav:")) {
            switch (action.substring(4)) {
                case "HUB" -> openHub(p);
                case "SCHEMES" -> openSchemes(p);
                case "START_TYPE" -> openStartType(p);
                case "HUNT" -> openHunt(p);
                case "HUNT_TARGET" -> openHuntTarget(p);
                case "SUSPICION" -> openSuspicion(p);
                case "BRIBE" -> openBribe(p);
                default -> openHub(p);
            }
            return;
        }
        if (action.startsWith("detail:")) { openDetail(p, action.substring(7)); return; }
        if (action.startsWith("abort:")) {
            SchemeRec r = manager.data().schemeById(action.substring(6));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.abortScheme(r, p.getName()));
            openSchemes(p);
            return;
        }
        if (action.startsWith("execute:")) {
            SchemeRec r = manager.data().schemeById(action.substring(8));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.executeScheme(r, null));
            openSchemes(p);
            return;
        }
        if (action.startsWith("activate:")) {
            String[] parts = action.split(":");
            SchemeRec r = manager.data().schemeById(parts[1]);
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.executeScheme(r, parts[2]));
            openSchemes(p);
            return;
        }
        if (action.startsWith("start-type:")) {
            StartFlow fl = flows.computeIfAbsent(p.getUniqueId(), k -> new StartFlow());
            fl.type = action.substring(11);
            openStartTarget(p);
            return;
        }
        if (action.startsWith("start-target:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            var tf = manager.factions().byId(UUID.fromString(action.substring(13)));
            if (tf == null) return;
            fl.targetId = tf.id().toString();
            fl.targetName = tf.name();
            openStartObject(p);
            return;
        }
        if (action.startsWith("start-object:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            NotableRec n = manager.data().notableByKey(action.substring(13));
            if (n == null) return;
            fl.objectKey = n.key;
            fl.objectName = n.name;
            if (n.isPlayer() && "SWAY".equals(fl.type)) {
                p.closeInventory();
                pendingInput.put(p.getUniqueId(), "bribeprice");
                p.sendMessage("§5[Schemes] This target is a PLAYER — the overt bribe path (R56). Type the offer price in chat, or 'cancel'.");
                return;
            }
            openStartAsset(p);
            return;
        }
        if (action.startsWith("start-asset:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            fl.assetKind = action.substring(12);
            openStartMode(p);
            return;
        }
        if (action.startsWith("start-mode:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            fl.executionMode = action.substring(11);
            openStartConfirm(p);
            return;
        }
        if (action.equals("start-confirm")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null || f == null) { openStartType(p); return; }
            var tf = manager.factions().byId(UUID.fromString(fl.targetId));
            SchemesManager.StartRequest req = new SchemesManager.StartRequest();
            req.type = SchemeMath.Type.valueOf(fl.type);
            req.schemer = f;
            req.target = tf;
            req.targetObject = fl.objectKey;
            req.targetObjectName = fl.objectName;
            req.authorizerKey = p.getUniqueId().toString();
            req.authorizerName = p.getName();
            req.assetKind = fl.assetKind;
            req.assetKey = "PLAYER_PERSONAL".equals(fl.assetKind) ? p.getUniqueId().toString() : "";
            req.assetName = "PLAYER_PERSONAL".equals(fl.assetKind) ? p.getName() : "planted agent (§25.11)";
            req.executionMode = fl.executionMode;
            req.bribePrice = fl.bribePrice;
            req.bribeAsk = fl.bribeAsk;
            String[] idOut = new String[1];
            String err = manager.startScheme(req, idOut);
            p.sendMessage(err.isBlank() ? "§5[Schemes] Scheme " + idOut[0] + " signed and riding. It advances on the daily cycle — no chores (§S0)."
                    : "§c[Schemes] " + err);
            flows.remove(p.getUniqueId());
            openSchemes(p);
            return;
        }
        if (action.startsWith("hunt-start:")) {
            if (f == null) return;
            var tf = manager.factions().byId(UUID.fromString(action.substring(11)));
            String[] idOut = new String[1];
            String err = manager.startHunt(f, tf, p.getUniqueId().toString(), p.getName(), false, idOut);
            p.sendMessage(err.isBlank() ? "§5[Schemes] HUNT " + idOut[0] + " riding." : "§c[Schemes] " + err);
            openHunt(p);
            return;
        }
        if (action.equals("hunt-blind")) {
            if (f == null) return;
            String[] idOut = new String[1];
            String err = manager.startHunt(f, null, p.getUniqueId().toString(), p.getName(), false, idOut);
            p.sendMessage(err.isBlank() ? "§5[Schemes] Blind HUNT " + idOut[0] + " riding (R60)." : "§c[Schemes] " + err);
            openHunt(p);
            return;
        }
        if (action.startsWith("hunt-off:")) {
            SchemeRec r = manager.data().schemeById(action.substring(9));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.abortScheme(r, p.getName()));
            openHunt(p);
            return;
        }
        if (action.startsWith("bribe-view:")) { openBribe(p); return; }
        if (action.startsWith("bribe-accept:")) {
            SchemeRec r = manager.data().schemeById(action.substring(13));
            p.sendMessage("§6[Schemes] " + manager.respondBribe(r, p, true));
            openBribe(p);
            return;
        }
        if (action.startsWith("bribe-refuse:")) {
            SchemeRec r = manager.data().schemeById(action.substring(13));
            p.sendMessage("§6[Schemes] " + manager.respondBribe(r, p, false));
            openBribe(p);
            return;
        }
        if (action.startsWith("bribe-report:")) {
            SchemeRec r = manager.data().schemeById(action.substring(13));
            p.sendMessage("§6[Schemes] " + manager.reportBribe(r, p));
            openBribe(p);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        String mode = pendingInput.remove(e.getPlayer().getUniqueId());
        if (mode == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        String msg = e.getMessage() == null ? "" : e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (msg.equalsIgnoreCase("cancel")) { p.sendMessage("§7[Schemes] Cancelled."); return; }
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            switch (mode) {
                case "claimkey" -> { fl.objectKey = msg; fl.objectName = msg; openStartAsset(p); }
                case "bribeprice" -> {
                    try { fl.bribePrice = Double.parseDouble(msg); }
                    catch (NumberFormatException ex) { p.sendMessage("§c[Schemes] That was not a number — flow cancelled."); return; }
                    pendingInput.put(p.getUniqueId(), "bribeask");
                    p.sendMessage("§5[Schemes] Now the ask: DEFECT, STAND_DOWN or LISTENING_POST (type it).");
                }
                case "bribeask" -> {
                    String ask = msg.toUpperCase(Locale.ROOT).replace(' ', '_');
                    fl.bribeAsk = ask.contains("STAND") ? "STAND_DOWN" : ask.contains("LISTEN") ? "LISTENING_POST" : "DEFECT";
                    openStartAsset(p);
                }
                default -> openHub(p);
            }
        });
    }
}
