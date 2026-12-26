package com.corrupted.linkplugin.commands;

import com.corrupted.linkplugin.LinkPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public class ReloadCommand implements CommandExecutor {

    private final LinkPlugin plugin;

    public ReloadCommand(LinkPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("corruptedlink.reload")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission.");
            return true;
        }
        try {
            plugin.getConfigManager().reloadConfigs();
            String msg = plugin.getConfigManager()
                .getMessage("minecraft.reload_success", "&aConfiguration reloaded.");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
            plugin.getLogger().info("Config reloaded by " + sender.getName());
        } catch (Exception e) {
            sender.sendMessage(ChatColor.RED + "Reload error: " + e.getMessage());
        }
        return true;
    }
}
