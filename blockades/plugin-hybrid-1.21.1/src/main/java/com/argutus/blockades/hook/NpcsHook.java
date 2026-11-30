package com.argutus.blockades.hook;

import com.argutus.blockades.logic.BlockadeMath;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNpcs (softdepend) - the ONLY source of
 * effectiveness in this plugin (SPEC B4/B14): the hook resolves
 * com.argutus.npcs.logic.ShipMath.blockadeEffectiveness(int,int)
 * on the NPCs plugin's own classloader and calls it. There is no
 * second coverage formula anywhere in this tree (B13 test 2 guards
 * the wiring: BlockadeMath contains no coverage formula of its own).
 *
 * Port/ship/guard reads follow the B14 exposure contract -
 * portsOf(faction), armedShipsAt / berthed ships, portGuards(port)
 * (the count NPCs posts, which INCLUDES mercenary garrisons per
 * R71: posted strength is posted strength) and the sea-route graph
 * (town.routes, mode SHIP). Method resolution is tolerant across
 * candidate names; an absent surface reads as empty / -1 ("no
 * data"), and the manager turns that into the honest B2 denial.
 *
 * R70: fleet-service mercenary hulls (NPCs 29.11 BLOCKADE SERVICE)
 * are read through fleetServiceHullsOf / mercenaryHullsOf when NPCs
 * exposes them; they commit as the HIRER's contribution. The
 * contract group itself lives in NPCs - this hook never builds it.
 */
public final class NpcsHook implements BlockadeMath.EffectivenessSource, RetryableHook {

    public record PortInfo(String id, String name, double capacity, UUID owner) {}
    public record ShipInfo(String id, String name, int tier, boolean armed, boolean committed, boolean mercenary) {}

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method shipMathEffectiveness;
    private boolean effectivenessMissing;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean warnedAbsent, warnedNotReady, warnedNoManager;
    private boolean resolve() {
        if (resolved) return ok;
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
        if (plugin == null) {
            if (!warnedAbsent) { warnedAbsent = true; logger.info("ArgutusNpcs not present (yet) - no ports, no ships, no blockades (geography is the gate, SPEC B2); hook will retry."); }
            return false;
        }
        if (!plugin.isEnabled()) {
            if (!warnedNotReady) { warnedNotReady = true; logger.info("ArgutusNpcs present but not enabled yet - hook will retry."); }
            return false;
        }
        try {
            Object mgrObj;
            try { mgrObj = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                mgrObj = f.get(plugin);
            }
            if (mgrObj == null) {
                if (!warnedNoManager) { warnedNoManager = true; logger.info("ArgutusNpcs manager still null - hook will retry."); }
                return false;
            }
            manager = mgrObj;
            resolved = true;
            try {
                Class<?> shipMath = Class.forName("com.argutus.npcs.logic.ShipMath", true, plugin.getClass().getClassLoader());
                shipMathEffectiveness = shipMath.getMethod("blockadeEffectiveness", int.class, int.class);
                if (!Modifier.isStatic(shipMathEffectiveness.getModifiers())) shipMathEffectiveness = null;
            } catch (ReflectiveOperationException e) { shipMathEffectiveness = null; }
            if (shipMathEffectiveness == null) {
                effectivenessMissing = true;
                logger.warning("ArgutusNpcs ShipMath.blockadeEffectiveness NOT FOUND - effectiveness reads -1 (no data); the NPCs seam needs its B14 passthrough.");
            }
            ok = true;
            logger.info("ArgutusNpcs hooked - ShipMath effectiveness " + (effectivenessMissing ? "MISSING" : "wired") + ".");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolved = true; ok = false;
            logger.warning("HARD FAILURE (cached): ArgutusNpcs enabled but reflective signature resolution failed (" + e.getMessage() + ") - port/ship inputs read as empty until restart.");
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusNpcs"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /**
     * THE effectiveness call (B4): a passthrough to NPCs ShipMath.
     * Returns -1 when the seam is absent (no data) - callers must
     * treat -1 as "unknown", never as a recomputed value.
     */
    @Override
    public double effectiveness(int armedShips, int portGuards) {
        if (!resolve() || shipMathEffectiveness == null) return -1;
        try {
            Object v = shipMathEffectiveness.invoke(null, armedShips, portGuards);
            return v instanceof Number n ? n.doubleValue() : -1;
        } catch (ReflectiveOperationException e) { return -1; }
    }

    // ------------------------------------------------------------ tolerant manager-surface reads

    private Object callManager(String name, Object... args) {
        if (!resolve() || manager == null) return null;
        Method m = managerMethod(name, args);
        if (m == null) return null;
        try { return m.invoke(manager, args); } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    private final Map<String, Method> managerMethodCache = new HashMap<>();

    /**
     * 1.0.11 (code-quality pass): resolve a manager method, caching
     * the scan. The uncached shape ran Class.getMethods() - a fresh
     * full method array - on EVERY callManager call (~30 us measured
     * vs ~0.3 us for a map hit), and hub renders plus the daily
     * cycle make dozens of these calls. Semantics are preserved
     * exactly: the first public method matching name + parameter
     * count is the one invoked, and any invoke failure reads as
     * null, as before. The key carries the argument runtime types
     * because one name is called with different shapes (portsOf is
     * tried with a String, then a UUID). A name that resolves to
     * nothing is NOT cached - it may resolve once the sibling
     * plugin finishes enabling.
     */
    private Method managerMethod(String name, Object[] args) {
        StringBuilder key = new StringBuilder(name).append('/').append(args.length);
        for (Object a : args) key.append('/').append(a == null ? "null" : a.getClass().getName());
        String k = key.toString();
        Method cached = managerMethodCache.get(k);
        if (cached != null) return cached;
        for (Method m : manager.getClass().getMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            managerMethodCache.put(k, m);
            return m;
        }
        return null;
    }

    private Object callManagerAny(String[] names, Object... args) {
        for (String n : names) { Object v = callManager(n, args); if (v != null) return v; }
        return null;
    }

    private static String strField(Object obj, String... names) {
        for (String n : names) {
            try { var m = obj.getClass().getMethod(n); Object v = m.invoke(obj); if (v != null) return String.valueOf(v); }
            catch (ReflectiveOperationException ignored) {}
            try { var f = obj.getClass().getField(n); Object v = f.get(obj); if (v != null) return String.valueOf(v); }
            catch (ReflectiveOperationException ignored) {}
        }
        return "";
    }

    private static double numField(Object obj, String... names) {
        String s = strField(obj, names);
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    private static boolean boolField(Object obj, String... names) {
        return Boolean.parseBoolean(strField(obj, names));
    }

    /** Ports held by a faction (B14: portsOf). Grand Harbors are ports with a bigger capacity (B2.2). */
    public List<PortInfo> portsOf(UUID faction) {
        List<PortInfo> out = new ArrayList<>();
        Object raw = callManagerAny(new String[]{"portsOf", "ports"}, faction == null ? null : faction.toString());
        if (raw == null) raw = callManagerAny(new String[]{"portsOf", "ports"}, faction);
        if (raw instanceof Collection<?> col) for (Object p : col) {
            if (p == null) continue;
            UUID owner = faction;
            String ownerStr = strField(p, "owner", "ownerId", "faction", "factionId");
            try { owner = UUID.fromString(ownerStr); } catch (Exception ignored) {}
            out.add(new PortInfo(strField(p, "id", "portId"), strField(p, "name"),
                    numField(p, "capacity"), owner));
        }
        return out;
    }

    public PortInfo portById(String portId) {
        Object raw = callManagerAny(new String[]{"portById", "port"}, portId);
        if (raw == null) {
            // Fall back to scanning every known port record the manager exposes.
            Object all = callManagerAny(new String[]{"allPorts", "ports"});
            if (all instanceof Collection<?> col) for (Object p : col)
                if (p != null && portId.equals(strField(p, "id", "portId"))) {
                    UUID owner = null;
                    try { owner = UUID.fromString(strField(p, "owner", "ownerId", "faction", "factionId")); } catch (Exception ignored) {}
                    return new PortInfo(portId, strField(p, "name"), numField(p, "capacity"), owner);
                }
            return null;
        }
        UUID owner = null;
        try { owner = UUID.fromString(strField(raw, "owner", "ownerId", "faction", "factionId")); } catch (Exception ignored) {}
        return new PortInfo(portId, strField(raw, "name"), numField(raw, "capacity"), owner);
    }

    /** Berthed, uncommitted armed hulls of a faction, INCLUDING R70 fleet-service mercenary hulls under contract to it. */
    public List<ShipInfo> berthedArmedShips(UUID faction) {
        List<ShipInfo> out = new ArrayList<>();
        Object raw = callManagerAny(new String[]{"armedShipsOf", "berthedShipsOf", "shipsOf", "armedShipsAt"}, faction == null ? null : faction.toString());
        if (raw == null) raw = callManagerAny(new String[]{"armedShipsOf", "berthedShipsOf", "shipsOf", "armedShipsAt"}, faction);
        if (raw instanceof Collection<?> col) for (Object s : col) {
            if (s == null) continue;
            boolean armed = !boolField(s, "unarmed") && (boolField(s, "armed") || numField(s, "tier") > 0);
            boolean committed = boolField(s, "committed", "onTrade", "busy");
            ShipInfo info = new ShipInfo(strField(s, "id", "shipId"), strField(s, "name"),
                    Math.max(1, (int) numField(s, "tier", "capacityTier")), armed, committed,
                    boolField(s, "mercenary", "fleetService"));
            if (info.armed() && !info.committed()) out.add(info);
        }
        // R70 fleet-service hulls join as the hirer's contribution when NPCs exposes the contract surface.
        Object merc = callManagerAny(new String[]{"fleetServiceHullsOf", "mercenaryHullsOf"}, faction == null ? null : faction.toString());
        if (merc == null) merc = callManagerAny(new String[]{"fleetServiceHullsOf", "mercenaryHullsOf"}, faction);
        if (merc instanceof Collection<?> col) for (Object s : col) {
            if (s == null) continue;
            ShipInfo info = new ShipInfo(strField(s, "id", "shipId"), strField(s, "name"),
                    Math.max(1, (int) numField(s, "tier", "capacityTier")), true,
                    boolField(s, "committed", "busy"), true);
            if (!info.committed() && out.stream().noneMatch(o -> o.id().equals(info.id()))) out.add(info);
        }
        return out;
    }

    /** Posted garrison count at the port's claim - mercenary garrisons COUNT in full (R71); NPCs posts the count, we read it. -1 = no data. */
    public int portGuards(String portId) {
        Object v = callManagerAny(new String[]{"portGuards", "guardsAt"}, portId);
        return v instanceof Number n ? n.intValue() : -1;
    }

    /** Sea-route graph connection between two ports (B2.5). Absent surface = false (honest denial). */
    public boolean seaConnected(String fromPortId, String toPortId) {
        Object v = callManagerAny(new String[]{"seaConnected", "connectedBySea", "seaReachable"}, fromPortId, toPortId);
        return Boolean.TRUE.equals(v);
    }

    /** Route hops between two ports on the sea graph; -1 = unreachable/unknown. */
    public int seaHops(String fromPortId, String toPortId) {
        Object v = callManagerAny(new String[]{"seaHops", "routeHops"}, fromPortId, toPortId);
        return v instanceof Number n ? n.intValue() : -1;
    }

    /** The faction's home port id (first port), or "" when it holds none. */
    public String homePortId(UUID faction) {
        List<PortInfo> ports = portsOf(faction);
        return ports.isEmpty() ? "" : ports.get(0).id();
    }

    /**
     * B6 sea-trade share inputs over the trailing window: {sea routes
     * through the given blockaded ports, total active routes}. Null =
     * no data (blockadePressureOf then returns -1 per the contract).
     */
    public int[] seaTradeShareInputs(UUID faction, List<String> blockadedPortIds) {
        Object v = callManagerAny(new String[]{"seaTradeShareInputs", "tradeRouteCounts"},
                faction == null ? null : faction.toString(), blockadedPortIds);
        if (v == null) v = callManagerAny(new String[]{"seaTradeShareInputs", "tradeRouteCounts"}, faction, blockadedPortIds);
        if (v instanceof int[] arr && arr.length >= 2) return arr;
        if (v instanceof List<?> list && list.size() >= 2
                && list.get(0) instanceof Number a && list.get(1) instanceof Number b)
            return new int[]{a.intValue(), b.intValue()};
        return null;
    }

    /** Neutral operator factions whose scheduled sailings call at this port today (B9). Empty when the surface is absent. */
    public List<UUID> neutralOperatorsAt(String portId, UUID portOwner, UUID blockader) {
        List<UUID> out = new ArrayList<>();
        Object v = callManagerAny(new String[]{"neutralOperatorsAt", "operatorsAt"}, portId);
        if (v instanceof Collection<?> col) for (Object o : col) {
            try {
                UUID u = o instanceof UUID uu ? uu : UUID.fromString(String.valueOf(o));
                if (!u.equals(portOwner) && !u.equals(blockader)) out.add(u);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** Enlisted citizens available to crew ships (B2.4) - the standing-soldier pool Factions/NPCs report. -1 = no data. */
    public int enlistedCrewAvailable(UUID faction) {
        Object v = callManagerAny(new String[]{"enlistedCrewAvailable", "standingSoldiersOf", "soldiersOf"},
                faction == null ? null : faction.toString());
        if (v == null) v = callManagerAny(new String[]{"enlistedCrewAvailable", "standingSoldiersOf", "soldiersOf"}, faction);
        return v instanceof Number n ? n.intValue() : -1;
    }
}
