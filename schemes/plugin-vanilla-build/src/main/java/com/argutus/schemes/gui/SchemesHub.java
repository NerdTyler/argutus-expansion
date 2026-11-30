package com.argutus.schemes.gui;

import com.argutus.schemes.SchemesManager;
import com.argutus.schemes.hook.FactionsHook;
import com.argutus.schemes.logic.ChatPrompt;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
 * GUI-flow fix (1.0.6, §S19): chat steps are armed prompts — visible,
 * expiring, cancellable back into the GUI, cleared on quit; destructive
 * acts (abort, hunt stand-down, bribe accept) route through one confirm
 * panel; Back retraces the wizard's steps and an in-progress flow is
 * resumed, never silently wiped; the picker refuses what signing would
 * refuse; the signing screen restates bribe terms and access.
 *
 * All state changes go through SchemesManager — this class renders
 * and dispatches, it never mutates records itself.
 */
public final class SchemesHub implements Listener {
    private static final String T = "§8Argutus Schemes";
    private final SchemesManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    /** Armed chat prompts (GUI-flow fix, L1): mode + arm stamp. A prompt is
     *  visible (its message states the window and the cancel word), expires
     *  after ChatPrompt.TTL_MILLIS, and is cleared on quit — it never sits
     *  invisibly over the player's next chat message. */
    private final Map<UUID, PendingPrompt> pendingPrompts = new HashMap<>();
    /** Pending destructive-action confirmations (GUI-flow fix, S4/S5/S6). */
    private final Map<UUID, PendingConfirm> pendingConfirms = new HashMap<>();
    private final Map<UUID, StartFlow> flows = new HashMap<>();

    private record PendingPrompt(String mode, long armedAt) {}

    /** A confirm panel's payload: what is being decided, the committing action, where No returns to. */
    private record PendingConfirm(String infoName, String[] lines, String yesLabel, String yesAction, String returnAction) {}
    /** Panel page state (parity law: GUI lists paginate, never silently cap). Keys: SCHEMES, SUSPICION, BRIBE_O (offers), BRIBE_H (held records), START_TARGET / START_OBJECT / HUNT_TARGET (wizard + hunt pickers, re-audit N1). */
    private final Map<UUID, Map<String, Integer>> pages = new HashMap<>();

    private int page(UUID u, String key) { return pages.getOrDefault(u, Map.of()).getOrDefault(key, 0); }

    private void setPage(UUID u, String key, int pg) {
        pages.computeIfAbsent(u, k -> new HashMap<>()).put(key, Math.max(0, pg));
    }

    /** Prev/next arrows for a paginated panel, rendered only when the list spills past one page. */
    private void pageNav(Player p, Inventory inv, String key, int page, int totalPages, int prevSlot, int nextSlot) {
        if (totalPages <= 1) return;
        if (page > 0) act(p, inv, prevSlot, item(Material.ARROW, "§e← Previous page"), "page:" + key + ":-1");
        if (page < totalPages - 1)
            act(p, inv, nextSlot, item(Material.ARROW, "§eNext page →", "§7Page " + (page + 1) + " of " + totalPages), "page:" + key + ":1");
    }

    private static int totalPages(int count, int pageSize) { return Math.max(1, (count + pageSize - 1) / pageSize); }

    private static int clampPage(int page, int count, int pageSize) {
        return Math.min(Math.max(0, page), totalPages(count, pageSize) - 1);
    }

    /** The start-a-scheme wizard state (§S13 flow). */
    static final class StartFlow {
        String type, targetId, targetName, objectKey = "", objectName = "", assetKind = "CITIZEN_AGENT";
        String executionMode = "CONFIRM_AT_READY", bribeAsk = "DEFECT";
        double bribePrice = 0;
        /** Bribe-term completion (tail fix, 1.0.7): on the R56 path the
         *  price and ask are chat steps, and a step counts as done only
         *  when its answer actually landed. The values cannot say so —
         *  bribePrice 0 and the DEFECT field default are also the
         *  "never asked" state — so completion is tracked here and
         *  judged by ChatPrompt.bribePromptOwed. bribeFlow marks the
         *  flow as a SWAY aimed at a player (the only bribe shape). */
        boolean bribeFlow, bribePriceEntered, bribeAskEntered;
        /** Step tracking for wizard resume (GUI-flow fix, S7): closing a panel
         *  never discards picks, and re-entering Start resumes where the flow
         *  stands instead of silently wiping it. */
        boolean assetChosen, modeChosen;

        /** Every pick that belongs to a LATER step than type/target: the
         *  object, the asset, the mode, and the bribe terms with their
         *  completion state. A TYPE change clears them (S7, at the pick);
         *  a TARGET change clears them too (audit fix, 1.0.8) — the picks
         *  were made against the old target, so carrying them across
         *  presented an impossible combination as signable until the
         *  manager's final refusal. One home for the field set, so the
         *  two transitions can never drift apart again. */
        void clearLaterPicks() {
            objectKey = ""; objectName = "";
            assetKind = "CITIZEN_AGENT"; assetChosen = false;
            executionMode = "CONFIRM_AT_READY"; modeChosen = false;
            clearBribeTerms();
            bribeFlow = false;
        }

        /** The bribe terms and their completion state, reset as one set
         *  (1.0.9): the terms belong to the object they were typed for, so
         *  every transition that changes the object — a later-picks clear,
         *  or picking a different person in the wizard — resets exactly
         *  these fields through this one home, never a hand-copied subset. */
        void clearBribeTerms() {
            bribePrice = 0; bribeAsk = "DEFECT";
            bribePriceEntered = false; bribeAskEntered = false;
        }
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
        // RESERVED (full-audit V6): slot size−5 is Back's on every panel — content
        // (buttons, status displays, info papers) never overwrites it; a control
        // must do what it says, and a display must not silently perform Back.
        inv.setItem(inv.getSize() - 5, item(Material.ARROW, "§e← Back"));
        slotActions.get(p.getUniqueId()).put(inv.getSize() - 5, "nav:HUB");
    }

    private void act(Player p, Inventory inv, int slot, ItemStack it, String action) {
        inv.setItem(slot, it);
        slotActions.get(p.getUniqueId()).put(slot, action);
    }

    /** Step-back (GUI-flow fix, S7): begin() defaults Back to the hub; a panel
     *  with a real parent overrides the reserved slot's action here, so Back
     *  retraces the step the player actually took. */
    private void backTo(Player p, Inventory inv, String action) {
        slotActions.get(p.getUniqueId()).put(inv.getSize() - 5, action);
    }

    /**
     * Arm a chat prompt (GUI-flow fix, L1). The arming message states the
     * window and the cancel word out loud; a scheduled sweep clears and
     * reports the prompt if the window lapses unused, and onChat treats an
     * expired prompt as no prompt at all — the message is never consumed.
     */
    private void armPrompt(Player p, String mode, String promptText) {
        long armedAt = System.currentTimeMillis();
        pendingPrompts.put(p.getUniqueId(), new PendingPrompt(mode, armedAt));
        p.sendMessage(promptText);
        p.sendMessage("§7[Schemes] You have " + (ChatPrompt.TTL_MILLIS / 1000) + " seconds — type 'cancel' to step back."
                + " If the time runs out, nothing is entered and your next message is just chat again.");
        Bukkit.getScheduler().runTaskLater(manager.plugin(), () -> {
            PendingPrompt cur = pendingPrompts.get(p.getUniqueId());
            if (cur != null && cur.armedAt() == armedAt) {
                pendingPrompts.remove(p.getUniqueId());
                if (p.isOnline()) p.sendMessage("§7[Schemes] That input step timed out — nothing was entered. Reopen /schemes to pick it up again.");
            }
        }, ChatPrompt.TTL_MILLIS / 50L);
    }

