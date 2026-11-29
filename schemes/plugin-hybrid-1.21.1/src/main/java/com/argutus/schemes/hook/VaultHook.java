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
 *
 * 1.0.1 (HIGH-1): the 1.0.0 one-shot {@code tried} latch froze
 * "Vault present but no economy provider registered yet" forever.
 * Now a missing plugin OR a missing provider registration is a
 * TRANSIENT (see HookLatch) and the next call retries; only a
 * resolved provider latches. Vault exposes no reflective seam, so
 * this hook never hard-fails.
 */
public final class VaultHook implements RetryableHook {
    private final Logger logger;
    private final HookLatch latch = new HookLatch();
    private Economy economy;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (latch.isConnected()) return economy;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            if (latch.noteTransient()) logger.info("Vault not present (yet) - R56 bribe prices settle via faction treasuries; will retry on next use.");
            return null;
        }
        var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            if (latch.noteTransient()) logger.info("Vault present but no economy provider registered yet - R56 bribe prices settle via faction treasuries; will retry on next use.");
            return null;
        }
        economy = rsp.getProvider();
        latch.connect();
        logger.info("Vault economy hooked - R56 bribe prices settle on player purses.");
        return economy;
    }

    public boolean available() { return economy() != null; }

    @Override public String hookName() { return "Vault (economy)"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return latch.isConnected(); }
    @Override public boolean isHardFailed() { return latch.isHardFailed(); }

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
