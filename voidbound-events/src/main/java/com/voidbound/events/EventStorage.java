package com.voidbound.events;

import com.voidbound.api.VoidboundAPI;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

/**
 * Database schema initialization for VoidboundEvents.
 * Creates and manages event-related tables in the shared VoidboundCore SQLite database.
 */
public class EventStorage {

    private final Logger logger;

    public EventStorage(Logger logger) {
        this.logger = logger;
    }

    /**
     * Initialize event tables in the database.
     * Safe to call multiple times - uses CREATE TABLE IF NOT EXISTS.
     */
    public void initialize() throws SQLException {
        Connection conn = VoidboundAPI.getDatabaseConnection();

        try (Statement stmt = conn.createStatement()) {
            // Table: event_daily_participation
            // Tracks daily participation to enforce daily limits per profile per limit group
            stmt.execute(
                    "CREATE TABLE IF NOT EXISTS event_daily_participation (" +
                            "  profile_id TEXT NOT NULL," +
                            "  limit_group TEXT NOT NULL," +
                            "  last_participation_date TEXT NOT NULL," +  // ISO date format (YYYY-MM-DD)
                            "  PRIMARY KEY (profile_id, limit_group)" +
                            ")"
            );

            // Table: event_log
            // Logs all event participation for admin review and auditing
            stmt.execute(
                    "CREATE TABLE IF NOT EXISTS event_log (" +
                            "  id INTEGER PRIMARY KEY AUTOINCREMENT," +
                            "  profile_id TEXT NOT NULL," +
                            "  player_name TEXT NOT NULL," +
                            "  event_type TEXT NOT NULL," +        // 'training', 'player-event', 'staff-event'
                            "  role TEXT NOT NULL," +              // 'host', 'participant'
                            "  timestamp INTEGER NOT NULL," +      // Unix epoch milliseconds
                            "  xp_awarded INTEGER NOT NULL," +
                            "  reason TEXT" +
                            ")"
            );

            // Index for fast event log queries by profile
            stmt.execute(
                    "CREATE INDEX IF NOT EXISTS idx_event_log_profile " +
                            "ON event_log(profile_id)"
            );

            // Index for fast event log queries by timestamp
            stmt.execute(
                    "CREATE INDEX IF NOT EXISTS idx_event_log_timestamp " +
                            "ON event_log(timestamp DESC)"
            );

            logger.info("[VoidboundEvents] Database schema initialized successfully.");
        }
    }
}