    /**
     * Route a bribe flow to the chat step it still owes (tail fix,
     * 1.0.7). The pick, the resume door and the signing screen all
     * funnel through here, so an unfinished price/ask prompt is
     * re-entered wherever the flow is picked up — never skipped —
     * and a fully-entered bribe simply advances to the asset step.
     */
    private void armBribePrompt(Player p, StartFlow fl) {
        String owed = ChatPrompt.bribePromptOwed(fl.bribePriceEntered, fl.bribeAskEntered);
        if (owed == null) { openStartAsset(p); return; }
        p.closeInventory();
        armPrompt(p, owed, owed.equals("bribeprice")
                ? "§5[Schemes] This target is a PLAYER — the overt bribe path (R56). Type the offer price in chat."
                : "§5[Schemes] Now the ask: type DEFECT, STAND_DOWN or LISTENING_POST.");
    }

    /**
     * The plugin's decision geometry (GUI-flow fix, S12): one confirm panel
     * for every destructive act — the fact at slot 13, the affirmative at 11
     * (left), the negative at 15 (right), the same slots BRIBE_DETAIL uses.
     * Yes dispatches the stored committing action; No (or Back) returns to
     * the panel the act was launched from.
     */
    private void openConfirm(Player p, PendingConfirm c) {
        pendingConfirms.put(p.getUniqueId(), c);
        Inventory inv = inv("Are you sure?", 27);
        begin(p, "CONFIRM", inv);
        backTo(p, inv, c.returnAction());
        inv.setItem(13, item(Material.PAPER, c.infoName(), c.lines()));
        act(p, inv, 11, item(Material.LIME_CONCRETE, "§a" + c.yesLabel()), "confirm-yes");
        act(p, inv, 15, item(Material.RED_CONCRETE, "§cNo — go back"), "confirm-no");
        p.openInventory(inv);
    }

    /** Access display matching START_TYPE's wording (its DESK is SchemeMath's OFFICER, §S2.1). */
    private static String accessName(SchemeMath.Access a) {
        return a == SchemeMath.Access.OFFICER ? "DESK" : a.name();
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
            // R56 entry (parity law): a pending offer OR a held record both open the panel —
            // the held-only player must keep their GUI route to report.
            if (manager.hasBribeBusiness(p.getUniqueId())) { openBribe(p); return; }
            p.sendMessage("§c[Schemes] Your rank does not see this page — schemes are visible to your faction's leader and scheme-authority officers only (§S2.4).");
            return;
        }
        Inventory inv = inv("Schemes", 27);
        begin(p, "HUB", inv);
        var f = factionOf(p);
        // The count reads the same listedOf query as both list surfaces (parity law) —
        // riding schemes plus EXECUTED/EXPOSED records, never activeOf alone.
        List<SchemeRec> mine = manager.data().listedOf(f.id());
        act(p, inv, 10, item(Material.SPYGLASS, "§eMy faction's schemes (" + mine.size() + ")",
                "§7Stage bars and exposure bands — secrets stay secret (§S13)"), "nav:SCHEMES");
        // Resume, never wipe (GUI-flow fix, S7): with picks on the table the
        // Start door says so, and takes the player back to the step the flow
        // stands on. A closed panel never discards the flow.
        StartFlow building = flows.get(p.getUniqueId());
        if (building != null && building.type != null)
            act(p, inv, 12, item(Material.WRITABLE_BOOK, "§eResume the scheme you're building",
                    "§7" + building.type + (building.targetName != null ? " vs §f" + building.targetName : "") + " §7— your picks are kept"), "start-resume");
        else
            act(p, inv, 12, item(Material.WRITABLE_BOOK, "§eStart a scheme",
                    "§7Fabricate Claim · Sway/Turn · Undermine · Assassination"), "nav:START_TYPE");
        act(p, inv, 14, item(Material.COMPASS, "§eHUNT — counter-scheme",
                "§7Suspicion-backed or blind standing (R60)"), "nav:HUNT");
        act(p, inv, 16, item(Material.PAPER, "§eIncoming suspicion",
                "§7Discoveries without attribution against us (§S3.2)"), "nav:SUSPICION");
        // Slot 20, not 22 (full-audit V6): slot size−5 (22 in a 27-panel) is the
        // reserved Back slot begin() places — content never overwrites it, even
        // where Back is a self-loop back to this hub.
        if (!manager.bribeOffersFor(p.getUniqueId()).isEmpty())
            act(p, inv, 20, item(Material.GOLD_INGOT, "§6An overt offer awaits you",
                    "§7A bribe offer, shown openly — your decision (R56)"), "nav:BRIBE");
        else if (!manager.bribeRecordsHeldBy(p.getUniqueId()).isEmpty())
            act(p, inv, 20, item(Material.WRITTEN_BOOK, "§6Held bribe records",
                    "§7Records you hold — report one and it becomes attributed fact (R56)"), "nav:BRIBE");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ panels

    private static final int SCHEMES_PAGE = 44;

