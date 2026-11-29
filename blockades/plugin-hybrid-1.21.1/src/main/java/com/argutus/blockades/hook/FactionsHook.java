package com.argutus.blockades.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) - the house
 * pattern, narrowed to what blockades need (SPEC B2/B5/B8/B10):
 * faction identity, member ranks for command authority, pairwise
 * war state, and treasury moves (upkeep + the B8.4 indemnity ride
 * the faction treasury). Resolution is tolerant: every read
 * degrades to empty/false/0 when Factions or a method is absent,
 * and the manager turns that into the honest B2 denial - never an
 * exception, never a silent success.
 *
 * Resolved API (verified against the sibling hooks' record of
 * Factions 1.4.0): ArgutusFactions#manager() -> factionOf(UUID),
 * byId(UUID), factions(), wars(), save(); Faction: id(), name(),
 * leader(), members(), treasury(); WarData public fields since /
 * endedAt with scoreFor(pairKey, factionId) - war parties are read
 * from the wars() elements' a/b accessors or fields, tolerantly;
 * TreasuryLedger: balance(), deposit(double), withdraw(double).
 */
public final class FactionsHook implements RetryableHook {

    public record FactionInfo(UUID id, String name, UUID leader, Map<UUID, Integer> memberRanks, double treasuryBalance) {
        public int rankOf(UUID player) {
            if (player == null) return -1;
            if (player.equals(leader)) return 3;
            return memberRanks.getOrDefault(player, -1);
        }
        /** B10: leader, or an officer holding command rank (the muster authority). Rank scale LEADER=3, OFFICER=2. */
        public boolean hasCommandRank(UUID player) { return rankOf(player) >= 2; }
    }

    public record WarInfo(String warId, UUID a, UUID b, long endedAt) {
        public boolean active() { return endedAt <= 0; }
        public boolean between(UUID x, UUID y) {
            return a != null && b != null && ((a.equals(x) && b.equals(y)) || (a.equals(y) && b.equals(x)));
        }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method factionOfMethod, byIdMethod, allFactionsMethod, warsMethod, saveMethod;
    private Method fId, fName, fLeader, fMembers, fTreasury;
    private Method tBalance, tDeposit, tWithdraw;

    public FactionsHook(Logger logger) { this.logger = logger; }

