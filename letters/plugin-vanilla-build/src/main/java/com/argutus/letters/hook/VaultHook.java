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
 */
public final class VaultHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Economy economy;

    public VaultHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp == null || rsp.getProvider() == null) {
                logger.info("No Vault economy present - courier fees are 0; the board posts free.");
                return false;
            }
            economy = rsp.getProvider();
            ok = true;
            return true;
        } catch (RuntimeException e) {
            logger.warning("Vault hook failed (" + e.getMessage() + ") - courier fees are 0.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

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
