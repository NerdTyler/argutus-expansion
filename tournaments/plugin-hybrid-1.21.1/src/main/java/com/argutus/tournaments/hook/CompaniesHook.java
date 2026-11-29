package com.argutus.tournaments.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCompanies (softdepend), house pattern —
 * minimal corrections-industry surface for Tournaments (SPEC §J13): a
 * company in the security/corrections industry may hold a faction's
 * prisoners under contract, so Tournaments needs to enumerate companies,
 * identify them by id/name, and move per-diem money in and out of their
 * treasuries. The company holds bodies, it never judges — no sentencing
 * surface exists here, deliberately (TournamentsMath.companyMaySentence is
 * a hard false).
 *
 * Resolved API (same shape ArgutusNpcs' CompaniesHook verifies):
 *   ArgutusCompanies#manager() -> CompanyManager: companies(), byId(UUID),
 *   save()
 *   Company: id(), name(), ceo(), industry(), treasury(),
 *   treasuryDeposit(double), treasuryWithdraw(double), memberCount()
 *
 * If Companies is absent: no private prisons; faction-run facilities
 * are unaffected.
 */
public final class CompaniesHook {

    public record CompanyInfo(UUID id, String name, UUID ceo, String industry, double treasury, int memberCount) {}

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object manager;
    private Method companiesM, byIdM, saveM;
    private Method cId, cName, cCeo, cIndustry, cTreasury, cTreasuryDeposit, cTreasuryWithdraw, cMemberCount;

    public CompaniesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusCompanies");
        if (plugin == null) {
            if (!absentWarned) { absentWarned = true; logger.info("ArgutusCompanies not present (yet) - Tournaments private (company-run) prisons are OFF; hook retries on next use."); }
            return false;
        }
        if (!plugin.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true; logger.info("ArgutusCompanies present but not enabled yet - hook will retry."); }
            return false;
        }
        resolved = true;
        try {
            manager = plugin.getClass().getMethod("manager").invoke(plugin);
            if (manager == null) {
                resolved = false; // enabled but manager seam still null: transient, retry next call
                logger.info("ArgutusCompanies enabled but manager() still null - hook will retry.");
                return false;
            }
            Class<?> mgr = manager.getClass();
            companiesM = mgr.getMethod("companies");
            byIdM = mgr.getMethod("byId", UUID.class);
            try { saveM = mgr.getMethod("save"); } catch (NoSuchMethodException ignored) { saveM = null; }
            Class<?> companyClass = Class.forName("com.argutus.companies.model.Company");
            cId = companyClass.getMethod("id");
            cName = companyClass.getMethod("name");
            cCeo = companyClass.getMethod("ceo");
            cIndustry = companyClass.getMethod("industry");
            cTreasury = companyClass.getMethod("treasury");
            cTreasuryDeposit = companyClass.getMethod("treasuryDeposit", double.class);
            cTreasuryWithdraw = companyClass.getMethod("treasuryWithdraw", double.class);
            cMemberCount = companyClass.getMethod("memberCount");
            ok = true;
            logger.info("ArgutusCompanies hooked - Tournaments corrections-industry contracts live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCompanies present and ENABLED but its API could not be resolved — GENUINE signature failure, cached for this session (" + e.getMessage() + ") - private prisons OFF.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    private CompanyInfo info(Object co) {
        if (co == null) return null;
        try {
            return new CompanyInfo((UUID) cId.invoke(co), (String) cName.invoke(co), (UUID) cCeo.invoke(co),
                    (String) cIndustry.invoke(co), ((Number) cTreasury.invoke(co)).doubleValue(),
                    ((Number) cMemberCount.invoke(co)).intValue());
        } catch (ReflectiveOperationException e) { return null; }
    }

    /** All companies on the Companies books (companies() may be a Map or a Collection). */
    public List<CompanyInfo> companies() {
        List<CompanyInfo> out = new ArrayList<>();
        if (!resolve()) return out;
        try {
            Object all = companiesM.invoke(manager);
            if (all instanceof Map<?, ?> map) for (Object co : map.values()) { CompanyInfo i = info(co); if (i != null) out.add(i); }
            else if (all instanceof Collection<?> col) for (Object co : col) { CompanyInfo i = info(co); if (i != null) out.add(i); }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    public CompanyInfo byId(UUID id) {
        if (!resolve() || id == null) return null;
        try { return info(byIdM.invoke(manager, id)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    /** First company whose name matches, case-insensitive; null when none. */
    public CompanyInfo byName(String name) {
        if (name == null || name.isBlank()) return null;
        for (CompanyInfo c : companies()) if (c.name() != null && c.name().equalsIgnoreCase(name)) return c;
        return null;
    }

    public boolean treasuryDeposit(UUID companyId, double amount) {
        if (!resolve() || companyId == null || amount <= 0) return false;
        try {
            Object co = byIdM.invoke(manager, companyId);
            if (co == null) return false;
            Object r = cTreasuryDeposit.invoke(co, amount);
            if (r instanceof Boolean b && !b) return false;
            if (saveM != null) saveM.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** False when the company is absent or its treasury cannot cover the amount. */
    public boolean treasuryWithdraw(UUID companyId, double amount) {
        if (!resolve() || companyId == null || amount <= 0) return false;
        try {
            Object co = byIdM.invoke(manager, companyId);
            if (co == null) return false;
            if (((Number) cTreasury.invoke(co)).doubleValue() < amount) return false;
            Object r = cTreasuryWithdraw.invoke(co, amount);
            if (r instanceof Boolean b && !b) return false;
            if (saveM != null) saveM.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
