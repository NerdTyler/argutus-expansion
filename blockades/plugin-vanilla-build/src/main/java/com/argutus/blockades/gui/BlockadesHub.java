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
 */
public final class BlockadesHub implements Listener {
    private static final String T = "§8Argutus Blockades";

    /** Player-facing functions - the parity contract shared with BlockadeCommand.SUBCOMMANDS. */
    public static final List<String> ACTIONS = List.of(
            "list", "commit", "reinforce", "recall", "break", "buyoff", "offers", "run");

    private final BlockadesManager manager;
    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    private final Map<UUID, String> pendingInput = new HashMap<>();
    // Commit-flow scratch state.
    private final Map<UUID, UUID> pickTarget = new HashMap<>();
    private final Map<UUID, String> pickPort = new HashMap<>();
    private final Map<UUID, List<String>> pickShips = new HashMap<>();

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
                    "§7A blockade is war state - it needs a faction at war (B1/B2)."));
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
        act(p, 22, "view:run", item(Material.OAK_BOAT, "§eRun a blockade (R72)",
                "§7Sail cargo through a blockaded approach yourself - cargo only, at your own risk."));
    }

    private void openOurs(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "ours", 54);
        int slot = 0;
        for (BlockadeRecord r : manager.data().openBy(f.id())) {
            if (slot >= 45) break;
            double e = manager.effectivenessOf(r);
            act(p, slot++, "detail:" + r.id, item(Material.MAP, "§e" + r.targetPortName + " §7(" + manager.nameOf(r.targetFaction) + ")",
                    "§7State: " + r.state + (("TRANSIT".equals(r.state)) ? " - arrives day " + r.arrivalDay : ""),
                    "§7Ships: " + r.fundedShips() + "/" + r.ships.size() + (r.pooled ? " (pooled - R69)" : ""),
                    "§7Effectiveness today: " + String.format(Locale.US, "%.2f", e),
                    "§7Upkeep/day: " + String.format(Locale.US, "%.0f", BlockadeMath.upkeepFor(r.fundedTiers(), manager.upkeepPerShip())),
                    "§aClick: reinforce / recall options"));
        }
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openTheirs(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "theirs", 54);
        int slot = 0;
        for (BlockadeRecord r : manager.data().openAgainst(f.id())) {
            if (slot >= 45) break;
            NpcsHook.PortInfo port = manager.npcs().portById(r.targetPortId);
            double base = port == null ? 0 : port.capacity();
            double eff = manager.effectiveCapacity(r.targetPortId, base);
            act(p, slot++, "theirdetail:" + r.id, item(Material.BARRIER, "§c" + r.targetPortName + " §7closed by " + manager.nameOf(r.blockader),
                    "§7Our choked capacity: " + String.format(Locale.US, "%.0f", eff) + " of " + String.format(Locale.US, "%.0f", base),
                    "§7Enemy fleet: " + BlockadeMath.foggedFleetBand(r.fundedShips(), 0.4) + " hulls (fogged - B11)",
                    "§aClick: BREAK or OFFER BUY-OFF"));
        }
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openDetail(Player p, BlockadeRecord r, boolean ours) {
        begin(p, ours ? "detail" : "theirdetail", 27);
        act(p, 4, "noop", item(Material.MAP, "§e" + r.targetPortName,
                "§7War " + r.warId + " - state " + r.state));
        if (ours) {
            act(p, 11, "reinforce:" + r.id, item(Material.ANVIL, "§aREINFORCE", "§7Add berthed hulls (ship picker in text: /blockade reinforce)."));
            act(p, 15, "recall:" + r.id, item(Material.RED_BANNER, "§cRECALL", "§7Free and dishonorless (B8.3). Upkeep stops today."));
        } else {
            act(p, 11, "break:" + r.id, item(Material.IRON_SWORD, "§aBREAK BLOCKADE", "§7Dispatch the operation with your berthed armed hulls (B8.1)."));
            act(p, 15, "buyoff:" + r.id, item(Material.GOLD_INGOT, "§eOFFER BUY-OFF", "§7Type the indemnity amount in chat. They may refuse (R68)."));
        }
        act(p, 22, "view:hub", item(Material.ARROW, "§7Back"));
    }

    // ------------------------------------------------------------ commit flow (B3/B11)

    private void openWarPicker(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "commit-war", 54);
        int slot = 0;
        for (FactionsHook.WarInfo w : manager.factions().wars()) {
            if (!w.active() || slot >= 45) continue;
            UUID other = f.id().equals(w.a()) ? w.b() : f.id().equals(w.b()) ? w.a() : null;
            if (other == null) continue;
            act(p, slot++, "war:" + other, item(Material.IRON_SWORD, "§eWar with " + manager.nameOf(other),
                    "§7Pick the enemy - its ports come next."));
        }
        if (slot == 0) act(p, 13, "noop", item(Material.BARRIER, "§cNo declared wars",
                "§7" + BlockadeMath.R_NO_WAR));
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
        for (NpcsHook.PortInfo port : ports) {
            if (slot >= 45) break;
            String home = manager.npcs().homePortId(f.id());
            boolean sea = !home.isEmpty() && manager.npcs().seaConnected(home, port.id());
            if (sea) act(p, slot++, "port:" + port.id(), item(Material.COMPASS, "§a" + port.name(),
                    "§7Capacity " + String.format(Locale.US, "%.0f", port.capacity()) + " - pick this port."));
            else act(p, slot++, "noop", item(Material.GRAY_DYE, "§8" + port.name(),
                    "§c" + BlockadeMath.R_NO_SEA));
        }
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
        for (NpcsHook.ShipInfo s : ships) {
            if (slot >= 45) break;
            boolean on = picked.contains(s.id());
            act(p, slot++, "ship:" + s.id(), item(on ? Material.LIME_DYE : Material.OAK_BOAT,
                    (on ? "§a" : "§e") + s.name() + " §7(tier " + s.tier() + (s.mercenary() ? ", fleet-service" : "") + ")",
                    "§7Click to " + (on ? "remove" : "commit") + " this hull."));
        }
        act(p, 49, "confirm", item(Material.EMERALD, "§aReview the bill (B3 confirm)"));
    }

    private void openConfirm(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        UUID target = pickTarget.get(p.getUniqueId());
        String portId = pickPort.get(p.getUniqueId());
        List<String> picked = pickShips.getOrDefault(p.getUniqueId(), List.of());
        if (f == null || target == null || portId == null) { openHub(p); return; }
        List<NpcsHook.ShipInfo> ships = manager.npcs().berthedArmedShips(f.id());
        List<Integer> tiers = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (NpcsHook.ShipInfo s : ships) if (picked.contains(s.id())) { tiers.add(s.tier()); names.add(s.name()); }
        int guards = Math.max(0, manager.npcs().portGuards(portId));
        double e = manager.npcs().effectiveness(tiers.size(), guards);
        int hops = Math.max(1, manager.npcs().seaHops(manager.npcs().homePortId(f.id()), portId));
        begin(p, "confirm", 27);
        act(p, 13, "do-commit", item(Material.EMERALD, "§aCONFIRM - commit the fleet",
                "§7Ships: " + String.join(", ", names),
                "§7Crews: " + BlockadeMath.crewFor(tiers, manager.crewPerShip()) + " enlisted citizens",
                "§7Transit: " + BlockadeMath.transitDays(hops, 1) + " day(s)",
                "§7Upkeep/day: " + String.format(Locale.US, "%.0f", BlockadeMath.upkeepFor(tiers, manager.upkeepPerShip())),
                "§7Projected effectiveness vs " + guards + " posted guards: " + (e < 0 ? "no data" : String.format(Locale.US, "%.2f", e)),
                "§7No commitment is ever a surprise invoice (B3)."));
        act(p, 22, "view:hub", item(Material.ARROW, "§7Cancel"));
    }

    // ------------------------------------------------------------ offers + runner

    private void openOffers(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        if (f == null) { openHub(p); return; }
        begin(p, "offers", 54);
        int slot = 0;
        for (BuyoffOffer o : manager.offersFor(f.id())) {
            if (slot >= 45) break;
            boolean incoming = o.toBlockader.equals(f.id());
            String label = (incoming ? "§eFrom " + manager.nameOf(o.fromFaction) : "§7To " + manager.nameOf(o.toBlockader))
                    + " - " + String.format(Locale.US, "%.0f", o.amount) + " (" + o.status + ", expires day " + o.expiresDay + ")";
            if (incoming && "PENDING".equals(o.status)) {
                act(p, slot++, "offer-accept:" + o.id, item(Material.GOLD_INGOT, label, "§aClick to ACCEPT - a free act (R68). Text twin can also decline."));
            } else {
                act(p, slot++, "noop", item(Material.PAPER, label));
            }
        }
        if (slot == 0) act(p, 13, "noop", item(Material.PAPER, "§7No offers", "§7The inbox is empty."));
        act(p, 49, "view:hub", item(Material.ARROW, "§7Back"));
    }

    private void openRun(Player p) {
        FactionsHook.FactionInfo f = factionOf(p);
        begin(p, "run", 54);
        int slot = 0;
        // Every blockaded port on the server is a run target (neutrals may run too - B9).
        Map<String, BlockadeRecord> seen = new HashMap<>();
        for (BlockadeRecord r : manager.data().blockades) if (r.open()) seen.putIfAbsent(r.targetPortId, r);
        for (BlockadeRecord r : seen.values()) {
            if (slot >= 45) break;
            double e = manager.portEffectiveness(r.targetPortId);
            act(p, slot++, "run:" + r.targetPortId, item(Material.OAK_BOAT, "§eRun " + r.targetPortName,
                    "§7Interception vs effectiveness " + String.format(Locale.US, "%.2f", e) + " + your hull tier (B7).",
                    "§7Through: cargo sells at the scarcity premium TO YOU. Caught: seized, impounded, POW + smuggling case.",
                    "§7Cargo only - a runner is not a ferry (R72). Type cargo value in chat after clicking."));
        }
        if (slot == 0) act(p, 13, "noop", item(Material.PAPER, "§7No blockades to run", "§7No port is blockaded."));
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
        if (action.startsWith("view:")) {
            switch (action.substring(5)) {
                case "hub" -> openHub(p);
                case "ours" -> openOurs(p);
                case "theirs" -> openTheirs(p);
                case "offers" -> openOffers(p);
                case "run" -> openRun(p);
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
            openShipPicker(p);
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
                    pickPort.get(p.getUniqueId()), pickShips.getOrDefault(p.getUniqueId(), List.of()), false);
            p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            openOurs(p);
            return;
        }
        if (action.startsWith("detail:")) {
            BlockadeRecord r = manager.data().byId(action.substring(7));
            if (r != null) openDetail(p, r, true);
            return;
        }
        if (action.startsWith("theirdetail:")) {
            BlockadeRecord r = manager.data().byId(action.substring(12));
            if (r != null) openDetail(p, r, false);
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
            p.sendMessage("§7[Blockades] Pick hulls by name with §e/blockade reinforce <port> <ships...>§7 - same manager call, full parity (B11).");
            return;
        }
        if (action.startsWith("break:")) {
            BlockadeRecord r = manager.data().byId(action.substring(6));
            if (r != null && f != null) {
                int breakerShips = manager.npcs().berthedArmedShips(f.id()).size();
                var res = manager.breakBlockade(p.getUniqueId(), f, r.targetPortId, breakerShips,
                        f.id().equals(f.leader()) || p.getUniqueId().equals(f.leader()), false);
                p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
            }
            openTheirs(p);
            return;
        }
        if (action.startsWith("buyoff:")) {
            BlockadeRecord r = manager.data().byId(action.substring(7));
            if (r != null) {
                pendingInput.put(p.getUniqueId(), "buyoff:" + r.id);
                p.closeInventory();
                p.sendMessage("§e[Blockades] Type the indemnity amount - it is an OFFER; they may refuse (R68).");
            }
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
        if (action.startsWith("run:")) {
            pendingInput.put(p.getUniqueId(), "run:" + action.substring(4));
            p.closeInventory();
            p.sendMessage("§e[Blockades] Type: <cargo value> <hull tier 1-3> - you sail the approach yourself (R72, cargo only).");
            return;
        }
        // "noop" and anything else: nothing.
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        String pending = pendingInput.remove(e.getPlayer().getUniqueId());
        if (pending == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        FactionsHook.FactionInfo f = factionOf(p);
        String text = e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (pending.startsWith("buyoff:")) {
                BlockadeRecord r = manager.data().byId(pending.substring(7));
                if (r == null || f == null) return;
                try {
                    double amount = Double.parseDouble(text);
                    var res = manager.offerBuyoff(f, r.blockader, r.targetPortId, amount, false);
                    p.sendMessage((res.ok() ? "§e[Blockades] " : "§c[Blockades] ") + res.message());
                } catch (NumberFormatException ex) {
                    p.sendMessage("§c[Blockades] That was not a number - no offer sent.");
                }
            } else if (pending.startsWith("run:")) {
                String portId = pending.substring(4);
                String[] parts = text.split("\\s+");
                try {
                    double cargo = Double.parseDouble(parts[0]);
                    int tier = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                    var res = manager.resolveRun(p.getUniqueId().toString(), p.getName(), true,
                            p.getUniqueId(), portId, tier, cargo);
                    p.sendMessage("§e[Blockades] " + res.message());
                } catch (Exception ex) {
                    p.sendMessage("§c[Blockades] Type: <cargo value> <hull tier 1-3>.");
                }
            }
        });
    }
}
