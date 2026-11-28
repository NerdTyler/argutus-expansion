package com.argutus.schemes.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) — the house
 * pattern (cf. ArgutusJustice's hook): faction identity/government,
 * member ranks, treasury moves, and the Phase 9 espionage seam
 * ArgutusFactions#espionageAccessLevel(UUID, UUID) ->
 * com.argutus.factions.logic.EspionageAccess (NONE/RESIDENT/WORKER/
 * OFFICER), read by name so this plugin never links the enum.
 * If Factions is absent, available() is false and Schemes does not
 * enable its faction systems (a scheme is a faction act, §S1).
 */
public final class FactionsHook {

    public record FactionInfo(UUID id, String name, String governmentId, UUID leader,
                              double treasuryBalance, Set<String> claims,
                              Map<UUID, Integer> memberRanks, long createdAt) {
        public int memberCount() { return memberRanks.size(); }
        /** §S2.4 scheme authority: leader (3), or officer (2) when the officer-rank gate allows. */
        public int rankOf(UUID player) { return memberRanks.getOrDefault(player, -1); }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private Object plugin;
    private Object manager;
    private Method factionOfMethod, byIdMethod, allFactionsMethod, saveMethod;
    private Method fId, fName, fGov, fLeader, fClaims, fTreasury, fMembers, fCreatedAt;
    private Field memberRankField;
    private Method tBalance, tDeposit, tWithdraw;
    private Method espionageAccessMethod; // Phase 9 seam on the plugin class (optional)

    public FactionsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (p == null) {
                logger.warning("ArgutusFactions not present - ArgutusSchemes does not enable its faction systems (a scheme is a faction act, SPEC S1).");
                return false;
            }
            plugin = p;
            manager = plugin.getClass().getMethod("manager").invoke(plugin);
            Class<?> mgr = manager.getClass();
            factionOfMethod = mgr.getMethod("factionOf", UUID.class);
            byIdMethod = mgr.getMethod("byId", UUID.class);
            allFactionsMethod = mgr.getMethod("factions");
            saveMethod = mgr.getMethod("save");
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            fId = factionClass.getMethod("id");
            fName = factionClass.getMethod("name");
            fGov = factionClass.getMethod("governmentId");
            fLeader = factionClass.getMethod("leader");
            fClaims = factionClass.getMethod("claims");
            fTreasury = factionClass.getMethod("treasury");
            fMembers = factionClass.getMethod("members");
            fCreatedAt = factionClass.getMethod("createdAt");
            Class<?> memberDataClass = Class.forName("com.argutus.factions.model.Faction$MemberData");
            memberRankField = memberDataClass.getField("rank");
            try { espionageAccessMethod = plugin.getClass().getMethod("espionageAccessLevel", UUID.class, UUID.class); }
            catch (NoSuchMethodException ignored) { espionageAccessMethod = null; }
            ok = true;
            logger.info("ArgutusFactions hooked - Schemes live" + (espionageAccessMethod != null
                    ? " (Phase 9 espionageAccessLevel seam resolved)." : " (no espionageAccessLevel seam - NPCs/grant access fallback)."));
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFactions hook failed (" + e.getMessage() + ") - Schemes faction systems off.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** True when the Phase 9 espionageAccessLevel seam resolved on the Factions plugin class. */
    public boolean espionageSeamPresent() { return resolve() && espionageAccessMethod != null; }

    /** Phase 9 seam: Factions' own espionage access of actor inside target, by enum name ("" when the seam is absent). */
    public String espionageAccessLevel(UUID actorFaction, UUID targetFaction) {
        if (!resolve() || espionageAccessMethod == null || actorFaction == null || targetFaction == null) return "";
        try {
            Object v = espionageAccessMethod.invoke(plugin, actorFaction, targetFaction);
            return v == null ? "" : String.valueOf(v);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }

    private boolean resolveTreasury(Object faction) {
        if (tBalance != null) return true;
        try {
            Object treasury = fTreasury.invoke(faction);
            if (treasury == null) return false;
            Class<?> ledger = treasury.getClass();
            tBalance = ledger.getMethod("balance");
            tDeposit = ledger.getMethod("deposit", double.class);
            tWithdraw = ledger.getMethod("withdraw", double.class);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    private static int rankLevel(Object rankEnum) {
        if (rankEnum == null) return 1;
        return switch (String.valueOf(rankEnum)) {
            case "LEADER" -> 3;
            case "OFFICER" -> 2;
            case "RECRUIT" -> 0;
            default -> 1;
        };
    }

    private FactionInfo info(Object faction) {
        if (faction == null) return null;
        try {
            double bal = 0;
            if (resolveTreasury(faction)) bal = ((Number) tBalance.invoke(fTreasury.invoke(faction))).doubleValue();
            Set<String> claims = new HashSet<>();
            if (fClaims.invoke(faction) instanceof Set<?> s) for (Object o : s) claims.add(String.valueOf(o));
            Map<UUID, Integer> ranks = new HashMap<>();
            if (fMembers.invoke(faction) instanceof Map<?, ?> mm) for (var e : mm.entrySet()) {
                if (e.getKey() instanceof UUID u && e.getValue() != null)
                    ranks.put(u, rankLevel(memberRankField.get(e.getValue())));
            }
            return new FactionInfo(
                    (UUID) fId.invoke(faction), (String) fName.invoke(faction), (String) fGov.invoke(faction),
                    (UUID) fLeader.invoke(faction), bal, claims, ranks,
                    ((Number) fCreatedAt.invoke(faction)).longValue());
        } catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo factionOf(UUID player) {
        if (!resolve()) return null;
        try { return info(factionOfMethod.invoke(manager, player)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo byId(UUID factionId) {
        if (!resolve() || factionId == null) return null;
        try { return info(byIdMethod.invoke(manager, factionId)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public List<FactionInfo> allFactions() {
        if (!available()) return List.of();
        try {
            Object all = allFactionsMethod.invoke(manager);
            List<FactionInfo> out = new ArrayList<>();
            if (all instanceof Map<?, ?> map) for (Object f : map.values()) { var i = info(f); if (i != null) out.add(i); }
            else if (all instanceof Collection<?> col) for (Object f : col) { var i = info(f); if (i != null) out.add(i); }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    public double treasuryBalance(UUID factionId) {
        FactionInfo i = byId(factionId);
        return i == null ? 0 : i.treasuryBalance();
    }

    public boolean treasuryDeposit(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            tDeposit.invoke(fTreasury.invoke(faction), amount);
            saveMethod.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** Withdraw = money spent out of the treasury (bribes, forgers, safehouses — §S2.3, no spawned funds). */
    public boolean treasuryWithdraw(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            Object t = fTreasury.invoke(faction);
            if (((Number) tBalance.invoke(t)).doubleValue() < amount) return false;
            Object result = tWithdraw.invoke(t, amount);
            saveMethod.invoke(manager);
            return !(result instanceof Boolean b) || b;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** Move money between treasuries; returns the amount actually moved (0 if the source cannot pay). */
    public double transfer(UUID fromId, UUID toId, double amount) {
        if (amount <= 0) return 0;
        double move = Math.min(amount, treasuryBalance(fromId));
        if (move <= 0) return 0;
        if (!treasuryWithdraw(fromId, move)) return 0;
        if (!treasuryDeposit(toId, move)) { treasuryDeposit(fromId, move); return 0; }
        return move;
    }
}