    private void openSchemes(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("My Schemes", 54);
        begin(p, "SCHEMES", inv);
        List<SchemeRec> mine = manager.data().listedOf(f.id());
        int pg = clampPage(page(p.getUniqueId(), "SCHEMES"), mine.size(), SCHEMES_PAGE);
        setPage(p.getUniqueId(), "SCHEMES", pg);
        int slot = 0;
        for (SchemeRec r : mine.subList(pg * SCHEMES_PAGE, Math.min(mine.size(), (pg + 1) * SCHEMES_PAGE))) {
            String stage = r.isHunt() ? "§7standing hunt" : bar(r.progress, manager.settings().thresholdFor(SchemeMath.Type.valueOf(r.type)));
            act(p, inv, slot++, item(r.isHunt() ? Material.COMPASS : Material.SPYGLASS,
                    "§e" + r.id + " · " + r.type + " §7vs §f" + r.targetName,
                    "§7State: §f" + r.state, "§7Stage: " + stage,
                    "§7Exposure: §f" + bandOf(r) + " §7(band, never a number)",
                    "§7Authorizer: §f" + r.authorizerName, "§eClick for detail / abort / execute"), "detail:" + r.id);
        }
        if (mine.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7No schemes on the books", "§7Start one from the hub — started once, ridden daily (§S0)"));
        pageNav(p, inv, "SCHEMES", pg, totalPages(mine.size(), SCHEMES_PAGE), 45, 53);
        p.openInventory(inv);
    }

    private void openDetail(Player p, String id) {
        SchemeRec r = manager.data().schemeById(id);
        if (r == null) { openSchemes(p); return; }
        // Read gate (parity law, full-audit V2): the text leg refuses a foreign
        // faction's record ("No such scheme of your faction.") — the detail panel
        // enforces the same schemer-ownership check before rendering anything,
        // rather than trusting that its callers only mint own-faction ids.
        var viewerFaction = factionOf(p);
        if (viewerFaction == null || !viewerFaction.id().equals(r.schemerFaction)) { openSchemes(p); return; }
        Inventory inv = inv("Scheme " + r.id, 36);
        begin(p, "DETAIL", inv);
        backTo(p, inv, "nav:SCHEMES"); // step-back (S7): detail was opened from the list, not the hub
        SchemeMath.Type t = SchemeMath.Type.valueOf(r.type);
        // Field set (parity law, full-audit V1): the same facts /schemes info prints —
        // started day, unpaid days, minted claim id, bribe state/price/ask, end
        // reason + ended day ride the lore below, not just the text leg.
        List<String> lore = new ArrayList<>(List.of(
                "§7Type: §f" + r.type, "§7Target: §f" + r.targetName + (r.targetObjectName.isBlank() ? "" : " — " + r.targetObjectName),
                "§7State: §f" + r.state, "§7Started: §fday " + r.startedDay,
                "§7Stage: " + bar(r.progress, manager.settings().thresholdFor(t)),
                "§7Exposure band: §f" + bandOf(r),
                "§7Asset: §f" + r.assetKind + (r.assetBurned ? " §c(BURNED)" : ""),
                "§7Signed: §f" + r.authorizerName + " · " + r.executionMode + " · day " + r.signedDay,
                "§7Upkeep: §f" + (r.isHunt() ? SchemeMath.huntUpkeep(r.blind, manager.settings()) : manager.settings().upkeepFor(t)) + "/day · unpaid days " + r.unpaidDays));
        if (r.turned) lore.add("§aOfficer TURNED — a dormant asset awaits activation.");
        if (!r.claimQuality.isBlank()) lore.add("§7Forged claim quality: §f" + r.claimQuality);
        if (!r.mintedClaimId.isBlank()) lore.add("§7Minted claim: §f" + r.mintedClaimId);
        if (!r.bribeState.isBlank()) lore.add("§7Bribe: §f" + r.bribeState + " · price " + r.bribePrice + " · ask " + r.bribeAsk);
        if (!r.endReason.isBlank()) lore.add("§7Ended: §f" + r.endReason + " (day " + r.endedDay + ")");
        inv.setItem(13, item(Material.SPYGLASS, "§e" + r.id + " · " + r.type, lore.toArray(new String[0])));
        if (r.active()) act(p, inv, 29, item(Material.BARRIER, "§cAbort scheme", "§7Progress lost; small exposure residue (§S1)"), "abort:" + r.id);
        // R59 (parity law): the EXECUTE button exists only for the hands the text leg allows —
        // the scheme's authorizer or the faction leader (SchemeMath.mayExecute; the dispatch
        // re-checks the same predicate at the act itself).
        if ("READY".equals(r.state) && (t == SchemeMath.Type.FABRICATE || t == SchemeMath.Type.ASSASSINATION)
                && SchemeMath.mayExecute(r.authorizerKey, p.getUniqueId().toString(),
                        viewerFaction != null && manager.isLeader(viewerFaction, p.getUniqueId())))
            // Slot 34, not 31 (full-audit V6): slot size−5 (31 in a 36-panel) is the
            // reserved Back slot begin() places — content never overwrites it.
            act(p, inv, 34, item(Material.IRON_SWORD, "§4EXECUTE", "§7The signed act — your hand, this moment (R59)"), "execute:" + r.id);
        if (r.turned && "EXECUTED".equals(r.state)) {
            act(p, inv, 30, item(Material.ENDER_PEARL, "§eActivate: DEFECT", "§7The officer joins your faction"), "activate:" + r.id + ":DEFECT");
            act(p, inv, 32, item(Material.BOOK, "§eActivate: LISTENING POST", "§7Held as a §25.11 agent asset"), "activate:" + r.id + ":LISTEN");
            act(p, inv, 33, item(Material.TNT, "§eActivate: SABOTAGE", "§7One cycle of garrison stand-down, then flight or capture"), "activate:" + r.id + ":SABOTAGE");
        }
        p.openInventory(inv);
    }

    private void openStartType(Player p) {
        // Never wipe (GUI-flow fix, S7): this panel renders whatever flow
        // stands; changing type mid-flow resets the later picks at the pick
        // (start-type dispatch), and the discard button below is the one
        // explicit way to throw a flow away.
        StartFlow fl = flows.computeIfAbsent(p.getUniqueId(), k -> new StartFlow());
        Inventory inv = inv("Start a Scheme", 36);
        begin(p, "START_TYPE", inv);
        act(p, inv, 10, item(Material.PAPER, "§eFabricate Claim", "§7WORKER access · upkeep " + manager.settings().fabricateUpkeep + "/day",
                "§7A forged pedigree in Crown's claim store (§S4)"), "start-type:FABRICATE");
        act(p, inv, 12, item(Material.GOLD_INGOT, "§eSway / Turn", "§7DESK access · upkeep " + manager.settings().swayUpkeep + "/day",
                "§7Buy an officer — or overtly bribe a player (R56)"), "start-type:SWAY");
        act(p, inv, 14, item(Material.FERMENTED_SPIDER_EYE, "§eUndermine", "§7RESIDENT access · upkeep " + manager.settings().undermineUpkeep + "/day",
                "§7Slow legitimacy weather against a rival (§S6)"), "start-type:UNDERMINE");
        act(p, inv, 16, item(Material.IRON_SWORD, "§4Assassination", "§7DESK access · upkeep " + manager.settings().assassinationUpkeep + "/day",
                "§7Citizens only. Never players. A signed act (§S7)"), "start-type:ASSASSINATION");
        if (fl.type != null)
            act(p, inv, 27, item(Material.BARRIER, "§cDiscard these picks and start over",
                    "§7Clears the scheme you're building (" + fl.type + (fl.targetName != null ? " vs " + fl.targetName : "") + ")"), "start-reset");
        p.openInventory(inv);
    }

    /** Resume (GUI-flow fix, S7): reopen the panel for the step the flow stands on. */
    private void resumeWizard(Player p, StartFlow fl) {
        if (fl.targetId == null) { openStartTarget(p); return; }
        if (("SWAY".equals(fl.type) || "ASSASSINATION".equals(fl.type) || "FABRICATE".equals(fl.type))
                && fl.objectKey.isBlank()) { openStartObject(p); return; }
        // Bribe terms before assets (tail fix, 1.0.7): an R56 flow whose
        // price or ask prompt lapsed resumes INTO that prompt. The steps
        // carry completion state now, so the resume door can no longer
        // walk past them to the asset step and a silent signing.
        if (fl.bribeFlow && ChatPrompt.bribePromptOwed(fl.bribePriceEntered, fl.bribeAskEntered) != null) {
            armBribePrompt(p, fl);
            return;
        }
        if (!fl.assetChosen) { openStartAsset(p); return; }
        if ("ASSASSINATION".equals(fl.type) && !fl.modeChosen) { openStartMode(p); return; }
        openStartConfirm(p);
    }

    /** Wizard/hunt picker page size: the full record area of a 54-slot panel (nav + back live on the reserved bottom row). */
    private static final int PICK_PAGE = 44;

    private void openStartTarget(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null || fl.type == null) { openStartType(p); return; }
        var mine = factionOf(p);
        Inventory inv = inv("Target Faction", 54);
        begin(p, "START_TARGET", inv);
        backTo(p, inv, "nav:START_TYPE");
        List<FactionsHook.FactionInfo> targets = new ArrayList<>();
        for (var tf : manager.factions().allFactions()) {
            if (mine != null && tf.id().equals(mine.id())) continue;
            targets.add(tf);
        }
        int pg = clampPage(page(p.getUniqueId(), "START_TARGET"), targets.size(), PICK_PAGE);
        setPage(p.getUniqueId(), "START_TARGET", pg);
        // Requirement and holding on ONE line (GUI-flow fix, S3): the shortfall
        // is marked here, at the pick — not discovered from the post-sign refusal.
        SchemeMath.Access required = SchemeMath.requiredAccess(SchemeMath.Type.valueOf(fl.type));
        int slot = 0;
        for (var tf : targets.subList(pg * PICK_PAGE, Math.min(targets.size(), (pg + 1) * PICK_PAGE))) {
            SchemeMath.Access held = mine == null ? SchemeMath.Access.NONE : manager.accessOf(mine.id(), tf.id());
            boolean ok = held.depth >= required.depth;
            act(p, inv, slot++, item(Material.SHIELD, "§e" + tf.name(),
                    "§7Government: §f" + tf.governmentId(),
                    "§7Access: §f" + accessName(held) + " §7— " + fl.type + " needs §f" + accessName(required)
                            + (ok ? " §a(sufficient)" : " §c(INSUFFICIENT — signing would be refused)")), "start-target:" + tf.id());
        }
        if (targets.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7No foreign factions exist to scheme against."));
        pageNav(p, inv, "START_TARGET", pg, totalPages(targets.size(), PICK_PAGE), 45, 53);
        p.openInventory(inv);
    }

    /** The claim key for the ground under the player's feet (world:x:z, the format the prompt asks for). */
    private static String claimKeyHere(Player p) {
        var loc = p.getLocation();
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockZ();
    }

    private void openStartObject(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        if ("FABRICATE".equals(fl.type)) {
            // A click path for the claim key (GUI-flow fix, S11): the wizard
            // stays in the GUI — forge the claim you're standing on, or choose
            // the (now expiring, cancellable) chat prompt for a key elsewhere.
            Inventory inv = inv("Claim to Forge", 27);
            begin(p, "START_OBJECT", inv);
            backTo(p, inv, "nav:START_TARGET");
            act(p, inv, 11, item(Material.MAP, "§eForge the claim I am standing on",
                    "§7Claim key: §f" + claimKeyHere(p),
                    "§7The forged pedigree is written for the ground under your feet (§S4)"), "start-claim-here");
            act(p, inv, 15, item(Material.WRITABLE_BOOK, "§eType a claim key instead",
                    "§7One chat line: world:x:z — the prompt expires in " + (ChatPrompt.TTL_MILLIS / 1000)
                            + " seconds and 'cancel' steps back"), "start-claim-type");
            p.openInventory(inv);
            return;
        }
        if ("UNDERMINE".equals(fl.type)) { openStartAsset(p); return; }
        Inventory inv = inv("Target Person", 54);
        begin(p, "START_OBJECT", inv);
        backTo(p, inv, "nav:START_TARGET");
        List<NotableRec> eligible = new ArrayList<>();
        for (NotableRec n : manager.data().notables) {
            if (n.faction == null || !n.faction.toString().equals(fl.targetId) || !n.alive) continue;
            eligible.add(n);
        }
        int pg = clampPage(page(p.getUniqueId(), "START_OBJECT"), eligible.size(), PICK_PAGE);
        setPage(p.getUniqueId(), "START_OBJECT", pg);
        int slot = 0;
        for (NotableRec n : eligible.subList(pg * PICK_PAGE, Math.min(eligible.size(), (pg + 1) * PICK_PAGE))) {
            List<String> lore = new ArrayList<>(List.of("§7Role: §f" + n.roleClass));
            if (n.isPlayer()) lore.add("§6PLAYER — " + ("SWAY".equals(fl.type) ? "overt bribe path (R56)" : "§cINVALID TARGET (§S7.1)"));
            if (SchemeMath.swayImmune(n.kinToAuthorizerLine, n.accreditedAmbassador, n.privilegedHostage)) lore.add("§cIMMUNE (§S5)");
            act(p, inv, slot++, item(n.isPlayer() ? Material.PLAYER_HEAD : Material.VILLAGER_SPAWN_EGG,
                    "§e" + n.name, lore.toArray(new String[0])), "start-object:" + n.key);
        }
        if (eligible.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7No registered notables in that faction",
                "§7A faction's officers appear here once its court is on the politics register.",
                "§7Until then there is nobody for this scheme to target — go Back and pick another faction."));
        pageNav(p, inv, "START_OBJECT", pg, totalPages(eligible.size(), PICK_PAGE), 45, 53);
        p.openInventory(inv);
    }

