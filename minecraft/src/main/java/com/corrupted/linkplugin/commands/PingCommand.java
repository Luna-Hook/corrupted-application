package com.corrupted.linkplugin.commands;

import com.corrupted.linkplugin.LinkPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

public class PingCommand implements CommandExecutor {

    private final LinkPlugin plugin;

    public PingCommand(LinkPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String discordStatus = "\u274c Offline";
        if (plugin.getDiscordBot() != null && plugin.getDiscordBot().isConnected()) {
            discordStatus = "\u2705 Online";
        }

        Map<String, String> ph = new HashMap<>();
        ph.put("discord_status", discordStatus);
        String msg = plugin.getConfigManager()
            .getMessage("minecraft.ping_response",
                "&aPong! Minecraft plugin is online. Discord bot: {discord_status}", ph);
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
        return true;
    }
}
