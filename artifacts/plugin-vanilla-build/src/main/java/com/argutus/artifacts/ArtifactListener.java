package com.argutus.artifacts;

import com.argutus.artifacts.model.ArtifactRec;
import com.argutus.artifacts.model.DisplayPointRec;
import org.bukkit.block.Container;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/**
 * The custody event surface (SPEC A2.2): tracking at the
 * granularity the world gives for free — pickup, drop, container
 * close, item death. No per-click surveillance (inventory clicks
 * are NOT tracked; the ThinkPad performance budget applies).
 * Destruction lands here too (A9.1): a bound item that despawns
 * past its extended window, or dies to lava/fire/void, is
 * DESTROYED — unless the rite of preservation (A9.3) has made it
 * indestructible, in which case the world simply cannot take it.
 */
public final class ArtifactListener implements Listener {
    private final ArtifactsManager manager;

    public ArtifactListener(ArtifactsManager manager) { this.manager = manager; }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        String id = manager.boundIdOf(e.getItem().getItemStack());
        if (id != null) manager.onPickup(p, id);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        String id = manager.boundIdOf(e.getItemDrop().getItemStack());
        if (id != null) manager.onDrop(e.getPlayer(), id);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { manager.scanPlayer(e.getPlayer()); }

    @EventHandler
    public void onDespawn(ItemDespawnEvent e) {
        String id = manager.boundIdOf(e.getEntity().getItemStack());
        if (id == null) return;
        ArtifactRec r = manager.data().byId(id);
        if (r == null || "DESTROYED".equals(r.state)) return;
        if (r.sanctified) { e.setCancelled(true); return; } // A9.3: the rite removes death
        if (manager.despawnShielded(id)) { e.setCancelled(true); return; } // A9.1 extended window
        manager.clearDropShield(id);
        manager.onArtifactDestroyed(r, "despawn past recovery", null, null);
    }

    @EventHandler
    public void onItemDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Item itemEntity)) return;
        String id = manager.boundIdOf(itemEntity.getItemStack());
        if (id == null) return;
        ArtifactRec r = manager.data().byId(id);
        if (r == null || "DESTROYED".equals(r.state)) return;
        if (r.sanctified) { e.setCancelled(true); return; } // lava, fire, void, cactus: none of it takes a preserved artifact
        // Let the damage land; if the item entity dies, the destruction is
        // recorded next tick with the cause named.
        String cause = e.getCause().name().toLowerCase(java.util.Locale.ROOT);
        manager.plugin().getServer().getScheduler().runTaskLater(manager.plugin(), () -> {
            if (!itemEntity.isValid() && !"DESTROYED".equals(r.state))
                manager.onArtifactDestroyed(r, cause, null, null);
        }, 1L);
    }

    /**
     * Container close at a registered point (A6.2): what rests in
     * a faction vault chest or a display point's container is a
     * custody fact. The point's own artifact reads DISPLAYED;
     * anything else bound in the container reads VAULTED.
     */
    @EventHandler
    public void onContainerClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Container container)) return;
        String locKey = container.getWorld().getName() + "," + container.getX() + "," + container.getY() + "," + container.getZ();
        DisplayPointRec point = null;
        for (DisplayPointRec p : manager.data().displayPoints)
            if (p.locationKey().equals(locKey)) { point = p; break; }
        if (point == null) return;
        for (ItemStack it : e.getInventory().getContents()) {
            String id = manager.boundIdOf(it);
            if (id == null) continue;
            ArtifactRec r = manager.data().byId(id);
            if (r == null || "DESTROYED".equals(r.state)) continue;
            if (id.equals(point.artifactId)) {
                manager.setCustody(r, "DISPLAYED", "DISPLAY", point.id, "displayed at " + point.label, r.rightfulCustody);
            } else {
                manager.setCustody(r, "VAULTED", "CONTAINER", point.id, "in the vault at " + point.label, r.rightfulCustody);
            }
            r.lastSeenDay = ArtifactsManager.today();
        }
        manager.save();
    }
}
