package com.argutus.artifacts.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCompanies (softdepend). Forging
 * commissions ride the Companies contract board (SPEC A3.1 —
 * section 6: escrowed payment, poster confirmation, the existing
 * machinery; Artifacts adds the commission TYPE, not a second
 * board). The board post is resolved tolerantly (postContract /
 * postBoardContract on the plugin or its manager); when no
 * surface binds — or Companies is absent — the commission lives
 * on Artifacts' own record with poster confirmation only (A15:
 * no board, no escrow) and the hub says so. Ransom escrow is
 * this plugin's own (A7.3 mirrors the section 6 pattern; it does
 * not depend on the board being up).
 */
public final class CompaniesHook implements RetryableHook {
    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned, managerNullWarned;
    private Object target;
    private Method postMethod;

    public CompaniesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCompanies");
        if (p == null) {
            if (!absentWarned) { absentWarned = true;
                logger.info("ArgutusCompanies not present (yet) - commissions post to the smithy directly, no board, no escrow (A15); will retry."); }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true;
                logger.info("ArgutusCompanies present but not enabled yet - companies hook will retry."); }
            return false;
        }
        Object mgr = null;
        boolean managerSeam = false;
        try {
            java.lang.reflect.Method mm = p.getClass().getMethod("manager");
            managerSeam = true;
            mgr = mm.invoke(p);
        } catch (NoSuchMethodException ignored) {
            // No manager() seam on this build - plugin-only search below is the tolerant path.
        } catch (ReflectiveOperationException e) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusCompanies manager() not ready yet - companies hook will retry, NOT cached."); }
            return false;
        }
        if (managerSeam && mgr == null) {
            if (!managerNullWarned) { managerNullWarned = true;
                logger.info("ArgutusCompanies manager() is null (not finished enabling) - companies hook will retry, NOT cached."); }
            return false;
        }
        resolved = true;
        try {
            for (Object t : new Object[]{p, mgr}) {
                if (t == null) continue;
                for (String name : new String[]{"postContract", "postBoardContract", "postCommission"}) {
                    try {
                        postMethod = t.getClass().getMethod(name, String.class, String.class, double.class, String.class);
                        target = t;
                        break;
                    } catch (NoSuchMethodException ignored) {}
                }
                if (postMethod != null) break;
            }
            ok = true;
            logger.info("ArgutusCompanies hooked - forging commissions ride the contract board"
                    + (postMethod == null ? " (no board-post surface on this build - commissions stay on the internal record, A15)." : "."));
            return true;
        } catch (RuntimeException e) {
            logger.warning("ArgutusCompanies hook HARD-CACHED (genuine post-enable failure; will not retry) (" + e.getMessage() + ") - commissions internal only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusCompanies"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /** Post a commission to the board when a surface is bound; false = internal record only. */
    public boolean postToBoard(String commissionId, String posterName, double escrow, String description) {
        if (!resolve() || postMethod == null) return false;
        try {
            postMethod.invoke(target, commissionId, posterName, escrow, description);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
