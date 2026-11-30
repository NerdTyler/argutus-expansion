package com.argutus.blockades.gui;

import com.argutus.blockades.BlockadesManager;
import com.argutus.blockades.hook.FactionsHook;
import com.argutus.blockades.hook.NpcsHook;
import com.argutus.blockades.logic.BlockadeMath;
import com.argutus.blockades.model.BlockadeRecord;
import com.argutus.blockades.model.BuyoffOffer;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /blockade GUI hub (SPEC B11 + the INTERFACE LAW). The spec homes
 * this panel inside the /f WAR PANEL ("no new hub; blockades are
 * war state and live where war lives"); as a standalone plugin this
 * hub is that war-panel BLOCKADES section, rendered whole: OURS,
 * THEIRS (fogged enemy bands), the COMMIT flow (war picker -> port
 * picker with B2 greys + reasons -> ship multi-picker -> the B3
 * confirm screen with the full bill), the OFFERS inbox, and the
 * R72 RUNNER panel. Every button has a /blockade text twin with the
 * same manager call behind it (see ACTIONS - the parity test holds
 * both surfaces to this list).
 *
 * Structure mirrors JusticeHub/CrownHub: title prefix, viewOf /
 * slotActions maps, begin()/act() helpers, chat capture for the
 * buy-off amount. All state changes go through BlockadesManager.
 *
 * 1.0.8 GUI-flow fixes: BREAK opens a stakes/confirm screen (L1);
 * buy-off and run chat entries are visibly ARMED, expire, cancel
 * back into the GUI, and land on a CONFIRM screen before anything
 * is sent or resolved (L2); the runner panel's words match its
 * instant-roll mechanics (L3); outgoing offers can be retracted
 * (S6, riding the offers inbox on both legs); ship pickers gain
 * Back (S1), detail Back returns to its list (S2), ours/theirs
 * gain empty states (S3), execute buttons grey at zero picks (S4),
 * and the commit confirm's exit returns to the ship picker with
 * the picks kept (S5).
 */
public final class BlockadesHub implements Listener {
    private static final String T = "§8Argutus Blockades";

    /** Player-facing functions - the parity contract shared with BlockadeCommand.SUBCOMMANDS. */
    public static final List<String> ACTIONS = List.of(
            "list", "commit", "reinforce", "recall", "break", "buyoff", "offers", "run", "contribute", "withdraw");

    /** Entries per list page (V8: lists page honestly instead of silently truncating at 45). */
    static final int PAGE_SIZE = 45;

    private final BlockadesManager manager;
    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();

    /**
     * 1.0.8 (L2): an armed chat entry - what it feeds, and when it
     * dies. The wave CHAT-CAPTURE pattern: the arming message names
     * the state, the CANCEL word and the expiry; an expired entry
     * never eats a chat message; a quit clears it, so nothing armed
     * survives a relog; a valid entry lands on a CONFIRM screen -
     * the chat line itself commits nothing.
     */
    private record PendingInput(String kind, long expiresAtMillis) {}
    private record BuyoffDraft(String recordId, double amount) {}
    private record RunDraft(String portId, double cargo, int tier) {}

    static final long INPUT_TTL_MILLIS = 60_000;

    private final Map<UUID, PendingInput> pendingInput = new HashMap<>();
    private final Map<UUID, BuyoffDraft> buyoffDraft = new HashMap<>();
    private final Map<UUID, RunDraft> runDraft = new HashMap<>();

    /** The one cancel word for every armed entry: the whole trimmed message, case-insensitive. */
    static boolean isCancelWord(String text) {
        return text != null && text.trim().equalsIgnoreCase("cancel");
    }

    static boolean inputExpired(long expiresAtMillis, long nowMillis) {
        return nowMillis > expiresAtMillis;
    }

    /**
     * L1: the BREAK outcome range across the fogged fleet band
     * (B11) - the confirm screen quotes outcomes, never the exact
     * enemy hull count the fog withholds. {best, worst} over the
     * band's low/high ends, the same ±40% fog the theirs list shows.
     */
    static BlockadeMath.BreakOutcome[] breakOutcomeBand(int breakerShips, int blockaderShips, double presenceBonus) {
        int ships = Math.max(1, blockaderShips);
        int lo = Math.max(1, (int) Math.floor(ships * 0.6));
        int hi = Math.max(lo, (int) Math.ceil(ships * 1.4));
        return new BlockadeMath.BreakOutcome[]{
                BlockadeMath.breakOutcome(breakerShips, lo, presenceBonus),
                BlockadeMath.breakOutcome(breakerShips, hi, presenceBonus)};
    }

    static String breakOutcomeLabel(BlockadeMath.BreakOutcome o) {
        return switch (o) {
            case BROKEN -> "BROKEN - the harbor opens";
            case COSTLY_DRAW -> "COSTLY DRAW - the blockade lifts, your breaker fleet mauled";
            case REPELLED -> "REPELLED - the blockade stands";
        };
    }

    /**
     * 1.0.9 (GUI-flow re-audit NEW-1): the B10 dispatch gate, named
     * ON the break stakes screen. The manager refuses anyone who
     * is not the leader or a command-rank officer, and the screen
     * that asks for the confirming click says so up front - a
     * non-officer learns it here, not from the refusal after
     * CONFIRM. Rendered on the stakes screen's header, so it
     * shows whether or not a fleet is berthed.
     */
    static final String BREAK_GATE_LORE =
            "§7Dispatch (B10): only your leader or a command-rank officer may confirm a break.";

    /**
     * 1.0.9 (GUI-flow re-audit NEW-2): an armed buy-off's target is
     * gone when the record has vanished or closed (lifted, broken,
     * bought off by a factionmate) while the entry sat armed. The
     * chat line was already eaten, so the branch must speak and
     * hand back a panel - never return in silence.
     */
    static boolean buyoffTargetGone(BlockadeRecord r) {
        return recordGone(r);
    }

    /**
     * 1.0.10 (shipped-code audit NEW-2): the ONE "that row is dead"
     * judgement - a record is gone for navigation when it has
     * vanished from the store or closed (war ended, daily cycle,
     * a buy-off landed) since the list rendered it. Closed records
     * persist in the store, so absence alone is not the test; the
     * row doors (detail / theirdetail / pooldetail / breakconfirm)
     * judge through here exactly as the armed buy-off does.
     */
    static boolean recordGone(BlockadeRecord r) {
        return r == null || !r.open();
    }

    /** 1.0.10 (audit NEW-2): the stale-row answer - spoken, never a silent no-op. */
    private void staleRow(Player p) {
        p.sendMessage("§c[Blockades] That blockade is gone.");
    }

    /** The presence the break handler sails with - ONE expression, so the confirm screen quotes what execution uses. */
    private static boolean leaderSails(FactionsHook.FactionInfo f, Player p) {
        return f.id().equals(f.leader()) || p.getUniqueId().equals(f.leader());
    }
    private final Map<UUID, Integer> pageOf = new HashMap<>();
    // Commit-flow scratch state.
    private final Map<UUID, UUID> pickTarget = new HashMap<>();
    private final Map<UUID, String> pickPort = new HashMap<>();
    private final Map<UUID, List<String>> pickShips = new HashMap<>();
    // Reinforce-flow scratch state (V1).
    private final Map<UUID, String> reinfId = new HashMap<>();
    // Pool-flow scratch state (V4/R69): pooled flag on the commit confirm, and the pool being contributed to.
    private final Map<UUID, Boolean> pickPooled = new HashMap<>();
    private final Map<UUID, String> contribId = new HashMap<>();

    static int pageCount(int total) { return Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE); }

    /**
     * N2: actions that re-render the SAME view in place keep the
     * player's page - paging itself, and the ship toggles that redraw
     * the picker being paged. Every other action is a flow transition
     * (a new view/purpose) and handle() resets the page to the first,
     * so a chained picker never opens mid-list on a carried index.
     */
    static boolean keepsPage(String action) {
        return action.startsWith("page:") || action.startsWith("ship:")
                || action.startsWith("rship:") || action.startsWith("cship:");
    }

    static <T> List<T> pageSlice(List<T> all, int page) {
        int p = Math.min(Math.max(0, page), pageCount(all.size()) - 1);
        int from = p * PAGE_SIZE;
        return all.subList(from, Math.min(all.size(), from + PAGE_SIZE));
    }

    private int page(Player p, int total) {
        return Math.min(Math.max(0, pageOf.getOrDefault(p.getUniqueId(), 0)), pageCount(total) - 1);
    }

    /** Prev/next bar for list views (slots 45/47/53; 49 stays Back). Renders only when the list overflows one page. */
    private void pageBar(Player p, int total) {
        if (total <= PAGE_SIZE) return;
        int pg = page(p, total);
        if (pg > 0) act(p, 45, "page:prev", item(Material.ARROW, "§7Previous page"));
        act(p, 47, "noop", item(Material.PAPER, "§7Page " + (pg + 1) + " of " + pageCount(total),
                "§7" + total + " entries - nothing is hidden (V8)."));
        if (pg < pageCount(total) - 1) act(p, 53, "page:next", item(Material.ARROW, "§7Next page"));
    }

    public BlockadesHub(BlockadesManager manager) { this.manager = manager; }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) meta.setLore(List.of(lore));
            it.setItemMeta(meta);
        }
        return it;
    }

    private void begin(Player p, String view, int size) {
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
        Inventory inv = Bukkit.createInventory(null, size, T);
        p.openInventory(inv);
    }

    private void act(Player p, int slot, String action, ItemStack it) {
        slotActions.get(p.getUniqueId()).put(slot, action);
        p.getOpenInventory().getTopInventory().setItem(slot, it);
    }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    // ------------------------------------------------------------ hub

    public void openHub(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        begin(p, "hub", 27);
        if (f == null) {
            act(p, 13, "noop", item(Material.BARRIER, "§cYou are not in a faction",
                    "§7A blockade is war state - it needs a faction at war (B1/B2).",
                    "§7Running one does not (B9) - the runner panel below is open to neutrals."));
            act(p, 22, "view:run", item(Material.OAK_BOAT, "§eRun a blockade (R72)",
                    "§7Stake cargo on an interception roll at a blockaded port - resolved the",
                    "§7moment you confirm: through pays the scarcity premium; caught costs",
                    "§7the cargo, the hull, and your freedom (POW + smuggling case)."));
            return;
        }
        List<BlockadeRecord> ours = manager.data().openBy(f.id());
        List<BlockadeRecord> theirs = manager.data().openAgainst(f.id());
        act(p, 10, "view:ours", item(Material.IRON_SWORD, "§eOur blockades (" + ours.size() + ")",
                "§7Fleets we have stationed off enemy ports."));
        act(p, 12, "view:theirs", item(Material.SHIELD, "§eBlockades against us (" + theirs.size() + ")",
                "§7Enemy fleets closing our ports - break or buy off."));
        act(p, 14, "commit:war", item(Material.COMPASS, "§aCommit a blockade",
                "§7War picker -> port picker -> ships -> the full bill, before you confirm (B3)."));
        act(p, 16, "view:offers", item(Material.GOLD_INGOT, "§eBuy-off offers",
                "§7The standing offers inbox - acceptance is always a free act (R68)."));
        act(p, 20, "view:pools", item(Material.BEACON, "§eCoalition pools (R69)",
                "§7Pooled blockades in our wars - add your hulls, or withdraw them at will."));
        act(p, 22, "view:run", item(Material.OAK_BOAT, "§eRun a blockade (R72)",
                "§7Stake cargo on an interception roll at a blockaded port - resolved the",
                "§7moment you confirm: through pays the scarcity premium; caught costs",
                "§7the cargo, the hull, and your freedom (POW + smuggling case)."));
    }

    private void openOurs(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "ours", 54);
        List<BlockadeRecord> all = manager.data().openBy(f.id());
        int slot = 0;
        for (BlockadeRecord r : pageSlice(all, page(p, all.size()))) {
            double e = manager.effectivenessOf(r);
            act(p, slot++, "detail:" + r.id, item(Material.MAP, "§e" + r.targetPortName + " §7(" + manager.nameOf(r.targetFaction) + ")",
                    "§7State: " + r.state + (("TRANSIT".equals(r.state)) ? " - arrives day " + r.arrivalDay : ""),
                    "§7Ships: " + r.fundedShips() + "/" + r.ships.size() + (r.pooled ? " (pooled - R69)" : ""),
                    "§7Effectiveness today: " + String.format(Locale.US, "%.2f", e),
                    "§7Upkeep/day: " + String.format(Locale.US, "%.0f", BlockadeMath.upkeepFor(r.fundedTiers(), manager.upkeepPerShip())),
                    "§aClick: reinforce / recall options"));
        }
        // S3: an empty list explains itself, like every other panel.
        if (all.isEmpty()) act(p, 13, "noop", item(Material.PAPER, "§7No blockades of ours",
                "§7Your faction stations no blockade fleet. Commit one from the hub."));
        pageBar(p, all.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openTheirs(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "theirs", 54);
        List<BlockadeRecord> all = manager.data().openAgainst(f.id());
        int slot = 0;
        // 1.0.11: the choked capacity of a port is computed once per
        // render, not once per row - effectiveCapacity re-scans the
        // port's open blockades and re-reads effectiveness for each,
        // and several records can close the same port (B2: separate
        // wars). Same inputs, same value; only the repeats are gone.
        Map<String, Double> chokedByPort = new HashMap<>();
        for (BlockadeRecord r : pageSlice(all, page(p, all.size()))) {
            NpcsHook.PortInfo port = manager.npcs().portById(r.targetPortId);
            double base = port == null ? 0 : port.capacity();
            double eff = chokedByPort.computeIfAbsent(r.targetPortId, portId -> manager.effectiveCapacity(portId, base));
            act(p, slot++, "theirdetail:" + r.id, item(Material.BARRIER, "§c" + r.targetPortName + " §7closed by " + manager.nameOf(r.blockader),
                    "§7Our choked capacity: " + String.format(Locale.US, "%.0f", eff) + " of " + String.format(Locale.US, "%.0f", base),
                    "§7Enemy fleet: " + BlockadeMath.foggedFleetBand(r.fundedShips(), 0.4) + " hulls (fogged - B11)",
                    "§aClick: BREAK or OFFER BUY-OFF"));
        }
        // S3: an empty list explains itself, like every other panel.
        if (all.isEmpty()) act(p, 13, "noop", item(Material.PAPER, "§7No blockades against us",
                "§7No enemy fleet closes your ports - the harbor is open."));
        pageBar(p, all.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openDetail(Player p, BlockadeRecord r, boolean ours) {
        begin(p, ours ? "detail" : "theirdetail", 27);
        act(p, 4, "noop", item(Material.MAP, "§e" + r.targetPortName,
                "§7War " + r.warId + " - state " + r.state));
        if (ours) {
            act(p, 11, "reinforce:" + r.id, item(Material.ANVIL, "§aREINFORCE", "§7Pick berthed hulls to add - same manager call as /blockade reinforce (B11)."));
            act(p, 15, "recall:" + r.id, item(Material.RED_BANNER, "§cRECALL", "§7Free and dishonorless (B8.3). Upkeep stops today."));
        } else {
            act(p, 11, "breakconfirm:" + r.id, item(Material.IRON_SWORD, "§aBREAK BLOCKADE",
                    "§7See the stakes first: the hulls committed, the fogged odds,",
                    "§7then confirm - the operation resolves instantly (B8.1)."));
            act(p, 15, "buyoff:" + r.id, item(Material.GOLD_INGOT, "§eOFFER BUY-OFF",
                    "§7Name the indemnity in chat, then CONFIRM it on the next screen",
                    "§7before anything is sent. They may refuse (R68)."));
        }
        // S2: Back returns to the list this detail was opened from.
        act(p, 22, ours ? "view:ours" : "view:theirs", item(Material.ARROW, "§7Back"));
    }

    /**
     * L1: the BREAK stakes screen - the commit flow's B3 discipline
     * applied to the one action that can lose ships. Names every
     * hull committed (ALL berthed armed hulls, as the manager call
     * has always sailed), states that resolution is instant combat,
     * and quotes the outcome range across the fogged band (B11) -
     * never the exact enemy count.
     */
    private void openBreakConfirm(Player p, BlockadeRecord r) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "break-confirm", 27);
        List<NpcsHook.ShipInfo> ships = manager.npcs().berthedArmedShips(f.id());
        act(p, 4, "noop", item(Material.BARRIER, "§c" + r.targetPortName + " §7closed by " + manager.nameOf(r.blockader),
                "§7War " + r.warId + " - state " + r.state,
                "§7Enemy fleet: " + BlockadeMath.foggedFleetBand(r.fundedShips(), 0.4) + " hulls (fogged - B11)",
                BREAK_GATE_LORE));
        if (ships.isEmpty()) {
            act(p, 13, "noop", item(Material.GRAY_DYE, "§7BREAK BLOCKADE - no fleet",
                    "§cYou have no berthed armed hulls - a break with no fleet is a foregone repulse.",
                    "§7Berth an armed fleet first, then come back."));
        } else {
            List<String> names = new ArrayList<>();
            for (NpcsHook.ShipInfo s : ships) names.add(s.name() + " (tier " + s.tier() + ")");
            double presence = BlockadeMath.presenceBonus(leaderSails(f, p), false);
            BlockadeMath.BreakOutcome[] band = breakOutcomeBand(ships.size(), r.fundedShips(), presence);
            List<String> lore = new ArrayList<>();
            lore.add("§7Hulls committed: ALL " + ships.size() + " berthed armed hulls - " + String.join(", ", names));
            lore.add("§7This resolves INSTANTLY as combat (B8.1) - no sailing, no recall once committed.");
            lore.add("§7Outcomes: BROKEN (the harbor opens) · COSTLY DRAW (it lifts, your fleet mauled) · REPELLED (it stands).");
            if (band[0] == band[1]) lore.add("§7Across the whole sighted band: " + breakOutcomeLabel(band[0]) + ".");
            else lore.add("§7Across the sighted band: " + breakOutcomeLabel(band[0]) + " at best, " + breakOutcomeLabel(band[1]) + " at worst.");
            if (presence > 0) lore.add("§7Your presence strengthens the attempt (B8.1 presence).");
            lore.add("§aClick: dispatch the operation.");
            act(p, 13, "do-break:" + r.id, item(Material.EMERALD, "§cCONFIRM - BREAK THE BLOCKADE", lore.toArray(new String[0])));
        }
        act(p, 22, "theirdetail:" + r.id, item(Material.ARROW, "§7Back"));
    }

    // ------------------------------------------------------------ commit flow (B3/B11)

    private void openWarPicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "commit-war", 54);
        List<UUID> enemies = new ArrayList<>();
        for (FactionsHook.WarInfo w : manager.factions().wars()) {
            if (!w.active()) continue;
            UUID other = f.id().equals(w.a()) ? w.b() : f.id().equals(w.b()) ? w.a() : null;
            if (other != null) enemies.add(other);
        }
        int slot = 0;
        for (UUID other : pageSlice(enemies, page(p, enemies.size()))) {
            act(p, slot++, "war:" + other, item(Material.IRON_SWORD, "§eWar with " + manager.nameOf(other),
                    "§7Pick the enemy - its ports come next."));
        }
        if (enemies.isEmpty()) act(p, 13, "noop", item(Material.BARRIER, "§cNo declared wars",
                "§7" + BlockadeMath.R_NO_WAR));
        pageBar(p, enemies.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openPortPicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        UUID target = pickTarget.get(p.getUniqueId());
        if (f == null || target == null) { openHub(p); return; }
        begin(p, "commit-port", 54);
        List<NpcsHook.PortInfo> ports = manager.npcs().portsOf(target);
        int slot = 0;
        if (ports.isEmpty()) {
            act(p, 13, "noop", item(Material.BARRIER, "§cNo ports",
                    "§7" + BlockadeMath.R_NO_PORT));
        }
        for (NpcsHook.PortInfo port : pageSlice(ports, page(p, ports.size()))) {
            String home = manager.npcs().homePortId(f.id());
            boolean sea = !home.isEmpty() && manager.npcs().seaConnected(home, port.id());
            if (sea) act(p, slot++, "port:" + port.id(), item(Material.COMPASS, "§a" + port.name(),
                    "§7Capacity " + String.format(Locale.US, "%.0f", port.capacity()) + " - pick this port."));
            else act(p, slot++, "noop", item(Material.GRAY_DYE, "§8" + port.name(),
                    "§c" + BlockadeMath.R_NO_SEA));
        }
        pageBar(p, ports.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openShipPicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "commit-ships", 54);
        List<NpcsHook.ShipInfo> ships = manager.npcs().berthedArmedShips(f.id());
        List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        int slot = 0;
        if (ships.isEmpty()) act(p, 13, "noop", item(Material.BARRIER, "§cNo fleet", "§7" + BlockadeMath.R_NO_FLEET));
        for (NpcsHook.ShipInfo s : pageSlice(ships, page(p, ships.size()))) {
            boolean on = picked.contains(s.id());
            act(p, slot++, "ship:" + s.id(), item(on ? Material.LIME_DYE : Material.OAK_BOAT,
                    (on ? "§a" : "§e") + s.name() + " §7(tier " + s.tier() + (s.mercenary() ? ", fleet-service" : "") + ")",
                    "§7Click to " + (on ? "remove" : "commit") + " this hull."));
        }
        pageBar(p, ships.size());
        // S1: a way back that is not Esc - slot 48, beside the proceed button.
        act(p, 48, "back:ports", item(Material.ARROW, "§7Back"));
        // S4: no bill for an empty fleet - the proceed button explains itself until a hull is picked.
        if (picked.isEmpty()) act(p, 49, "noop", item(Material.GRAY_DYE, "§7Review the bill (B3 confirm)",
                "§cPick at least one hull first."));
        else act(p, 49, "confirm", item(Material.EMERALD, "§aReview the bill (B3 confirm)"));
    }

    /** V1: the reinforce ship picker - the commit picker's twin, pointed at manager.reinforce. */
    private void openReinforcePicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        BlockadeRecord r = reinfId.containsKey(p.getUniqueId()) ? manager.data().byId(reinfId.get(p.getUniqueId())) : null;
        if (f == null || r == null) { openHub(p); return; }
        begin(p, "reinforce-ships", 54);
        List<NpcsHook.ShipInfo> ships = manager.npcs().berthedArmedShips(f.id());
        List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        int slot = 0;
        // 1.0.11: committed ids collected once per render instead of
        // a stream scan of the record's ships for every berthed row.
        Set<String> committedIds = new HashSet<>();
        for (BlockadeRecord.ShipCommit c : r.ships) committedIds.add(c.shipId);
        if (ships.isEmpty()) act(p, 13, "noop", item(Material.BARRIER, "§cNo fleet", "§7" + BlockadeMath.R_NO_FLEET));
        for (NpcsHook.ShipInfo s : pageSlice(ships, page(p, ships.size()))) {
            boolean committed = committedIds.contains(s.id());
            if (committed) {
                act(p, slot++, "noop", item(Material.GRAY_DYE, "§8" + s.name() + " §7(tier " + s.tier() + ")",
                        "§7Already on station off " + r.targetPortName + "."));
            } else {
                boolean on = picked.contains(s.id());
                act(p, slot++, "rship:" + s.id(), item(on ? Material.LIME_DYE : Material.OAK_BOAT,
                        (on ? "§a" : "§e") + s.name() + " §7(tier " + s.tier() + (s.mercenary() ? ", fleet-service" : "") + ")",
                        "§7Click to " + (on ? "remove" : "add") + " this hull."));
            }
        }
        pageBar(p, ships.size());
        // S1: a way back that is not Esc - slot 48, beside the proceed button.
        act(p, 48, "back:reinfdetail", item(Material.ARROW, "§7Back"));
        // S4: the execute button explains itself until a hull is picked.
        if (picked.isEmpty()) act(p, 49, "noop", item(Material.GRAY_DYE, "§7REINFORCE with the picked hulls",
                "§cPick at least one hull first."));
        else act(p, 49, "do-reinforce", item(Material.EMERALD, "§aREINFORCE with the picked hulls"));
    }

    /** V4/R69: open coalition pools in wars our faction fights - the join/withdraw panel. */
    private List<BlockadeRecord> poolsFor(FactionsHook.FactionInfo f) {
        List<BlockadeRecord> out = new ArrayList<>();
        for (BlockadeRecord r : manager.data().blockades) {
            if (!r.open() || !r.pooled || r.blockader.equals(f.id())) continue;
            var war = manager.factions().warBetween(f.id(), r.targetFaction);
            if (war != null && war.warId().equals(r.warId)) out.add(r);
        }
        return out;
    }

    private void openPools(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "pools", 54);
        List<BlockadeRecord> all = poolsFor(f);
        int slot = 0;
        for (BlockadeRecord r : pageSlice(all, page(p, all.size()))) {
            boolean contributing = r.contributors().contains(f.id());
            act(p, slot++, "pooldetail:" + r.id, item(Material.BEACON, "§ePool off " + r.targetPortName
                            + " §7(issued by " + manager.nameOf(r.blockader) + ")",
                    "§7Pooled hulls: " + r.fundedShips() + "/" + r.ships.size() + " from " + r.contributors().size() + " ally fleets",
                    contributing ? "§aYour hulls are in this pool - click to add more or withdraw them."
                            : "§aClick: add your hulls to the pool (R69)."));
        }
        if (all.isEmpty()) act(p, 13, "noop", item(Material.PAPER, "§7No coalition pools",
                "§7No ally has opened a pool in a war we fight. Open one from the commit confirm screen."));
        pageBar(p, all.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openPoolDetail(Player p, BlockadeRecord r) {
        FactionsHook.FactionInfo f = factionOf(p);
        begin(p, "pooldetail", 27);
        boolean contributing = f != null && r.contributors().contains(f.id());
        act(p, 4, "noop", item(Material.BEACON, "§ePool off " + r.targetPortName,
                "§7Issued by " + manager.nameOf(r.blockader) + " - war " + r.warId + ", state " + r.state,
                "§7Pooled hulls: " + r.fundedShips() + "/" + r.ships.size(),
                "§7Upkeep splits by hull - each ally funds its own ships (R69)."));
        act(p, 11, "contribute:" + r.id, item(Material.ANVIL, "§aCONTRIBUTE HULLS",
                "§7Pick your berthed hulls to add to the pool - same B10 rank gate as reinforce."));
        if (contributing) act(p, 15, "withdraw:" + r.id, item(Material.RED_BANNER, "§cWITHDRAW OUR HULLS",
                "§7Any ally may withdraw its own hulls at will (R69). The pool sails on without them."));
        act(p, 22, "view:pools", item(Material.ARROW, "§7Back"));
    }

    /** The contribute ship picker - the reinforce picker's twin, pointed at manager.contribute. */
    private void openContributePicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        BlockadeRecord r = contribId.containsKey(p.getUniqueId()) ? manager.data().byId(contribId.get(p.getUniqueId())) : null;
        if (f == null || r == null) { openHub(p); return; }
        begin(p, "contribute-ships", 54);
        List<NpcsHook.ShipInfo> ships = manager.npcs().berthedArmedShips(f.id());
        List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        int slot = 0;
        // 1.0.11: as in the reinforce picker - one set per render.
        Set<String> committedIds = new HashSet<>();
        for (BlockadeRecord.ShipCommit c : r.ships) committedIds.add(c.shipId);
        if (ships.isEmpty()) act(p, 13, "noop", item(Material.BARRIER, "§cNo fleet", "§7" + BlockadeMath.R_NO_FLEET));
        for (NpcsHook.ShipInfo s : pageSlice(ships, page(p, ships.size()))) {
            boolean inPool = committedIds.contains(s.id());
            if (inPool) {
                act(p, slot++, "noop", item(Material.GRAY_DYE, "§8" + s.name() + " §7(tier " + s.tier() + ")",
                        "§7Already committed somewhere in this war's fleets."));
            } else {
                boolean on = picked.contains(s.id());
                act(p, slot++, "cship:" + s.id(), item(on ? Material.LIME_DYE : Material.OAK_BOAT,
                        (on ? "§a" : "§e") + s.name() + " §7(tier " + s.tier() + (s.mercenary() ? ", fleet-service" : "") + ")",
                        "§7Click to " + (on ? "remove" : "contribute") + " this hull."));
            }
        }
        pageBar(p, ships.size());
        // S1: a way back that is not Esc - slot 48, beside the proceed button.
        act(p, 48, "back:pooldetail", item(Material.ARROW, "§7Back"));
        // S4: the execute button explains itself until a hull is picked.
        if (picked.isEmpty()) act(p, 49, "noop", item(Material.GRAY_DYE, "§7CONTRIBUTE the picked hulls",
                "§cPick at least one hull first."));
        else act(p, 49, "do-contribute", item(Material.EMERALD, "§aCONTRIBUTE the picked hulls"));
    }

    private void openConfirm(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        UUID target = pickTarget.get(p.getUniqueId());
        String portId = pickPort.get(p.getUniqueId());
        List<String> picked = pickShips.getOrDefault(p.getUniqueId(), List.of());
        if (f == null || target == null || portId == null) { openHub(p); return; }
        // S4 backstop: no bill for an empty fleet, however this screen was reached.
        if (picked.isEmpty()) { openShipPicker(p); return; }
        var bill = manager.commitBill(f, portId, picked);
        int guards = Math.max(0, manager.npcs().portGuards(portId));
        begin(p, "confirm", 27);
        act(p, 13, "do-commit", item(Material.EMERALD, "§aCONFIRM - commit the fleet",
                "§7Ships: " + String.join(", ", bill.shipNames()),
                "§7Crews: " + bill.crew() + " enlisted citizens",
                "§7Transit: " + bill.transitDays() + " day(s)",
                "§7Upkeep/day: " + String.format(Locale.US, "%.0f", bill.upkeepPerDay()),
                "§7Projected effectiveness vs " + guards + " posted guards: " + (bill.effectiveness() < 0 ? "no data" : String.format(Locale.US, "%.2f", bill.effectiveness())),
                "§7No commitment is ever a surprise invoice (B3)."));
        boolean pooled = pickPooled.getOrDefault(p.getUniqueId(), false);
        act(p, 11, "pool-toggle", item(pooled ? Material.LIME_DYE : Material.GRAY_DYE,
                (pooled ? "§a" : "§7") + "Coalition pool (R69): " + (pooled ? "OPEN" : "closed"),
                "§7Open: allies in this SAME war may add their hulls to this commitment,",
                "§7and withdraw them at will. You hold operational command of the pool.",
                "§7Click to toggle."));
        // S5: the exit returns INTO the flow - war, port and ship picks are kept.
        act(p, 22, "back:ships", item(Material.ARROW, "§7Back to ships",
                "§7Your war, port and ship picks are kept - nothing is committed yet."));
    }

    // ------------------------------------------------------------ offers + runner

    private void openOffers(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "offers", 54);
        List<BuyoffOffer> all = manager.offersFor(f.id());
        int slot = 0;
        for (BuyoffOffer o : pageSlice(all, page(p, all.size()))) {
            boolean incoming = o.toBlockader.equals(f.id());
            String label = (incoming ? "§eFrom " + manager.nameOf(o.fromFaction) : "§7To " + manager.nameOf(o.toBlockader))
                    + " - " + String.format(Locale.US, "%.0f", o.amount) + " (" + o.status + ", expires day " + o.expiresDay + ")";
            // FA-V4: one shared field set on both legs - the text offers list
            // prints the offer id and the port; the GUI rows now carry both too.
            if (incoming && "PENDING".equals(o.status)) {
                act(p, slot++, "offerdetail:" + o.id, item(Material.GOLD_INGOT, label,
                        "§7Port: " + o.targetPortId,
                        "§8Offer " + o.id,
                        "§aClick: ACCEPT or DECLINE this offer (R68)."));
            } else if (!incoming && "PENDING".equals(o.status)) {
                // S6: our own standing offer is a door too - view it, or retract it.
                act(p, slot++, "offerdetail:" + o.id, item(Material.GOLD_INGOT, label,
                        "§7Port: " + o.targetPortId,
                        "§8Offer " + o.id,
                        "§aClick: view or RETRACT this standing offer (R68)."));
            } else {
                act(p, slot++, "noop", item(Material.PAPER, label,
                        "§7Port: " + o.targetPortId,
                        "§8Offer " + o.id));
            }
        }
        if (all.isEmpty()) act(p, 13, "noop", item(Material.PAPER, "§7No offers", "§7The inbox is empty."));
        pageBar(p, all.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    /** One offer: incoming carries BOTH free acts (V2); outgoing (S6) carries the retract. */
    private void openOfferDetail(Player p, BuyoffOffer o) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "offerdetail", 27);
        boolean incoming = o.toBlockader.equals(f.id());
        if (incoming) {
            act(p, 4, "noop", item(Material.GOLD_INGOT, "§eFrom " + manager.nameOf(o.fromFaction)
                            + " - " + String.format(Locale.US, "%.0f", o.amount),
                    "§7For the blockade of " + o.targetPortId,
                    "§7Offer " + o.id, // FA-V4: the id the text leg prints, on the detail too
                    "§7Status " + o.status + ", expires day " + o.expiresDay,
                    "§7Acceptance - and refusal - are always free acts (R68)."));
            if ("PENDING".equals(o.status)) {
                act(p, 11, "offer-accept:" + o.id, item(Material.EMERALD, "§aACCEPT", "§7Take the indemnity; the blockade lifts (R68)."));
                act(p, 15, "offer-decline:" + o.id, item(Material.RED_DYE, "§cDECLINE", "§7Refuse the indemnity; the blockade stands (R68)."));
            }
        } else {
            act(p, 4, "noop", item(Material.GOLD_INGOT, "§eTo " + manager.nameOf(o.toBlockader)
                            + " - " + String.format(Locale.US, "%.0f", o.amount),
                    "§7For the blockade of " + o.targetPortId,
                    "§7Offer " + o.id,
                    "§7Status " + o.status + ", expires day " + o.expiresDay,
                    "§7A standing offer binds nobody until accepted (R68) - and it is yours to withdraw."));
            if ("PENDING".equals(o.status)) {
                act(p, 15, "offer-retract:" + o.id, item(Material.RED_DYE, "§cRETRACT OFFER",
                        "§7Withdraw the standing offer. Nothing was escrowed, so nothing moves (R68).",
                        "§7Text twin: /blockade offers retract " + o.id));
            }
        }
        act(p, 22, "view:offers", item(Material.ARROW, "§7Back"));
    }

    /**
     * L2: the buy-off CONFIRM screen - the chat line only NAMES the
     * amount; this screen shows it with its consequences, and only
     * CONFIRM sends the offer.
     */
    private void openBuyoffConfirm(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        BuyoffDraft d = buyoffDraft.get(p.getUniqueId());
        BlockadeRecord r = d == null ? null : manager.data().byId(d.recordId());
        if (f == null || r == null) { openHub(p); return; }
        begin(p, "buyoff-confirm", 27);
        int expiryDays = manager.plugin().getConfig().getInt("blockade.buyoff-offer-expiry-days", 3);
        int immunityDays = manager.plugin().getConfig().getInt("blockade.buyoff-immunity-days", 7);
        double balance = manager.factions().balanceOf(f.id());
        act(p, 4, "noop", item(Material.GOLD_INGOT, "§eBuy-off: " + String.format(Locale.US, "%.0f", d.amount())
                        + " to " + manager.nameOf(r.blockader),
                "§7For the blockade of " + r.targetPortName + " (" + r.targetPortId + ")",
                "§7If they accept: the amount moves from your treasury and the blockade lifts,",
                "§7with buy-off immunity for " + immunityDays + " days (B8.4).",
                "§7They may refuse - acceptance is always a free act (R68).",
                "§7Your treasury: " + String.format(Locale.US, "%.0f", balance)
                        + (balance < d.amount() ? " §c- it cannot cover this indemnity; the send will refuse." : ""),
                "§7The offer stands " + expiryDays + " days unless accepted, declined, or retracted",
                "§7from the buy-off offers inbox."));
        act(p, 11, "do-buyoff", item(Material.EMERALD, "§aCONFIRM - send the offer",
                "§7Nothing has been sent yet - this click sends it."));
        act(p, 22, "buyoff-cancel", item(Material.ARROW, "§7Back (no offer sent)"));
    }

    /**
     * L2/L3: the run CONFIRM screen - the stakes in full, before
     * the instant resolution. The interception chance is the exact
     * B7 figure resolveRun rolls against.
     */
    private void openRunConfirm(Player p) {
        RunDraft d = runDraft.get(p.getUniqueId());
        if (d == null) { openRun(p); return; }
        BlockadeRecord any = null;
        for (BlockadeRecord r : manager.data().blockades) if (r.open() && r.targetPortId.equals(d.portId())) { any = r; break; }
        if (any == null) { openRun(p); return; }
        begin(p, "run-confirm", 27);
        double e = manager.portEffectiveness(d.portId());
        double chance = BlockadeMath.interceptionChance(e, d.tier(), manager.runnerTierBonus());
        double payout = BlockadeMath.premiumPayout(d.cargo(),
                manager.plugin().getConfig().getDouble("blockade.runner-premium-multiplier", 2.0), e);
        act(p, 4, "noop", item(Material.OAK_BOAT, "§eRun " + any.targetPortName,
                "§7Cargo staked: " + String.format(Locale.US, "%.0f", d.cargo()) + " · hull tier " + d.tier(),
                "§7Interception chance: " + String.format(Locale.US, "%.0f", chance * 100)
                        + "% (effectiveness " + String.format(Locale.US, "%.2f", e) + " vs your hull tier - B7).",
                "§7THROUGH: the cargo sells at the scarcity premium - about "
                        + String.format(Locale.US, "%.0f", payout) + " paid to you personally.",
                "§cCAUGHT: the cargo is seized to the blockading fleet, your hull is impounded,",
                "§cyou are taken into POW custody, and a smuggling case is filed (R72).",
                "§7This resolves the moment you confirm - there is no sailing and no turning back."));
        act(p, 11, "do-run", item(Material.EMERALD, "§aCONFIRM - run it now",
                "§7Nothing has been risked yet - this click resolves the run."));
        act(p, 22, "run-cancel", item(Material.ARROW, "§7Back (nothing risked)"));
    }

    private void openRun(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        begin(p, "run", 54);
        int slot = 0;
        // Every blockaded port on the server is a run target (neutrals may run too - B9).
        Map<String, BlockadeRecord> seen = new HashMap<>();
        for (BlockadeRecord r : manager.data().blockades) if (r.open()) seen.putIfAbsent(r.targetPortId, r);
        List<BlockadeRecord> targets = new ArrayList<>(seen.values());
        for (BlockadeRecord r : pageSlice(targets, page(p, targets.size()))) {
            double e = manager.portEffectiveness(r.targetPortId);
            act(p, slot++, "run:" + r.targetPortId, item(Material.OAK_BOAT, "§eRun " + r.targetPortName,
                    "§7Interception vs effectiveness " + String.format(Locale.US, "%.2f", e) + " + your hull tier (B7).",
                    "§7Through: cargo sells at the scarcity premium TO YOU. Caught: seized, impounded, POW + smuggling case.",
                    "§7Cargo only - a runner is not a ferry (R72). The run is ONE interception roll,",
                    "§7resolved the moment you confirm - click to name cargo + tier and see the full stakes."));
        }
        if (targets.isEmpty()) act(p, 13, "noop", item(Material.PAPER, "§7No blockades to run", "§7No port is blockaded."));
        pageBar(p, targets.size());
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    // ------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView() == null || !T.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(e.getRawSlot());
        if (action == null) return;
        handle(p, action);
    }

    private void handle(Player p, String action) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (action.startsWith("page:")) {
            int pg = pageOf.getOrDefault(p.getUniqueId(), 0) + ("page:next".equals(action) ? 1 : -1);
            pageOf.put(p.getUniqueId(), Math.max(0, pg));
            switch (viewOf.getOrDefault(p.getUniqueId(), "hub")) {
                case "ours" -> openOurs(p);
                case "theirs" -> openTheirs(p);
                case "commit-war" -> openWarPicker(p);
                case "commit-port" -> openPortPicker(p);
                case "commit-ships" -> openShipPicker(p);
                case "reinforce-ships" -> openReinforcePicker(p);
                case "offers" -> openOffers(p);
                case "run" -> openRun(p);
                case "pools" -> openPools(p);
                case "contribute-ships" -> openContributePicker(p);
                default -> openHub(p);
            }
            return;
        }
        // N2: a flow transition starts on the first page; only the
        // in-place re-renders (keepsPage) carry the index.
        if (!keepsPage(action)) pageOf.put(p.getUniqueId(), 0);
        if (action.startsWith("view:")) {
            switch (action.substring(5)) {
                case "hub" -> openHub(p);
                case "ours" -> openOurs(p);
                case "theirs" -> openTheirs(p);
                case "offers" -> openOffers(p);
                case "run" -> openRun(p);
                case "pools" -> openPools(p);
                default -> openHub(p);
            }
            return;
        }
        if (action.equals("commit:war")) { openWarPicker(p); return; }
        if (action.startsWith("war:")) {
            pickTarget.put(p.getUniqueId(), UUID.fromString(action.substring(4)));
            openPortPicker(p);
            return;
        }
        if (action.startsWith("port:")) {
            pickPort.put(p.getUniqueId(), action.substring(5));
            pickShips.put(p.getUniqueId(), new ArrayList<>());
            pickPooled.put(p.getUniqueId(), false);
            openShipPicker(p);
            return;
        }
        if (action.equals("pool-toggle")) {
            pickPooled.put(p.getUniqueId(), !pickPooled.getOrDefault(p.getUniqueId(), false));
            openConfirm(p);
            return;
        }
        if (action.startsWith("ship:")) {
            List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
            String id = action.substring(5);
            if (picked.contains(id)) picked.remove(id); else picked.add(id);
            openShipPicker(p);
            return;
        }
        if (action.equals("confirm")) { openConfirm(p); return; }
        if (action.equals("do-commit")) {
            if (f == null) return;
            var res = manager.commit(p.getUniqueId(), f, pickTarget.get(p.getUniqueId()),
                    pickPort.get(p.getUniqueId()), pickShips.getOrDefault(p.getUniqueId(), List.of()),
                    pickPooled.getOrDefault(p.getUniqueId(), false));
            p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            openOurs(p);
            return;
        }
        if (action.startsWith("detail:")) {
            BlockadeRecord r = manager.data().byId(action.substring(7));
            // 1.0.10 (audit NEW-2): a stale row answers and hands back its list.
            if (!recordGone(r)) openDetail(p, r, true);
            else { staleRow(p); openOurs(p); }
            return;
        }
        if (action.startsWith("theirdetail:")) {
            BlockadeRecord r = manager.data().byId(action.substring(12));
            if (!recordGone(r)) openDetail(p, r, false);
            else { staleRow(p); openTheirs(p); }
            return;
        }
        if (action.startsWith("recall:")) {
            BlockadeRecord r = manager.data().byId(action.substring(7));
            if (r != null && f != null) {
                var res = manager.recall(p.getUniqueId(), f, r.targetPortId);
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOurs(p);
            return;
        }
        if (action.startsWith("reinforce:")) {
            reinfId.put(p.getUniqueId(), action.substring(10));
            pickShips.put(p.getUniqueId(), new ArrayList<>());
            openReinforcePicker(p);
            return;
        }
        if (action.startsWith("pooldetail:")) {
            BlockadeRecord r = manager.data().byId(action.substring(11));
            if (!recordGone(r)) openPoolDetail(p, r);
            else { staleRow(p); openPools(p); }
            return;
        }
        if (action.startsWith("contribute:")) {
            contribId.put(p.getUniqueId(), action.substring(11));
            pickShips.put(p.getUniqueId(), new ArrayList<>());
            openContributePicker(p);
            return;
        }
        if (action.startsWith("cship:")) {
            List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
            String id = action.substring(6);
            if (picked.contains(id)) picked.remove(id); else picked.add(id);
            openContributePicker(p);
            return;
        }
        if (action.equals("do-contribute")) {
            BlockadeRecord r = contribId.containsKey(p.getUniqueId()) ? manager.data().byId(contribId.get(p.getUniqueId())) : null;
            if (r != null && f != null) {
                // N1: the record the player picked in the pool detail - never a port re-resolution.
                var res = manager.contribute(p.getUniqueId(), f, r,
                        pickShips.getOrDefault(p.getUniqueId(), List.of()));
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openPools(p);
            return;
        }
        if (action.startsWith("withdraw:")) {
            BlockadeRecord r = manager.data().byId(action.substring(9));
            if (r != null && f != null) {
                // N1: withdraw from THE record on screen, not the first pool found at its port.
                var res = manager.withdrawContribution(p.getUniqueId(), f, r);
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openPools(p);
            return;
        }
        if (action.startsWith("rship:")) {
            List<String> picked = pickShips.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
            String id = action.substring(6);
            if (picked.contains(id)) picked.remove(id); else picked.add(id);
            openReinforcePicker(p);
            return;
        }
        if (action.equals("do-reinforce")) {
            BlockadeRecord r = reinfId.containsKey(p.getUniqueId()) ? manager.data().byId(reinfId.get(p.getUniqueId())) : null;
            if (r != null && f != null) {
                var res = manager.reinforce(p.getUniqueId(), f, r.targetPortId,
                        pickShips.getOrDefault(p.getUniqueId(), List.of()));
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOurs(p);
            return;
        }
        if (action.startsWith("breakconfirm:")) {
            BlockadeRecord r = manager.data().byId(action.substring(13));
            if (!recordGone(r)) openBreakConfirm(p, r);
            else { staleRow(p); openTheirs(p); }
            return;
        }
        if (action.startsWith("do-break:")) {
            BlockadeRecord r = manager.data().byId(action.substring(9));
            if (r != null && f != null) {
                int breakerShips = manager.npcs().berthedArmedShips(f.id()).size();
                // PD-1: break THE record confirmed on screen, not the last record found at its port.
                var res = manager.breakBlockade(p.getUniqueId(), f, r, breakerShips,
                        leaderSails(f, p), false);
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openTheirs(p);
            return;
        }
        if (action.startsWith("buyoff:")) {
            BlockadeRecord r = manager.data().byId(action.substring(7));
            if (r != null) {
                // L2: arm the entry - visibly, with a cancel and an expiry. The chat line commits nothing.
                pendingInput.put(p.getUniqueId(), new PendingInput("buyoff:" + r.id,
                        System.currentTimeMillis() + INPUT_TTL_MILLIS));
                p.closeInventory();
                p.sendMessage("§e[Blockades] BUY-OFF entry ARMED for " + r.targetPortName
                        + " - type the indemnity amount within " + (INPUT_TTL_MILLIS / 1000) + " seconds.");
                p.sendMessage("§e[Blockades] Type CANCEL to go back. Nothing is sent until you CONFIRM the amount on the next screen.");
            }
            return;
        }
        if (action.equals("do-buyoff")) {
            BuyoffDraft d = buyoffDraft.remove(p.getUniqueId());
            BlockadeRecord r = d == null ? null : manager.data().byId(d.recordId());
            if (r != null && f != null) {
                var res = manager.offerBuyoff(f, r.blockader, r.targetPortId, d.amount(), false);
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOffers(p);
            return;
        }
        if (action.equals("buyoff-cancel")) {
            BuyoffDraft d = buyoffDraft.remove(p.getUniqueId());
            BlockadeRecord r = d == null ? null : manager.data().byId(d.recordId());
            if (r != null) openDetail(p, r, false); else openTheirs(p);
            return;
        }
        if (action.startsWith("offerdetail:")) {
            if (f != null) for (BuyoffOffer o : manager.offersFor(f.id()))
                if (o.id.equals(action.substring(12))) { openOfferDetail(p, o); return; }
            openOffers(p);
            return;
        }
        if (action.startsWith("offer-accept:")) {
            if (f != null) {
                var res = manager.acceptOffer(p.getUniqueId(), f, action.substring(13));
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOffers(p);
            return;
        }
        if (action.startsWith("offer-decline:")) {
            if (f != null) {
                var res = manager.declineOffer(p.getUniqueId(), f, action.substring(14));
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOffers(p);
            return;
        }
        if (action.startsWith("offer-retract:")) {
            if (f != null) {
                var res = manager.retractOffer(p.getUniqueId(), f, action.substring(14));
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openOffers(p);
            return;
        }
        if (action.startsWith("back:")) {
            switch (action.substring(5)) {
                // S1/S5: picker backs return INTO the flow they belong to.
                case "ports" -> openPortPicker(p);
                case "ships" -> openShipPicker(p);
                case "reinfdetail" -> {
                    BlockadeRecord r = reinfId.containsKey(p.getUniqueId())
                            ? manager.data().byId(reinfId.get(p.getUniqueId())) : null;
                    if (r != null) openDetail(p, r, true); else openOurs(p);
                }
                case "pooldetail" -> {
                    BlockadeRecord r = contribId.containsKey(p.getUniqueId())
                            ? manager.data().byId(contribId.get(p.getUniqueId())) : null;
                    if (r != null) openPoolDetail(p, r); else openPools(p);
                }
                default -> openHub(p);
            }
            return;
        }
        if (action.startsWith("run:")) {
            String portId = action.substring(4);
            String portName = portId;
            for (BlockadeRecord r : manager.data().blockades)
                if (r.open() && r.targetPortId.equals(portId)) { portName = r.targetPortName; break; }
            // L2: arm the entry - visibly, with a cancel and an expiry. The chat line commits nothing.
            pendingInput.put(p.getUniqueId(), new PendingInput("run:" + portId,
                    System.currentTimeMillis() + INPUT_TTL_MILLIS));
            p.closeInventory();
            p.sendMessage("§e[Blockades] RUN entry ARMED for " + portName
                    + " - type: <cargo value> <hull tier 1-3> within " + (INPUT_TTL_MILLIS / 1000) + " seconds.");
            p.sendMessage("§e[Blockades] Type CANCEL to go back. A run resolves the instant you CONFIRM it: through pays the premium; caught, the cargo is seized, the hull impounded, and you are taken POW with a smuggling case (R72).");
            return;
        }
        if (action.equals("do-run")) {
            RunDraft d = runDraft.remove(p.getUniqueId());
            if (d != null) {
                var res = manager.resolveRun(p.getUniqueId().toString(), p.getName(), true,
                        p.getUniqueId(), d.portId(), d.tier(), d.cargo());
                p.sendMessage("§e[Blockades] " + res.message());
            }
            openRun(p);
            return;
        }
        if (action.equals("run-cancel")) {
            runDraft.remove(p.getUniqueId());
            openRun(p);
            return;
        }
        // "noop" and anything else: nothing.
    }

    /** L2: nothing armed survives a relog - the entry and any unconfirmed draft die with the session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        pendingInput.remove(id);
        buyoffDraft.remove(id);
        runDraft.remove(id);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        PendingInput pending = pendingInput.get(e.getPlayer().getUniqueId());
        if (pending == null) return;
        // L2: an EXPIRED entry eats nothing - the message is ordinary chat.
        if (inputExpired(pending.expiresAtMillis(), System.currentTimeMillis())) {
            pendingInput.remove(e.getPlayer().getUniqueId());
            return;
        }
        pendingInput.remove(e.getPlayer().getUniqueId());
        e.setCancelled(true);
        Player p = e.getPlayer();
        String kind = pending.kind();
        String text = e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (isCancelWord(text)) {
                // L2: cancel returns the player to the GUI they armed from - nothing sent, nothing risked.
                p.sendMessage("§e[Blockades] Cancelled - nothing was sent or committed.");
                if (kind.startsWith("buyoff:")) {
                    BlockadeRecord r = manager.data().byId(kind.substring(7));
                    if (r != null) openDetail(p, r, false); else openTheirs(p);
                } else openRun(p);
                return;
            }
            if (kind.startsWith("buyoff:")) {
                BlockadeRecord r = manager.data().byId(kind.substring(7));
                if (buyoffTargetGone(r)) {
                    // NEW-2 (1.0.9): the record closed while the entry was armed -
                    // the line was already eaten from chat, so say so and hand
                    // back the theirs panel, the run branch's courtesy.
                    p.sendMessage("§c[Blockades] That blockade is gone - no offer sent.");
                    openTheirs(p);
                    return;
                }
                double amount;
                try {
                    amount = Double.parseDouble(text);
                } catch (NumberFormatException ex) {
                    p.sendMessage("§c[Blockades] That was not a number - no offer sent.");
                    openDetail(p, r, false);
                    return;
                }
                // 1.0.10 (audit NEW-1): parseDouble also accepts "NaN" and
                // "Infinity" - judged here so an unusable amount never
                // renders a live CONFIRM screen; the manager's amountSane
                // gate remains the gate of record at send.
                if (!BlockadeMath.amountSane(amount)) {
                    p.sendMessage("§c[Blockades] That amount is not a usable indemnity - no offer sent.");
                    openDetail(p, r, false);
                    return;
                }
                // The chat line only NAMES the amount - the confirm screen sends it.
                buyoffDraft.put(p.getUniqueId(), new BuyoffDraft(r.id, amount));
                openBuyoffConfirm(p);
            } else if (kind.startsWith("run:")) {
                String portId = kind.substring(4);
                String[] parts = text.split("\\s+");
                double cargo;
                int tier;
                try {
                    cargo = Double.parseDouble(parts[0]);
                    tier = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                } catch (Exception ex) {
                    p.sendMessage("§c[Blockades] Type: <cargo value> <hull tier 1-3> - nothing was risked.");
                    openRun(p);
                    return;
                }
                // 1.0.10 (audit NEW-1): "NaN" parses - judged here so the
                // confirm screen never quotes an unreal premium; the
                // manager's amountSane gate remains the gate of record.
                if (!BlockadeMath.amountSane(cargo)) {
                    p.sendMessage("§c[Blockades] The cargo value must be a positive amount - nothing was risked.");
                    openRun(p);
                    return;
                }
                // The chat line only NAMES the stakes - the confirm screen resolves the run.
                runDraft.put(p.getUniqueId(), new RunDraft(portId, cargo, BlockadeMath.clampTier(tier)));
                openRunConfirm(p);
            }
        });
    }
}
