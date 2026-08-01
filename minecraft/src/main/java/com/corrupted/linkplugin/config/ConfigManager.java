package com.corrupted.linkplugin.config;

import com.corrupted.linkplugin.LinkPlugin;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

public class ConfigManager {

    private final LinkPlugin plugin;
    private FileConfiguration messagesConfig;
    private File messagesFile;

    public ConfigManager(LinkPlugin plugin) {
        this.plugin = plugin;
    }

    public void loadConfigs() {
        plugin.reloadConfig();
        loadMessagesConfig();
    }

    private void loadMessagesConfig() {
        messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        messagesConfig = new YamlConfiguration();
        try {
            messagesConfig.load(messagesFile);
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getLogger().warning("Could not load messages.yml: " + e.getMessage());
            messagesConfig = new YamlConfiguration();
        }
    }

    public void reloadConfigs() {
        loadConfigs();
    }

    public String getConfigString(String path) {
        return plugin.getConfig().getString(path);
    }

    public String getConfigString(String path, String def) {
        return plugin.getConfig().getString(path, def);
    }

    public int getConfigInt(String path, int def) {
        return plugin.getConfig().getInt(path, def);
    }

    public List<String> getConfigStringList(String path) {
        return plugin.getConfig().getStringList(path);
    }

    public List<Map<?, ?>> getConfigMapList(String path) {
        return plugin.getConfig().getMapList(path);
    }

    public String getRoleId(String roleName) {
        return plugin.getConfig().getString("roles." + roleName, "");
    }

    public String getMessage(String path, String defaultMsg) {
        if (messagesConfig == null) return defaultMsg;
        return messagesConfig.getString(path, defaultMsg);
    }

    public String getMessage(String path, String defaultMsg, Map<String, String> placeholders) {
        String msg = getMessage(path, defaultMsg);
        if (msg != null && placeholders != null) {
            for (Map.Entry<String, String> e : placeholders.entrySet()) {
                msg = msg.replace("{" + e.getKey() + "}", e.getValue());
            }
        }
        return msg;
    }

    public List<String> getMessageList(String path) {
        if (messagesConfig == null) return List.of();
        return messagesConfig.getStringList(path);
    }
}
