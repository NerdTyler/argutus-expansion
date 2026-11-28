package com.argutus.schemes.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Vault economy (softdepend) — player-purse money for Schemes: the
 * R56 overt-bribe price lands on the PLAYER's purse (a real
 * transfer out of the schemer faction's treasury, never a faucet).
 * House pattern from ArgutusJustice. Without Vault, bribe prices
 * settle treasury-to-treasury through FactionsHook instead and
 * this hook reports unavailable.
 */
public final class VaultHook {
    private final Logger logger;
    private Economy economy;
    private boolean tried;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (tried) return economy;
        tried = true;
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) economy = rsp.getProvider();
        }
        if (economy == null) logger.info("Vault economy not present - R56 bribe prices settle via faction treasuries.");
        return economy;
    }

    public boolean available() { return economy() != null; }

    public boolean deposit(UUID player, double amount) {
        Economy e = economy();
        if (e == null || player == null || amount <= 0) return false;
        return e.depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }

    public boolean withdraw(UUID player, double amount) {
        Economy e = economy();
        if (e == null || player == null || amount <= 0) return false;
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        if (e.getBalance(p) < amount) return false;
        return e.withdrawPlayer(p, amount).transactionSuccess();
    }
}
