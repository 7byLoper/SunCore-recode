package ru.loper.suncore.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import ru.loper.suncore.api.economy.EconomyEditor;

public class VaultEconomy implements EconomyEditor {
    private Economy economy;

    @Override
    public void setup() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            Bukkit.getLogger().warning("Vault economy detect failed!");
            return;
        }

        RegisteredServiceProvider<Economy> provider =
                Bukkit.getServicesManager().getRegistration(Economy.class);
        if (provider == null) {
            Bukkit.getLogger().warning("Vault economy detect failed!");
            return;
        }

        this.economy = provider.getProvider();
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        return economy != null ? economy.getBalance(player) : 0;
    }

    @Override
    public void withdrawBalance(OfflinePlayer player, double value) {
        if (economy != null) {
            economy.withdrawPlayer(player, value);
        }
    }

    @Override
    public void investBalance(OfflinePlayer player, double value) {
        if (economy != null) {
            economy.depositPlayer(player, value);
        }
    }

    @Override
    public boolean hasBalance(OfflinePlayer player, double value) {
        return economy != null && Double.isFinite(value) && value >= 0.0D && economy.has(player, value);
    }

    @Override
    public boolean hasAndWithdrawBalance(OfflinePlayer player, double value) {
        return tryWithdrawBalance(player, value);
    }

    @Override
    public boolean tryWithdrawBalance(OfflinePlayer player, double value) {
        Economy provider = economy;
        if (provider == null || !Double.isFinite(value) || value < 0.0D || !provider.has(player, value)) {
            return false;
        }
        EconomyResponse response = provider.withdrawPlayer(player, value);
        return response != null && response.transactionSuccess();
    }

    @Override
    public boolean tryInvestBalance(OfflinePlayer player, double value) {
        Economy provider = economy;
        if (provider == null || !Double.isFinite(value) || value < 0.0D) {
            return false;
        }
        EconomyResponse response = provider.depositPlayer(player, value);
        return response != null && response.transactionSuccess();
    }
}
