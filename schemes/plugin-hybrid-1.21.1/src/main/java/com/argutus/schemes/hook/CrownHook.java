package com.argutus.schemes.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCrown (softdepend) — the claim store
 * and the legitimacy LEDGER (§S4, §S0 law). Schemes is a CONSUMER
 * of Crown §C2/§C4, never a rebuild:
 *
 *   reads:  ArgutusCrown#legitimacyOf(UUID) (public API, verified
 *           against Crown 1.x), CrownManager#fabrications via
 *           ArgutusCrown#manager() for the R58 project-XOR check.
 *   writes: attempted reflectively, tolerantly, in order —
 *           manager#createFabricatedClaim(UUID,UUID,String,String)
 *           / #mintFabricatedClaim(...) / #fileLegitimacyEvent(
 *           UUID,String,double) / #addLegitimacyEvent(...) /
 *           #destroyClaim(String) / #grantCasusBelli(...).
 *
 * SEAM FLAG (build report): Crown 1.x exposes NO public claim-mint,
 * legitimacy-event or casus-belli API — legitimacyOf is read-only
 * by design (§C4: no API path adds legitimacy outside the ledger).
 * When a write seam is absent the manager records the act in
 * SchemesData's own ledgers (legitimacyEvents / casusBelli /
 * minted-claim records) and logs it, so the coordinator's Phase 9 /
 * Crown seam pass can wire the real calls without a Schemes
 * rebuild. Nothing here ever writes a legitimacy VALUE.
 */
public final class CrownHook implements RetryableHook {
    private final Logger logger;
    // 1.0.1 (HIGH-1): transients never latch; only a genuine post-enable
    // reflective signature failure hard-caches (see HookLatch). The old
    // code was also a verified NULL-SEAM: manager() returning null
    // mid-enable NPE'd into the catch and latched "absent" forever.
    private final HookLatch latch = new HookLatch();
    private boolean absentWarned, notReadyWarned, managerNullWarned;
    private Object plugin;
    private Object manager;
    private Method legitimacyMethod, managerMethod;
    private Method createClaimMethod, fileEventMethod, destroyClaimMethod, grantCbMethod, fabricationsMethod;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean hardFail(String what, Exception e) {
        latch.hardFail();
        logger.warning("ArgutusCrown hook HARD-FAILED (" + what + ": " + (e == null ? "no seam exposed" : e.getMessage())
                + ") - genuine reflective signature failure against the ENABLED plugin; cached, will NOT retry"
                + " (transient absences are never cached). Seam-bridge ledgers only.");
        return false;
    }

