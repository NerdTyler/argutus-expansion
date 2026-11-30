package com.argutus.blockades.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Vault economy (softdepend) - player-balance money for Blockades:
 * the one personal payment in this plugin, the R72 runner premium
 * paid to a runner who gets cargo through (BlockadesManager
 * .resolveRun), which lands on the runner personally rather than
 * in any treasury. House pattern from ArgutusFaith. Offline-player
 * safe throughout (Bukkit.getOfflinePlayer), so a runner who has
 * logged off still gets paid. Without Vault, available() is false,
 * balances read 0 and money moves report false - treasury-side
 * flows (FactionsHook) still work, and an unpayable premium is
 * logged as delivered unpaid (the HookLatch claimable rule).
 *
 * (1.0.11: this header previously described Justice's fines and
 * bail - a copy-paste from that plugin's VaultHook. Corrected to
 * what this class actually serves; no code changed.)
 */
public final class VaultHook implements RetryableHook {
    private final Logger logger;
    private Economy economy;
    private boolean warnedNoProvider;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (economy != null) return economy;
        // HIGH-1: Vault absent, or Vault present but no economy provider registered
        // yet, is TRANSIENT and never latches - retry on the next call.
        var vaultPlugin = Bukkit.getPluginManager().getPlugin("Vault");
        if (vaultPlugin == null || !vaultPlugin.isEnabled()) return null;
        var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            if (!warnedNoProvider) { warnedNoProvider = true; logger.info("Vault present but no economy provider registered yet - Blockades player money will retry (not cached)."); }
            return null;
        }
        economy = rsp.getProvider();
        return economy;
    }

    public boolean available() { return economy() != null; }
    @Override public String hookName() { return "Vault"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return economy != null; }
    @Override public boolean isHardFailed() { return false; }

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
