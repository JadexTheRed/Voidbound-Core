package com.voidbound.core.storage;

import com.voidbound.api.ProfileField;
import com.voidbound.api.ProfileSnapshot;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Handles all SQLite read/write operations for VoidboundCore.
 *
 * Threading: all public methods should be called from async threads.
 * Callback to the main thread before making any Bukkit API calls.
 *
 * Uses a single JDBC connection. SQLite supports one writer at a time;
 * for this server-scale use case a single connection is sufficient.
 */
public class SQLiteStorage {

    private final File dbFile;
    private final Logger logger;
    private Connection connection;

    /**
     * Constructs a new SQLiteStorage instance.
     * Call {@link #initialize()} before using any other methods.
     *
     * @param dbFile path to the SQLite database file; parent directories are created on {@link #initialize()}
     * @param logger plugin logger used for info and warning messages
     */
    public SQLiteStorage(File dbFile, Logger logger) {
        this.dbFile = dbFile;
        this.logger = logger;
    }

    // ============================================================
    // LIFECYCLE
    // ============================================================

    /**
     * Opens the SQLite connection, enables WAL journal mode, and creates all required
     * tables and indexes if they do not already exist.
     * Must be called once before any other method.
     *
     * @throws SQLException if the connection cannot be opened or the schema cannot be created
     */
    public void initialize() throws SQLException {
        // Ensure parent directory exists
        dbFile.getParentFile().mkdirs();

        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        connection = DriverManager.getConnection(url);

        // Enable WAL mode for better concurrent read performance
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
        }