    private void openStartAsset(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        Inventory inv = inv("Agent Asset", 27);
        begin(p, "START_ASSET", inv);
        // Step-back (S7): Undermine skipped the object step, so its previous
        // step is the target picker; every other kind came through an object.
        backTo(p, inv, "UNDERMINE".equals(fl.type) ? "nav:START_TARGET" : "nav:START_OBJECT");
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
        backTo(p, inv, "nav:START_ASSET");
        act(p, inv, 11, item(Material.WRITABLE_BOOK, "§eCONFIRM-AT-READY (default)",
                "§7The scheme holds at READY until you confirm the execution"), "start-mode:CONFIRM_AT_READY");
        act(p, inv, 15, item(Material.ENCHANTED_BOOK, "§ePRE-AUTHORIZED",
                "§7You sign now; it fires the cycle it reaches READY"), "start-mode:PRE_AUTHORIZED");
        p.openInventory(inv);
    }

    private void openStartConfirm(Player p) {
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        // Never sign blind (tail fix, 1.0.7): the signing screen renders
        // only for a bribe whose price AND ask were actually entered —
        // an unfinished bribe is routed back to the step it owes, so
        // there is no screen on which unentered terms can be signed.
        if (fl.bribeFlow && ChatPrompt.bribePromptOwed(fl.bribePriceEntered, fl.bribeAskEntered) != null) {
            p.sendMessage("§c[Schemes] The bribe's terms aren't finished — a bribe is never signed on a price or an ask that was never entered.");
            armBribePrompt(p, fl);
            return;
        }
        SchemeMath.Type t = SchemeMath.Type.valueOf(fl.type);
        Inventory inv = inv("Confirm Scheme", 27);
        begin(p, "START_CONFIRM", inv);
        // Step-back (S7) and the decision geometry (S12): the previous step is
        // Back's target AND the Not-yet slot; SIGN takes the affirmative slot 11.
        String prevStep = "ASSASSINATION".equals(fl.type) ? "nav:START_MODE" : "nav:START_ASSET";
        backTo(p, inv, prevStep);
        List<String> lore = new ArrayList<>(List.of(
                "§7Object: §f" + (fl.objectName.isBlank() ? "—" : fl.objectName),
                "§7Asset: §f" + fl.assetKind,
                "§7Upkeep quote: §f" + manager.settings().upkeepFor(t) + "/day from your faction treasury",
                "§7Threshold: §f" + manager.settings().thresholdFor(t) + " progress · rides the daily cycle, no daily chores (§S0)",
                "§7Signature: §f" + p.getName() + " · " + fl.executionMode));
        // The signing screen restates the bribe's central terms (GUI-flow fix,
        // S1): on the R56 path the price and ask were typed in chat two steps
        // earlier — this is the review, so they are printed here. Keyed on
        // ENTRY, not on price > 0 (tail fix, 1.0.7): a deliberately typed
        // price of 0 is a term the signer chose, and it is restated too.
        if (fl.bribeFlow && fl.bribePriceEntered) {
            lore.add("§7Bribe price: §f" + fl.bribePrice + " §7— offered to the player (R56)");
            lore.add("§7Bribe ask: §f" + fl.bribeAsk);
        }
        // Access, restated at the signing (S3): requirement and holding together.
        var mine = factionOf(p);
        if (mine != null && fl.targetId != null) {
            SchemeMath.Access held = manager.accessOf(mine.id(), UUID.fromString(fl.targetId));
            SchemeMath.Access required = SchemeMath.requiredAccess(t);
            lore.add("§7Access in target: §f" + accessName(held) + " §7(needs " + accessName(required) + ")"
                    + (held.depth >= required.depth ? " §a(sufficient)" : " §c(INSUFFICIENT — signing will be refused)"));
        }
        inv.setItem(13, item(Material.PAPER, "§e" + fl.type + " §7vs §f" + fl.targetName, lore.toArray(new String[0])));
        act(p, inv, 11, item(Material.LIME_CONCRETE, "§aSIGN & START", "§7Deniability is outward-facing only — inside the faction, someone signed (§S2.4)"), "start-confirm");
        act(p, inv, 15, item(Material.RED_CONCRETE, "§cNot yet", "§7Back to the previous step — nothing is signed"), prevStep);
        p.openInventory(inv);
    }

