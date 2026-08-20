package ru.loper.suncore.api.economy;

import org.bukkit.OfflinePlayer;

public interface EconomyEditor {
    void setup();

    double getBalance(OfflinePlayer player);

    void withdrawBalance(OfflinePlayer player, double value);

    void investBalance(OfflinePlayer player, double value);

    boolean hasBalance(OfflinePlayer player, double value);

    boolean hasAndWithdrawBalance(OfflinePlayer player, double value);

    /**
     * Variant for transactional code that needs a provider-confirmed result instead of
     * the legacy fire-and-forget API. Implementations should override this whenever the
     * underlying economy exposes a transaction result.
     */
    default boolean tryWithdrawBalance(OfflinePlayer player, double value) {
        if (!hasBalance(player, value)) {
            return false;
        }
        try {
            withdrawBalance(player, value);
            return true;
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /**
     * Provider-confirmed deposit for purchases/refunds. The default keeps old economy
     * implementations source-compatible; Vault/PlayerPoints override it with real results.
     */
    default boolean tryInvestBalance(OfflinePlayer player, double value) {
        try {
            investBalance(player, value);
            return true;
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }
}
