package com.argutus.tournaments;

import com.argutus.tournaments.logic.BracketMath;
import com.argutus.tournaments.model.BoutRec;
import com.argutus.tournaments.model.TournamentRec;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The referee (§T5/§T10/§T11). MECHANICAL enforcement only — the
 * plugin judges what it can observe: health, death, position,
 * disconnects. It cannot judge style, intent or fouls it cannot
 * see, so everything else is a Justice dispute on the records this
 * listener helps create.
 *
 *  - THE YIELD RULE: in a live non-deathmatch bout, damage that
 *    would carry a fighter across the yield fraction is cancelled
 *    and the bout ends — citizens NEVER fight past the yield (an
 *    invariant, R27/§T5), and one code path judges everyone.
 *  - DEATHMATCH cards (player-only, opt-in) fight to actual death.
 *  - TRUCE (§T10): inside a tournament's truce window, damage at
 *    the grounds outside a refereed bout is cancelled; harming an
 *    entered fighter files the safe-conduct record.
 *  - Ring-out tracking: a live-bout fighter outside the grounds
 *    radius for more than the grace seconds forfeits (RINGOUT).
 */
public final class RefereeListener implements Listener {
    private final TournamentsManager manager;
    private final Map<UUID, Long> outsideSince = new HashMap<>();

    public RefereeListener(TournamentsManager manager) { this.manager = manager; }

    private double cfgD(String path, double def) { return manager.plugin().getConfig().getDouble(path, def); }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        String key = victim.getUniqueId().toString();
        BoutRec bout = manager.liveBoutOf(key);
        Player attacker = null;
        if (event instanceof EntityDamageByEntityEvent edbe && edbe.getDamager() instanceof Player p) attacker = p;

        if (bout != null) {
            TournamentRec t = manager.data().tournamentById(bout.tournamentId);
            if (t == null) return;
            if (t.deathmatch(bout.format)) return; // deathmatch: the death event decides (§T5 exception)
            var attr = victim.getAttribute(TournamentsManager.maxHealthAttribute());
            double max = attr == null ? 20 : attr.getValue();
            double projected = (victim.getHealth() - event.getFinalDamage()) / Math.max(1, max);
            if (BracketMath.yielded(projected, cfgD("tournaments.yield-health-fraction", 0.20), false)) {
                event.setCancelled(true);
                victim.setHealth(Math.max(1, max * cfgD("tournaments.yield-health-fraction", 0.20)));
                String result = manager.fighterYielded(bout, key, "YIELD");
                victim.sendMessage("§6[Tournaments] You yield — the referee ends the bout (§T5).");
                manager.plugin().getLogger().info(result);
            }
            return;
        }

        // Truce ground (§T10): no damage at the grounds outside a refereed bout during the window.
        TournamentRec grounds = manager.groundsTournamentAt(victim.getLocation());
        if (grounds != null) {
            event.setCancelled(true);
            if (attacker != null && manager.isEntered(grounds.id, key)) {
                manager.fileSafeConductOffense(victim, attacker, grounds);
                attacker.sendMessage("§c[Tournaments] The tournament truce protects this ground — your blow is recorded (§T10).");
            } else if (attacker != null) {
                manager.refereeFlag("TRUCE " + grounds.id + " " + attacker.getName() + " struck " + victim.getName() + " at protected grounds (§T10)");
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        BoutRec bout = manager.liveBoutOf(victim.getUniqueId().toString());
        if (bout == null) return;
        TournamentRec t = manager.data().tournamentById(bout.tournamentId);
        if (t != null && t.deathmatch(bout.format)) {
            String loser = victim.getUniqueId().toString();
            String winner = loser.equals(bout.aKey) ? bout.bKey : bout.aKey;
            if (bout.format.equals("team-melee") || bout.format.equals("grand-melee")) {
                manager.fighterYielded(bout, loser, "DEATH");
            } else {
                manager.resolveBout(bout, winner, "DEATH");
            }
            manager.refereeFlag("DEATHMATCH-DEATH " + bout.id + " " + victim.getName() + " died on a deathmatch card (§T5/R27)");
        }
    }

    /** Ring-out (§T5): checked on a slow tick from the manager's scheduler via movement samples here. */
    @EventHandler
    public void onMove(org.bukkit.event.player.PlayerMoveEvent event) {
        Player p = event.getPlayer();
        BoutRec bout = manager.liveBoutOf(p.getUniqueId().toString());
        if (bout == null) { outsideSince.remove(p.getUniqueId()); return; }
        TournamentRec t = manager.data().tournamentById(bout.tournamentId);
        if (t == null || t.world.isBlank()) return;
        double radius = cfgD("tournaments.grounds-radius", 48);
        double dx = p.getLocation().getX() - t.groundsX, dy = p.getLocation().getY() - t.groundsY, dz = p.getLocation().getZ() - t.groundsZ;
        boolean outside = dx * dx + dy * dy + dz * dz > radius * radius;
        long now = System.currentTimeMillis();
        if (!outside) { outsideSince.remove(p.getUniqueId()); return; }
        Long since = outsideSince.putIfAbsent(p.getUniqueId(), now);
        long start = since == null ? now : since;
        if (BracketMath.ringOut((now - start) / 1000.0, cfgD("tournaments.ring-out-grace-seconds", 3))) {
            outsideSince.remove(p.getUniqueId());
            String result = manager.fighterYielded(bout, p.getUniqueId().toString(), "RINGOUT");
            p.sendMessage("§c[Tournaments] Ring-out — you left the pit beyond the grace (§T5).");
            manager.plugin().getLogger().info(result);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) { manager.noteDisconnect(event.getPlayer().getUniqueId()); }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        manager.noteReconnect(event.getPlayer().getUniqueId());
        manager.deliverPendingPrize(event.getPlayer());
    }
}
