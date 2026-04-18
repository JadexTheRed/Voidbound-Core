package com.voidbound.stats.xp.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundAPI;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Handles /vbadmin xp eventlog subcommands - event statistics and leaderboards.
 */
public class EventLogHandler implements VBAdminHandler {
    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final Plugin plugin;
    private final Logger logger;

    public EventLogHandler(Plugin plugin, Logger logger) {
        this.plugin = plugin;
        this.logger = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String subcommand = args[0].toLowerCase();

        switch (subcommand) {
            case "hosted":
                return handleHosted(sender, args);
            case "attended":
                return handleAttended(sender, args);
            case "earned":
                return handleEarned(sender, args);
            case "player":
                return handlePlayer(sender, args);
            default:
                sender.sendMessage(PREFIX + Colors.ERR + "Unknown subcommand. Use " + Colors.HI + "/vbadmin xp eventlog" + Colors.ERR + " for help.");
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(Colors.GOLD + "⚡ Event Log Commands ⚡");
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "/vbadmin xp eventlog hosted [limit] " + Colors.RESET + "- Most events hosted");
        sender.sendMessage(Colors.HI + "/vbadmin xp eventlog attended [limit] " + Colors.RESET + "- Most events attended");
        sender.sendMessage(Colors.HI + "/vbadmin xp eventlog earned [limit] " + Colors.RESET + "- Most XP earned from events");
        sender.sendMessage(Colors.HI + "/vbadmin xp eventlog player <name> [page] " + Colors.RESET + "- View player's event history");
        sender.sendMessage("");
        sender.sendMessage(Colors.DIM + "Default limit: 10");
        sender.sendMessage("");
    }