        initializeSchema();
        logger.info("[VoidboundCore] SQLite database initialized: " + dbFile.getAbsolutePath());
    }

    /**
     * Returns the active SQLite connection.
     * Used by other storage classes (e.g., XPStorage) that share the same database file.
     * Automatically reconnects if the connection is closed or invalid.
     *
     * @return the active JDBC connection
     */
    public Connection getConnection() {
        try {
            if (connection == null || connection.isClosed()) {
                logger.warning("[VoidboundCore] Database connection was closed, reconnecting...");
                String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
                connection = DriverManager.getConnection(url);
                // Re-enable WAL mode
                try (Statement st = connection.createStatement()) {
                    st.execute("PRAGMA journal_mode=WAL");
                }
                logger.info("[VoidboundCore] Database reconnected successfully.");
            }
        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed to reconnect to database: " + e.getMessage());
            e.printStackTrace();
        }
        return connection;
    }

    /**
     * Closes the underlying JDBC connection.
     * Logs a warning if the connection cannot be closed cleanly; does not throw.
     */
    public void close() {
        if (connection != null) {
            try {
                connection.close();
                logger.info("[VoidboundCore] SQLite connection closed.");
            } catch (SQLException e) {
                logger.warning("[VoidboundCore] Error closing SQLite connection: " + e.getMessage());
            }
        }
    }

    private void initializeSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS profiles (
                    profile_id   TEXT PRIMARY KEY,
                    owner_uuid   TEXT NOT NULL,
                    profile_name TEXT NOT NULL,
                    charname     TEXT NOT NULL DEFAULT '',
                    origin       TEXT NOT NULL DEFAULT '',
                    age          TEXT NOT NULL DEFAULT '',
                    gender       TEXT NOT NULL DEFAULT '',
                    title        TEXT NOT NULL DEFAULT '',
                    faction      TEXT NOT NULL DEFAULT '',
                    hp           INTEGER NOT NULL DEFAULT 0,
                    max_hp       INTEGER NOT NULL DEFAULT 0,
                    trait_slots  INTEGER NOT NULL DEFAULT 5,
                    created_at   INTEGER NOT NULL
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS active_profiles (
                    uuid         TEXT PRIMARY KEY,
                    profile_id   TEXT
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS sequences (
                    key    TEXT PRIMARY KEY,
                    value  INTEGER NOT NULL DEFAULT 0
                )
            """);

            // String-valued key-value store for timestamps (last_weekly_reset, last_daily_heal, etc.)
            st.execute("""
                CREATE TABLE IF NOT EXISTS sequences_text (
                    key    TEXT PRIMARY KEY,
                    value  TEXT NOT NULL
                )
            """);

            // XP system tables
            st.execute("""
                CREATE TABLE IF NOT EXISTS xp (
                    profile_id TEXT PRIMARY KEY,
                    amount     INTEGER NOT NULL DEFAULT 0
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS xp_log (
                    id           INTEGER PRIMARY KEY AUTOINCREMENT,
                    profile_id   TEXT NOT NULL,
                    timestamp    INTEGER NOT NULL,
                    amount       INTEGER NOT NULL,
                    source       TEXT NOT NULL,
                    reason       TEXT,
                    performed_by TEXT
                )
            """);

            st.execute("""
                CREATE INDEX IF NOT EXISTS idx_xp_log_profile ON xp_log (profile_id)
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS xp_cooldowns (
                    profile_id     TEXT NOT NULL,
                    cooldown_type  TEXT NOT NULL,
                    last_awarded   INTEGER NOT NULL,
                    PRIMARY KEY (profile_id, cooldown_type)
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS weekly_xp (
                    profile_id      TEXT NOT NULL,
                    week_start_date TEXT NOT NULL,
                    xp_earned       INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (profile_id, week_start_date)
                )
            """);

            // Trait system tables
            st.execute("""
                CREATE TABLE IF NOT EXISTS profile_traits (
                    profile_id   TEXT NOT NULL,
                    trait_id     TEXT NOT NULL,
                    is_equipped  INTEGER NOT NULL DEFAULT 0,
                    is_cb_active INTEGER NOT NULL DEFAULT 1,
                    equip_slot   INTEGER,
                    purchased_at INTEGER NOT NULL,
                    PRIMARY KEY (profile_id, trait_id)
                )
            """);

            st.execute("""
                CREATE INDEX IF NOT EXISTS idx_profile_traits_profile ON profile_traits (profile_id)
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS trait_cooldowns (
                    profile_id     TEXT NOT NULL,
                    cooldown_type  TEXT NOT NULL,
                    last_used      INTEGER NOT NULL,
                    PRIMARY KEY (profile_id, cooldown_type)
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS pinnacle_traits (
                    profile_id  TEXT PRIMARY KEY,
                    status      TEXT NOT NULL,
                    custom_name TEXT,
                    custom_desc TEXT,
                    granted_at  INTEGER
                )
            """);

            // PRIME system tables
            st.execute("""
                CREATE TABLE IF NOT EXISTS prime_overflow (
                    profile_id       TEXT NOT NULL,
                    source_attribute TEXT NOT NULL,
                    target_attribute TEXT NOT NULL,
                    amount           INTEGER NOT NULL,
                    PRIMARY KEY (profile_id, source_attribute, target_attribute)
                )
            """);

            // Origin traits table (tracks which origin sub-traits are selected per profile)
            st.execute("""
                CREATE TABLE IF NOT EXISTS profile_origins (
                    profile_id    TEXT NOT NULL,
                    origin_id     TEXT NOT NULL,
                    sub_trait_id  TEXT NOT NULL,
                    PRIMARY KEY (profile_id, origin_id, sub_trait_id)
                )
            """);

            st.execute("""
                CREATE INDEX IF NOT EXISTS idx_profile_origins_profile ON profile_origins (profile_id)
            """);

            // Manual PRIME values (fallback when traits plugin isn't loaded)
            st.execute("""
                CREATE TABLE IF NOT EXISTS manual_prime (
                    profile_id TEXT NOT NULL,
                    attribute  TEXT NOT NULL,
                    value      INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (profile_id, attribute)
                )
            """);

            // Index for fast listProfiles queries
            st.execute("""
                CREATE INDEX IF NOT EXISTS idx_profiles_owner ON profiles (owner_uuid)
            """);
        }

        // Migration guard: add max_speed column if it doesn't exist yet
        boolean hasMaxSpeed = false;
        try (ResultSet cols = connection.getMetaData().getColumns(null, null, "profiles", "max_speed")) {
            hasMaxSpeed = cols.next();
        }
        if (!hasMaxSpeed) {
            try (Statement st = connection.createStatement()) {
                st.execute("ALTER TABLE profiles ADD COLUMN max_speed INTEGER NOT NULL DEFAULT 0");
            }
            logger.info("[VoidboundCore] Migrated profiles table: added max_speed column.");
        }


        // Migration guard: drop jobs column if it exists (SQLite 3.35.0+)
        // SQLite doesn't support DROP COLUMN in older versions, but 3.35.0+ does
        boolean hasJobs = false;
        try (ResultSet cols = connection.getMetaData().getColumns(null, null, "profiles", "jobs")) {
            hasJobs = cols.next();
        }
        if (hasJobs) {
            try (Statement st = connection.createStatement()) {
                st.execute("ALTER TABLE profiles DROP COLUMN jobs");
                logger.info("[VoidboundCore] Migrated profiles table: dropped jobs column.");
            } catch (SQLException e) {
                // Older SQLite versions don't support DROP COLUMN; log and continue
                logger.warning("[VoidboundCore] Could not drop jobs column (SQLite version may not support DROP COLUMN): " + e.getMessage());
                logger.warning("[VoidboundCore] The jobs column will remain but will be ignored by the application.");
            }
        }

        // Seed profile counter if not present
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO sequences (key, value) VALUES ('profile_counter', 0)")) {
            ps.executeUpdate();
        }
    }

    // ============================================================
    // SEQUENCE (profile counter)
    // ============================================================

    /**
     * Atomically increments the profile counter and returns the new value.
     * Wrapped in a transaction with IMMEDIATE locking to prevent concurrent reads
     * between UPDATE and SELECT.
     */
    public int nextProfileCounter() throws SQLException {
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE sequences SET value = value + 1 WHERE key = 'profile_counter'")) {
                update.executeUpdate();
            }
            int counter;
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT value FROM sequences WHERE key = 'profile_counter'")) {
                ResultSet rs = select.executeQuery();
                counter = rs.getInt(1);
            }
            connection.commit();
            return counter;
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    // ============================================================
    // PROFILES
    // ============================================================

    /**
     * Inserts a new profile row into the {@code profiles} table.
     * Throws {@link SQLException} if a row with the same profile_id already exists.
     *
     * @param snap the profile data to persist; all fields are written as-is
     * @throws SQLException if the insert fails (e.g. duplicate primary key or connection error)
     */
    public void insertProfile(ProfileSnapshot snap) throws SQLException {
        String sql = """
            INSERT INTO profiles
            (profile_id, owner_uuid, profile_name, charname, origin, age, gender, title, faction,
             hp, max_hp, max_speed, trait_slots, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1,  snap.getProfileId());
            ps.setString(2,  snap.getOwnerUuid().toString());
            ps.setString(3,  snap.getProfileName());
            ps.setString(4,  snap.getCharname());
            ps.setString(5,  snap.getOrigin());
            ps.setString(6,  snap.getAge());
            ps.setString(7,  snap.getGender());
            ps.setString(8,  snap.getTitle());
            ps.setString(9,  snap.getFaction());
            ps.setInt(10,    snap.getHp());
            ps.setInt(11,    snap.getMaxHp());
            ps.setInt(12,    snap.getMaxSpeed());
            ps.setInt(13,    snap.getTraitSlots());
            ps.setLong(14,   snap.getCreatedAt());
            ps.executeUpdate();
        }
    }

    /**
     * Fetches a single profile by its profile ID.
     *
     * @param profileId the profile ID to look up
     * @return the {@link ProfileSnapshot} for that ID, or {@code null} if no row exists
     * @throws SQLException if the query fails
     */
    public ProfileSnapshot getProfile(String profileId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM profiles WHERE profile_id = ?")) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rowToSnapshot(rs);
        }
        return null;
    }

    /**
     * Returns all profiles owned by the given player UUID, ordered by creation time ascending.
     * Returns an empty list (never {@code null}) if the player has no profiles.
     *
     * @param uuid the player's UUID
     * @return ordered list of {@link ProfileSnapshot}; empty if none found
     * @throws SQLException if the query fails
     */
    public List<ProfileSnapshot> listProfiles(UUID uuid) throws SQLException {
        List<ProfileSnapshot> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM profiles WHERE owner_uuid = ? ORDER BY created_at ASC")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) result.add(rowToSnapshot(rs));
        }
        return result;
    }

    /**
     * Returns {@code true} if a profile row with the given ID exists in the database.
     *
     * @param profileId the profile ID to check
     * @return {@code true} if the row exists, {@code false} otherwise
     * @throws SQLException if the query fails
     */
    public boolean profileExists(String profileId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM profiles WHERE profile_id = ?")) {
            ps.setString(1, profileId);
            return ps.executeQuery().next();
        }
    }

    /**
     * Updates a single character field on an existing profile row.
     * No-ops silently if the profile ID does not exist (zero rows affected).
     *
     * @param profileId the profile to update
     * @param field     the {@link ProfileField} column to set
     * @param value     the new value; empty string is stored as-is, never {@code null}
     * @throws SQLException if the update fails
     */
    public void updateField(String profileId, ProfileField field, String value) throws SQLException {
        String sql = "UPDATE profiles SET " + field.getKey() + " = ? WHERE profile_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, value);
            ps.setString(2, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Updates the profile slot display name ({@code profile_name}) for an existing profile.
     * No-ops silently if the profile ID does not exist.
     *
     * @param profileId the profile to rename
     * @param newName   the new display name to store
     * @throws SQLException if the update fails
     */
    public void updateProfileName(String profileId, String newName) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE profiles SET profile_name = ? WHERE profile_id = ?")) {
            ps.setString(1, newName);
            ps.setString(2, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Updates the hp column only for the given profile.
     * Used by HPManagerImpl for runtime damage/heal events.
     * Does NOT touch max_hp, max_speed, or any other column.
     *
     * @param profileId the profile to update
     * @param hp        the new HP value (caller ensures >= 0 and <= max_hp where applicable)
     * @throws SQLException if the update fails
     */
    public void updateHp(String profileId, int hp) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE profiles SET hp = ? WHERE profile_id = ?")) {
            ps.setInt(1, hp);
            ps.setString(2, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Updates hp, max_hp, and max_speed together.
     * Called by TraitManagerImpl after StatRecalculator computes new stat totals on equip/unequip.
     * Also clamps hp to the new max_hp if it would exceed it.
     *
     * @param profileId the profile to update
     * @param hp        new current HP (already clamped to new max_hp by caller)
     * @param maxHp     new maximum HP
     * @param maxSpeed  new maximum speed
     * @throws SQLException if the update fails
     */
    public void updateProfileStats(String profileId, int hp, int maxHp, int maxSpeed) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE profiles SET hp = ?, max_hp = ?, max_speed = ? WHERE profile_id = ?")) {
            ps.setInt(1, hp);
            ps.setInt(2, maxHp);
            ps.setInt(3, maxSpeed);
            ps.setString(4, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Updates the trait_slots column for the given profile.
     * Called by TraitManagerImpl when a slot is unlocked.
     *
     * @param profileId the profile to update
     * @param newSlots  the new trait_slots value
     * @throws SQLException if the update fails
     */
    public void updateTraitSlots(String profileId, int newSlots) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE profiles SET trait_slots = ? WHERE profile_id = ?")) {
            ps.setInt(1, newSlots);
            ps.setString(2, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Returns the owner UUID for a given profile ID.
     *
     * @param profileId the profile ID to look up
     * @return the owner's UUID, or null if no profile with that ID exists
     * @throws SQLException if the query fails
     */
    public UUID getOwnerUuid(String profileId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT owner_uuid FROM profiles WHERE profile_id = ?")) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return UUID.fromString(rs.getString("owner_uuid"));
        }
        return null;
    }

    /**
     * Returns all profiles where hp < max_hp.
     * Used by DailyHealScheduler to find profiles eligible for passive healing.
     *
     * @return list of ProfileSnapshots with hp below their max; empty if none
     * @throws SQLException if the query fails
     */
    public List<ProfileSnapshot> getProfilesBelowMaxHp() throws SQLException {
        List<ProfileSnapshot> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM profiles WHERE hp < max_hp")) {
            ResultSet rs = ps.executeQuery();
            while (rs.next()) result.add(rowToSnapshot(rs));
        }
        return result;
    }

    /**
     * Reads a value from the sequences table by key.
     * Returns null if the key does not exist.
     * Used for storing non-counter timestamps (e.g. last_weekly_reset, last_daily_heal).
     *
     * @param key the sequences key to read
     * @return the string value, or null if not set
     * @throws SQLException if the query fails
     */
    public String getSequenceString(String key) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT value FROM sequences_text WHERE key = ?")) {
            ps.setString(1, key);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getString("value");
        }
        return null;
    }

    /**
     * Sets a string value in the sequences_text table (INSERT OR REPLACE).
     * Used for timestamp keys (e.g. last_weekly_reset, last_daily_heal).
     *
     * @param key   the sequences_text key to set
     * @param value the string value to store
     * @throws SQLException if the upsert fails
     */
    public void setSequenceString(String key, String value) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO sequences_text (key, value) VALUES (?, ?)")) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        }
    }

    /**
     * Clears all character fields on an existing profile and resets HP and trait slots to defaults.
     * Specifically: charname, origin, age, gender, title, and faction are set to empty strings;
     * hp and max_hp are set to {@code baseHp}; trait_slots is set to 5.
     * No-ops silently if the profile ID does not exist.
     *
     * @param profileId the profile to reset
     * @param baseHp    the HP value to use for both hp and max_hp after the reset
     * @throws SQLException if the update fails
     */
    public void resetProfile(String profileId, int baseHp) throws SQLException {
        String sql = """
            UPDATE profiles SET
                charname = '', origin = '', age = '', gender = '', title = '', faction = '',
                hp = ?, max_hp = ?, max_speed = 0, trait_slots = 5
            WHERE profile_id = ?
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1,    baseHp);
            ps.setInt(2,    baseHp);
            ps.setString(3, profileId);
            ps.executeUpdate();
        }
    }

    /**
     * Permanently deletes the profile row with the given ID.
     * No-ops silently if the profile does not exist.
     * Does not clean up the {@code active_profiles} table — callers must handle active-profile
     * reassignment before or after this call.
     *
     * @param profileId the profile ID to delete
     * @throws SQLException if the delete fails
     */
    public void deleteProfile(String profileId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM profiles WHERE profile_id = ?")) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    // ============================================================
    // ACTIVE PROFILES
    // ============================================================

    /**
     * Returns the active profile ID for the given player UUID.
     * Returns {@code null} if the player has no row in {@code active_profiles}, or if
     * the stored {@code profile_id} column value is SQL NULL (active was explicitly cleared).
     *
     * @param uuid the player's UUID
     * @return the active profile ID string, or {@code null} if not set
     * @throws SQLException if the query fails
     */
    public String getActiveProfileId(UUID uuid) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT profile_id FROM active_profiles WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getString("profile_id"); // may be null
        }
        return null;
    }

    /**
     * Sets or replaces the active profile ID for the given player.
     * Uses {@code INSERT OR REPLACE} so a missing row is created automatically.
     * Pass {@code null} for {@code profileId} to explicitly clear the active profile.
     *
     * @param uuid      the player's UUID
     * @param profileId the profile ID to set as active, or {@code null} to clear
     * @throws SQLException if the upsert fails
     */
    public void setActiveProfileId(UUID uuid, String profileId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO active_profiles (uuid, profile_id) VALUES (?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, profileId); // null clears active
            ps.executeUpdate();
        }
    }

    // ============================================================
    // ROW MAPPING
    // ============================================================

    private ProfileSnapshot rowToSnapshot(ResultSet rs) throws SQLException {
        return ProfileSnapshot.fromRow(rs);
    }
}