    /** Riding-hunt page size: the 45-panel's content area (slots 0–35); the
     *  bottom row is controls (nav, blind, back, hint, stand-down-all). */
    private static final int HUNT_PAGE = 36;

    private void openHunt(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("HUNT", 45);
        begin(p, "HUNT", inv);
        // Paginated like every other list (GUI-flow fix, S8): the riding list
        // used to run unbounded over the fixed bottom-row buttons, silently
        // overwriting hunts — and past 40 entries, Back itself.
        List<SchemeRec> hunts = new ArrayList<>();
        for (SchemeRec r : manager.data().schemes)
            if (r.isHunt() && f.id().equals(r.schemerFaction) && r.active()) hunts.add(r);
        int pg = clampPage(page(p.getUniqueId(), "HUNT"), hunts.size(), HUNT_PAGE);
        setPage(p.getUniqueId(), "HUNT", pg);
        int slot = 0;
        for (SchemeRec r : hunts.subList(pg * HUNT_PAGE, Math.min(hunts.size(), (pg + 1) * HUNT_PAGE))) {
            act(p, inv, slot++, item(Material.COMPASS, "§eHunting: §f" + r.targetName,
                    "§7Posture: §f" + (r.blind ? "BLIND standing (x" + manager.settings().huntBlindCostMult + " cost, x"
                            + manager.settings().huntBlindPressureMult + " pressure)" : "Suspicion-backed"),
                    // Riding-day count (full-audit V1): the same datum the text hunt list prints.
                    "§7Day §f" + (long) r.progress + " §7riding",
                    "§7Upkeep: §f" + SchemeMath.huntUpkeep(r.blind, manager.settings()) + "/day"), "hunt-off:" + r.id);
        }
        act(p, inv, 36, item(Material.TARGET, "§eHunt a named suspect", "§7Pick the suspected schemer faction"), "nav:HUNT_TARGET");
        act(p, inv, 38, item(Material.ENDER_EYE, "§eHunt BLIND / unspecified", "§7Standing paranoia — lawful with no suspicion at all (R60)",
                "§7Presses every schemer, weaker and dearer"), "hunt-blind");
        pageNav(p, inv, "HUNT", pg, totalPages(hunts.size(), HUNT_PAGE), 37, 39);
        // Text twin: /schemes hunt off with no id (parity law — the bulk act exists in both legs).
        if (!hunts.isEmpty()) act(p, inv, 42, item(Material.BARRIER, "§cStand down ALL hunts",
                "§7Every riding hunt of your faction stands down at once — you'll be asked to confirm"), "hunt-off-all");
        // Slot 41, not 40 (full-audit V6): slot size−5 (40 in a 45-panel) is the reserved
        // Back slot begin() places. This paper is a non-click display — it carries no
        // slot action, so clicking it does nothing, exactly as its text says; at slot 40
        // it sat on Back's action while reading as an instruction, performing Back.
        inv.setItem(41, item(Material.PAPER, "§7Click a riding hunt above to stand it down — you'll be asked to confirm."));
        p.openInventory(inv);
    }

    private void openHuntTarget(Player p) {
        var mine = factionOf(p);
        Inventory inv = inv("Hunt Suspect", 54);
        begin(p, "HUNT_TARGET", inv);
        backTo(p, inv, "nav:HUNT");
        List<FactionsHook.FactionInfo> targets = new ArrayList<>();
        for (var tf : manager.factions().allFactions()) {
            if (mine != null && tf.id().equals(mine.id())) continue;
            targets.add(tf);
        }
        int pg = clampPage(page(p.getUniqueId(), "HUNT_TARGET"), targets.size(), PICK_PAGE);
        setPage(p.getUniqueId(), "HUNT_TARGET", pg);
        int slot = 0;
        for (var tf : targets.subList(pg * PICK_PAGE, Math.min(targets.size(), (pg + 1) * PICK_PAGE))) {
            boolean backed = manager.data().hasSuspicion(mine.id(), tf.id());
            act(p, inv, slot++, item(Material.SHIELD, "§e" + tf.name(),
                    backed ? "§aSuspicion-backed — full pressure" : "§7No suspicion record — this hunt rides blind (R60)"), "hunt-start:" + tf.id());
        }
        pageNav(p, inv, "HUNT_TARGET", pg, totalPages(targets.size(), PICK_PAGE), 45, 53);
        p.openInventory(inv);
    }

    private static final int SUSPICION_PAGE = 35;

