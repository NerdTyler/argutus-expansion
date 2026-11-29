package com.argutus.letters.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.logging.Logger;

/**
 * Vault economy hook (softdepend) — the §L5.3 contract-board fee and
 * §L8.4 decoy fees ride the server's ordinary money rails. Without an
 * economy, fees read 0 and posting is free (stated in the enable log,
 * house style); Letters never invents a currency.
 *
 * Audit 2026-11-28 HIGH-1: resolution follows the NPCs 1.4.2
 * RetryableHook pattern — "Vault present but no economy provider
 * registered yet" is a TRANSIENT outcome and is NEVER cached (the
 * provider registers after Vault itself enables; latching that first
 * miss was the Faith HIGH-2 shape of this disease). Only a live
 * provider connects the hook; there is no hard-failure state here —
 * a missing provider simply stays PENDING for the retry driver.
 */
public final class VaultHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned;
    private Economy economy;

    public VaultHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp == null || rsp.getProvider() == null) {
                if (!absentWarned) {
                    absentWarned = true;
                    logger.info("No Vault economy provider registered (yet) - courier fees are 0 for now; the hook will retry.");
                }
                return false;
            }
            economy = rsp.getProvider();
            resolved = true;
            ok = true;
            return true;
        } catch (RuntimeException e) {
            // A services-manager hiccup during enable is transient too:
            // never cached, the retry driver / next call tries again.
            logger.warning("Vault hook attempt failed (" + e.getMessage() + ") - not cached; will retry.");
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "VaultEconomy"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return false; }

    public double balance(Player p) { return resolve() && p != null ? economy.getBalance(p) : 0.0; }

    /** Charge a fee; true when paid (or when no economy exists to charge). */
    public boolean charge(Player p, double amount) {
        if (!resolve() || p == null || amount <= 0) return true;
        if (economy.getBalance(p) < amount) return false;
        return economy.withdrawPlayer(p, amount).transactionSuccess();
    }

    public void pay(Player p, double amount) {
        if (!resolve() || p == null || amount <= 0) return;
        economy.depositPlayer(p, amount);
    }
}
