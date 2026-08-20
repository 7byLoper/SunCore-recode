package ru.loper.suncore.economy;

import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.PlayerPointsAPI;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import ru.loper.suncore.api.economy.EconomyEditor;

public class PlayerPointsEconomy implements EconomyEditor {
    private PlayerPointsAPI economy;

    @Override
    public void setup() {
        if (Bukkit.getPluginManager().getPlugin("PlayerPoints") == null) {
            Bukkit.getLogger().warning("PlayerPoints economy detect failed!");
            return;
        }

        economy = PlayerPoints.getInstance().getAPI();
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        return economy != null ? economy.look(player.getUniqueId()) : 0;
    }

    @Override
    public void withdrawBalance(OfflinePlayer player, double value) {
        if (economy != null) {
            int points = toPointsOrNegative(value);
            if (points >= 0) {
                economy.take(player.getUniqueId(), points);
            }
        }
    }

    @Override
    public void investBalance(OfflinePlayer player, double value) {
        if (economy != null) {
            int points = toPointsOrNegative(value);
            if (points >= 0) {
                economy.give(player.getUniqueId(), points);
            }
        }
    }

    @Override
    public boolean hasBalance(OfflinePlayer player, double value) {
        int points = toPointsOrNegative(value);
        return economy != null && points >= 0 && economy.look(player.getUniqueId()) >= points;
    }

    @Override
    public boolean hasAndWithdrawBalance(OfflinePlayer player, double value) {
        return tryWithdrawBalance(player, value);
    }

    @Override
    public boolean tryWithdrawBalance(OfflinePlayer player, double value) {
        PlayerPointsAPI provider = economy;
        int points = toPointsOrNegative(value);
        return provider != null && points >= 0 && provider.take(player.getUniqueId(), points);
    }

    @Override
    public boolean tryInvestBalance(OfflinePlayer player, double value) {
        PlayerPointsAPI provider = economy;
        int points = toPointsOrNegative(value);
        return provider != null && points >= 0 && provider.give(player.getUniqueId(), points);
    }

    private int toPointsOrNegative(double value) {
        if (!Double.isFinite(value) || value < 0.0D || value > Integer.MAX_VALUE || value != Math.rint(value)) {
            return -1;
        }
        return (int) value;
    }
}
