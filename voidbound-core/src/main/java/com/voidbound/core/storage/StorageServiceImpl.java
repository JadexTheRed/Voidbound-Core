package com.voidbound.core.storage;

import com.voidbound.api.*;
import com.voidbound.api.trait.*;

import java.sql.*;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Unified storage implementation for all VoidboundCore database operations.
 *
 * <p>This class consolidates SQL operations from:
 * <ul>
 *   <li>SQLiteStorage (profiles, active profiles, sequences)</li>
 *   <li>XPStorage (xp, xp_log, xp_cooldowns, weekly_xp)</li>
 *   <li>TraitStorage (traits, origins, cooldowns, overflow, pinnacle)</li>
 *   <li>HPManagerImpl (HP read/write operations)</li>
 *   <li>StatRecalculator (HP/speed stat calculations)</li>
 *   <li>PrimeCalculator (PRIME attribute computations)</li>
 * </ul>
 *
 * <p><b>Thread Safety:</b> All methods are safe to call from async threads.
 * The underlying SQLite connection is owned by SQLiteStorage and handles
 * auto-reconnect if closed.
 *
 * <p><b>Transactions:</b> Methods marked as ATOMIC in StorageService interface
 * use explicit BEGIN/COMMIT/ROLLBACK boundaries.
 */
public class StorageServiceImpl implements StorageService {

    private final SQLiteStorage storage;
    private final Logger logger;

    // ============================================================
    // In-memory caches and config
    // ============================================================

    // Trait and origin definitions (loaded from YAML on startup)
    private final Map<String, TraitDefinition> traitDefs = new ConcurrentHashMap<>();
    private final Map<String, OriginTraitDefinition> originTraitDefs = new ConcurrentHashMap<>();
    private final Map<String, OriginDefinition> speciesOrigins = new ConcurrentHashMap<>();

    // PRIME computation cache (invalidate on trait changes)
    private final Map<String, PrimeAttributes> primeCache = new ConcurrentHashMap<>();

    // XP system config
    private int maxWeeklyXp = 10;

    // Trait cost tables (loaded from config)
    private int[] purchaseCosts = {0, 2, 6, 10, 14, 18, 24, 32, 40, 48, 56, 64, 80, 128};
    private int[] slotCosts = {12, 16, 20, 24, 28, 32, 40, 64};

    // HP passive healing thresholds
    private int healThresholdLow = 4;
    private int healThresholdHigh = 8;

    public StorageServiceImpl(SQLiteStorage storage, Logger logger) {
        this.storage = storage;
        this.logger = logger;
    }

    /**
     * Initializes trait/origin trait definitions from config loader.
     * Called by VoidboundTraits after config is parsed.
     */
    public void loadDefinitions(Map<String, TraitDefinition> traits,
                                  Map<String, OriginTraitDefinition> origins) {
        this.traitDefs.clear();
        this.traitDefs.putAll(traits);
        this.originTraitDefs.clear();
        this.originTraitDefs.putAll(origins);
        logger.info("[StorageService] Loaded " + traits.size() + " trait definitions, "
                + origins.size() + " origin trait definitions.");
    }

    /**
     * Initializes species origin definitions from VoidboundCore.
     * Called by VoidboundCore after origins.yml is loaded.
     */
    public void loadSpeciesOrigins(Map<String, OriginDefinition> origins) {
        this.speciesOrigins.clear();
        this.speciesOrigins.putAll(origins);
        logger.info("[StorageService] Loaded " + origins.size() + " species origins.");
    }

    /**
     * Sets XP and trait system configuration.
     */
    public void setConfig(int maxWeeklyXp, int[] purchaseCosts, int[] slotCosts,
                          int healThresholdLow, int healThresholdHigh) {
        this.maxWeeklyXp = maxWeeklyXp;
        this.purchaseCosts = purchaseCosts;
        this.slotCosts = slotCosts;
        this.healThresholdLow = healThresholdLow;
        this.healThresholdHigh = healThresholdHigh;
    }

    // ============================================================
    // PROFILES
    // ============================================================

    @Override
    public ProfileSnapshot getProfile(String profileId) throws SQLException {
        return storage.getProfile(profileId);
    }

    @Override
    public List<ProfileSnapshot> listProfiles(UUID ownerUuid) throws SQLException {
        return storage.listProfiles(ownerUuid);
    }

    @Override
    public boolean profileExists(String profileId) throws SQLException {
        return storage.profileExists(profileId);
    }

    @Override
    public ProfileSnapshot createProfile(UUID ownerUuid, String profileName, String charName, String originKey)
            throws SQLException {
        // Validate max profiles (2)
        List<ProfileSnapshot> existing = storage.listProfiles(ownerUuid);
        if (existing.size() >= 2) {
            throw new IllegalArgumentException("Maximum 2 profiles per player");
        }

        // Validate unique profile name
        for (ProfileSnapshot p : existing) {
            if (p.getProfileName().equalsIgnoreCase(profileName)) {
                throw new IllegalArgumentException("Profile name already exists");
            }
        }

        // Validate origin
        OriginDefinition origin = speciesOrigins.get(originKey);
        if (origin == null) {
            throw new IllegalArgumentException("Unknown origin: " + originKey);
        }

        // Generate profile ID
        int counter = storage.nextProfileCounter();
        String profileId = "profile_" + ownerUuid.toString() + "_" + counter;

        // Create snapshot
        ProfileSnapshot snap = new ProfileSnapshot(
                profileId,
                ownerUuid,
                profileName,
                charName != null ? charName : "",
                originKey,
                "", // age
                "", // gender
                "", // title
                "", // faction
                origin.getBaseHp(),
                origin.getBaseHp(),
                origin.getBaseSpeed(),
                5, // initial trait_slots
                System.currentTimeMillis()
        );

        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            storage.insertProfile(snap);
            storage.setActiveProfileId(ownerUuid, profileId);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }

