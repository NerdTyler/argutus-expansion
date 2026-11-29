package com.argutus.tournaments.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Vault economy (softdepend) — player-balance money for Tournaments: fines,
 * bail, bounties, commutation purchases and wrongful-conviction
 * compensation that land on a player rather than a faction treasury.
 * House pattern from ArgutusFaith. Offline-player safe throughout
 * (Bukkit.getOfflinePlayer), so offline prisoners can still be fined,
 * bailed and compensated. Without Vault, available() is false,
 * balances read 0 and money moves report false — treasury-side flows
 * (FactionsHook) still work.
 */
public final class VaultHook {
    private final Logger logger;
    private Economy economy;
    private boolean absentWarned, providerWarned;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (economy != null) return economy;
        // 1.0.2 hook discipline (audit HIGH-1, the ArgutusNPCs 1.4.2 pattern): TRANSIENT outcomes (target plugin absent, present but not yet enabled, manager still null, Vault present but no economy provider registered yet) are NEVER latched — the next call retries. Only a GENUINE reflective signature failure against an ENABLED target hard-caches, with a log line saying so.
        var vaultPlugin = Bukkit.getPluginManager().getPlugin("Vault");
        if (vaultPlugin == null || !vaultPlugin.isEnabled()) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("Vault not present/enabled (yet) - Tournaments player-balance money retries on next use (treasury money still works).");
            }
            return null;
        }
        var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            if (!providerWarned) {
                providerWarned = true;
                logger.info("Vault present but no economy provider registered (yet) - Tournaments player-balance money retries on next use.");
            }
            return null;
        }
        economy = rsp.getProvider();
        return economy;
    }

    public boolean available() { return economy() != null; }

    public double balance(UUID player) {
        Economy e = economy();
        if (e == null || player == null) return 0;
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        return e.getBalance(p);
    }

    public boolean withdraw(UUID player, double amount) {
        Economy e = economy();
        if (e == null || player == null || amount <= 0) return false;
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        if (e.getBalance(p) < amount) return false;
        return e.withdrawPlayer(p, amount).transactionSuccess();
    }

    public boolean deposit(UUID player, double amount) {
        Economy e = economy();
        if (e == null || player == null || amount <= 0) return false;
        return e.depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }
}