    private boolean warnedAbsent, warnedNotReady, warnedNoManager;
    private boolean resolve() {
        if (resolved) return ok;
        // HIGH-1 (NPCs 1.4.2 pattern): transients NEVER latch.
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
        if (p == null) {
            if (!warnedAbsent) { warnedAbsent = true; logger.warning("ArgutusFactions not present (yet) - blockades cannot exist (a blockade is war state, SPEC B1); hook will retry."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!warnedNotReady) { warnedNotReady = true; logger.info("ArgutusFactions present but not enabled yet - hook will retry."); }
            return false;
        }
        try {
            Object mgrObj = p.getClass().getMethod("manager").invoke(p);
            if (mgrObj == null) {
                if (!warnedNoManager) { warnedNoManager = true; logger.info("ArgutusFactions manager() still null - hook will retry."); }
                return false;
            }
            manager = mgrObj;
            // Genuine post-enable reflective failure from here on may hard-cache.
            resolved = true;
            Class<?> mgr = manager.getClass();
            factionOfMethod = mgr.getMethod("factionOf", UUID.class);
            byIdMethod = mgr.getMethod("byId", UUID.class);
            allFactionsMethod = mgr.getMethod("factions");
            warsMethod = mgr.getMethod("wars");
            try { saveMethod = mgr.getMethod("save"); } catch (NoSuchMethodException ignored) { saveMethod = null; }
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            fId = factionClass.getMethod("id");
            fName = factionClass.getMethod("name");
            fLeader = factionClass.getMethod("leader");
            fMembers = factionClass.getMethod("members");
            fTreasury = factionClass.getMethod("treasury");
            ok = true;
            logger.info("ArgutusFactions hooked - blockade war state live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolved = true; ok = false;
            logger.warning("HARD FAILURE (cached): ArgutusFactions enabled but reflective signature resolution failed (" + e.getMessage() + ") - blockade commits will be refused until restart.");
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusFactions"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    private FactionInfo infoOf(Object faction) {
        if (faction == null) return null;
        try {
            UUID id = (UUID) fId.invoke(faction);
            String name = String.valueOf(fName.invoke(faction));
            UUID leader = (UUID) fLeader.invoke(faction);
            Map<UUID, Integer> ranks = new java.util.HashMap<>();
            Object members = fMembers.invoke(faction);
            if (members instanceof Map<?, ?> map) for (var e : map.entrySet()) {
                if (e.getKey() instanceof UUID u) ranks.put(u, rankValue(e.getValue()));
            }
            return new FactionInfo(id, name, leader, ranks, treasuryBalance(faction));
        } catch (ReflectiveOperationException e) { return null; }
    }

    private static int rankValue(Object rankObj) {
        if (rankObj == null) return 0;
        if (rankObj instanceof Number n) return n.intValue();
        try {
            Object v = rankObj.getClass().getMethod("rank").invoke(rankObj);
            if (v instanceof Number n) return n.intValue();
        } catch (ReflectiveOperationException ignored) {}
        try {
            Field f = rankObj.getClass().getField("rank");
            Object v = f.get(rankObj);
            if (v instanceof Number n) return n.intValue();
        } catch (ReflectiveOperationException ignored) {}
        String s = String.valueOf(rankObj).toUpperCase();
        if (s.contains("LEADER")) return 3;
        if (s.contains("OFFICER")) return 2;
        if (s.contains("MEMBER")) return 1;
        return 0;
    }

    private Object factionObj(UUID id) {
        if (!resolve() || id == null) return null;
        try { return byIdMethod.invoke(manager, id); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo byId(UUID id) { return infoOf(factionObj(id)); }

    public FactionInfo factionOf(UUID player) {
        if (!resolve() || player == null) return null;
        try { return infoOf(factionOfMethod.invoke(manager, player)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public List<FactionInfo> factions() {
        List<FactionInfo> out = new ArrayList<>();
        if (!resolve()) return out;
        try {
            Object all = allFactionsMethod.invoke(manager);
            if (all instanceof Collection<?> col) for (Object f : col) { FactionInfo i = infoOf(f); if (i != null) out.add(i); }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    // ------------------------------------------------------------ treasury

    private Object treasuryObj(Object faction) {
        if (faction == null) return null;
        try {
            Object t = fTreasury.invoke(faction);
            if (t != null && tBalance == null) {
                Class<?> tc = t.getClass();
                tBalance = tc.getMethod("balance");
                try { tDeposit = tc.getMethod("deposit", double.class); } catch (NoSuchMethodException ignored) {}
                try { tWithdraw = tc.getMethod("withdraw", double.class); } catch (NoSuchMethodException ignored) {}
            }
            return t;
        } catch (ReflectiveOperationException e) { return null; }
    }

    public double treasuryBalance(Object faction) {
        Object t = treasuryObj(faction);
        if (t == null || tBalance == null) return 0;
        try { Object v = tBalance.invoke(t); return v instanceof Number n ? n.doubleValue() : 0; }
        catch (ReflectiveOperationException e) { return 0; }
    }

    public double balanceOf(UUID factionId) { return treasuryBalance(factionObj(factionId)); }

    /** Withdraw exactly amount; false (and no partial move) when the treasury cannot cover it - a blockade never fights on credit (B5). */
    public boolean withdraw(UUID factionId, double amount) {
        if (amount <= 0) return true;
        Object t = treasuryObj(factionObj(factionId));
        if (t == null || tWithdraw == null) return false;
        if (treasuryBalance(factionObj(factionId)) < amount) return false;
        try { tWithdraw.invoke(t, amount); saveQuietly(); return true; }
        catch (ReflectiveOperationException e) { return false; }
    }

    public boolean deposit(UUID factionId, double amount) {
        if (amount <= 0) return true;
        Object t = treasuryObj(factionObj(factionId));
        if (t == null || tDeposit == null) return false;
        try { tDeposit.invoke(t, amount); saveQuietly(); return true; }
        catch (ReflectiveOperationException e) { return false; }
    }

    /** Treasury-to-treasury transfer (B8.4 indemnity): moves exactly amount, or nothing at all. */
    public boolean transfer(UUID from, UUID to, double amount) {
        if (amount <= 0) return false;
        if (balanceOf(from) < amount) return false;
        if (!withdraw(from, amount)) return false;
        if (!deposit(to, amount)) { deposit(from, amount); return false; }
        return true;
    }

    private void saveQuietly() {
        if (saveMethod == null) return;
        try { saveMethod.invoke(manager); } catch (ReflectiveOperationException ignored) {}
    }

    // ------------------------------------------------------------ wars

    public List<WarInfo> wars() {
        List<WarInfo> out = new ArrayList<>();
        if (!resolve()) return out;
        try {
            Object all = warsMethod.invoke(manager);
            if (all instanceof Map<?, ?> map) for (var e : map.entrySet()) {
                WarInfo w = warInfo(String.valueOf(e.getKey()), e.getValue());
                if (w != null) out.add(w);
            } else if (all instanceof Collection<?> col) {
                int i = 0;
                for (Object o : col) { WarInfo w = warInfo("war-" + (i++), o); if (w != null) out.add(w); }
            }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    private WarInfo warInfo(String key, Object war) {
        if (war == null) return null;
        UUID a = uuidMember(war, "a"), b = uuidMember(war, "b");
        long endedAt = 0;
        try {
            Field f = war.getClass().getField("endedAt");
            Object v = f.get(war);
            if (v instanceof Number n) endedAt = n.longValue();
        } catch (ReflectiveOperationException ignored) {}
        String warId = key;
        Object idv = memberValue(war, "warId");
        if (idv == null) idv = memberValue(war, "id");
        if (idv != null) warId = String.valueOf(idv);
        if (a == null || b == null) return null;
        return new WarInfo(warId, a, b, endedAt);
    }

    private static Object memberValue(Object obj, String name) {
        try {
            Method m = obj.getClass().getMethod(name);
            return m.invoke(obj);
        } catch (ReflectiveOperationException ignored) {}
        try {
            Field f = obj.getClass().getField(name);
            return f.get(obj);
        } catch (ReflectiveOperationException ignored) {}
        return null;
    }

    private static UUID uuidMember(Object obj, String name) {
        Object v = memberValue(obj, name);
        if (v instanceof UUID u) return u;
        if (v != null) try { return UUID.fromString(String.valueOf(v)); } catch (IllegalArgumentException ignored) {}
        return null;
    }

    public boolean atWarBetween(UUID a, UUID b) {
        if (a == null || b == null) return false;
        for (WarInfo w : wars()) if (w.active() && w.between(a, b)) return true;
        return false;
    }

    /** The active war record between two factions, or null. Relations are pairwise (B2.1). */
    public WarInfo warBetween(UUID a, UUID b) {
        for (WarInfo w : wars()) if (w.active() && w.between(a, b)) return w;
        return null;
    }

    public boolean warActive(String warId) {
        for (WarInfo w : wars()) if (w.warId().equals(warId)) return w.active();
        return false;
    }
}
