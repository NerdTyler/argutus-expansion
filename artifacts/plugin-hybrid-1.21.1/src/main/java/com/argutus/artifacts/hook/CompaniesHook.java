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
public final class CompaniesHook {
    private final Logger logger;
    private boolean resolved, ok;
    private Object target;
    private Method postMethod;

    public CompaniesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCompanies");
            if (p == null) {
                logger.info("ArgutusCompanies not present - commissions post to the smithy directly, no board, no escrow (A15).");
                return false;
            }
            Object mgr = null;
            try { mgr = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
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
            logger.warning("ArgutusCompanies hook failed (" + e.getMessage() + ") - commissions internal only.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** Post a commission to the board when a surface is bound; false = internal record only. */
    public boolean postToBoard(String commissionId, String posterName, double escrow, String description) {
        if (!resolve() || postMethod == null) return false;
        try {
            postMethod.invoke(target, commissionId, posterName, escrow, description);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