    // ============================================================
    // HOSTED - Most events hosted leaderboard
    // ============================================================
    private boolean handleHosted(CommandSender sender, String[] args) {
        int limit = 10;
        if (args.length >= 2) {
            try {
                limit = Integer.parseInt(args[1]);
                if (limit < 1 || limit > 50) {
                    sender.sendMessage(PREFIX + Colors.ERR + "Limit must be between 1 and 50.");
                    return true;
                }
            } catch (NumberFormatException e) {
                sender.sendMessage(PREFIX + Colors.ERR + "Invalid limit. Using default (10).");
                limit = 10;
            }
        }

        final int finalLimit = limit;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<LeaderboardEntry> entries = getHostedLeaderboard(finalLimit);
            Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage("");
                sender.sendMessage(Colors.GOLD + "⚡ Events Hosted Leaderboard ⚡");
                sender.sendMessage("");

                if (entries.isEmpty()) {
                    sender.sendMessage(Colors.DIM + "No events hosted yet.");
                } else {
                    int rank = 1;
                    for (LeaderboardEntry entry : entries) {
                        String rankColor = getRankColor(rank);
                        sender.sendMessage(rankColor + "#" + rank + Colors.DIM + " - " + Colors.HI + entry.playerName +
                                Colors.DIM + " - " + Colors.RESET + entry.count + " events");
                        rank++;
                    }
                }
                sender.sendMessage("");
            });
        });

        return true;
    }

    // ============================================================
    // ATTENDED - Most events attended leaderboard
    // ============================================================
    private boolean handleAttended(CommandSender sender, String[] args) {
        int limit = 10;
        if (args.length >= 2) {
            try {
                limit = Integer.parseInt(args[1]);
                if (limit < 1 || limit > 50) {
                    sender.sendMessage(PREFIX + Colors.ERR + "Limit must be between 1 and 50.");
                    return true;
                }
            } catch (NumberFormatException e) {
                sender.sendMessage(PREFIX + Colors.ERR + "Invalid limit. Using default (10).");
                limit = 10;
            }
        }

        final int finalLimit = limit;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<LeaderboardEntry> entries = getAttendedLeaderboard(finalLimit);
            Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage("");
                sender.sendMessage(Colors.GOLD + "⚡ Events Attended Leaderboard ⚡");
                sender.sendMessage("");

                if (entries.isEmpty()) {
                    sender.sendMessage(Colors.DIM + "No events attended yet.");
                } else {
                    int rank = 1;
                    for (LeaderboardEntry entry : entries) {
                        String rankColor = getRankColor(rank);
                        sender.sendMessage(rankColor + "#" + rank + Colors.DIM + " - " + Colors.HI + entry.playerName +
                                Colors.DIM + " - " + Colors.RESET + entry.count + " events");
                        rank++;
                    }
                }
                sender.sendMessage("");
            });
        });

        return true;
    }

    // ============================================================
    // EARNED - Most XP earned from events leaderboard
    // ============================================================
    private boolean handleEarned(CommandSender sender, String[] args) {
        int limit = 10;
        if (args.length >= 2) {
            try {
                limit = Integer.parseInt(args[1]);
                if (limit < 1 || limit > 50) {
                    sender.sendMessage(PREFIX + Colors.ERR + "Limit must be between 1 and 50.");
                    return true;
                }
            } catch (NumberFormatException e) {
                sender.sendMessage(PREFIX + Colors.ERR + "Invalid limit. Using default (10).");
                limit = 10;
            }
        }

        final int finalLimit = limit;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<LeaderboardEntry> entries = getEarnedLeaderboard(finalLimit);
            Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage("");
                sender.sendMessage(Colors.GOLD + "⚡ Event XP Earned Leaderboard ⚡");
                sender.sendMessage("");

                if (entries.isEmpty()) {
                    sender.sendMessage(Colors.DIM + "No XP earned from events yet.");
                } else {
                    int rank = 1;
                    for (LeaderboardEntry entry : entries) {
                        String rankColor = getRankColor(rank);
                        sender.sendMessage(rankColor + "#" + rank + Colors.DIM + " - " + Colors.HI + entry.playerName +
                                Colors.DIM + " - " + Colors.RESET + entry.count + " XP");
                        rank++;
                    }
                }
                sender.sendMessage("");
            });
        });

        return true;
    }

    // ============================================================
    // PLAYER - View specific player's event history
    // ============================================================
    private boolean handlePlayer(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp eventlog player <name> [page]");
            return true;
        }

        String playerName = args[1];
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Integer.parseInt(args[2]);
                if (page < 1) page = 1;
            } catch (NumberFormatException e) {
                sender.sendMessage(PREFIX + Colors.ERR + "Invalid page number. Using page 1.");
            }
        }

        final int finalPage = page;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PlayerEventStats stats = getPlayerEventHistory(playerName, finalPage);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (stats == null || stats.entries.isEmpty()) {
                    sender.sendMessage(PREFIX + Colors.ERR + "No event history found for " + Colors.HI + playerName + Colors.ERR + ".");
                    return;
                }

                sender.sendMessage("");
                sender.sendMessage(Colors.GOLD + "⚡ Event History for " + Colors.HI + playerName + Colors.GOLD + " ⚡");
                sender.sendMessage("");
                sender.sendMessage(Colors.DIM + "Total Events Hosted: " + Colors.HI + stats.totalHosted);
                sender.sendMessage(Colors.DIM + "Total Events Attended: " + Colors.HI + stats.totalAttended);
                sender.sendMessage(Colors.DIM + "Total XP Earned: " + Colors.HI + stats.totalXpEarned);
                sender.sendMessage("");
                sender.sendMessage(Colors.DIM + "Recent Events (Page " + finalPage + "/" + stats.totalPages + "):");
                sender.sendMessage("");

                for (EventLogEntry entry : stats.entries) {
                    String typeColor = getTypeColor(entry.eventType);
                    String roleIcon = entry.role.equalsIgnoreCase("host") ? "⭐" : "👤";
                    sender.sendMessage(typeColor + roleIcon + " " + entry.eventType + Colors.DIM + " - " +
                            Colors.RESET + entry.reason);
                    sender.sendMessage(Colors.DIM + "   XP: " + Colors.HI + entry.xpAwarded + Colors.DIM +
                            " | " + formatTimestamp(entry.timestamp));
                    sender.sendMessage("");
                }

                if (stats.totalPages > 1) {
                    sender.sendMessage(Colors.DIM + "Use " + Colors.HI + "/vbadmin xp eventlog player " +
                            playerName + " " + (finalPage + 1) + Colors.DIM + " for next page.");
                }
                sender.sendMessage("");
            });
        });

        return true;
    }

    // ============================================================
    // DATABASE QUERIES
    // ============================================================

    private List<LeaderboardEntry> getHostedLeaderboard(int limit) {
        List<LeaderboardEntry> entries = new ArrayList<>();
        String sql = "SELECT player_name, COUNT(*) as count FROM event_log " +
                     "WHERE role = 'host' GROUP BY player_name ORDER BY count DESC LIMIT ?";

        try (Connection conn = VoidboundAPI.getDatabaseConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, limit);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    entries.add(new LeaderboardEntry(rs.getString("player_name"), rs.getInt("count")));
                }
            }
        } catch (SQLException e) {
            logger.warning("Failed to fetch hosted leaderboard: " + e.getMessage());
        }

        return entries;
    }

    private List<LeaderboardEntry> getAttendedLeaderboard(int limit) {
        List<LeaderboardEntry> entries = new ArrayList<>();
        String sql = "SELECT player_name, COUNT(*) as count FROM event_log " +
                     "WHERE role = 'participant' GROUP BY player_name ORDER BY count DESC LIMIT ?";

        try (Connection conn = VoidboundAPI.getDatabaseConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, limit);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    entries.add(new LeaderboardEntry(rs.getString("player_name"), rs.getInt("count")));
                }
            }
        } catch (SQLException e) {
            logger.warning("Failed to fetch attended leaderboard: " + e.getMessage());
        }

        return entries;
    }

    private List<LeaderboardEntry> getEarnedLeaderboard(int limit) {
        List<LeaderboardEntry> entries = new ArrayList<>();
        String sql = "SELECT player_name, SUM(xp_awarded) as total_xp FROM event_log " +
                     "GROUP BY player_name ORDER BY total_xp DESC LIMIT ?";

        try (Connection conn = VoidboundAPI.getDatabaseConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, limit);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    entries.add(new LeaderboardEntry(rs.getString("player_name"), rs.getInt("total_xp")));
                }
            }
        } catch (SQLException e) {
            logger.warning("Failed to fetch earned leaderboard: " + e.getMessage());
        }

        return entries;
    }

    private PlayerEventStats getPlayerEventHistory(String playerName, int page) {
        PlayerEventStats stats = new PlayerEventStats();
        int pageSize = 5;
        int offset = (page - 1) * pageSize;

        try (Connection conn = VoidboundAPI.getDatabaseConnection()) {
            // Get totals
            String totalsSql = "SELECT " +
                    "SUM(CASE WHEN role = 'host' THEN 1 ELSE 0 END) as hosted, " +
                    "SUM(CASE WHEN role = 'participant' THEN 1 ELSE 0 END) as attended, " +
                    "SUM(xp_awarded) as total_xp, " +
                    "COUNT(*) as total_count " +
                    "FROM event_log WHERE player_name = ?";

            try (PreparedStatement pstmt = conn.prepareStatement(totalsSql)) {
                pstmt.setString(1, playerName);
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        stats.totalHosted = rs.getInt("hosted");
                        stats.totalAttended = rs.getInt("attended");
                        stats.totalXpEarned = rs.getInt("total_xp");
                        int totalCount = rs.getInt("total_count");
                        stats.totalPages = (int) Math.ceil(totalCount / (double) pageSize);
                    }
                }
            }

            // Get paginated entries
            String entriesSql = "SELECT event_type, role, timestamp, xp_awarded, reason " +
                    "FROM event_log WHERE player_name = ? ORDER BY timestamp DESC LIMIT ? OFFSET ?";

            try (PreparedStatement pstmt = conn.prepareStatement(entriesSql)) {
                pstmt.setString(1, playerName);
                pstmt.setInt(2, pageSize);
                pstmt.setInt(3, offset);
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        stats.entries.add(new EventLogEntry(
                            rs.getString("event_type"),
                            rs.getString("role"),
                            rs.getLong("timestamp"),
                            rs.getInt("xp_awarded"),
                            rs.getString("reason")
                        ));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("Failed to fetch player event history: " + e.getMessage());
            return null;
        }

        return stats.entries.isEmpty() ? null : stats;
    }

    // ============================================================
    // TAB COMPLETION
    // ============================================================
    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {
            List<String> subcommands = Arrays.asList("hosted", "attended", "earned", "player");
            return subcommands.stream()
                    .filter(sub -> sub.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("hosted") || sub.equals("attended") || sub.equals("earned")) {
                return List.of("[limit]");
            } else if (sub.equals("player")) {
                return Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName)
                        .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList());
            }
        }

        if (args.length == 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("player")) {
                return List.of("[page]");
            }
        }

        return suggestions;
    }

    // ============================================================
    // HELPER METHODS & DATA CLASSES
    // ============================================================

    private String getRankColor(int rank) {
        switch (rank) {
            case 1: return Colors.GOLD;
            case 2: return Colors.WHITE;
            case 3: return Colors.HI;
            default: return Colors.RESET;
        }
    }

    private String getTypeColor(String eventType) {
        switch (eventType.toUpperCase()) {
            case "TRAINING": return Colors.HI;
            case "PLAYER_EVENT": return Colors.OK;
            case "STAFF_EVENT": return Colors.GOLD;
            default: return Colors.RESET;
        }
    }

    private String formatTimestamp(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        long days = diff / (1000 * 60 * 60 * 24);
        if (days > 0) return days + " day" + (days == 1 ? "" : "s") + " ago";

        long hours = diff / (1000 * 60 * 60);
        if (hours > 0) return hours + " hour" + (hours == 1 ? "" : "s") + " ago";

        long minutes = diff / (1000 * 60);
        if (minutes > 0) return minutes + " minute" + (minutes == 1 ? "" : "s") + " ago";

        return "Just now";
    }

    private static class LeaderboardEntry {
        final String playerName;
        final int count;

        LeaderboardEntry(String playerName, int count) {
            this.playerName = playerName;
            this.count = count;
        }
    }

    private static class PlayerEventStats {
        int totalHosted = 0;
        int totalAttended = 0;
        int totalXpEarned = 0;
        int totalPages = 0;
        final List<EventLogEntry> entries = new ArrayList<>();
    }

    private static class EventLogEntry {
        final String eventType;
        final String role;
        final long timestamp;
        final int xpAwarded;
        final String reason;

        EventLogEntry(String eventType, String role, long timestamp, int xpAwarded, String reason) {
            this.eventType = eventType;
            this.role = role;
            this.timestamp = timestamp;
            this.xpAwarded = xpAwarded;
            this.reason = reason;
        }
    }
}
