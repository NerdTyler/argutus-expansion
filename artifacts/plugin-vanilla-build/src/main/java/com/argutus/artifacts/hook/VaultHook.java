package com.argutus.artifacts.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Vault economy (softdepend) — player-balance money for Artifacts: commission escrow,
 * ransoms and the rite of preservation that land on a player
 * rather than a faction treasury.
 * House pattern from ArgutusFaith. Offline-player safe throughout
 * (Bukkit.getOfflinePlayer), so offline prisoners can still be fined,
 * bailed and compensated. Without Vault, available() is false,
 * balances read 0 and money moves report false — treasury-side flows
 * (FactionsHook) still work.
 */
public final class VaultHook implements RetryableHook {
    private final Logger logger;
    private Economy economy;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned, noProviderWarned;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (resolved) return economy;
        // Audit sweep 1.0.1 (HIGH-1): transients NEVER latch - Vault absent,
        // Vault not yet enabled, and Vault present with no economy provider
        // registered yet all retry on the next call. Only a live provider
        // latches (success). There is no reflective signature here, so this
        // hook has no hard-failure state.
        Plugin vaultPlugin = Bukkit.getPluginManager().getPlugin("Vault");
        if (vaultPlugin == null) {
            if (!absentWarned) { absentWarned = true;
                logger.info("Vault not present (yet) - Artifacts player-balance money is OFF for now (treasury money still works); will retry."); }
            return null;
        }
        if (!vaultPlugin.isEnabled()) {
            if (!notReadyWarned) { notReadyWarned = true;
                logger.info("Vault present but not enabled yet - economy hook will retry."); }
            return null;
        }
        var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            if (!noProviderWarned) { noProviderWarned = true;
                logger.info("Vault present but no economy provider registered yet - economy hook will retry, NOT cached."); }
            return null;
        }
        economy = rsp.getProvider();
        resolved = true;
        ok = true;
        logger.info("Vault economy hooked - Artifacts player-balance money is live.");
        return economy;
    }

    @Override public String hookName() { return "Vault"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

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