    private boolean resolve() {
        if (latch.isConnected()) return true;
        if (latch.isHardFailed()) return false;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
        if (p == null) {
            latch.noteTransient();
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusCrown not present (yet) - Schemes files claim/legitimacy acts into its own ledgers (seam bridge); will retry on next use.");
            }
            return false;
        }
        if (!p.isEnabled()) {
            latch.noteTransient();
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusCrown present but not enabled yet - crown hook will retry.");
            }
            return false;
        }
        // Target is ENABLED. Individual write seams stay tolerant (absent
        // seam = seam-bridge ledger, by design); the transients are a
        // manager() that throws or returns null mid-enable.
        plugin = p;
        try { legitimacyMethod = plugin.getClass().getMethod("legitimacyOf", UUID.class); } catch (NoSuchMethodException ignored) { legitimacyMethod = null; }
        try {
            managerMethod = plugin.getClass().getMethod("manager");
        } catch (NoSuchMethodException ignored) { managerMethod = null; }
        if (managerMethod != null) {
            Object mgrObj;
            try {
                mgrObj = managerMethod.invoke(plugin);
            } catch (ReflectiveOperationException | RuntimeException e) {
                latch.noteTransient();
                if (!managerNullWarned) {
                    managerNullWarned = true;
                    logger.info("ArgutusCrown manager() not ready yet (" + e.getMessage() + ") - crown hook will retry.");
                }
                return false;
            }
            if (mgrObj == null) {
                // THE 1.0.0 NULL-SEAM: this used to NPE into a permanent latch.
                latch.noteTransient();
                if (!managerNullWarned) {
                    managerNullWarned = true;
                    logger.info("ArgutusCrown manager() still null (mid-enable) - crown hook will retry.");
                }
                return false;
            }
            manager = mgrObj;
            Class<?> mgr = manager.getClass();
            createClaimMethod = find(mgr, "createFabricatedClaim", "mintFabricatedClaim", "addFabricatedClaim");
            fileEventMethod = find(mgr, "fileLegitimacyEvent", "addLegitimacyEvent", "recordLegitimacyEvent");
            destroyClaimMethod = find(mgr, "destroyClaim", "removeClaim", "voidClaim");
            grantCbMethod = find(mgr, "grantCasusBelli", "addCasusBelli", "recordCasusBelli");
            try { fabricationsMethod = mgr.getMethod("fabrications"); } catch (NoSuchMethodException ignored) {}
            if (fabricationsMethod == null) {
                try {
                    var f = mgr.getField("data");
                    Object data = f.get(manager);
                    fabricationsMethod = data.getClass().getMethod("fabrications");
                    // data.fabrications is a field-shaped store in Crown 1.x; handled in crownProjectActive via field read below.
                } catch (ReflectiveOperationException ignored) { fabricationsMethod = null; }
            }
        }
        if (legitimacyMethod == null && manager == null) {
            // Enabled plugin exposing NEITHER the read API nor a manager:
            // a genuine signature mismatch, not an enable race.
            return hardFail("enabled ArgutusCrown exposes neither legitimacyOf nor manager()", null);
        }
        latch.connect();
        logger.info("ArgutusCrown hooked - legitimacyOf=" + (legitimacyMethod != null)
                + ", claimMintSeam=" + (createClaimMethod != null)
                + ", legitimacyEventSeam=" + (fileEventMethod != null)
                + ", destroyClaimSeam=" + (destroyClaimMethod != null)
                + ", casusBelliSeam=" + (grantCbMethod != null) + ".");
        return true;
    }

    @Override public String hookName() { return "ArgutusCrown"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return latch.isConnected(); }
    @Override public boolean isHardFailed() { return latch.isHardFailed(); }

    private static Method find(Class<?> cls, String... names) {
        for (String n : names) for (Method m : cls.getMethods()) if (m.getName().equals(n)) return m;
        return null;
    }

    public boolean available() { return resolve(); }
    public boolean claimMintSeam() { resolve(); return createClaimMethod != null; }
    public boolean legitimacyEventSeam() { resolve(); return fileEventMethod != null; }

    /** Crown's derived legitimacy reading for a faction; -1 when Crown is absent (caller uses its mirror). */
    public double legitimacyOf(UUID factionId) {
        if (!resolve() || legitimacyMethod == null || factionId == null) return -1;
        try {
            Object v = legitimacyMethod.invoke(plugin, factionId);
            return v instanceof Number n ? n.doubleValue() : -1;
        } catch (ReflectiveOperationException | RuntimeException e) { return -1; }
    }

    /**
     * R58 XOR read: is a §C2 fabrication PROJECT active for this
     * claim? Crown 1.x stores projects as FabricationRec(faction,
     * targetFaction, claimKey, ...) in CrownData.fabrications —
     * read tolerantly by field name. Absent/unreadable = false and
     * the manager's seam-bridge crownProjects map is consulted too.
     */
    public boolean crownProjectActive(UUID faction, String claimKey) {
        if (!resolve() || manager == null || faction == null || claimKey == null) return false;
        try {
            Object data = manager.getClass().getMethod("data").invoke(manager);
            Object fabs = data.getClass().getField("fabrications").get(data);
            if (fabs instanceof Iterable<?> it) {
                for (Object fab : it) {
                    Object f = field(fab, "faction"), k = field(fab, "claimKey");
                    if (faction.equals(f) && claimKey.equals(k)) return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return false;
    }

    private static Object field(Object o, String name) {
        try { return o.getClass().getField(name).get(o); } catch (ReflectiveOperationException e) { return null; }
    }

    /** Mint a fabricated claim in Crown's store through Crown's own API when the seam exists. Returns the claim id, or "" (seam absent). */
    public String createFabricatedClaim(UUID holder, UUID target, String claimKey, String qualityTier) {
        if (!resolve() || createClaimMethod == null) return "";
        try {
            Object v = invokeFitting(createClaimMethod, holder, target, claimKey, qualityTier);
            return v == null ? "" : String.valueOf(v);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }

    /** File ONE legitimacy ledger event (§C4) when the seam exists; false = seam absent (manager ledgers it internally). */
    public boolean fileLegitimacyEvent(UUID faction, String cause, double size) {
        if (!resolve() || fileEventMethod == null || faction == null) return false;
        try { invokeFitting(fileEventMethod, faction, cause, size); return true; }
        catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    public boolean destroyClaim(String claimId) {
        if (!resolve() || destroyClaimMethod == null || claimId == null || claimId.isBlank()) return false;
        try { invokeFitting(destroyClaimMethod, claimId); return true; }
        catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** R55: grant the victim an annexation-grade CB (war goal NOT limited to the stolen land). */
    public boolean grantAnnexationCasusBelli(UUID victim, UUID fabricator, String reason) {
        if (!resolve() || grantCbMethod == null) return false;
        try { invokeFitting(grantCbMethod, victim, fabricator, reason); return true; }
        catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** Invoke a tolerant seam on the Crown manager with the leading parameters its signature accepts. */
    private Object invokeFitting(Method m, Object... args) throws ReflectiveOperationException {
        Class<?>[] pt = m.getParameterTypes();
        Object[] call = new Object[pt.length];
        for (int i = 0; i < pt.length; i++) {
            Object a = i < args.length ? args[i] : null;
            if (a != null && pt[i].isInstance(a)) call[i] = a;
            else if (a instanceof Number n && (pt[i] == double.class || pt[i] == Double.class)) call[i] = n.doubleValue();
            else if (a != null && pt[i] == String.class) call[i] = String.valueOf(a);
            else if (pt[i] == double.class) call[i] = 0.0;
            else if (pt[i] == boolean.class) call[i] = false;
            else call[i] = a;
        }
        return m.invoke(manager, call);
    }
}
