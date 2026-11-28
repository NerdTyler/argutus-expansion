package com.argutus.schemes.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNpcs (softdepend) — the citizen cast
 * schemes address (§S5/§S7 targets, §S2.2 agent assets). Resolution
 * follows the house path (manager() or the manager field ->
 * NpcManager#records() of NpcRecord id/kind/role/ownerId/name/state,
 * the same shape Justice's hook reads).
 *
 * SEAM FLAGS (build report): NPCs 1.2.0 exposes no public
 * kill-citizen or politics-cast API to sibling plugins. killCitizen
 * tries tolerant manager methods (killCitizen / removeCitizen /
 * setCitizenState) and reports false when none exists — the
 * manager then records the death in SchemesData.deaths and marks
 * its own notable record dead, so the act is ledgered even while
 * the seam is unwired; the coordinator's seam pass wires the real
 * death call. The §25.9 politics cast (kin/ambassador/hostage
 * flags) likewise rides the NotableRec registry until NPCs exposes
 * it. Citizens listed here come from records() when it answers.
 */
public final class NpcsHook {

    public record CitizenInfo(String key, String name, UUID ownerFaction, String role, String state) {}

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method recordsMethod;
    private Method rId, rName, rOwnerId, rRole, rState, rKind;
    private boolean recordMethodsTried;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null) {
                logger.info("ArgutusNpcs not present - Schemes addresses its registered notables only.");
                return false;
            }
            try { manager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                manager = f.get(plugin);
            }
            recordsMethod = manager.getClass().getMethod("records");
            ok = true;
            logger.info("ArgutusNpcs hooked - citizen cast readable for scheme targets/assets.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs hook failed (" + e.getMessage() + ") - registered notables only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    private void ensureRecordMethods(Object rec) {
        if (recordMethodsTried) return;
        recordMethodsTried = true;
        Class<?> c = rec.getClass();
        try { rId = c.getMethod("id"); } catch (NoSuchMethodException ignored) {}
        try { rName = c.getMethod("name"); } catch (NoSuchMethodException ignored) {}
        try { rOwnerId = c.getMethod("ownerId"); } catch (NoSuchMethodException ignored) {}
        try { rRole = c.getMethod("role"); } catch (NoSuchMethodException ignored) {}
        try { rState = c.getMethod("state"); } catch (NoSuchMethodException ignored) {}
        try { rKind = c.getMethod("kind"); } catch (NoSuchMethodException ignored) {}
    }

    /** Snapshot of the citizen cast (never NPCs' live structures). */
    public List<CitizenInfo> citizens() {
        if (!resolve()) return List.of();
        try {
            Object v = recordsMethod.invoke(manager);
            if (!(v instanceof Collection<?> col)) return List.of();
            List<CitizenInfo> out = new ArrayList<>();
            for (Object rec : col) {
                ensureRecordMethods(rec);
                if (rId == null) continue;
                Object id = rId.invoke(rec);
                String key = "npc:" + id;
                String name = rName != null ? String.valueOf(rName.invoke(rec)) : key;
                UUID owner = null;
                if (rOwnerId != null && rOwnerId.invoke(rec) instanceof UUID u) owner = u;
                String role = rRole != null ? String.valueOf(rRole.invoke(rec)) : "";
                String state = rState != null ? String.valueOf(rState.invoke(rec)) : "";
                out.add(new CitizenInfo(key, name, owner, role, state));
            }
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) { return List.of(); }
    }

    /**
     * §S7.3: the victim DIES — permanently. Tolerant seam: returns
     * true only when a real NPCs death/state call landed; false
     * means the seam is absent and the manager ledgers the death
     * itself (never silently dropped).
     */
    public boolean killCitizen(String citizenKey) {
        if (!resolve() || citizenKey == null) return false;
        String rawId = citizenKey.startsWith("npc:") ? citizenKey.substring(4) : citizenKey;
        for (String name : new String[]{"killCitizen", "removeCitizen", "setCitizenState", "markCitizenDead"}) {
            for (Method m : manager.getClass().getMethods()) {
                if (!m.getName().equals(name)) continue;
                try {
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length == 1 && pt[0] == String.class) { m.invoke(manager, rawId); return true; }
                    if (pt.length == 2 && pt[0] == String.class && pt[1] == String.class) { m.invoke(manager, rawId, "DEAD"); return true; }
                    if (pt.length == 1) {
                        try { m.invoke(manager, UUID.fromString(rawId)); return true; }
                        catch (Exception ignored) {}
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
        }
        return false;
    }
}
