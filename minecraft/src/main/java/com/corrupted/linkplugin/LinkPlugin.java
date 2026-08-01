package com.corrupted.linkplugin;

import com.corrupted.linkplugin.commands.LinkCommand;
import com.corrupted.linkplugin.commands.PingCommand;
import com.corrupted.linkplugin.commands.ReloadCommand;
import com.corrupted.linkplugin.config.ConfigManager;
import com.corrupted.linkplugin.database.DatabaseManager;
import com.corrupted.linkplugin.discord.DiscordBot;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.logging.Level;

public final class LinkPlugin extends JavaPlugin {

    private DatabaseManager databaseManager;
    private ConfigManager configManager;
    private DiscordBot discordBot;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getLogger().info("Loading configuration...");
        configManager = new ConfigManager(this);
        configManager.loadConfigs();

        String dbPath = getConfig().getString("database.path", "bot.db");
        File dbFile = new File(getDataFolder(), dbPath);
        File dbDir = dbFile.getParentFile();
        if (dbDir != null && !dbDir.exists()) {
            dbDir.mkdirs();
        }

        getLogger().info("Connecting to database...");
        databaseManager = new DatabaseManager(dbFile.getAbsolutePath());
        try {
            databaseManager.connect();
            getLogger().info("Database connected: " + dbFile.getAbsolutePath());
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Failed to connect to database: " + e.getMessage(), e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getCommand("link").setExecutor(new LinkCommand(this));
        getCommand("mping").setExecutor(new PingCommand(this));
        getCommand("mreload").setExecutor(new ReloadCommand(this));

        String token = configManager.getConfigString("discord.token");
        if (token != null && !token.isEmpty() && !token.equals("YOUR_BOT_TOKEN_HERE")) {
            getLogger().info("Starting Discord bot...");
            try {
                discordBot = new DiscordBot(this);
                discordBot.start(token);
                getLogger().info("Discord bot connected.");
            } catch (Exception e) {
                getLogger().log(Level.WARNING, "Failed to start Discord bot: " + e.getMessage());
            }
        } else {
            getLogger().info("No Discord token configured. Discord features are disabled.");
        }

        getLogger().info("CorruptedLinkPlugin v" + getDescription().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        if (discordBot != null) {
            discordBot.shutdown();
            getLogger().info("Discord bot shut down.");
        }
        if (databaseManager != null) {
            try {
                databaseManager.disconnect();
                getLogger().info("Database disconnected.");
            } catch (Exception e) {
                getLogger().log(Level.WARNING, "Error disconnecting database: " + e.getMessage());
            }
        }
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public DiscordBot getDiscordBot() {
        return discordBot;
    }
}
