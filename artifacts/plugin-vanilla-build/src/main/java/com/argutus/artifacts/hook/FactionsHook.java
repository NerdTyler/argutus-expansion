package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) — the house
 * pattern, trimmed to what Artifacts reads: faction identity,
 * member ranks (LEADER=3, OFFICER=2, MEMBER=1, RECRUIT=0), war
 * state (A8.2/A8.3 — the war state, not the chest, decides theft
 * vs capture) and treasury moves (commission escrow, ransom,
 * the rite). If Factions is absent, available() is false and
 * Artifacts runs its personal-masterwork subset (SPEC A15: no
 * faction regalia, vaults or displays; gifts and provenance
 * still work).
 *
 * Resolved API (verified against Factions 1.4.x, as in Justice):
 *   ArgutusFactions#manager() -> FactionManager: factionOf(UUID),
 *   byId(UUID), factions(), wars(), save()
 *   Faction: id(), name(), leader(), members(), treasury(), createdAt()
 *   WarData: fields since / types / endedAt; the wars map key is "a|b"
 *   TreasuryLedger: balance(), deposit(double), withdraw(double)
 */
public final class FactionsHook implements RetryableHook {

    public record FactionInfo(UUID id, String name, UUID leader,
                              Map<UUID, Integer> memberRanks, long createdAt) {
        public int rankOf(UUID player) { return memberRanks.getOrDefault(player, -1); }
        public boolean isLeader(UUID player) { return player != null && player.equals(leader); }
        public boolean isOfficer(UUID player) { return rankOf(player) >= 2; }
    }

    public record WarInfo(UUID a, UUID b, long endedAt) {
        public boolean active() { return endedAt <= 0; }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned, managerNullWarned;
    private Object manager;
    private Method factionOfMethod, byIdMethod, allFactionsMethod, warsMethod, saveMethod;
    private Method fId, fName, fLeader, fTreasury, fMembers, fCreatedAt;
    private Field warEndedAt, memberRankField;
    private Method tBalance, tDeposit, tWithdraw;

    public FactionsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
        if (p == null) {
            if (!absentWarned) { absentWarned = true;
                logger.info("ArgutusFactions not present (yet) - Artifacts runs its personal subset (A15): no faction regalia, vaults or displays; will retry."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true;
                logger.info("ArgutusFactions present but not enabled yet - factions hook will retry."); }
            return false;
        }
        Object mgrObj;
        try { mgrObj = p.getClass().getMethod("manager").invoke(p); }
        catch (ReflectiveOperationException e) {
            // manager() seam itself unreachable on an enabled plugin: genuine failure.
            resolved = true; ok = false;
            logger.warning("ArgutusFactions hook HARD-CACHED (genuine post-enable signature failure; will not retry) - manager() seam failed (" + e.getMessage() + ").");
            return false;
        }
        if (mgrObj == null) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusFactions manager() is null (not finished enabling) - factions hook will retry, NOT cached."); }
            return false;
        }
        manager = mgrObj;
        resolved = true;
        try {
            Class<?> mgr = manager.getClass();
            factionOfMethod = mgr.getMethod("factionOf", UUID.class);
            byIdMethod = mgr.getMethod("byId", UUID.class);
            allFactionsMethod = mgr.getMethod("factions");
            warsMethod = mgr.getMethod("wars");
            saveMethod = mgr.getMethod("save");
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            fId = factionClass.getMethod("id");
            fName = factionClass.getMethod("name");
            fLeader = factionClass.getMethod("leader");
            fTreasury = factionClass.getMethod("treasury");
            fMembers = factionClass.getMethod("members");
            fCreatedAt = factionClass.getMethod("createdAt");
            Class<?> warClass = Class.forName("com.argutus.factions.FactionManager$WarData");
            warEndedAt = warClass.getField("endedAt");
            Class<?> memberDataClass = Class.forName("com.argutus.factions.model.Faction$MemberData");
            memberRankField = memberDataClass.getField("rank");
            ok = true;
            logger.info("ArgutusFactions hooked - faction regalia, vaults, displays and war-state capture live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFactions hook HARD-CACHED (genuine post-enable signature failure; will not retry) (" + e.getMessage() + ") - Artifacts personal subset only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusFactions"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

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
            default -> 1; // MEMBER
        };
    }

    private FactionInfo info(Object faction) {
        if (faction == null) return null;
        try {
            Map<UUID, Integer> ranks = new HashMap<>();
            if (fMembers.invoke(faction) instanceof Map<?, ?> mm) for (var e : mm.entrySet()) {
                if (e.getKey() instanceof UUID u && e.getValue() != null)
                    ranks.put(u, rankLevel(memberRankField.get(e.getValue())));
            }
            return new FactionInfo((UUID) fId.invoke(faction), (String) fName.invoke(faction),
                    (UUID) fLeader.invoke(faction), ranks,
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

    public List<WarInfo> wars() {
        if (!available()) return List.of();
        try {
            Object wars = warsMethod.invoke(manager);
            if (!(wars instanceof Map<?, ?> map)) return List.of();
            List<WarInfo> out = new ArrayList<>();
            for (var e : map.entrySet()) {
                String[] parts = String.valueOf(e.getKey()).split("\\|");
                if (parts.length != 2) continue;
                try {
                    out.add(new WarInfo(UUID.fromString(parts[0]), UUID.fromString(parts[1]),
                            warEndedAt.getLong(e.getValue())));
                } catch (IllegalArgumentException ignored) {}
            }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    public boolean atWarBetween(UUID a, UUID b) {
        if (a == null || b == null) return false;
        for (WarInfo w : wars())
            if (w.active() && ((w.a().equals(a) && w.b().equals(b)) || (w.a().equals(b) && w.b().equals(a)))) return true;
        return false;
    }

    public double treasuryBalance(UUID factionId) {
        if (!resolve() || factionId == null) return 0;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return 0;
            return ((Number) tBalance.invoke(fTreasury.invoke(faction))).doubleValue();
        } catch (ReflectiveOperationException e) { return 0; }
    }

    public boolean treasuryDeposit(UUID factionId, double amount) {
        if (!resolve() || factionId == null || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            tDeposit.invoke(fTreasury.invoke(faction), amount);
            saveMethod.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    public boolean treasuryWithdraw(UUID factionId, double amount) {
        if (!resolve() || factionId == null || amount <= 0) return false;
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
}