        return snap;
    }

    @Override
    public void deleteProfile(String profileId) throws SQLException {
        ProfileSnapshot profile = getProfile(profileId);
        if (profile == null) {
            throw new IllegalArgumentException("Profile not found: " + profileId);
        }

        UUID ownerUuid = profile.getOwnerUuid();
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            // Cascade delete all associated data
            deleteProfileTraits(profileId);
            deleteProfileOrigins(profileId);
            deleteTraitCooldowns(profileId);
            deletePrimeOverflow(profileId);
            deleteManualPrime(profileId);
            deletePinnacle(profileId);
            deleteXP(profileId);
            deleteXPLog(profileId);
            deleteXPCooldowns(profileId);
            deleteWeeklyXP(profileId);
            storage.deleteProfile(profileId);

            // Reassign active profile
            String activeId = storage.getActiveProfileId(ownerUuid);
            if (profileId.equals(activeId)) {
                List<ProfileSnapshot> remaining = storage.listProfiles(ownerUuid);
                if (remaining.isEmpty()) {
                    storage.setActiveProfileId(ownerUuid, null);
                } else {
                    storage.setActiveProfileId(ownerUuid, remaining.get(0).getProfileId());
                }
            }

            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void resetProfile(String profileId, int baseHp) throws SQLException {
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            storage.resetProfile(profileId, baseHp);
            deleteProfileTraits(profileId);
            deleteProfileOrigins(profileId);
            deleteTraitCooldowns(profileId);
            deletePrimeOverflow(profileId);
            deleteManualPrime(profileId);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void setProfileField(String profileId, ProfileField field, String value) throws SQLException {
        // Special handling for ORIGIN field - update base HP/speed from new origin
        if (field == ProfileField.ORIGIN) {
            OriginDefinition origin = speciesOrigins.get(value);
            if (origin != null) {
                ProfileSnapshot snap = getProfile(profileId);
                if (snap != null) {
                    storage.updateField(profileId, field, value);
                    recalcStats(profileId);
                    return;
                }
            }
        }
        storage.updateField(profileId, field, value);
    }

    @Override
    public void renameProfile(String profileId, String newName) throws SQLException {
        storage.updateProfileName(profileId, newName);
    }

    @Override
    public UUID getOwnerUuid(String profileId) throws SQLException {
        return storage.getOwnerUuid(profileId);
    }

    // ============================================================
    // ACTIVE PROFILE
    // ============================================================

    @Override
    public String getActiveProfileId(UUID playerUuid) throws SQLException {
        return storage.getActiveProfileId(playerUuid);
    }

    @Override
    public void setActiveProfile(UUID playerUuid, String profileId) throws SQLException {
        if (profileId != null) {
            ProfileSnapshot snap = getProfile(profileId);
            if (snap == null) {
                throw new IllegalArgumentException("Profile not found: " + profileId);
            }
            if (!snap.getOwnerUuid().equals(playerUuid)) {
                throw new IllegalArgumentException("Profile does not belong to player");
            }
        }
        storage.setActiveProfileId(playerUuid, profileId);
    }

    // ============================================================
    // HP
    // ============================================================

    @Override
    public int getHP(String profileId) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        return snap != null ? snap.getHp() : 0;
    }

    @Override
    public int getMaxHP(String profileId) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        return snap != null ? snap.getMaxHp() : 0;
    }

    @Override
    public int setHP(String profileId, int amount) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return -1;
        int clamped = Math.max(0, Math.min(amount, snap.getMaxHp()));
        storage.updateHp(profileId, clamped);
        return clamped;
    }

    @Override
    public int damage(String profileId, int damage) throws SQLException {
        if (damage < 0) throw new IllegalArgumentException("Damage cannot be negative");
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return -1;
        int newHp = Math.max(0, snap.getHp() - damage);
        storage.updateHp(profileId, newHp);
        return newHp;
    }

    @Override
    public int heal(String profileId, int amount) throws SQLException {
        if (amount < 0) throw new IllegalArgumentException("Heal amount cannot be negative");
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return -1;
        int newHp = Math.min(snap.getHp() + amount, snap.getMaxHp());
        storage.updateHp(profileId, newHp);
        return newHp;
    }

    @Override
    public void setMaxHP(String profileId, int newMaxHP) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return;
        int clampedHp = Math.min(snap.getHp(), newMaxHP);
        storage.updateProfileStats(profileId, clampedHp, newMaxHP, snap.getMaxSpeed());
    }

    @Override
    public int dailyPassiveHeal(String profileId) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return -1;
        int current = snap.getHp();
        int max = snap.getMaxHp();

        if (current <= 0) return current; // dead/dying - no healing

        // Determine cap
        int cap;
        if (current <= healThresholdLow) {
            cap = healThresholdLow;
        } else if (current <= healThresholdHigh) {
            cap = healThresholdHigh;
        } else {
            cap = max;
        }

        int newHp = Math.min(current + 1, Math.min(cap, max));
        if (newHp == current) return current; // no change
        storage.updateHp(profileId, newHp);
        return newHp;
    }

    @Override
    public int passiveHealAll() throws SQLException {
        List<ProfileSnapshot> profiles = storage.getProfilesBelowMaxHp();
        int healed = 0;
        for (ProfileSnapshot snap : profiles) {
            int result = dailyPassiveHeal(snap.getProfileId());
            if (result > snap.getHp()) healed++;
        }
        return healed;
    }

    // ============================================================
    // STATS RECALCULATION
    // ============================================================

    @Override
    public void recalcStats(String profileId) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return;

        String originKey = snap.getOrigin();
        OriginDefinition origin = speciesOrigins.get(originKey);
        if (origin == null) return; // origin not set yet

        // Collect equipped traits
        List<TraitDefinition> equipped = getEquippedTraitDefinitions(profileId);

        // Collect active origin traits
        List<OriginTraitDefinition> originTraits = getActiveOriginTraitDefs(profileId);

        // Calculate stats
        int maxHp = origin.getBaseHp();
        int maxSpeed = origin.getBaseSpeed();

        for (TraitDefinition t : equipped) {
            maxHp += t.getHpBonus();
            maxSpeed += t.getSpeedBonus();
        }

        for (OriginTraitDefinition o : originTraits) {
            maxHp += o.getHpBonus();
            maxSpeed += o.getSpeedBonus();
        }

        // Clamp current HP if maxHp decreased
        int newHp = Math.min(snap.getHp(), maxHp);

        storage.updateProfileStats(profileId, newHp, maxHp, maxSpeed);
    }

    // ============================================================
    // XP
    // ============================================================

    @Override
    public int getXP(String profileId) throws SQLException {
        String sql = "SELECT amount FROM xp WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getInt("amount");
        }
        return 0;
    }

    @Override
    public void setXP(String profileId, int amount, String reason, String staffName) throws SQLException {
        if (amount < 0) throw new IllegalArgumentException("XP amount cannot be negative");
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            upsertXP(profileId, amount);
            appendXPLog(profileId, amount, "SET", reason, staffName);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void addXP(String profileId, int amount, String source, String reason) throws SQLException {
        addXP(profileId, amount, source, reason, "SYSTEM");
    }

    @Override
    public void addXP(String profileId, int amount, String source, String reason, String staffName) throws SQLException {
        if (amount < 0) throw new IllegalArgumentException("Cannot add negative XP");
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            int currentXP = getXP(profileId);
            int newXP = currentXP + amount;
            upsertXP(profileId, newXP);
            appendXPLog(profileId, amount, source, reason, staffName);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void deductXP(String profileId, int amount, String source, String reason) throws SQLException {
        if (amount <= 0) throw new IllegalArgumentException("Deduct amount must be positive");
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            int currentXP = getXP(profileId);
            if (currentXP < amount) {
                throw new IllegalArgumentException("Insufficient XP: need " + amount + ", have " + currentXP);
            }
            int newXP = currentXP - amount;
            upsertXP(profileId, newXP);
            appendXPLog(profileId, 0 - amount, source, reason, "SYSTEM");
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void resetXP(String profileId, String reason, String staffName) throws SQLException {
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            upsertXP(profileId, 0);
            appendXPLog(profileId, 0, "RESET", reason, staffName);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // ============================================================
    // XP LOG
    // ============================================================

    @Override
    public List<XPLogEntry> getXPLog(String profileId, int page, int pageSize) throws SQLException {
        List<XPLogEntry> entries = new ArrayList<>();
        String sql = "SELECT * FROM xp_log WHERE profile_id = ? ORDER BY id DESC LIMIT ? OFFSET ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setInt(2, pageSize);
            ps.setInt(3, page * pageSize);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                entries.add(new XPLogEntry(
                        rs.getLong("id"),
                        rs.getString("profile_id"),
                        rs.getString("timestamp"),
                        rs.getInt("amount"),
                        rs.getString("source"),
                        rs.getString("reason"),
                        rs.getString("performed_by")
                ));
            }
        }
        return entries;
    }

    @Override
    public int getXPLogCount(String profileId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM xp_log WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getInt(1);
        }
        return 0;
    }

    @Override
    public void clearXPLog(String profileId) throws SQLException {
        String sql = "DELETE FROM xp_log WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    // ============================================================
    // XP COOLDOWNS
    // ============================================================

    @Override
    public boolean isCooldownActive(String profileId, String cooldownType) throws SQLException {
        return getCooldown(profileId, cooldownType).isPresent();
    }

    @Override
    public Optional<Instant> getCooldown(String profileId, String cooldownType) throws SQLException {
        String sql = "SELECT last_awarded FROM xp_cooldowns WHERE profile_id = ? AND cooldown_type = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, cooldownType);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return Optional.of(Instant.parse(rs.getString("last_awarded")));
            }
        }
        return Optional.empty();
    }

    @Override
    public void setCooldown(String profileId, String cooldownType, Instant timestamp) throws SQLException {
        String sql = "INSERT INTO xp_cooldowns (profile_id, cooldown_type, last_awarded) VALUES (?, ?, ?) " +
                "ON CONFLICT(profile_id, cooldown_type) DO UPDATE SET last_awarded = excluded.last_awarded";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, cooldownType);
            ps.setString(3, timestamp.toString());
            ps.executeUpdate();
        }
    }

    @Override
    public void clearCooldown(String profileId, String cooldownType) throws SQLException {
        String sql = "DELETE FROM xp_cooldowns WHERE profile_id = ? AND cooldown_type = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, cooldownType);
            ps.executeUpdate();
        }
    }

    @Override
    public void resetCooldown(String profileId, String cooldownType, String reason, String staffName) throws SQLException {
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            clearCooldown(profileId, cooldownType);
            String logSource = switch (cooldownType) {
                case "trainEv" -> "TRNCD";
                case "playerEv" -> "PLRCD";
                case "staffEv" -> "STFCD";
                default -> "CD_RST";
            };
            appendXPLog(profileId, 0, logSource, reason, staffName);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // ============================================================
    // WEEKLY XP
    // ============================================================

    @Override
    public int getWeeklyXP(String profileId) throws SQLException {
        String weekStart = getCurrentWeekStart();
        String sql = "SELECT xp_earned FROM weekly_xp WHERE profile_id = ? AND week_start_date = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, weekStart);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getInt("xp_earned");
        }
        return 0;
    }

    @Override
    public boolean isAtWeeklyCap(String profileId) throws SQLException {
        return getWeeklyXP(profileId) >= maxWeeklyXp;
    }

    @Override
    public int addWeeklyXP(String profileId, int amount) throws SQLException {
        int currentWeekly = getWeeklyXP(profileId);
        int remaining = Math.max(0, maxWeeklyXp - currentWeekly);
        int actualAmount = Math.min(amount, remaining);

        if (actualAmount > 0) {
            String weekStart = getCurrentWeekStart();
            String sql = "INSERT INTO weekly_xp (profile_id, week_start_date, xp_earned) " +
                    "VALUES (?, ?, ?) " +
                    "ON CONFLICT(profile_id) DO UPDATE SET " +
                    "week_start_date = excluded.week_start_date, " +
                    "xp_earned = xp_earned + excluded.xp_earned";
            try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
                ps.setString(1, profileId);
                ps.setString(2, weekStart);
                ps.setInt(3, actualAmount);
                ps.executeUpdate();
            }
        }

        return actualAmount;
    }

    /** {@inheritDoc} */
    @Override
    public int getMaxWeeklyXp() {
        return maxWeeklyXp;
    }

    // ============================================================
    // SCHEDULED RESETS
    // ============================================================

    @Override
    public void weeklyResetXP() throws SQLException {
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            String sql1 = "DELETE FROM xp_cooldowns WHERE cooldown_type IN ('trainEv', 'playerEv', 'staffEv')";
            String sql2 = "DELETE FROM weekly_xp";
            try (Statement st = conn.createStatement()) {
                st.execute(sql1);
                st.execute(sql2);
            }
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void dailyResetXP() throws SQLException {
        String sql = "DELETE FROM xp_cooldowns WHERE cooldown_type = 'daily_standard'";
        try (Statement st = storage.getConnection().createStatement()) {
            st.execute(sql);
        }
    }

    @Override
    public void weeklyResetTraits() throws SQLException {
        String sql = "DELETE FROM trait_cooldowns WHERE cooldown_type = 'swap'";
        try (Statement st = storage.getConnection().createStatement()) {
            st.execute(sql);
        }
    }

    // ============================================================
    // TRAITS - Definitions
    // ============================================================

    @Override
    public TraitDefinition getTraitDef(String traitId) {
        return traitDefs.get(traitId);
    }

    @Override
    public OriginTraitDefinition getOriginDef(String originId) {
        return originTraitDefs.get(originId);
    }

    @Override
    public Collection<TraitDefinition> getAllTraitDefs() {
        return Collections.unmodifiableCollection(traitDefs.values());
    }

    @Override
    public List<TraitDefinition> getTraitTree(String tree) {
        return traitDefs.values().stream()
                .filter(d -> d.getTree().equals(tree))
                .sorted(Comparator.comparingInt(TraitDefinition::getPosition))
                .collect(Collectors.toList());
    }

    @Override
    public Optional<TraitDefinition> findTraitByName(String name) {
        List<TraitDefinition> matches = traitDefs.values().stream()
                .filter(d -> d.getName().equalsIgnoreCase(name))
                .collect(Collectors.toList());
        if (matches.size() == 1) return Optional.of(matches.get(0));
        return Optional.empty();
    }

    // ============================================================
    // TRAITS - Profile ownership
    // ============================================================

    @Override
    public List<String> getPurchasedTraitIds(String profileId) throws SQLException {
        List<String> ids = new ArrayList<>();
        String sql = "SELECT trait_id FROM profile_traits WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ids.add(rs.getString("trait_id"));
            }
        }
        return ids;
    }

    @Override
    public Set<String> getPurchasedTraitIdsSet(String profileId) throws SQLException {
        return new HashSet<>(getPurchasedTraitIds(profileId));
    }

    @Override
    public boolean hasTrait(String profileId, String traitId) throws SQLException {
        String sql = "SELECT 1 FROM profile_traits WHERE profile_id = ? AND trait_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, traitId);
            return ps.executeQuery().next();
        }
    }

    @Override
    public int getPurchasedCount(String profileId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM profile_traits WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    @Override
    public int getPurchasedCountInTree(String profileId, String tree) throws SQLException {
        String sql = """
            SELECT COUNT(*) FROM profile_traits pt
            JOIN trait_definitions td ON pt.trait_id = td.trait_id
            WHERE pt.profile_id = ? AND td.tree = ? AND td.is_class_bonus = 0
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, tree);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    @Override
    public List<TraitSnapshot> getEquippedTraits(String profileId) throws SQLException {
        List<TraitSnapshot> result = new ArrayList<>();
        String sql = """
            SELECT pt.trait_id, td.name, pt.equip_slot
            FROM profile_traits pt
            JOIN trait_definitions td ON pt.trait_id = td.trait_id
            WHERE pt.profile_id = ? AND pt.is_equipped = 1 AND pt.is_cb_active = 1
            ORDER BY pt.equip_slot ASC
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String traitId = rs.getString("trait_id");
                String name = rs.getString("name");
                Object slotObj = rs.getObject("equip_slot");
                Integer slot = slotObj != null ? ((Number) slotObj).intValue() : null;
                result.add(new TraitSnapshot(traitId, name, true, slot));
            }
        }
        return result;
    }

    @Override
    public Set<String> getEquippedTraitIds(String profileId) throws SQLException {
        Set<String> ids = new HashSet<>();
        String sql = "SELECT trait_id FROM profile_traits WHERE profile_id = ? AND is_equipped = 1 AND is_cb_active = 1";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ids.add(rs.getString("trait_id"));
            }
        }
        return ids;
    }

    @Override
    public int getEquippedCount(String profileId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM profile_traits WHERE profile_id = ? AND is_equipped = 1 AND is_cb_active = 1";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    @Override
    public Set<String> getInactiveCBIds(String profileId) throws SQLException {
        Set<String> ids = new HashSet<>();
        String sql = "SELECT trait_id FROM profile_traits WHERE profile_id = ? AND is_cb_active = 0";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ids.add(rs.getString("trait_id"));
            }
        }
        return ids;
    }

    // ============================================================
    // TRAITS - Purchase, swap, unlock
    // ============================================================

    @Override
    public PurchaseResult purchaseTrait(String profileId, String traitId) throws SQLException {
        TraitDefinition def = traitDefs.get(traitId);
        if (def == null) return PurchaseResult.failure("Unknown trait: " + traitId);

        // Already owned?
        if (hasTrait(profileId, traitId)) {
            return PurchaseResult.failure("You already own that trait.");
        }

        // Class bonus prereq
        if (def.isClassBonus()) {
            int treeCount = getPurchasedCountInTree(profileId, def.getTree());
            if (treeCount < 5) {
                return PurchaseResult.failure("You must purchase all 5 traits in the "
                        + def.getTree() + " tree before unlocking the class bonus.");
            }
        }

        // XP cost
        int purchased = getPurchasedCount(profileId);
        int cost = purchaseCost(purchased);
        int currentXP = getXP(profileId);
        if (currentXP < cost) {
            return PurchaseResult.failure("Not enough XP. Need " + cost + ", have " + currentXP + ".");
        }

        // Free slot check
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return PurchaseResult.failure("Profile not found.");
        int equippedCount = getEquippedCount(profileId);
        if (equippedCount >= snap.getTraitSlots()) {
            return PurchaseResult.failure("No free trait slots. Unlock more slots first.");
        }

        int nextSlot = equippedCount + 1;

        // ATOMIC: deduct XP, insert trait, check CB reactivation, recalc stats, check pinnacle
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            deductXP(profileId, cost, "TRPUR", "Trait purchase: " + def.getName());
            insertTrait(profileId, traitId, nextSlot);

            // CB reactivation check
            if (!def.isClassBonus() && !def.isUnclassed()) {
                String cbId = def.getTree() + ":6";
                if (hasTrait(profileId, cbId)) {
                    int treeCount = getPurchasedCountInTree(profileId, def.getTree());
                    if (treeCount >= 5) {
                        setCbActive(profileId, cbId, true);
                    }
                }
            }

            recalcStats(profileId);
            checkPinnacle(profileId, purchased + 1);

            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }

        return PurchaseResult.success(nextSlot, cost);
    }

    @Override
    public ActionResult swapTrait(String profileId, String oldTraitId, String newTraitId) throws SQLException {
        // Cooldown check
        String cd = getTraitCooldown(profileId, "swap");
        if (cd != null) {
            Instant last = Instant.parse(cd);
            long daysSince = java.time.Duration.between(last, Instant.now()).toDays();
            if (daysSince < 7) {
                long remaining = 7 - daysSince;
                return ActionResult.failure("Swap cooldown active. " + remaining + " day(s) remaining.");
            }
        }

        if (!hasTrait(profileId, oldTraitId)) {
            return ActionResult.failure("You don't own " + oldTraitId + ".");
        }

        // Find old slot
        Integer oldSlot = getTraitEquipSlot(profileId, oldTraitId);
        if (oldSlot == null) return ActionResult.failure("The old trait is not currently equipped.");

        // XP cost
        int currentXP = getXP(profileId);
        if (currentXP < 2) {
            return ActionResult.failure("Not enough XP. Need 2 XP for a swap.");
        }

        // Validate new trait
        TraitDefinition newDef = traitDefs.get(newTraitId);
        if (newDef == null) return ActionResult.failure("Unknown trait: " + newTraitId);
        if (hasTrait(profileId, newTraitId)) {
            return ActionResult.failure("You already own " + newDef.getName() + ".");
        }

        // ATOMIC: deduct XP, delete old, insert new, set cooldown, recalc stats
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            deductXP(profileId, 2, "TRSWP", "Trait swap: " + newDef.getName());
            deleteTrait(profileId, oldTraitId);
            insertTrait(profileId, newTraitId, oldSlot);
            setTraitCooldown(profileId, "swap");
            recalcStats(profileId);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }

        return ActionResult.success("Swapped trait into slot " + oldSlot + ". Cooldown set (7 days).");
    }

    @Override
    public ActionResult unlockSlot(String profileId) throws SQLException {
        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null) return ActionResult.failure("Profile not found.");

        int currentSlots = snap.getTraitSlots();
        if (currentSlots >= 13) {
            return ActionResult.failure("All 13 trait slots are already unlocked.");
        }

        int nextSlot = currentSlots + 1;
        int cost = slotUnlockCost(nextSlot);

        if (cost > 0) {
            int xp = getXP(profileId);
            if (xp < cost) {
                return ActionResult.failure("Not enough XP. Need " + cost + " to unlock slot " + nextSlot + ".");
            }
        }

        // ATOMIC: deduct XP, update slot count
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            if (cost > 0) {
                deductXP(profileId, cost, "SLTUN", "Slot unlock: slot " + nextSlot);
            }
            updateTraitSlots(profileId, nextSlot);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }

        return ActionResult.success("Slot " + nextSlot + " unlocked." + (cost > 0 ? " Cost: " + cost + " XP." : ""));
    }

    // ============================================================
    // ORIGINS
    // ============================================================

    @Override
    public ActionResult setOrigin(String profileId, int position, String originId, String subTraitId) throws SQLException {
        if (position < 1 || position > 2) return ActionResult.failure("Invalid origin position (must be 1 or 2).");

        if (!originTraitDefs.containsKey(originId)) {
            return ActionResult.failure("Unknown origin trait: " + originId);
        }
        if (subTraitId != null && !originTraitDefs.containsKey(subTraitId)) {
            return ActionResult.failure("Unknown sub-trait origin: " + subTraitId);
        }

        String sql = """
            INSERT OR REPLACE INTO profile_origins (profile_id, origin_position, origin_id, sub_trait_id)
            VALUES (?, ?, ?, ?)
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setInt(2, position);
            ps.setString(3, originId);
            if (subTraitId != null) ps.setString(4, subTraitId);
            else ps.setNull(4, Types.VARCHAR);
            ps.executeUpdate();
        }

        recalcStats(profileId);
        return ActionResult.success("Origin " + position + " set.");
    }

    @Override
    public List<Map<String, Object>> getOrigins(String profileId) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = "SELECT origin_position, origin_id, sub_trait_id FROM profile_origins WHERE profile_id = ? ORDER BY origin_position ASC";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("origin_position", rs.getInt("origin_position"));
                row.put("origin_id", rs.getString("origin_id"));
                row.put("sub_trait_id", rs.getString("sub_trait_id"));
                rows.add(row);
            }
        }
        return rows;
    }

    // ============================================================
    // ADMIN TRAIT OPERATIONS
    // ============================================================

    @Override
    public ActionResult adminRemoveTrait(String profileId, String traitId) throws SQLException {
        if (!hasTrait(profileId, traitId)) {
            return ActionResult.failure("Profile does not have trait: " + traitId);
        }

        TraitDefinition def = traitDefs.get(traitId);
        String tree = def != null ? def.getTree() : null;

        // ATOMIC: delete trait, compact slots, CB deactivation check, recalc stats, prune overflow
        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            // Compact slots if equipped
            Integer slot = getTraitEquipSlot(profileId, traitId);
            if (slot != null) {
                compactSlotsAbove(profileId, slot);
            }

            deleteTrait(profileId, traitId);

            // CB deactivation check
            if (def != null && !def.isClassBonus() && !def.isUnclassed() && tree != null) {
                int prereqsRemaining = getPurchasedCountInTree(profileId, tree);
                if (prereqsRemaining < 5) {
                    String cbId = tree + ":6";
                    if (hasTrait(profileId, cbId)) {
                        setCbActive(profileId, cbId, false);
                    }
                }
            }

            recalcStats(profileId);

            // Prune excess overflow
            Map<String, Integer> attrCounts = new HashMap<>();
            for (TraitDefinition td : getEquippedTraitDefinitions(profileId)) {
                attrCounts.merge(td.getPrimeAttribute().getKey(), 1, Integer::sum);
            }
            int pruned = pruneExcessOverflow(profileId, attrCounts);

            conn.commit();
            String suffix = pruned > 0 ? " (" + pruned + " overflow point(s) pruned)" : "";
            return ActionResult.success("Removed trait " + traitId + "." + suffix);
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public ActionResult adminGiveTrait(String profileId, String traitId) throws SQLException {
        return ActionResult.failure("Not yet implemented");
    }

    @Override
    public ActionResult adminGrantPinnacle(String profileId, String customName, String customDesc) throws SQLException {
        Map<String, Object> existing = getPinnacleStatus(profileId);
        if (existing == null) {
            return ActionResult.failure("Profile has not reached pinnacle milestone.");
        }

        String sql = """
            UPDATE pinnacle_traits
            SET status = 'granted', custom_name = ?, custom_desc = ?, granted_at = ?
            WHERE profile_id = ?
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, customName);
            ps.setString(2, customDesc);
            ps.setString(3, Instant.now().toString());
            ps.setString(4, profileId);
            ps.executeUpdate();
        }
        return ActionResult.success("Pinnacle trait granted: " + customName);
    }

    // ============================================================
    // PINNACLE TRAITS
    // ============================================================

    @Override
    public Map<String, Object> getPinnacleStatus(String profileId) throws SQLException {
        String sql = "SELECT status, custom_name, custom_desc, granted_at FROM pinnacle_traits WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) return null;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("status", rs.getString("status"));
            row.put("customName", rs.getString("custom_name"));
            row.put("customDesc", rs.getString("custom_desc"));
            row.put("grantedAt", rs.getString("granted_at"));
            return row;
        }
    }

    @Override
    public void setPinnacleStatus(String profileId, String status) throws SQLException {
        String sql = """
            INSERT INTO pinnacle_traits (profile_id, status)
            VALUES (?, ?)
            ON CONFLICT(profile_id) DO UPDATE SET status = excluded.status
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, status);
            ps.executeUpdate();
        }
    }

    // ============================================================
    // TRAIT COOLDOWNS
    // ============================================================

    @Override
    public boolean isSwapOnCooldown(String profileId) throws SQLException {
        return getTraitCooldown(profileId, "swap") != null;
    }

    // ============================================================
    // PRIME - Computation and overflow
    // ============================================================

    @Override
    public PrimeAttributes computePRIME(String profileId) throws SQLException {
        // Collect equipped traits
        List<TraitDefinition> equipped = getEquippedTraitDefinitions(profileId);

        // If no traits equipped, use manual PRIME values (fallback when traits plugin isn't loaded)
        if (equipped.isEmpty()) {
            EnumMap<PrimeAttribute, Integer> manualValues = new EnumMap<>(PrimeAttribute.class);
            for (PrimeAttribute a : PrimeAttribute.values()) {
                manualValues.put(a, getManualPRIME(profileId, a));
            }
            return new PrimeAttributes(manualValues, false);
        }

        // Collect origin prime bonuses
        Map<PrimeAttribute, Integer> originBonuses = new EnumMap<>(PrimeAttribute.class);
        for (OriginTraitDefinition od : getActiveOriginTraitDefs(profileId)) {
            if (od.getPrimeAttribute() != null) {
                originBonuses.merge(od.getPrimeAttribute(), 1, Integer::sum);
            }
        }

        // Collect overflow assignments
        Map<String, Map<String, Integer>> overflowMap = getOverflowAssignments(profileId);
        Map<String, Integer> overflowToTarget = new HashMap<>();
        for (Map.Entry<String, Map<String, Integer>> src : overflowMap.entrySet()) {
            for (Map.Entry<String, Integer> tgt : src.getValue().entrySet()) {
                overflowToTarget.merge(tgt.getKey(), tgt.getValue(), Integer::sum);
            }
        }

        // Calculate PRIME
        EnumMap<PrimeAttribute, Integer> rawCounts = new EnumMap<>(PrimeAttribute.class);
        for (PrimeAttribute a : PrimeAttribute.values()) rawCounts.put(a, 0);

        for (TraitDefinition def : equipped) {
            rawCounts.merge(def.getPrimeAttribute(), 1, Integer::sum);
        }

        EnumMap<PrimeAttribute, Integer> cappedValues = new EnumMap<>(PrimeAttribute.class);
        boolean hasOverflow = false;

        for (PrimeAttribute a : PrimeAttribute.values()) {
            int raw = rawCounts.get(a);
            int capped = Math.min(raw, 5);
            int overflow = raw - capped;
            cappedValues.put(a, capped);
            if (overflow > 0) hasOverflow = true;
        }

        // Add overflow received
        EnumMap<PrimeAttribute, Integer> finalValues = new EnumMap<>(cappedValues);
        for (PrimeAttribute a : PrimeAttribute.values()) {
            int received = overflowToTarget.getOrDefault(a.getKey(), 0);
            int current = finalValues.get(a);
            int room = Math.max(0, 5 - current);
            finalValues.merge(a, Math.min(received, room), Integer::sum);
        }

        // Add origin bonuses
        for (Map.Entry<PrimeAttribute, Integer> entry : originBonuses.entrySet()) {
            finalValues.merge(entry.getKey(), entry.getValue(), Integer::sum);
        }

        return new PrimeAttributes(finalValues, hasOverflow);
    }

    @Override
    public void setManualPRIME(String profileId, PrimeAttribute attribute, int value) throws SQLException {
        if (value < 0) {
            throw new IllegalArgumentException("PRIME value must be at least 0");
        }
        String sql = "INSERT OR REPLACE INTO manual_prime (profile_id, attribute, value) VALUES (?, ?, ?)";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, attribute.getKey());
            ps.setInt(3, value);
            ps.executeUpdate();
        }
    }

    @Override
    public int getManualPRIME(String profileId, PrimeAttribute attribute) throws SQLException {
        String sql = "SELECT value FROM manual_prime WHERE profile_id = ? AND attribute = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, attribute.getKey());
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getInt("value") : 0;
        }
    }

    @Override
    public PrimeAttributes getPRIME(String profileId) throws SQLException {
        PrimeAttributes cached = primeCache.get(profileId);
        if (cached != null) return cached;
        PrimeAttributes fresh = computePRIME(profileId);
        primeCache.put(profileId, fresh);
        return fresh;
    }

    @Override
    public void invalidatePRIMECache(String profileId) {
        primeCache.remove(profileId);
    }

    @Override
    public void clearPRIMECache() {
        primeCache.clear();
    }

    @Override
    public Map<String, Map<String, Integer>> getOverflowAssignments(String profileId) throws SQLException {
        Map<String, Map<String, Integer>> result = new LinkedHashMap<>();
        String sql = "SELECT source_attribute, target_attribute, amount FROM prime_overflow WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String src = rs.getString("source_attribute");
                String tgt = rs.getString("target_attribute");
                int amt = rs.getInt("amount");
                result.computeIfAbsent(src, k -> new LinkedHashMap<>()).put(tgt, amt);
            }
        }
        return result;
    }

    @Override
    public void addOverflow(String profileId, String sourceAttribute, String targetAttribute) throws SQLException {
        String sql = """
            INSERT INTO prime_overflow (profile_id, source_attribute, target_attribute, amount)
            VALUES (?, ?, ?, 1)
            ON CONFLICT(profile_id, source_attribute, target_attribute)
            DO UPDATE SET amount = amount + 1
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, sourceAttribute);
            ps.setString(3, targetAttribute);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    @Override
    public void clearOverflow(String profileId) throws SQLException {
        String sql = "DELETE FROM prime_overflow WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    @Override
    public com.voidbound.api.trait.OverflowInfo getOverflowInfo(String profileId) throws SQLException {
        // Get raw PRIME computation (before capping and overflow)
        List<TraitDefinition> equipped = getEquippedTraitDefinitions(profileId);

        EnumMap<PrimeAttribute, Integer> rawCounts = new EnumMap<>(PrimeAttribute.class);
        for (PrimeAttribute a : PrimeAttribute.values()) rawCounts.put(a, 0);

        for (TraitDefinition def : equipped) {
            rawCounts.merge(def.getPrimeAttribute(), 1, Integer::sum);
        }

        // Add origin bonuses
        for (OriginTraitDefinition od : getActiveOriginTraitDefs(profileId)) {
            if (od.getPrimeAttribute() != null) {
                rawCounts.merge(od.getPrimeAttribute(), 1, Integer::sum);
            }
        }

        // Calculate base (capped at 5) and overflow generated (capped at 2 per attribute)
        EnumMap<PrimeAttribute, Integer> baseValues = new EnumMap<>(PrimeAttribute.class);
        EnumMap<PrimeAttribute, Integer> overflowGenerated = new EnumMap<>(PrimeAttribute.class);
        int totalOverflowGenerated = 0;

        for (PrimeAttribute a : PrimeAttribute.values()) {
            if (a == PrimeAttribute.VARIABLE || a == PrimeAttribute.ALL) continue;

            int raw = rawCounts.get(a);
            int base = Math.min(raw, 5);
            int overflow = raw > 5 ? Math.min(raw - 5, 2) : 0;

            baseValues.put(a, base);
            overflowGenerated.put(a, overflow);
            totalOverflowGenerated += overflow;
        }

        // Get existing overflow assignments
        Map<String, Map<String, Integer>> assignments = getOverflowAssignments(profileId);
        Map<String, Integer> overflowToTarget = new HashMap<>();
        int totalAssigned = 0;

        for (Map.Entry<String, Map<String, Integer>> src : assignments.entrySet()) {
            for (Map.Entry<String, Integer> tgt : src.getValue().entrySet()) {
                overflowToTarget.merge(tgt.getKey(), tgt.getValue(), Integer::sum);
                totalAssigned += tgt.getValue();
            }
        }

        // Calculate available overflow per source (generated - assigned from that source)
        EnumMap<PrimeAttribute, Integer> availableOverflow = new EnumMap<>(PrimeAttribute.class);
        for (PrimeAttribute a : PrimeAttribute.values()) {
            if (a == PrimeAttribute.VARIABLE || a == PrimeAttribute.ALL) continue;

            int generated = overflowGenerated.get(a);
            int assignedFromSource = assignments.getOrDefault(a.name(), new HashMap<>()).values().stream()
                    .mapToInt(Integer::intValue).sum();

            availableOverflow.put(a, generated - assignedFromSource);
        }

        int unassignedOverflow = totalOverflowGenerated - totalAssigned;

        return new com.voidbound.api.trait.OverflowInfo(baseValues, overflowToTarget, availableOverflow, unassignedOverflow);
    }

    // ============================================================
    // INTERNAL HELPERS
    // ============================================================

    private String getCurrentWeekStart() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("America/New_York"));
        ZonedDateTime weekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
                .withHour(0).withMinute(0).withSecond(0).withNano(0);
        return weekStart.toLocalDate().toString();
    }

    private void upsertXP(String profileId, int amount) throws SQLException {
        String sql = "INSERT INTO xp (profile_id, amount) VALUES (?, ?) " +
                "ON CONFLICT(profile_id) DO UPDATE SET amount = excluded.amount";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setInt(2, amount);
            ps.executeUpdate();
        }
    }

    private void appendXPLog(String profileId, int amount, String source, String reason, String performedBy) throws SQLException {
        String sql = "INSERT INTO xp_log (profile_id, timestamp, amount, source, reason, performed_by) " +
                "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, Instant.now().toString());
            ps.setInt(3, amount);
            ps.setString(4, source);
            ps.setString(5, reason);
            if (performedBy != null) ps.setString(6, performedBy);
            else ps.setNull(6, Types.VARCHAR);
            ps.executeUpdate();
        }
    }

    private void deleteXP(String profileId) throws SQLException {
        String sql = "DELETE FROM xp WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void deleteXPLog(String profileId) throws SQLException {
        String sql = "DELETE FROM xp_log WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void deleteXPCooldowns(String profileId) throws SQLException {
        String sql = "DELETE FROM xp_cooldowns WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void deleteWeeklyXP(String profileId) throws SQLException {
        String sql = "DELETE FROM weekly_xp WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void insertTrait(String profileId, String traitId, int equipSlot) throws SQLException {
        String sql = """
            INSERT OR IGNORE INTO profile_traits (profile_id, trait_id, purchased_at, is_equipped, equip_slot)
            VALUES (?, ?, ?, 1, ?)
        """;
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, traitId);
            ps.setString(3, Instant.now().toString());
            ps.setInt(4, equipSlot);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private void deleteTrait(String profileId, String traitId) throws SQLException {
        String sql = "DELETE FROM profile_traits WHERE profile_id = ? AND trait_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, traitId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private void compactSlotsAbove(String profileId, int aboveSlot) throws SQLException {
        String sql = "UPDATE profile_traits SET equip_slot = equip_slot - 1 WHERE profile_id = ? AND equip_slot > ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setInt(2, aboveSlot);
            ps.executeUpdate();
        }
    }

    private void setCbActive(String profileId, String traitId, boolean active) throws SQLException {
        String sql = "UPDATE profile_traits SET is_cb_active = ? WHERE profile_id = ? AND trait_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setInt(1, active ? 1 : 0);
            ps.setString(2, profileId);
            ps.setString(3, traitId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private Integer getTraitEquipSlot(String profileId, String traitId) throws SQLException {
        String sql = "SELECT equip_slot FROM profile_traits WHERE profile_id = ? AND trait_id = ? AND is_equipped = 1";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, traitId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                Object slot = rs.getObject("equip_slot");
                return slot != null ? ((Number) slot).intValue() : null;
            }
        }
        return null;
    }

    private String getTraitCooldown(String profileId, String cooldownType) throws SQLException {
        String sql = "SELECT last_used FROM trait_cooldowns WHERE profile_id = ? AND cooldown_type = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, cooldownType);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getString("last_used") : null;
        }
    }

    private void setTraitCooldown(String profileId, String cooldownType) throws SQLException {
        String sql = "INSERT OR REPLACE INTO trait_cooldowns (profile_id, cooldown_type, last_used) VALUES (?, ?, ?)";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.setString(2, cooldownType);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    private void updateTraitSlots(String profileId, int slots) throws SQLException {
        String sql = "UPDATE profiles SET trait_slots = ? WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setInt(1, slots);
            ps.setString(2, profileId);
            ps.executeUpdate();
        }
    }

    private void checkPinnacle(String profileId, int newPurchasedCount) throws SQLException {
        if (newPurchasedCount < 13) return;

        ProfileSnapshot snap = getProfile(profileId);
        if (snap == null || snap.getTraitSlots() < 13) return;

        Map<String, Object> existing = getPinnacleStatus(profileId);
        if (existing == null) {
            setPinnacleStatus(profileId, "pending_review");
            logger.info("[StorageService] Pinnacle milestone reached for profile " + profileId);
        }
    }

    private void deleteProfileTraits(String profileId) throws SQLException {
        String sql = "DELETE FROM profile_traits WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private void deleteProfileOrigins(String profileId) throws SQLException {
        String sql = "DELETE FROM profile_origins WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void deleteTraitCooldowns(String profileId) throws SQLException {
        String sql = "DELETE FROM trait_cooldowns WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private void deletePrimeOverflow(String profileId) throws SQLException {
        String sql = "DELETE FROM prime_overflow WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private void deleteManualPrime(String profileId) throws SQLException {
        String sql = "DELETE FROM manual_prime WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
        invalidatePRIMECache(profileId);
    }

    private void deletePinnacle(String profileId) throws SQLException {
        String sql = "DELETE FROM pinnacle_traits WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ps.executeUpdate();
        }
    }

    private List<TraitDefinition> getEquippedTraitDefinitions(String profileId) throws SQLException {
        List<TraitDefinition> result = new ArrayList<>();
        String sql = "SELECT trait_id FROM profile_traits WHERE profile_id = ? AND is_equipped = 1 AND is_cb_active = 1";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String tid = rs.getString("trait_id");
                TraitDefinition def = traitDefs.get(tid);
                if (def != null) result.add(def);
            }
        }
        return result;
    }

    private List<OriginTraitDefinition> getActiveOriginTraitDefs(String profileId) throws SQLException {
        List<OriginTraitDefinition> result = new ArrayList<>();
        String sql = "SELECT origin_id, sub_trait_id FROM profile_origins WHERE profile_id = ?";
        try (PreparedStatement ps = storage.getConnection().prepareStatement(sql)) {
            ps.setString(1, profileId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String oid = rs.getString("origin_id");
                OriginTraitDefinition od = originTraitDefs.get(oid);
                if (od != null) result.add(od);

                String subId = rs.getString("sub_trait_id");
                if (subId != null) {
                    OriginTraitDefinition sub = originTraitDefs.get(subId);
                    if (sub != null) result.add(sub);
                }
            }
        }
        return result;
    }

    private int pruneExcessOverflow(String profileId, Map<String, Integer> traitCountPerAttr) throws SQLException {
        int pruned = 0;
        Map<String, Map<String, Integer>> assignments = getOverflowAssignments(profileId);

        Connection conn = storage.getConnection();
        conn.setAutoCommit(false);
        try {
            for (Map.Entry<String, Map<String, Integer>> srcEntry : assignments.entrySet()) {
                String src = srcEntry.getKey();
                for (Map.Entry<String, Integer> tgtEntry : srcEntry.getValue().entrySet()) {
                    String tgt = tgtEntry.getKey();
                    int assignedAmt = tgtEntry.getValue();
                    int traitCount = traitCountPerAttr.getOrDefault(tgt, 0);

                    if (traitCount >= 5) {
                        String sql = "DELETE FROM prime_overflow WHERE profile_id = ? AND source_attribute = ? AND target_attribute = ?";
                        try (PreparedStatement ps = conn.prepareStatement(sql)) {
                            ps.setString(1, profileId);
                            ps.setString(2, src);
                            ps.setString(3, tgt);
                            ps.executeUpdate();
                        }
                        pruned += assignedAmt;
                    } else {
                        int maxAllowed = 5 - traitCount;
                        if (assignedAmt > maxAllowed) {
                            int excess = assignedAmt - maxAllowed;
                            String sql = "UPDATE prime_overflow SET amount = ? WHERE profile_id = ? AND source_attribute = ? AND target_attribute = ?";
                            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                                ps.setInt(1, maxAllowed);
                                ps.setString(2, profileId);
                                ps.setString(3, src);
                                ps.setString(4, tgt);
                                ps.executeUpdate();
                            }
                            pruned += excess;
                        }
                    }
                }
            }
            conn.commit();
        } catch (SQLException ex) {
            conn.rollback();
            throw ex;
        } finally {
            conn.setAutoCommit(true);
        }
        invalidatePRIMECache(profileId);
        return pruned;
    }

    @Override
    public int getTraitPurchaseCost(int purchasedCount) {
        if (purchasedCount < 0) return 0;
        if (purchasedCount >= purchaseCosts.length) return purchaseCosts[purchaseCosts.length - 1];
        return purchaseCosts[purchasedCount];
    }

    @Override
    public int getSlotUnlockCost(int slotNumber) {
        if (slotNumber <= 5) return 0;
        int idx = slotNumber - 6;
        if (idx >= slotCosts.length) return slotCosts[slotCosts.length - 1];
        return slotCosts[idx];
    }

    private int purchaseCost(int purchasedCount) {
        return getTraitPurchaseCost(purchasedCount);
    }

    private int slotUnlockCost(int slotNumber) {
        return getSlotUnlockCost(slotNumber);
    }
}
