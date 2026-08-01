package com.corrupted.linkplugin.database;

import java.sql.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class DatabaseManager {

    private Connection connection;
    private final String dbPath;

    public DatabaseManager(String dbPath) {
        this.dbPath = dbPath;
    }

    public void connect() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL");
            stmt.execute("PRAGMA foreign_keys=ON");
        }
        createTables();
    }

    private void createTables() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS linking_codes (" +
                "code TEXT PRIMARY KEY, discord_id TEXT NOT NULL, " +
                "created_at TIMESTAMP DEFAULT (datetime('now')), " +
                "expires_at TIMESTAMP NOT NULL, " +
                "status TEXT DEFAULT 'pending' CHECK(status IN ('pending','linked','expired')))");
            stmt.execute("CREATE TABLE IF NOT EXISTS linked_accounts (" +
                "discord_id TEXT PRIMARY KEY, minecraft_ign TEXT NOT NULL, " +
                "linked_at TIMESTAMP DEFAULT (datetime('now')), filler_assigned INTEGER DEFAULT 0)");
            stmt.execute("CREATE TABLE IF NOT EXISTS role_applications (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, discord_id TEXT NOT NULL, " +
                "role TEXT NOT NULL, status TEXT DEFAULT 'pending' " +
                "CHECK(status IN ('pending','approved','denied')), " +
                "applied_at TIMESTAMP DEFAULT (datetime('now')), " +
                "reviewed_at TIMESTAMP, reviewer_id TEXT, denial_reason TEXT)");
            stmt.execute("CREATE TABLE IF NOT EXISTS application_channels (" +
                "discord_id TEXT NOT NULL, role TEXT NOT NULL, " +
                "channel_id TEXT NOT NULL, " +
                "created_at TIMESTAMP DEFAULT (datetime('now')), " +
                "PRIMARY KEY (discord_id, role))");
            stmt.execute("CREATE TABLE IF NOT EXISTS cooldowns (" +
                "discord_id TEXT NOT NULL, role TEXT NOT NULL, " +
                "expires_at TIMESTAMP NOT NULL, PRIMARY KEY (discord_id, role))");
            stmt.execute("CREATE TABLE IF NOT EXISTS questionnaire_responses (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, discord_id TEXT NOT NULL, " +
                "linking_code TEXT NOT NULL, question_key TEXT NOT NULL, " +
                "response TEXT NOT NULL, " +
                "submitted_at TIMESTAMP DEFAULT (datetime('now')))");
            stmt.execute("CREATE TABLE IF NOT EXISTS action_log (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, discord_id TEXT NOT NULL, " +
                "action TEXT NOT NULL, username TEXT, role_name TEXT, " +
                "staff_name TEXT, details TEXT, " +
                "created_at TIMESTAMP DEFAULT (datetime('now')))");
            stmt.execute("CREATE TABLE IF NOT EXISTS panel_messages (" +
                "discord_id TEXT NOT NULL, role TEXT NOT NULL, " +
                "message_id TEXT NOT NULL, " +
                "created_at TIMESTAMP DEFAULT (datetime('now')), " +
                "PRIMARY KEY (discord_id, role))");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_codes_status ON linking_codes(status)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_apps_discord ON role_applications(discord_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_action_log_discord ON action_log(discord_id)");
        }
    }

    public String generateLinkingCode(String discordId, int ttlHours) throws SQLException {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        Random rnd = new Random();
        String code;
        do {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) sb.append(chars.charAt(rnd.nextInt(chars.length())));
            code = sb.toString();
        } while (codeExists(code));
        String expiresAt = LocalDateTime.now().plusHours(ttlHours).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO linking_codes (code, discord_id, expires_at) VALUES (?, ?, ?)")) {
            ps.setString(1, code);
            ps.setString(2, discordId);
            ps.setString(3, expiresAt);
            ps.executeUpdate();
        }
        return code;
    }

    private boolean codeExists(String code) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM linking_codes WHERE code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public Map<String, String> validateAndLinkCode(String code, String minecraftIgn) throws SQLException {
        String sql = "SELECT discord_id, expires_at FROM linking_codes WHERE code = ? AND status = 'pending'";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                String expiresAtStr = rs.getString("expires_at");
                String discordId = rs.getString("discord_id");
                if (expiresAtStr != null && LocalDateTime.now().isAfter(
                        LocalDateTime.parse(expiresAtStr, DateTimeFormatter.ISO_LOCAL_DATE_TIME))) {
                    markCodeExpired(code);
                    return null;
                }
                connection.setAutoCommit(false);
                try {
                    try (PreparedStatement u1 = connection.prepareStatement(
                            "UPDATE linking_codes SET status = 'linked' WHERE code = ?")) {
                        u1.setString(1, code);
                        u1.executeUpdate();
                    }
                    try (PreparedStatement u2 = connection.prepareStatement(
                            "INSERT OR REPLACE INTO linked_accounts (discord_id, minecraft_ign, linked_at) " +
                            "VALUES (?, ?, datetime('now'))")) {
                        u2.setString(1, discordId);
                        u2.setString(2, minecraftIgn);
                        u2.executeUpdate();
                    }
                    connection.commit();
                    Map<String, String> result = new HashMap<>();
                    result.put("discord_id", discordId);
                    result.put("minecraft_ign", minecraftIgn);
                    return result;
                } catch (SQLException e) {
                    connection.rollback();
                    throw e;
                } finally {
                    connection.setAutoCommit(true);
                }
            }
        }
    }

    private void markCodeExpired(String code) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE linking_codes SET status = 'expired' WHERE code = ?")) {
            ps.setString(1, code);
            ps.executeUpdate();
        }
    }

    public boolean isCodeUsed(String code) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT status FROM linking_codes WHERE code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String s = rs.getString("status");
                    return "linked".equals(s) || "expired".equals(s);
                }
            }
        }
        return false;
    }

    public boolean isLinked(String discordId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM linked_accounts WHERE discord_id = ?")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public Map<String, String> getLinkedAccountByIgn(String minecraftIgn) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM linked_accounts WHERE minecraft_ign = ?")) {
            ps.setString(1, minecraftIgn);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Map<String, String> m = new HashMap<>();
                    m.put("discord_id", rs.getString("discord_id"));
                    m.put("minecraft_ign", rs.getString("minecraft_ign"));
                    m.put("linked_at", rs.getString("linked_at"));
                    m.put("filler_assigned", rs.getString("filler_assigned"));
                    return m;
                }
            }
        }
        return null;
    }

    public Map<String, String> getLinkedAccount(String discordId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM linked_accounts WHERE discord_id = ?")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Map<String, String> m = new HashMap<>();
                    m.put("discord_id", rs.getString("discord_id"));
                    m.put("minecraft_ign", rs.getString("minecraft_ign"));
                    m.put("linked_at", rs.getString("linked_at"));
                    m.put("filler_assigned", rs.getString("filler_assigned"));
                    return m;
                }
            }
        }
        return null;
    }

    public void markFillerAssigned(String discordId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE linked_accounts SET filler_assigned = 1 WHERE discord_id = ?")) {
            ps.setString(1, discordId);
            ps.executeUpdate();
        }
    }

    public void storeQuestionnaireResponse(String discordId, String code, String key, String response)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO questionnaire_responses (discord_id, linking_code, question_key, response) " +
                "VALUES (?, ?, ?, ?)")) {
            ps.setString(1, discordId);
            ps.setString(2, code);
            ps.setString(3, key);
            ps.setString(4, response);
            ps.executeUpdate();
        }
    }

    public boolean createApplication(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT id FROM role_applications WHERE discord_id = ? AND role = ? AND status = 'pending'")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return false;
            }
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO role_applications (discord_id, role) VALUES (?, ?)")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            ps.executeUpdate();
        }
        return true;
    }

    public Map<String, Object> getPendingApplication(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM role_applications WHERE discord_id = ? AND role = ? AND status = 'pending'")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", rs.getInt("id"));
                    m.put("discord_id", rs.getString("discord_id"));
                    m.put("role", rs.getString("role"));
                    m.put("status", rs.getString("status"));
                    return m;
                }
            }
        }
        return null;
    }

    public void updateApplicationStatus(String discordId, String role, String status,
                                         String reviewerId, String denialReason) throws SQLException {
        String now = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE role_applications SET status = ?, reviewed_at = ?, reviewer_id = ?, " +
                "denial_reason = ? WHERE discord_id = ? AND role = ? AND status = 'pending'")) {
            ps.setString(1, status);
            ps.setString(2, now);
            ps.setString(3, reviewerId);
            ps.setString(4, denialReason);
            ps.setString(5, discordId);
            ps.setString(6, role);
            ps.executeUpdate();
        }
        if ("denied".equals(status)) {
            int cooldownDays = 3;
            String expiresAt = LocalDateTime.now().plusDays(cooldownDays)
                    .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT OR REPLACE INTO cooldowns (discord_id, role, expires_at) VALUES (?, ?, ?)")) {
                ps.setString(1, discordId);
                ps.setString(2, role);
                ps.setString(3, expiresAt);
                ps.executeUpdate();
            }
        }
    }

    public Duration getCooldown(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT expires_at FROM cooldowns WHERE discord_id = ? AND role = ?")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    LocalDateTime expires = LocalDateTime.parse(rs.getString("expires_at"),
                            DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                    if (LocalDateTime.now().isBefore(expires)) {
                        return Duration.between(LocalDateTime.now(), expires);
                    }
                    try (PreparedStatement del = connection.prepareStatement(
                            "DELETE FROM cooldowns WHERE discord_id = ? AND role = ?")) {
                        del.setString(1, discordId);
                        del.setString(2, role);
                        del.executeUpdate();
                    }
                }
            }
        }
        return null;
    }

    public String getPendingApplicantRole(String discordId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT role FROM role_applications WHERE discord_id = ? AND status = 'pending'")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("role");
            }
        }
        return null;
    }

    public void saveApplicationChannel(String discordId, String role, String channelId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO application_channels (discord_id, role, channel_id) VALUES (?, ?, ?)")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            ps.setString(3, channelId);
            ps.executeUpdate();
        }
    }

    public String getApplicationChannel(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT channel_id FROM application_channels WHERE discord_id = ? AND role = ?")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("channel_id");
            }
        }
        return null;
    }

    public void deleteApplicationChannel(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM application_channels WHERE discord_id = ? AND role = ?")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            ps.executeUpdate();
        }
    }

    public void savePanelMessage(String discordId, String role, String messageId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO panel_messages (discord_id, role, message_id) VALUES (?, ?, ?)")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            ps.setString(3, messageId);
            ps.executeUpdate();
        }
    }

    public String getPanelMessage(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT message_id FROM panel_messages WHERE discord_id = ? AND role = ?")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("message_id");
            }
        }
        return null;
    }

    public void deletePanelMessage(String discordId, String role) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM panel_messages WHERE discord_id = ? AND role = ?")) {
            ps.setString(1, discordId);
            ps.setString(2, role);
            ps.executeUpdate();
        }
    }

    public void cancelAllPendingApplications(String discordId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE role_applications SET status = 'denied' WHERE discord_id = ? AND status = 'pending'")) {
            ps.setString(1, discordId);
            ps.executeUpdate();
        }
    }

    public void logAction(String discordId, String action, String username,
                           String roleName, String staffName, String details) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO action_log (discord_id, action, username, role_name, staff_name, details) " +
                "VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, discordId);
            ps.setString(2, action);
            ps.setString(3, username);
            ps.setString(4, roleName);
            ps.setString(5, staffName);
            ps.setString(6, details);
            ps.executeUpdate();
        }
    }

    public List<Map<String, String>> getUserActions(String discordId, int limit) throws SQLException {
        List<Map<String, String>> results = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM action_log WHERE discord_id = ? ORDER BY created_at DESC LIMIT ?")) {
            ps.setString(1, discordId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, String> m = new HashMap<>();
                    m.put("id", String.valueOf(rs.getInt("id")));
                    m.put("action", rs.getString("action"));
                    m.put("username", rs.getString("username"));
                    m.put("role_name", rs.getString("role_name"));
                    m.put("staff_name", rs.getString("staff_name"));
                    m.put("details", rs.getString("details"));
                    m.put("created_at", rs.getString("created_at"));
                    results.add(m);
                }
            }
        }
        return results;
    }

    public List<Map<String, String>> getUserApplications(String discordId) throws SQLException {
        List<Map<String, String>> results = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM role_applications WHERE discord_id = ? ORDER BY applied_at DESC")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, String> m = new HashMap<>();
                    m.put("role", rs.getString("role"));
                    m.put("status", rs.getString("status"));
                    m.put("applied_at", rs.getString("applied_at"));
                    m.put("reviewed_at", rs.getString("reviewed_at"));
                    m.put("reviewer_id", rs.getString("reviewer_id"));
                    m.put("denial_reason", rs.getString("denial_reason"));
                    results.add(m);
                }
            }
        }
        return results;
    }

    public List<Map<String, String>> getQuestionnaireResponses(String discordId) throws SQLException {
        List<Map<String, String>> results = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM questionnaire_responses WHERE discord_id = ? ORDER BY submitted_at DESC")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, String> m = new HashMap<>();
                    m.put("question_key", rs.getString("question_key"));
                    m.put("response", rs.getString("response"));
                    m.put("submitted_at", rs.getString("submitted_at"));
                    results.add(m);
                }
            }
        }
        return results;
    }

    public boolean testConnection() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    public void disconnect() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }
}
