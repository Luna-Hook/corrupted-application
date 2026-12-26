package com.corrupted.linkplugin.commands;

import com.corrupted.linkplugin.LinkPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class LinkCommand implements CommandExecutor {

    private final LinkPlugin plugin;

    public LinkCommand(LinkPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(colorize(plugin.getConfigManager()
                .getMessage("minecraft.player_only", "&cOnly players can use this command.")));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(colorize(plugin.getConfigManager()
                .getMessage("minecraft.usage", "&eUsage: /link <code>")));
            return true;
        }

        Player player = (Player) sender;
        String code = args[0].toUpperCase();
        plugin.getLogger().info("Link attempt by " + player.getName() + " with code: " + code);

        try {
            if (plugin.getDatabaseManager().isCodeUsed(code)) {
                player.sendMessage(colorize(plugin.getConfigManager()
                    .getMessage("minecraft.link_used", "&cThis linking code has already been used.")));
                return true;
            }

            Map<String, String> result = plugin.getDatabaseManager().validateAndLinkCode(code, player.getName());
            if (result != null) {
                player.sendMessage(colorize(plugin.getConfigManager()
                    .getMessage("minecraft.link_success",
                        "&aSuccessfully linked! Your Discord account is now synced.")));

                String discordId = result.get("discord_id");
                if (plugin.getDiscordBot() != null) {
                    plugin.getDiscordBot().completeLinking(discordId, player.getName());
                }
                plugin.getLogger().info("Player " + player.getName() + " linked to Discord ID " + discordId);
            } else {
                player.sendMessage(colorize(plugin.getConfigManager()
                    .getMessage("minecraft.link_invalid",
                        "&cInvalid or expired linking code.")));
            }
        } catch (Exception e) {
            player.sendMessage(colorize(plugin.getConfigManager()
                .getMessage("minecraft.error", "&cAn error occurred. Try again later.")));
            plugin.getLogger().severe("Link error for " + player.getName() + ": " + e.getMessage());
        }
        return true;
    }

    private String colorize(String msg) {
        return ChatColor.translateAlternateColorCodes('&', msg);
    }
}
