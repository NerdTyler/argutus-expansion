package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCrown (softdepend) for §T8's Crown
 * events: at a tournament's conclusion the system appends EVENT
 * LEDGER entries to ArgutusCrown — a triumph for the HOST (staging
 * a completed tournament is a victory of order) and a triumph for
 * the WINNER'S FACTION. This spec CITES Crown §C4 and never touches
 * the score: legitimacy has NO API path outside the event ledger,
 * so this hook only ever appends ledger entries, at the weight
 * Crown's own config assigns triumph events. If Crown is absent —
 * or exposes no ledger append — the entries are skipped silently
 * (install-order independence, the Justice J1 pattern).
 */
public final class CrownHook {
    private final Logger logger;
    private boolean resolved, ok, warned;
    private boolean notReadyWarned;
    private Object plugin;
    private Method ledgerMethod;
    private int ledgerArity;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
        if (p == null) return false; // skipped silently (§T8) — and NOT latched: Crown may arrive later
        if (!p.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusCrown present but not enabled yet - triumph hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            plugin = p;
            // Try the ledger-append shapes Crown might expose; first match wins.
            for (String name : new String[]{"appendEventLedger", "recordLedgerEvent", "appendLedger", "recordEvent"}) {
                for (int arity = 3; arity >= 2; arity--) {
                    try {
                        Class<?>[] types = new Class<?>[arity];
                        java.util.Arrays.fill(types, String.class);
                        ledgerMethod = p.getClass().getMethod(name, types);
                        ledgerArity = arity;
                        break;
                    } catch (NoSuchMethodException ignored) {}
                }
                if (ledgerMethod != null) break;
            }
            if (ledgerMethod == null) {
                if (!warned) { warned = true; logger.warning("ArgutusCrown present and ENABLED but no event-ledger append API found — GENUINE signature failure, cached for this session - triumph entries skipped (§T8)."); }
                return false;
            }
            ok = true;
            logger.info("ArgutusCrown hooked - tournament triumphs append to the event ledger (§T8/C4).");
            return true;
        } catch (RuntimeException e) {
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** Append a triumph ledger entry for a faction. Silent no-op when Crown is absent (§T8). */
    public void triumph(String factionUuid, String kind, String text) {
        if (!resolve()) return;
        try {
            if (ledgerArity >= 3) ledgerMethod.invoke(plugin, factionUuid, kind, text);
            else ledgerMethod.invoke(plugin, kind, text);
        } catch (ReflectiveOperationException ignored) { /* ledger append is best-effort by design */ }
    }
}
