package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNpcs (softdepend) — same resolution path as
 * ArgutusCrown's hook: ArgutusNpcs#manager() (or the manager field) ->
 * NpcManager#records() of NpcRecord (id/kind/role/ownerType/ownerId/name/
 * state), plus NpcManager#town() -> TownStore, whose PUBLIC FIELDS carry
 * the pre-Tournaments holding record Tournaments migrates from and syncs against
 * (SPEC §J1): prisoners, crimeLog, atrocity and the designated stores
 * (food chests feed prisoners, §J6). Without NPCs there are no citizens
 * to prosecute or hold, but player crime/courts/prisons still work.
 *
 * TownStore fields are read reflectively by name (getField on the town
 * object) so a store-shape change degrades one read at a time instead of
 * failing the whole hook. All map/list reads return snapshot copies —
 * callers never mutate NPCs' live structures through this hook.
 */
public final class NpcsHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object manager;
    private Method recordsMethod, townMethod;
    private Method citizenNamesMethod;
    private boolean citizenNamesTried;
    private Method rKind, rOwnerType, rOwnerId, rState, rId, rName;
    private Field townPrisoners, townCrimeLog, townAtrocity, townStores;
    private boolean townFieldsTried;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
        if (plugin == null) {
            if (!absentWarned) { absentWarned = true; logger.info("ArgutusNpcs not present (yet) - Tournaments has no citizens to prosecute; player courts/prisons still work; hook retries on next use."); }
            return false;
        }
        if (!plugin.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusNpcs present but not enabled yet - hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            try { manager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                // Fall back to the manager field, like Faith's hook tolerates.
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                manager = f.get(plugin);
            }
            if (manager == null) {
                resolved = false; // enabled but manager seam still null: transient, retry next call
                logger.info("ArgutusNpcs enabled but manager still null - hook will retry.");
                return false;
            }
            recordsMethod = manager.getClass().getMethod("records");
            try { townMethod = manager.getClass().getMethod("town"); } catch (NoSuchMethodException ignored) { townMethod = null; }
            Object probe = recordsMethod.invoke(manager);
            if (!(probe instanceof Collection<?> col) || col.isEmpty()) {
                // Class shape unknown until a record exists; resolve record methods lazily.
                ok = true;
                logger.info("ArgutusNpcs hooked (no citizen records yet).");
                return true;
            }
            ensureRecordMethods(col.iterator().next());
            ok = true;
            logger.info("ArgutusNpcs hooked - Tournaments citizen prosecutions + prisoner migration live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs present and ENABLED but its API could not be resolved — GENUINE signature failure, cached for this session (" + e.getMessage() + ") - citizen inputs read as empty.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    private void ensureRecordMethods(Object rec) throws ReflectiveOperationException {
        if (rKind != null) return;
        Class<?> recClass = rec.getClass();
        rKind = recClass.getMethod("kind");
        rOwnerType = recClass.getMethod("ownerType");
        rOwnerId = recClass.getMethod("ownerId");
        try { rState = recClass.getMethod("state"); } catch (NoSuchMethodException ignored) { rState = null; }
        try { rId = recClass.getMethod("id"); } catch (NoSuchMethodException ignored) { rId = null; }
        try { rName = recClass.getMethod("name"); } catch (NoSuchMethodException ignored) { rName = null; }
    }

    private Collection<?> recordsRaw() {
        if (!resolve()) return List.of();
        try {
            Object all = recordsMethod.invoke(manager);
            return all instanceof Collection<?> col ? col : List.of();
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    /** Alive CITIZEN records per owning faction (ownerType FACTION). */
    public Map<UUID, Integer> citizensPerFaction() {
        Map<UUID, Integer> out = new HashMap<>();
        for (Object rec : recordsRaw()) {
            if (rec == null) continue;
            try {
                ensureRecordMethods(rec);
                if (!"CITIZEN".equalsIgnoreCase(String.valueOf(rKind.invoke(rec)))) continue;
                if (!"FACTION".equalsIgnoreCase(String.valueOf(rOwnerType.invoke(rec)))) continue;
                if (rState != null) {
                    String st = String.valueOf(rState.invoke(rec));
                    if ("DEAD".equals(st) || "QUIT".equals(st)) continue;
                }
                try {
                    UUID owner = UUID.fromString(String.valueOf(rOwnerId.invoke(rec)));
                    out.merge(owner, 1, Integer::sum);
                } catch (IllegalArgumentException ignored) {}
            } catch (ReflectiveOperationException ignored) {}
        }
        return out;
    }

    public int citizensOf(UUID factionId) {
        return citizensPerFaction().getOrDefault(factionId, 0);
    }

    /** The record whose id() matches npcId, or null. Ids are UUIDs in NPCs; compare as strings either way. */
    private Object recordById(String npcId) {
        if (npcId == null || npcId.isBlank()) return null;
        for (Object rec : recordsRaw()) {
            if (rec == null) continue;
            try {
                ensureRecordMethods(rec);
                if (rId == null) return null;
                if (npcId.equals(String.valueOf(rId.invoke(rec)))) return rec;
            } catch (ReflectiveOperationException ignored) { return null; }
        }
        return null;
    }

    public boolean citizenExists(String npcId) {
        return recordById(npcId) != null;
    }

    /** Display name of a citizen record, or null when the record (or NPCs) is absent. */
    public String citizenName(String npcId) {
        Object rec = recordById(npcId);
        if (rec == null || rName == null) return null;
        try {
            Object n = rName.invoke(rec);
            return n == null ? null : String.valueOf(n);
        } catch (ReflectiveOperationException e) { return null; }
    }

    // ------------------------------------------------------------ TownStore reads (§J1 migration / daily sync)

    /** The live TownStore object, or null when NPCs / the town() accessor is absent. */
    private Object town() {
        if (!resolve() || townMethod == null) return null;
        try { return townMethod.invoke(manager); }
        catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    private void ensureTownFields(Object town) {
        if (townFieldsTried) return;
        townFieldsTried = true;
        Class<?> tc = town.getClass();
        try { townPrisoners = tc.getField("prisoners"); } catch (NoSuchFieldException ignored) {}
        try { townCrimeLog = tc.getField("crimeLog"); } catch (NoSuchFieldException ignored) {}
        try { townAtrocity = tc.getField("atrocity"); } catch (NoSuchFieldException ignored) {}
        try { townStores = tc.getField("stores"); } catch (NoSuchFieldException ignored) {}
    }

    private static Map<String, Map<String, Object>> snapshotMapOfMaps(Object raw) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> map) for (var e : map.entrySet()) {
            Map<String, Object> inner = new LinkedHashMap<>();
            if (e.getValue() instanceof Map<?, ?> im) for (var ie : im.entrySet())
                inner.put(String.valueOf(ie.getKey()), ie.getValue());
            out.put(String.valueOf(e.getKey()), inner);
        }
        return out;
    }

    /**
     * Snapshot of NPCs' prisoner holds: npcId -> {holder, origin,
     * capturedAt, jailDays, domestic}. This is the §J1 migration source —
     * Tournaments imports these as holding records on first run and reads
     * them on the daily sync; NPCs stays the fallback holder when
     * Tournaments is absent. Empty map when NPCs is absent.
     */
    public Map<String, Map<String, Object>> prisonerHolds() {
        Object town = town();
        if (town == null) return Map.of();
        ensureTownFields(town);
        if (townPrisoners == null) return Map.of();
        try { return snapshotMapOfMaps(townPrisoners.get(town)); }
        catch (ReflectiveOperationException | RuntimeException e) { return Map.of(); }
    }

    /** Copy of NPCs' crime log lines ("date|factionId|text"). Empty when NPCs is absent. */
    public List<String> crimeLog() {
        Object town = town();
        if (town == null) return List.of();
        ensureTownFields(town);
        if (townCrimeLog == null) return List.of();
        try {
            Object raw = townCrimeLog.get(town);
            List<String> out = new ArrayList<>();
            if (raw instanceof Collection<?> col) for (Object o : col) if (o != null) out.add(String.valueOf(o));
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) { return List.of(); }
    }

    /**
     * Snapshot of NPCs' atrocity ledger: playerUuid -> {infamy,
     * lastDecay, outlawUntil, debt, debtOwnerType, debtOwnerId,
     * killLog}. A recorded atrocity is automatically an offense record
     * (§J2 murder-of-civilian mirror). Empty when NPCs is absent.
     */
    public Map<String, Map<String, Object>> atrocity() {
        Object town = town();
        if (town == null) return Map.of();
        ensureTownFields(town);
        if (townAtrocity == null) return Map.of();
        try { return snapshotMapOfMaps(townAtrocity.get(town)); }
        catch (ReflectiveOperationException | RuntimeException e) { return Map.of(); }
    }

    /** The food-chest reference designated for an owner key (prisoners eat from it, fed last — §J6), or null. */
    public String foodChestRef(String ownerKey) {
        if (ownerKey == null) return null;
        Object town = town();
        if (town == null) return null;
        ensureTownFields(town);
        if (townStores == null) return null;
        try {
            Object raw = townStores.get(town);
            if (!(raw instanceof Map<?, ?> stores)) return null;
            Object store = stores.get(ownerKey);
            if (!(store instanceof Map<?, ?> sm)) return null;
            Object food = sm.get("food");
            if (food == null) return null;
            String ref = String.valueOf(food);
            return ref.isBlank() ? null : ref;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    // ------------------------------------------------------------ Tournaments champions (§T4)

    /** Find a citizen record by display name (case-insensitive), returning its id, or null. */
    public String citizenIdByName(String name) {
        if (name == null || name.isBlank()) return null;
        for (Object rec : recordsRaw()) {
            if (rec == null) continue;
            try {
                ensureRecordMethods(rec);
                if (rName == null || rId == null) return null;
                Object n = rName.invoke(rec);
                if (n != null && name.equalsIgnoreCase(String.valueOf(n))) return String.valueOf(rId.invoke(rec));
            } catch (ReflectiveOperationException ignored) { return null; }
        }
        return null;
    }

    /**
     * Living citizen display names of one faction, via NPCs'
     * citizenNames(UUID) enumeration (ArgutusNPCs 1.5.26+). The
     * method is OPTIONAL and resolved lazily in its own try/catch —
     * the town() pattern: NPCs builds without it (and NPCs absent
     * entirely) degrade to an empty list, never an error and never
     * a poisoned hook resolution (1.0.4, re-audit V13). Tab
     * completion is the only consumer; it must stay honest when
     * there is nothing to complete from.
     */
    public List<String> citizenNames(UUID factionId) {
        if (factionId == null || !resolve()) return List.of();
        if (!citizenNamesTried) {
            citizenNamesTried = true;
            try { citizenNamesMethod = manager.getClass().getMethod("citizenNames", UUID.class); }
            catch (NoSuchMethodException ignored) { citizenNamesMethod = null; }
        }
        if (citizenNamesMethod == null) return List.of();
        try {
            Object raw = citizenNamesMethod.invoke(manager, factionId);
            if (!(raw instanceof Collection<?> col)) return List.of();
            List<String> out = new ArrayList<>();
            for (Object o : col) if (o != null) out.add(String.valueOf(o));
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) { return List.of(); }
    }

    /** The faction (ownerId) a citizen belongs to, or null. Champions fight for their faction of citizenship (§T4). */
    public UUID citizenFaction(String npcId) {
        Object rec = recordById(npcId);
        if (rec == null) return null;
        try {
            ensureRecordMethods(rec);
            return UUID.fromString(String.valueOf(rOwnerId.invoke(rec)));
        } catch (ReflectiveOperationException | IllegalArgumentException e) { return null; }
    }

    /**
     * §T4: a champion's combat rating derives from the citizen's place
     * on the MILITARY RANK LADDER — no new stat block is invented; the
     * ladder IS the stat block. Best-effort reflective reads of the
     * rank / promotion inputs the citizen record already carries
     * (rank name or step, promotion score, kit tier); an unenlisted or
     * unreadable citizen fights at Recruit-equivalent rating.
     * Returns SimMath.combatRating(step, promotionScore, kitTier).
     */
    public int championRating(String npcId) {
        Object rec = recordById(npcId);
        if (rec == null) return com.argutus.tournaments.logic.SimMath.combatRating(0, 0, 0);
        int step = 0; double promo = 0; int kit = 0;
        try {
            ensureRecordMethods(rec);
            Class<?> rc = rec.getClass();
            for (String mname : new String[]{"militaryRank", "rankName", "rank"}) {
                try {
                    Object v = rc.getMethod(mname).invoke(rec);
                    if (v instanceof Number n) { step = n.intValue(); break; }
                    if (v != null) { step = com.argutus.tournaments.logic.SimMath.ladderStep(String.valueOf(v)); break; }
                } catch (NoSuchMethodException ignored) {}
            }
            for (String mname : new String[]{"promotionScore", "serviceScore"}) {
                try {
                    Object v = rc.getMethod(mname).invoke(rec);
                    if (v instanceof Number n) { promo = n.doubleValue(); break; }
                } catch (NoSuchMethodException ignored) {}
            }
            for (String mname : new String[]{"kitTier", "gearTier"}) {
                try {
                    Object v = rc.getMethod(mname).invoke(rec);
                    if (v instanceof Number n) { kit = n.intValue(); break; }
                } catch (NoSuchMethodException ignored) {}
            }
        } catch (ReflectiveOperationException ignored) {}
        return com.argutus.tournaments.logic.SimMath.combatRating(step, promo, kit);
    }

    /** Teleport a citizen entity to a location is NPCs' business; Tournaments only asks whether the citizen exists. */
    public boolean championAvailable(String npcId) { return citizenExists(npcId); }
}