    private void openSuspicion(Player p) {
        var f = factionOf(p);
        if (f == null) return;
        Inventory inv = inv("Incoming Suspicion", 45);
        begin(p, "SUSPICION", inv);
        List<SuspicionRec> all = manager.data().suspicionsOf(f.id());
        int pg = clampPage(page(p.getUniqueId(), "SUSPICION"), all.size(), SUSPICION_PAGE);
        setPage(p.getUniqueId(), "SUSPICION", pg);
        int slot = 0;
        for (SuspicionRec s : all.subList(pg * SUSPICION_PAGE, Math.min(all.size(), (pg + 1) * SUSPICION_PAGE))) {
            inv.setItem(slot++, item(Material.PAPER, "§eDay " + s.day + " — a " + s.schemeType + " scheme was discovered",
                    "§7The wound, not the hand: " + (s.suspectFaction == null ? "no schemer named" : "suspect on record"),
                    "§7Source: §f" + s.source));
        }
        if (manager.data().inoculated(f.id(), SchemesManager.today()))
            // Slot 41, not 40 (full-audit V6): slot size−5 (40 in a 45-panel) is the
            // reserved Back slot begin() places — a status display never overwrites it.
            inv.setItem(41, item(Material.SHIELD, "§aOfficer corps INOCULATED", "§7Sway exposure against your court is doubled (§S5)"));
        if (all.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7Nothing has been discovered against you.", "§7That is not the same as nothing running (§S0)."));
        pageNav(p, inv, "SUSPICION", pg, totalPages(all.size(), SUSPICION_PAGE), 36, 44);
        p.openInventory(inv);
    }

    /** Offers per page (GUI-flow fix, S12): one offer per ROW — the offer at
     *  the row's head, ACCEPT then REFUSE to its right, the plugin's one
     *  decision order (affirmative before negative, left to right). Three
     *  rows fit above the held-records area (27+). */
    private static final int BRIBE_OFFERS_PAGE = 3;
    private static final int BRIBE_HELD_PAGE = 17;

    public void openBribe(Player p) {
        // 54 slots (re-audit N2): the two record areas (offers rows 0–2, held records
        // 27–43) never reach the bottom row, which is RESERVED for controls — both
        // page navs and the Back arrow (slot 49, placed by begin) live there, so nav
        // drawn after the record loops can no longer overwrite a held record or Back.
        Inventory inv = inv("Overt Offers", 54);
        begin(p, "BRIBE", inv);
        List<SchemeRec> offers = manager.bribeOffersFor(p.getUniqueId());
        int opg = clampPage(page(p.getUniqueId(), "BRIBE_O"), offers.size(), BRIBE_OFFERS_PAGE);
        setPage(p.getUniqueId(), "BRIBE_O", opg);
        int orow = 0;
        for (SchemeRec r : offers.subList(opg * BRIBE_OFFERS_PAGE, Math.min(offers.size(), (opg + 1) * BRIBE_OFFERS_PAGE))) {
            act(p, inv, orow, item(Material.GOLD_INGOT, "§6Offer from " + r.schemerName,
                    "§7Price: §f" + r.bribePrice, "§7Ask: §f" + r.bribeAsk, "§7Your decision is a free act (R56)",
                    "§eClick for the full offer"), "bribe-view:" + r.id);
            act(p, inv, orow + 1, item(Material.LIME_CONCRETE, "§aACCEPT", "§7Take the price; the ask becomes your act — you'll confirm first"), "bribe-accept:" + r.id);
            act(p, inv, orow + 2, item(Material.RED_CONCRETE, "§cREFUSE", "§7Spends the scheme; you keep the record"), "bribe-refuse:" + r.id);
            orow += 9;
        }
        List<SchemeRec> held = manager.bribeRecordsHeldBy(p.getUniqueId());
        int hpg = clampPage(page(p.getUniqueId(), "BRIBE_H"), held.size(), BRIBE_HELD_PAGE);
        setPage(p.getUniqueId(), "BRIBE_H", hpg);
        int row = 27;
        for (SchemeRec r : held.subList(hpg * BRIBE_HELD_PAGE, Math.min(held.size(), (hpg + 1) * BRIBE_HELD_PAGE))) {
            act(p, inv, row++, item(Material.WRITTEN_BOOK, "§7Held record: " + r.schemerName + " (" + r.bribeState + ")",
                    "§7Report it and the approach becomes attributed fact in your court"), "bribe-report:" + r.id);
        }
        if (offers.isEmpty() && held.isEmpty()) inv.setItem(22, item(Material.PAPER, "§7No offers, no held records."));
        pageNav(p, inv, "BRIBE_O", opg, totalPages(offers.size(), BRIBE_OFFERS_PAGE), 45, 46);
        pageNav(p, inv, "BRIBE_H", hpg, totalPages(held.size(), BRIBE_HELD_PAGE), 52, 53);
        p.openInventory(inv);
    }

    /** The offer detail the panel's per-offer item opens (parity with the text list's inline price/ask/commands). */
    private void openBribeDetail(Player p, String id) {
        SchemeRec r = manager.data().schemeById(id);
        if (r == null || !p.getUniqueId().toString().equals(r.bribeTargetPlayer)) { openBribe(p); return; }
        Inventory inv = inv("Offer " + r.id, 27);
        begin(p, "BRIBE_DETAIL", inv);
        backTo(p, inv, "nav:BRIBE"); // back returns to the panel, not the hub
        inv.setItem(13, item(Material.GOLD_INGOT, "§6Offer from " + r.schemerName,
                "§7Scheme: §f" + r.id + " · " + r.type + " vs " + r.targetName,
                "§7Price: §f" + r.bribePrice, "§7Ask: §f" + r.bribeAsk,
                "§7State: §f" + r.bribeState,
                "§7Your decision is a free act (R56) — no one is told but the court you report to"));
        if ("OFFERED".equals(r.bribeState)) {
            act(p, inv, 11, item(Material.LIME_CONCRETE, "§aACCEPT", "§7Take the price; the ask becomes your act"), "bribe-accept:" + r.id);
            act(p, inv, 15, item(Material.RED_CONCRETE, "§cREFUSE", "§7Spends the scheme; you keep the record"), "bribe-refuse:" + r.id);
        }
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
                case "SCHEMES" -> { setPage(p.getUniqueId(), "SCHEMES", 0); openSchemes(p); }
                case "START_TYPE" -> openStartType(p);
                case "START_TARGET" -> { setPage(p.getUniqueId(), "START_TARGET", 0); openStartTarget(p); }
                case "START_OBJECT" -> { setPage(p.getUniqueId(), "START_OBJECT", 0); openStartObject(p); }
                case "START_ASSET" -> openStartAsset(p);
                case "START_MODE" -> openStartMode(p);
                case "HUNT" -> { setPage(p.getUniqueId(), "HUNT", 0); openHunt(p); }
                case "HUNT_TARGET" -> { setPage(p.getUniqueId(), "HUNT_TARGET", 0); openHuntTarget(p); }
                case "SUSPICION" -> { setPage(p.getUniqueId(), "SUSPICION", 0); openSuspicion(p); }
                case "BRIBE" -> { setPage(p.getUniqueId(), "BRIBE_O", 0); setPage(p.getUniqueId(), "BRIBE_H", 0); openBribe(p); }
                default -> openHub(p);
            }
            return;
        }
        if (action.startsWith("page:")) {
            String[] parts = action.split(":");
            if (parts.length == 3) {
                String key = parts[1];
                int delta = parts[2].startsWith("-") ? -1 : 1;
                setPage(p.getUniqueId(), key, page(p.getUniqueId(), key) + delta);
                switch (key) {
                    case "SCHEMES" -> openSchemes(p);
                    case "SUSPICION" -> openSuspicion(p);
                    case "START_TARGET" -> openStartTarget(p);
                    case "START_OBJECT" -> openStartObject(p);
                    case "HUNT" -> openHunt(p);
                    case "HUNT_TARGET" -> openHuntTarget(p);
                    default -> openBribe(p);
                }
            }
            return;
        }
        if (action.equals("confirm-yes")) {
            PendingConfirm c = pendingConfirms.remove(p.getUniqueId());
            if (c == null) { openHub(p); return; }
            dispatch(p, c.yesAction());
            return;
        }
        if (action.equals("confirm-no")) {
            PendingConfirm c = pendingConfirms.remove(p.getUniqueId());
            if (c == null) { openHub(p); return; }
            dispatch(p, c.returnAction());
            return;
        }
        if (action.startsWith("detail:")) { openDetail(p, action.substring(7)); return; }
        if (action.startsWith("abort:") && !action.startsWith("abort-confirm:")) {
            // Confirm first (GUI-flow fix, S4): starting a scheme routes through
            // a confirm screen; ending one irreversibly now does too.
            SchemeRec r = manager.data().schemeById(action.substring(6));
            if (r == null || f == null || !f.id().equals(r.schemerFaction)) { openSchemes(p); return; }
            openConfirm(p, new PendingConfirm("§cAbort " + r.id + "?",
                    new String[]{"§7" + r.type + " vs §f" + r.targetName,
                            "§7Progress is lost; a small exposure residue remains (§S1).",
                            "§7This cannot be undone."},
                    "ABORT IT", "abort-confirm:" + r.id, "detail:" + r.id));
            return;
        }
        if (action.startsWith("abort-confirm:")) {
            SchemeRec r = manager.data().schemeById(action.substring(14));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.abortScheme(r, p.getName()));
            openSchemes(p);
            return;
        }
        if (action.startsWith("execute:")) {
            SchemeRec r = manager.data().schemeById(action.substring(8));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) {
                // R59 gate enforced at the act (parity law): the same SchemeMath.mayExecute
                // predicate the text leg applies — authorizer or faction leader, no wider.
                if (SchemeMath.mayExecute(r.authorizerKey, p.getUniqueId().toString(), manager.isLeader(f, p.getUniqueId())))
                    p.sendMessage("§5[Schemes] " + manager.executeScheme(r, null));
                else
                    p.sendMessage("§c[Schemes] The execution act belongs to the scheme's authorizer (or your faction leader).");
            }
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
        if (action.equals("start-resume")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            resumeWizard(p, fl);
            return;
        }
        if (action.equals("start-reset")) {
            flows.put(p.getUniqueId(), new StartFlow());
            openStartType(p);
            return;
        }
        if (action.startsWith("start-type:")) {
            StartFlow fl = flows.computeIfAbsent(p.getUniqueId(), k -> new StartFlow());
            String newType = action.substring(11);
            // Changing the type mid-flow (GUI-flow fix, S7): the later picks
            // belonged to the old kind — they are cleared HERE, at the pick,
            // never silently carried into a different scheme.
            if (fl.type != null && !fl.type.equals(newType)) {
                fl.targetId = null; fl.targetName = null;
                fl.clearLaterPicks();
            }
            fl.type = newType;
            setPage(p.getUniqueId(), "START_TARGET", 0);
            openStartTarget(p);
            return;
        }
        if (action.startsWith("start-target:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            var tf = manager.factions().byId(UUID.fromString(action.substring(13)));
            if (tf == null) return;
            // Changing the target mid-flow (audit fix, 1.0.8): the later
            // picks were chosen against the OLD target — its officer, terms
            // typed for that officer — so they clear HERE, at the pick, with
            // the same treatment S7 gave a type change. Re-picking the SAME
            // target keeps the picks, exactly as re-picking the same object
            // keeps the bribe terms (1.0.7). Uniform across types: a
            // Fabricate claim key clears too, though claim keys are not
            // faction-bound — one rule, no per-type exceptions to drift.
            if (fl.targetId != null && !fl.targetId.equals(tf.id().toString())) fl.clearLaterPicks();
            fl.targetId = tf.id().toString();
            fl.targetName = tf.name();
            setPage(p.getUniqueId(), "START_OBJECT", 0);
            openStartObject(p);
            return;
        }
        if (action.equals("start-claim-here")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            fl.objectKey = claimKeyHere(p);
            fl.objectName = fl.objectKey;
            openStartAsset(p);
            return;
        }
        if (action.equals("start-claim-type")) {
            if (flows.get(p.getUniqueId()) == null) { openStartType(p); return; }
            p.closeInventory();
            armPrompt(p, "claimkey", "§5[Schemes] Type the claim key to forge (world:x:z) in chat. (Text twin: /schemes start fabricate <faction> <claim key>)");
            return;
        }
        if (action.startsWith("start-object:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            NotableRec n = manager.data().notableByKey(action.substring(13));
            if (n == null) return;
            // Refuse at the pick (GUI-flow fix, S2): the rows the picker labels
            // INVALID / IMMUNE no longer advance the wizard to a post-sign error.
            String refusal = SchemeMath.pickerObjectRefusal(SchemeMath.Type.valueOf(fl.type), n.isPlayer(),
                    SchemeMath.swayImmune(n.kinToAuthorizerLine, n.accreditedAmbassador, n.privilegedHostage));
            if (refusal != null) {
                p.sendMessage("§c[Schemes] " + refusal);
                openStartObject(p);
                return;
            }
            // Terms belong to the target they were typed for (tail fix,
            // 1.0.7): picking a DIFFERENT object clears the bribe terms
            // and their completion state; re-picking the same player
            // keeps what was entered, and only the steps still owed
            // are re-asked.
            if (!n.key.equals(fl.objectKey)) fl.clearBribeTerms();
            fl.objectKey = n.key;
            fl.objectName = n.name;
            fl.bribeFlow = n.isPlayer() && "SWAY".equals(fl.type);
            if (fl.bribeFlow) {
                armBribePrompt(p, fl);
                return;
            }
            openStartAsset(p);
            return;
        }
        if (action.startsWith("start-asset:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            fl.assetKind = action.substring(12);
            fl.assetChosen = true;
            openStartMode(p);
            return;
        }
        if (action.startsWith("start-mode:")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null) { openStartType(p); return; }
            fl.executionMode = action.substring(11);
            fl.modeChosen = true;
            openStartConfirm(p);
            return;
        }
        if (action.equals("start-confirm")) {
            StartFlow fl = flows.get(p.getUniqueId());
            if (fl == null || f == null) { openStartType(p); return; }
            // Re-judged at the committing click (tail fix, 1.0.7): even a
            // stale signing screen cannot sign a bribe whose price or ask
            // was never entered — the click routes back to the owed step.
            if (fl.bribeFlow && ChatPrompt.bribePromptOwed(fl.bribePriceEntered, fl.bribeAskEntered) != null) {
                p.sendMessage("§c[Schemes] The bribe's terms aren't finished — a bribe is never signed on a price or an ask that was never entered.");
                armBribePrompt(p, fl);
                return;
            }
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
        if (action.startsWith("hunt-off:") && !action.startsWith("hunt-off-confirm:")) {
            // Confirm first (GUI-flow fix, S5): the riding-hunt card reads as a
            // status display; standing a hunt down is an act, so it confirms.
            SchemeRec r = manager.data().schemeById(action.substring(9));
            if (r == null || f == null || !f.id().equals(r.schemerFaction)) { openHunt(p); return; }
            openConfirm(p, new PendingConfirm("§cStand down this hunt?",
                    new String[]{"§7Hunting: §f" + r.targetName,
                            "§7Posture: §f" + (r.blind ? "BLIND standing" : "Suspicion-backed") + " · day " + (long) r.progress + " riding",
                            "§7The hunt ends and its upkeep stops. It can be started again."},
                    "STAND IT DOWN", "hunt-off-confirm:" + r.id, "nav:HUNT"));
            return;
        }
        if (action.startsWith("hunt-off-confirm:")) {
            SchemeRec r = manager.data().schemeById(action.substring(17));
            if (r != null && f != null && f.id().equals(r.schemerFaction)) p.sendMessage("§5[Schemes] " + manager.abortScheme(r, p.getName()));
            openHunt(p);
            return;
        }
        if (action.equals("hunt-off-all")) {
            if (f == null) { openHunt(p); return; }
            long riding = manager.data().schemes.stream()
                    .filter(r -> r.isHunt() && r.active() && f.id().equals(r.schemerFaction)).count();
            if (riding == 0) { openHunt(p); return; }
            openConfirm(p, new PendingConfirm("§cStand down ALL hunts?",
                    new String[]{"§7" + riding + " riding hunt(s) of your faction stand down at once.",
                            "§7Their upkeep stops. Each can be started again."},
                    "STAND THEM ALL DOWN", "hunt-off-all-confirm", "nav:HUNT"));
            return;
        }
        if (action.equals("hunt-off-all-confirm")) {
            // Text twin: /schemes hunt off with no id — the same abortScheme calls, one per riding hunt.
            if (f != null) {
                for (SchemeRec r : new ArrayList<>(manager.data().schemes))
                    if (r.isHunt() && r.active() && f.id().equals(r.schemerFaction)) manager.abortScheme(r, p.getName());
                p.sendMessage("§5[Schemes] All hunts stood down.");
            }
            openHunt(p);
            return;
        }
        if (action.startsWith("bribe-view:")) { openBribeDetail(p, action.substring(11)); return; }
        if (action.startsWith("bribe-accept:") && !action.startsWith("bribe-accept-confirm:")) {
            // Confirm first (GUI-flow fix, S6): accepting spends the ask on the
            // player — the confirm restates price and ask before it commits.
            SchemeRec r = manager.data().schemeById(action.substring(13));
            if (r == null || !"OFFERED".equals(r.bribeState)) { openBribe(p); return; }
            openConfirm(p, new PendingConfirm("§6Accept this offer?",
                    new String[]{"§7From: §f" + r.schemerName,
                            "§7Price: §f" + r.bribePrice,
                            "§7Ask: §f" + r.bribeAsk + " §7— the ask becomes your act (R56)"},
                    "ACCEPT", "bribe-accept-confirm:" + r.id, "bribe-view:" + r.id));
            return;
        }
        if (action.startsWith("bribe-accept-confirm:")) {
            SchemeRec r = manager.data().schemeById(action.substring(21));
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

    /**
     * Chat steps (GUI-flow fix, L1/S9). An armed prompt consumes exactly one
     * message, inside its window. An expired prompt consumes NOTHING — the
     * event is left alone and the message posts as ordinary chat. Cancel
     * returns the player to the panel the step came from. An unrecognized
     * bribe ask re-prompts (it used to default silently to DEFECT).
     */
    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        PendingPrompt prompt = pendingPrompts.get(e.getPlayer().getUniqueId());
        if (prompt == null) return;
        if (ChatPrompt.expired(prompt.armedAt(), System.currentTimeMillis())) {
            pendingPrompts.remove(e.getPlayer().getUniqueId());
            return; // the window lapsed: this message is just chat again
        }
        pendingPrompts.remove(e.getPlayer().getUniqueId());
        e.setCancelled(true);
        Player p = e.getPlayer();
        String msg = e.getMessage() == null ? "" : e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> handlePrompt(p, prompt.mode(), msg));
    }

    private void handlePrompt(Player p, String mode, String msg) {
        if (ChatPrompt.isCancel(msg)) {
            p.sendMessage("§7[Schemes] Input cancelled — nothing was entered.");
            // Back to the panel the step came from: the claim key was armed
            // from the Fabricate claim panel and the bribe steps from the
            // person picker — both ARE the object step (audit fix, 1.0.8:
            // claimkey used to land one step too far back, on the target
            // picker, and made the player re-click their target to return
            // to the panel they had cancelled out of).
            switch (mode) {
                case "claimkey", "bribeprice", "bribeask" -> openStartObject(p);
                default -> openHub(p);
            }
            return;
        }
        StartFlow fl = flows.get(p.getUniqueId());
        if (fl == null) { openStartType(p); return; }
        switch (mode) {
            case "claimkey" -> { fl.objectKey = msg; fl.objectName = msg; openStartAsset(p); }
            case "bribeprice" -> {
                double price;
                try { price = Double.parseDouble(msg); }
                catch (NumberFormatException ex) {
                    p.sendMessage("§c[Schemes] That was not a number — try again, or 'cancel'. Nothing was entered.");
                    armPrompt(p, "bribeprice", "§5[Schemes] Type the offer price for the bribe (R56).");
                    return;
                }
                // Sanity at the step (audit fix, 1.0.8): parseDouble accepts
                // "NaN", "Infinity" and negatives — the shared rule refuses
                // them here with a re-prompt, and again at signing in the
                // manager, so no leg can carry a nonsense price through.
                String priceError = SchemeMath.bribePriceError(price);
                if (priceError != null) {
                    p.sendMessage("§c[Schemes] " + priceError + " Try again, or 'cancel'. Nothing was entered.");
                    armPrompt(p, "bribeprice", "§5[Schemes] Type the offer price for the bribe (R56).");
                    return;
                }
                fl.bribePrice = price;
                fl.bribePriceEntered = true;
                // On to the step still owed (tail fix, 1.0.7): the ask
                // prompt, or — if the ask was already entered — straight
                // to the asset step. Completed steps are not re-asked.
                armBribePrompt(p, fl);
            }
            case "bribeask" -> {
                String ask = ChatPrompt.parseBribeAsk(msg);
                if (ask == null) {
                    p.sendMessage("§c[Schemes] I don't know that ask — type DEFECT, STAND_DOWN or LISTENING_POST, or 'cancel'. Nothing was chosen.");
                    armPrompt(p, "bribeask", "§5[Schemes] The bribe ask: type DEFECT, STAND_DOWN or LISTENING_POST.");
                    return;
                }
                fl.bribeAsk = ask;
                fl.bribeAskEntered = true;
                openStartAsset(p);
            }
            default -> openHub(p);
        }
    }

    /** Nothing armed survives a relog (GUI-flow fix, L1): prompts, wizard
     *  flows and pending confirmations are all session state. */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        pendingPrompts.remove(u);
        pendingConfirms.remove(u);
        flows.remove(u);
    }
}
