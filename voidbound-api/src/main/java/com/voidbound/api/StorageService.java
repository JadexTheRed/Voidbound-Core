package com.voidbound.api;

import com.voidbound.api.trait.OriginDefinition;
import com.voidbound.api.trait.OriginTraitDefinition;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import com.voidbound.api.trait.TraitDefinition;
import com.voidbound.api.trait.TraitSnapshot;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Centralized storage service for all VoidboundCore database operations.
 *
 * <p>This service owns ALL database access across the entire Voidbound plugin ecosystem.
 * Other plugins (XP, HP, Traits, Prime) call methods on this service instead of managing
 * their own database connections or SQL.
 *
 * <p><b>Thread Safety:</b> All methods are safe to call from async threads.
 * Callers are responsible for running operations asynchronously and returning to
 * the main thread before calling Bukkit API methods.
 *
 * <p><b>Atomicity:</b> Methods marked as "ATOMIC" use explicit transaction boundaries
 * to ensure all-or-nothing semantics. If an operation fails, all changes are rolled back.
 *
 * <p><b>Error Handling:</b> Methods throw SQLException on database errors. Callers should
 * catch and log appropriately. Most methods also return error indicators (null, -1, empty lists)
 * for common failure cases.
 *
 * @since 1.0.0
 */
public interface StorageService {

    // ============================================================
    // PROFILES - Core character data
    // ============================================================

    /**
     * Retrieves a profile by its ID.
     *
     * @param profileId the profile ID to look up
     * @return the profile snapshot, or null if not found
     * @throws SQLException if the query fails
     */
    ProfileSnapshot getProfile(String profileId) throws SQLException;

    /**
     * Lists all profiles owned by a player, ordered by creation time.
     *
     * @param ownerUuid the player's UUID
     * @return list of profiles (empty if none), never null
     * @throws SQLException if the query fails
     */
    List<ProfileSnapshot> listProfiles(UUID ownerUuid) throws SQLException;

    /**
     * Checks if a profile exists.
     *
     * @param profileId the profile ID to check
     * @return true if exists, false otherwise
     * @throws SQLException if the query fails
     */
    boolean profileExists(String profileId) throws SQLException;

    /**
     * Creates a new profile and sets it as active for the player.
     *
     * <p><b>ATOMIC:</b> Profile creation, initial field population, and active
     * profile assignment happen in a single transaction.
     *
     * <p>Validates:
     * <ul>
     *   <li>Player doesn't exceed max profile limit (2)</li>
     *   <li>Profile name is unique for this player</li>
     *   <li>Origin key is valid</li>
     * </ul>
     *
     * @param ownerUuid the player's UUID
     * @param profileName the profile slot name (e.g. "Default", "Alt")
     * @param charName the character name (can be empty)
     * @param originKey the species origin key (determines base HP/speed)
     * @return the newly created profile snapshot
     * @throws SQLException if creation fails
     * @throws IllegalArgumentException if validation fails
     */
    ProfileSnapshot createProfile(UUID ownerUuid, String profileName, String charName, String originKey) throws SQLException;

    /**
     * Deletes a profile and all associated data (traits, XP, origins, cooldowns).
     *
     * <p><b>ATOMIC:</b> All cascade deletes happen in a single transaction.
     * If any delete fails, the entire operation is rolled back.
     *
     * <p>Cascade deletes:
     * <ul>
     *   <li>All purchased traits (profile_traits)</li>
     *   <li>All equipped origins (profile_origins)</li>
     *   <li>All trait cooldowns (trait_cooldowns)</li>
     *   <li>All PRIME overflow (prime_overflow)</li>
     *   <li>Pinnacle trait status (pinnacle_traits)</li>
     *   <li>XP balance and log (xp, xp_log)</li>
     *   <li>XP cooldowns (xp_cooldowns)</li>
     *   <li>Weekly XP tracking (weekly_xp)</li>
     *   <li>Profile row (profiles)</li>
     * </ul>
     *
     * <p>If the deleted profile was active, reassigns active profile to the
     * player's other profile (or null if no profiles remain).
     *
     * @param profileId the profile to delete
     * @throws SQLException if deletion fails
     * @throws IllegalArgumentException if profile doesn't exist
     */
    void deleteProfile(String profileId) throws SQLException;

    /**
     * Resets a profile to empty state (clears all fields and traits, keeps the profile ID).
     *
     * <p><b>ATOMIC:</b> Character field clearing, trait/origin deletion, and stat reset
     * happen in a single transaction.
     *
     * <p>Resets:
     * <ul>
     *   <li>Character fields (charname, origin, age, gender, title, faction) → empty</li>
     *   <li>HP/max_hp → baseHp parameter</li>
     *   <li>Max speed → 0</li>
     *   <li>Trait slots → 5</li>
     *   <li>All purchased traits deleted</li>
     *   <li>All origins deleted</li>
     *   <li>All trait cooldowns cleared</li>
     *   <li>All PRIME overflow cleared</li>
     * </ul>
     *
     * <p>Does NOT reset:
     * <ul>
     *   <li>Profile name</li>
     *   <li>Owner UUID</li>
     *   <li>Created timestamp</li>
     *   <li>XP balance or log</li>
     * </ul>
     *
     * @param profileId the profile to reset
     * @param baseHp the HP value to reset to (species base HP)
     * @throws SQLException if reset fails
     */
    void resetProfile(String profileId, int baseHp) throws SQLException;

    /**
     * Updates a single character field on a profile.
     *
     * <p>Special behavior for ORIGIN field: updates base HP and speed from
     * the new origin's species stats.
     *
     * @param profileId the profile to update
     * @param field the field to set (CHARNAME, RACE, AGE, GENDER, TITLE, FACTION)
     * @param value the new value (empty string allowed)
     * @throws SQLException if update fails
     */
    void setProfileField(String profileId, ProfileField field, String value) throws SQLException;

    /**
     * Renames a profile (updates the profile slot name, not character name).
     *
     * @param profileId the profile to rename
     * @param newName the new profile slot name
     * @throws SQLException if update fails
     */
    void renameProfile(String profileId, String newName) throws SQLException;

    /**
     * Gets the owner UUID for a profile.
     *
     * @param profileId the profile ID to look up
     * @return the owner's UUID, or null if profile doesn't exist
     * @throws SQLException if query fails
     */
    UUID getOwnerUuid(String profileId) throws SQLException;

    // ============================================================
    // ACTIVE PROFILE - Player's currently selected character
    // ============================================================

    /**
     * Gets the active profile ID for a player.
     *
     * @param playerUuid the player's UUID
     * @return the active profile ID, or null if no active profile
     * @throws SQLException if query fails
     */
    String getActiveProfileId(UUID playerUuid) throws SQLException;

    /**
     * Sets the active profile for a player.
     *
     * <p>Validates that the profile exists and is owned by the player.
     *
     * @param playerUuid the player's UUID
     * @param profileId the profile to set as active (or null to clear active)
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if profile doesn't exist or isn't owned by player
     */
    void setActiveProfile(UUID playerUuid, String profileId) throws SQLException;

    // ============================================================
    // HP - Health points and passive healing
    // ============================================================

    /**
     * Gets the current HP for a profile.
     *
     * @param profileId the profile ID
     * @return current HP, or 0 if profile doesn't exist
     * @throws SQLException if query fails
     */
    int getHP(String profileId) throws SQLException;

    /**
     * Gets the maximum HP for a profile.
     *
     * @param profileId the profile ID
     * @return max HP, or 0 if profile doesn't exist
     * @throws SQLException if query fails
     */
    int getMaxHP(String profileId) throws SQLException;

    /**
     * Sets HP to an exact value, clamped to [0, maxHP].
     *
     * <p><b>ATOMIC:</b> Read max HP, clamp value, write HP.
     *
     * @param profileId the profile ID
     * @param amount the HP value to set (will be clamped)
     * @return the actual HP value written, or -1 if profile doesn't exist
     * @throws SQLException if update fails
     */
    int setHP(String profileId, int amount) throws SQLException;

    /**
     * Applies damage to a profile. HP will not drop below 0.
     *
     * <p><b>ATOMIC:</b> Read current HP, subtract damage, clamp to 0, write.
     *
     * <p><b>Note:</b> Toughness absorption should be handled by the caller before
     * calling this method. This method directly reduces HP by the damage amount.
     *
     * @param profileId the profile ID
     * @param damage the damage amount (must be >= 0)
     * @return new HP value after damage, or -1 if profile doesn't exist
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if damage is negative
     */
    int damage(String profileId, int damage) throws SQLException;

    /**
     * Heals a profile. HP will not exceed maxHP.
     *
     * <p><b>ATOMIC:</b> Read current HP and max HP, add heal amount, clamp to max, write.
     *
     * @param profileId the profile ID
     * @param amount the heal amount (must be >= 0)
     * @return new HP value after healing, or -1 if profile doesn't exist
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if amount is negative
     */
    int heal(String profileId, int amount) throws SQLException;

    /**
     * Sets the maximum HP for a profile. Current HP is clamped if it exceeds new max.
     *
     * <p><b>ATOMIC:</b> Read current HP, clamp to new max, write both HP and max HP.
     *
     * <p>This method is called by the trait system after recalculating stats
     * (species base + trait bonuses).
     *
     * @param profileId the profile ID
     * @param newMaxHP the new maximum HP
     * @throws SQLException if update fails
     */
    void setMaxHP(String profileId, int newMaxHP) throws SQLException;

    /**
     * Applies daily passive healing to a profile (+1 HP, respecting thresholds).
     *
     * <p><b>ATOMIC:</b> Read current HP and max HP, apply threshold logic, heal +1, write.
     *
     * <p>Healing thresholds:
     * <ul>
     *   <li>HP ≤ 4: heal up to max 4</li>
     *   <li>HP ≤ 8: heal up to max 8</li>
     *   <li>HP > 8: heal up to max HP</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @return new HP value after healing, or -1 if no healing occurred
     * @throws SQLException if update fails
     */
    int dailyPassiveHeal(String profileId) throws SQLException;

    /**
     * Applies daily passive healing to ALL profiles below max HP.
     *
     * <p>Queries all profiles where hp < max_hp, applies daily healing to each.
     * Runs asynchronously - caller is responsible for thread safety.
     *
     * @return number of profiles healed
     * @throws SQLException if batch healing fails
     */
    int passiveHealAll() throws SQLException;

    // ============================================================
    // STATS RECALCULATION - HP, max HP, max speed
    // ============================================================

    /**
     * Recalculates and updates all stats for a profile based on species and equipped traits.
     *
     * <p><b>ATOMIC:</b> Read profile, read equipped traits, read origins, calculate stats,
     * write hp/max_hp/max_speed.
     *
     * <p>Calculation:
     * <ul>
     *   <li>maxHP = species base HP + sum(equipped trait HP bonuses) + sum(origin HP bonuses)</li>
     *   <li>maxSpeed = species base speed + sum(equipped trait speed bonuses)</li>
     *   <li>hp = min(current hp, new maxHP) — clamped if maxHP decreased</li>
     * </ul>
     *
     * <p>Called automatically after:
     * <ul>
     *   <li>Trait purchase/swap/removal</li>
     *   <li>Origin assignment</li>
     *   <li>Species change</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @throws SQLException if recalculation fails
     */
    void recalcStats(String profileId) throws SQLException;

    // ============================================================
    // XP - Experience points and logging
    // ============================================================

    /**
     * Gets the current XP balance for a profile.
     *
     * @param profileId the profile ID
     * @return XP balance, or 0 if profile doesn't exist
     * @throws SQLException if query fails
     */
    int getXP(String profileId) throws SQLException;

    /**
     * Sets XP to an exact value and logs the change.
     *
     * <p><b>ATOMIC:</b> Write XP amount, append log entry.
     *
     * @param profileId the profile ID
     * @param amount the XP value to set (>= 0)
     * @param reason the reason for the change
     * @param staffName the staff member who performed the action
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if amount is negative
     */
    void setXP(String profileId, int amount, String reason, String staffName) throws SQLException;

    /**
     * Adds XP to a profile and logs the change.
     *
     * <p><b>ATOMIC:</b> Read current XP, add amount, write new XP, append log entry.
     *
     * @param profileId the profile ID
     * @param amount the XP amount to add (>= 0)
     * @param source the source of the XP (ADD, PLREV, STEV, TRAIN, etc.)
     * @param reason the reason for the award
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if amount is negative
     */
    void addXP(String profileId, int amount, String source, String reason) throws SQLException;

    /**
     * Adds XP to a profile and logs the change with staff attribution.
     *
     * <p><b>ATOMIC:</b> Read current XP, add amount, write new XP, append log entry.
     *
     * @param profileId the profile ID
     * @param amount the XP amount to add (>= 0)
     * @param source the source of the XP (ADD, PLREV, STEV, TRAIN, etc.)
     * @param reason the reason for the award
     * @param staffName the staff member who granted the XP (can be null)
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if amount is negative
     */
    void addXP(String profileId, int amount, String source, String reason, String staffName) throws SQLException;

    /**
     * Deducts XP from a profile and logs the change.
     *
     * <p><b>ATOMIC:</b> Read current XP, validate sufficient balance, deduct amount,
     * write new XP, append log entry (negative amount).
     *
     * @param profileId the profile ID
     * @param amount the XP amount to deduct (>= 0)
     * @param source the source of the deduction (TRPUR, TRSWP, SLTUN, etc.)
     * @param reason the reason for the deduction
     * @throws SQLException if update fails
     * @throws IllegalArgumentException if amount is negative or exceeds balance
     */
    void deductXP(String profileId, int amount, String source, String reason) throws SQLException;

    /**
     * Resets XP to 0 and logs the reset.
     *
     * <p><b>ATOMIC:</b> Set XP to 0, append log entry.
     *
     * @param profileId the profile ID
     * @param reason the reason for the reset
     * @param staffName the staff member who performed the reset
     * @throws SQLException if reset fails
     */
    void resetXP(String profileId, String reason, String staffName) throws SQLException;

    // ============================================================
    // XP LOG - Audit trail for all XP changes
    // ============================================================

    /**
     * Retrieves a page of XP log entries for a profile, most recent first.
     *
     * @param profileId the profile ID
     * @param page the page number (0-indexed)
     * @param pageSize the number of entries per page
     * @return list of log entries (empty if none), never null
     * @throws SQLException if query fails
     */
    List<XPLogEntry> getXPLog(String profileId, int page, int pageSize) throws SQLException;

    /**
     * Gets the total number of XP log entries for a profile.
     *
     * @param profileId the profile ID
     * @return total log entry count
     * @throws SQLException if query fails
     */
    int getXPLogCount(String profileId) throws SQLException;

    /**
     * Clears all XP log entries for a profile (does not affect XP balance).
     *
     * @param profileId the profile ID
     * @throws SQLException if deletion fails
     */
    void clearXPLog(String profileId) throws SQLException;

    // ============================================================
    // XP COOLDOWNS - Training, event participation limits
    // ============================================================

    /**
     * Checks if a cooldown is active for a profile.
     *
     * <p>Cooldown types:
     * <ul>
     *   <li>trainEv - Training session (7 days)</li>
     *   <li>playerEv - Player event (7 days)</li>
     *   <li>staffEv - Staff event (7 days)</li>
     *   <li>daily_standard - Daily event (24 hours)</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @param cooldownType the cooldown key
     * @return true if cooldown exists and hasn't expired, false otherwise
     * @throws SQLException if query fails
     */
    boolean isCooldownActive(String profileId, String cooldownType) throws SQLException;

    /**
     * Gets the cooldown timestamp for a profile.
     *
     * @param profileId the profile ID
     * @param cooldownType the cooldown key
     * @return the last awarded timestamp, or empty if no cooldown
     * @throws SQLException if query fails
     */
    Optional<Instant> getCooldown(String profileId, String cooldownType) throws SQLException;

    /**
     * Sets a cooldown for a profile (used when awarding XP with cooldown).
     *
     * @param profileId the profile ID
     * @param cooldownType the cooldown key
     * @param timestamp the cooldown timestamp (usually Instant.now())
     * @throws SQLException if update fails
     */
    void setCooldown(String profileId, String cooldownType, Instant timestamp) throws SQLException;

    /**
     * Clears a cooldown for a profile.
     *
     * @param profileId the profile ID
     * @param cooldownType the cooldown key
     * @throws SQLException if deletion fails
     */
    void clearCooldown(String profileId, String cooldownType) throws SQLException;

    /**
     * Clears a cooldown and logs the reset.
     *
     * <p><b>ATOMIC:</b> Delete cooldown, append XP log entry (with cooldown reset source).
     *
     * @param profileId the profile ID
     * @param cooldownType the cooldown key (trainEv, playerEv, staffEv)
     * @param reason the reason for the reset
     * @param staffName the staff member who performed the reset
     * @throws SQLException if reset fails
     */
    void resetCooldown(String profileId, String cooldownType, String reason, String staffName) throws SQLException;

    // ============================================================
    // WEEKLY XP - Cap tracking for event participation
    // ============================================================

    /**
     * Gets the current week's XP earnings for a profile.
     *
     * @param profileId the profile ID
     * @return XP earned this week, or 0 if none
     * @throws SQLException if query fails
     */
    int getWeeklyXP(String profileId) throws SQLException;

    /**
     * Checks if a profile has reached the weekly XP cap.
     *
     * @param profileId the profile ID
     * @return true if at or above cap, false otherwise
     * @throws SQLException if query fails
     */
    boolean isAtWeeklyCap(String profileId) throws SQLException;

    /**
     * Adds XP to the weekly total and returns the actual amount added (capped).
     *
     * <p><b>ATOMIC:</b> Read current weekly XP, calculate remaining cap, add up to cap,
     * write new weekly total.
     *
     * @param profileId the profile ID
     * @param amount the XP to add
     * @return the actual amount added (may be less than requested if capped)
     * @throws SQLException if update fails
     */
    int addWeeklyXP(String profileId, int amount) throws SQLException;

    /**
     * Gets the configured maximum weekly XP limit.
     *
     * <p>This is the cap enforced by {@link #addWeeklyXP(String, int)}.
     * The value is loaded from VoidboundCore's config.yml at startup.
     *
     * @return the max weekly XP (e.g., 10)
     */
    int getMaxWeeklyXp();

    // ============================================================
    // SCHEDULED RESETS - Weekly and daily
    // ============================================================

    /**
     * Performs weekly XP reset (clears cooldowns and weekly XP totals).
     *
     * <p><b>ATOMIC:</b> All deletes happen in a single transaction.
     *
     * <p>Clears:
     * <ul>
     *   <li>All trainEv cooldowns (training sessions)</li>
     *   <li>All playerEv cooldowns (player events)</li>
     *   <li>All staffEv cooldowns (staff events)</li>
     *   <li>All weekly XP totals</li>
     * </ul>
     *
     * <p>Called automatically by WeeklyResetScheduler every Sunday at 12am EST.
     *
     * @throws SQLException if reset fails
     */
    void weeklyResetXP() throws SQLException;

    /**
     * Performs daily XP reset (clears daily cooldowns).
     *
     * <p><b>ATOMIC:</b> Deletes all daily_standard cooldowns.
     *
     * <p>Called automatically by DailyResetScheduler every day at 12am EST.
     *
     * @throws SQLException if reset fails
     */
    void dailyResetXP() throws SQLException;

    /**
     * Performs weekly trait reset (clears swap cooldowns).
     *
     * <p><b>ATOMIC:</b> Deletes all swap cooldowns.
     *
     * <p>Called automatically by WeeklyResetScheduler every Sunday at 12am EST.
     *
     * @throws SQLException if reset fails
     */
    void weeklyResetTraits() throws SQLException;

    // ============================================================
    // TRAITS - Definitions (in-memory, loaded from config)
    // ============================================================

    /**
     * Loads trait and origin trait definitions into the in-memory cache.
     * Called by VoidboundTraits on enable and reload.
     *
     * @param traits map of trait ID → TraitDefinition
     * @param origins map of origin trait ID → OriginTraitDefinition
     */
    void loadDefinitions(java.util.Map<String, com.voidbound.api.trait.TraitDefinition> traits,
                         java.util.Map<String, com.voidbound.api.trait.OriginTraitDefinition> origins);

    /**
     * Gets a trait definition by ID.
     *
     * <p>This is an in-memory lookup (no database query).
     * Trait definitions are loaded from traits.yml on plugin startup.
     *
     * @param traitId the trait ID (e.g. "vagabond:1", "power_unclassed:3")
     * @return the trait definition, or null if not found
     */
    TraitDefinition getTraitDef(String traitId);

    /**
     * Gets an origin trait definition by ID.
     *
     * <p>This is an in-memory lookup (no database query).
     * Origin trait definitions are loaded from origins.yml on plugin startup.
     *
     * @param originId the origin ID
     * @return the origin trait definition, or null if not found
     */
    OriginTraitDefinition getOriginDef(String originId);

    /**
     * Gets all trait definitions.
     *
     * @return unmodifiable collection of all traits
     */
    java.util.Collection<TraitDefinition> getAllTraitDefs();

    /**
     * Gets all traits in a specific tree, sorted by position.
     *
     * @param tree the tree name (e.g. "vagabond", "power_unclassed")
     * @return list of traits in position order
     */
    List<TraitDefinition> getTraitTree(String tree);

    /**
     * Finds a trait by name (case-insensitive).
     *
     * @param name the trait name
     * @return optional containing the trait, or empty if not found
     */
    Optional<TraitDefinition> findTraitByName(String name);

    // ============================================================
    // TRAITS - Profile ownership and equipped status
    // ============================================================

    /**
     * Gets all trait IDs purchased by a profile (includes equipped and unequipped).
     *
     * @param profileId the profile ID
     * @return list of trait IDs, never null
     * @throws SQLException if query fails
     */
    List<String> getPurchasedTraitIds(String profileId) throws SQLException;

    /**
     * Gets all purchased trait IDs as a set (for O(1) contains checks).
     *
     * @param profileId the profile ID
     * @return set of trait IDs, never null
     * @throws SQLException if query fails
     */
    Set<String> getPurchasedTraitIdsSet(String profileId) throws SQLException;

    /**
     * Checks if a profile owns a specific trait.
     *
     * @param profileId the profile ID
     * @param traitId the trait ID
     * @return true if owned (purchased), false otherwise
     * @throws SQLException if query fails
     */
    boolean hasTrait(String profileId, String traitId) throws SQLException;

    /**
     * Gets the total number of traits purchased by a profile.
     *
     * @param profileId the profile ID
     * @return purchased trait count
     * @throws SQLException if query fails
     */
    int getPurchasedCount(String profileId) throws SQLException;

    /**
     * Gets the number of purchased traits in a specific tree (excludes Class Bonus).
     *
     * <p>Used to determine if a profile has unlocked a Class Bonus trait (requires 5 traits).
     *
     * @param profileId the profile ID
     * @param tree the tree name
     * @return count of non-CB traits purchased in the tree
     * @throws SQLException if query fails
     */
    int getPurchasedCountInTree(String profileId, String tree) throws SQLException;

    /**
     * Gets all equipped traits for a profile (includes active Class Bonuses).
     *
     * <p>Filters out inactive Class Bonuses (where is_cb_active = 0).
     *
     * @param profileId the profile ID
     * @return list of trait snapshots (name + slot), never null
     * @throws SQLException if query fails
     */
    List<TraitSnapshot> getEquippedTraits(String profileId) throws SQLException;

    /**
     * Gets all equipped trait IDs as a set.
     *
     * @param profileId the profile ID
     * @return set of equipped trait IDs, never null
     * @throws SQLException if query fails
     */
    Set<String> getEquippedTraitIds(String profileId) throws SQLException;

    /**
     * Gets the count of equipped traits (excludes inactive CBs).
     *
     * @param profileId the profile ID
     * @return equipped trait count
     * @throws SQLException if query fails
     */
    int getEquippedCount(String profileId) throws SQLException;

    /**
     * Gets the set of inactive Class Bonus trait IDs (owned but not contributing).
     *
     * <p>A Class Bonus becomes inactive if an admin removes a prerequisite trait,
     * dropping the tree count below 5. The CB stays in its slot but contributes
     * nothing to PRIME or stats.
     *
     * @param profileId the profile ID
     * @return set of inactive CB trait IDs, never null
     * @throws SQLException if query fails
     */
    Set<String> getInactiveCBIds(String profileId) throws SQLException;

    // ============================================================
    // TRAITS - Purchase, swap, unlock operations
    // ============================================================

    /**
     * Purchases a trait and auto-equips it in the next available slot.
     *
     * <p><b>ATOMIC:</b> Validation, XP deduction, trait insertion, CB re-activation check,
     * stat recalculation, and pinnacle milestone check all happen in a single transaction.
     *
     * <p>Validates:
     * <ul>
     *   <li>Profile doesn't already own this trait</li>
     *   <li>Profile has sufficient XP for purchase cost</li>
     *   <li>Profile has at least one free trait slot</li>
     *   <li>If trait is a Class Bonus: profile owns all 5 prerequisite traits in the tree</li>
     * </ul>
     *
     * <p>Purchase cost is determined by total purchased count (0-13):
     * {0, 2, 6, 10, 14, 18, 24, 32, 40, 48, 56, 64, 80, 128}
     *
     * <p>Post-purchase:
     * <ul>
     *   <li>Deducts XP (logs with source TRPUR)</li>
     *   <li>Inserts trait into next available slot</li>
     *   <li>If trait is NOT a CB and NOT unclassed: checks if this purchase completes
     *       a tree (5 traits) and re-activates any inactive CB in that tree</li>
     *   <li>Recalculates HP/speed stats</li>
     *   <li>If purchased count reaches 13 AND slot 13 is unlocked: sets pinnacle status to pending_review</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @param traitId the trait ID to purchase
     * @return purchase result (success with new slot, or failure with reason)
     * @throws SQLException if purchase fails
     */
    PurchaseResult purchaseTrait(String profileId, String traitId) throws SQLException;

    /**
     * Swaps an owned trait for a new trait (costs 2 XP, 7-day cooldown).
     *
     * <p><b>ATOMIC:</b> Validation, cooldown check, XP deduction, old trait deletion,
     * new trait insertion, cooldown recording, and stat recalculation happen in a
     * single transaction.
     *
     * <p>Validates:
     * <ul>
     *   <li>Swap cooldown is not active (7 days since last swap)</li>
     *   <li>Profile owns oldTraitId and doesn't own newTraitId</li>
     *   <li>Profile has sufficient XP (flat 2 XP cost)</li>
     * </ul>
     *
     * <p>Swap process:
     * <ul>
     *   <li>Deducts 2 XP (logs with source TRSWP)</li>
     *   <li>Deletes old trait (preserves its slot number)</li>
     *   <li>Inserts new trait into the vacated slot</li>
     *   <li>Records swap cooldown (7 days from now)</li>
     *   <li>Recalculates HP/speed stats</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @param oldTraitId the trait ID to remove
     * @param newTraitId the trait ID to add
     * @return action result (success or failure with reason)
     * @throws SQLException if swap fails
     */
    ActionResult swapTrait(String profileId, String oldTraitId, String newTraitId) throws SQLException;

    /**
     * Unlocks the next trait slot (costs escalating XP).
     *
     * <p><b>ATOMIC:</b> Validation, XP deduction, slot count increment happen in a
     * single transaction.
     *
     * <p>Slot unlock costs (slots 1-5 are free):
     * <ul>
     *   <li>Slot 6: 12 XP</li>
     *   <li>Slot 7: 16 XP</li>
     *   <li>Slot 8: 20 XP</li>
     *   <li>Slot 9: 24 XP</li>
     *   <li>Slot 10: 28 XP</li>
     *   <li>Slot 11: 32 XP</li>
     *   <li>Slot 12: 40 XP</li>
     *   <li>Slot 13: 64 XP</li>
     * </ul>
     *
     * <p>Validates:
     * <ul>
     *   <li>Profile hasn't reached max slots (13)</li>
     *   <li>Profile has sufficient XP for unlock cost</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @return action result (success with new slot count, or failure with reason)
     * @throws SQLException if unlock fails
     */
    ActionResult unlockSlot(String profileId) throws SQLException;

    /**
     * Calculates the XP cost to purchase the next trait based on how many have been purchased.
     *
     * @param purchasedCount number of traits already purchased
     * @return XP cost for the next trait
     */
    int getTraitPurchaseCost(int purchasedCount);

    /**
     * Calculates the XP cost to unlock a specific trait slot.
     *
     * @param slotNumber the slot number to unlock (1-13)
     * @return XP cost to unlock the slot (slots 1-5 are free, returns 0)
     */
    int getSlotUnlockCost(int slotNumber);

    // ============================================================
    // ORIGINS - Species-specific passive traits
    // ============================================================

    /**
     * Sets an origin trait for a profile (origin slot 1 or 2).
     *
     * <p>After setting origin, automatically recalculates HP/speed stats.
     *
     * @param profileId the profile ID
     * @param position the origin slot (1 or 2)
     * @param originId the origin trait ID
     * @param subTraitId the sub-trait ID (for species with pick-from-pool origins, else null)
     * @return action result (success or failure)
     * @throws SQLException if update fails
     */
    ActionResult setOrigin(String profileId, int position, String originId, String subTraitId) throws SQLException;

    /**
     * Gets all origins for a profile (slots 1 and 2).
     *
     * @param profileId the profile ID
     * @return list of origin rows (position, originId, subTraitId), never null
     * @throws SQLException if query fails
     */
    List<Map<String, Object>> getOrigins(String profileId) throws SQLException;

    // ============================================================
    // ADMIN TRAIT OPERATIONS
    // ============================================================

    /**
     * Admin-removes a trait from a profile (bypasses XP refund, handles CB cascade).
     *
     * <p><b>ATOMIC:</b> Trait deletion, slot compaction, CB deactivation check,
     * stat recalculation, and overflow pruning happen in a single transaction.
     *
     * <p>If the removed trait causes a tree to drop below 5 traits:
     * <ul>
     *   <li>Any Class Bonus in that tree is marked inactive (is_cb_active = 0)</li>
     *   <li>Inactive CB stays in its slot but contributes nothing</li>
     * </ul>
     *
     * <p>Post-removal:
     * <ul>
     *   <li>If trait was equipped: compact all higher slots down by 1</li>
     *   <li>Recalculate HP/speed stats</li>
     *   <li>Prune excess PRIME overflow (if trait count drops below cap)</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @param traitId the trait ID to remove
     * @return action result (success or failure with reason)
     * @throws SQLException if removal fails
     */
    ActionResult adminRemoveTrait(String profileId, String traitId) throws SQLException;

    /**
     * Admin-grants a trait to a profile (bypasses XP cost and slot limits).
     *
     * <p><b>NOT YET IMPLEMENTED</b>
     *
     * @param profileId the profile ID
     * @param traitId the trait ID to grant
     * @return action result (success or failure)
     * @throws SQLException if grant fails
     */
    ActionResult adminGiveTrait(String profileId, String traitId) throws SQLException;

    /**
     * Admin-grants a custom Pinnacle Trait to a profile.
     *
     * <p>Sets pinnacle status to "granted" and records custom name/description.
     *
     * @param profileId the profile ID
     * @param customName the custom trait name
     * @param customDesc the custom trait description
     * @return action result (success or failure)
     * @throws SQLException if grant fails
     */
    ActionResult adminGrantPinnacle(String profileId, String customName, String customDesc) throws SQLException;

    // ============================================================
    // PINNACLE TRAITS - Custom 14th trait at milestone
    // ============================================================

    /**
     * Gets the pinnacle trait status for a profile.
     *
     * @param profileId the profile ID
     * @return map of pinnacle data (status, customName, customDesc, grantedAt), or null if none
     * @throws SQLException if query fails
     */
    Map<String, Object> getPinnacleStatus(String profileId) throws SQLException;

    /**
     * Sets the pinnacle status for a profile.
     *
     * <p>Status values:
     * <ul>
     *   <li>pending_review - Milestone reached (13 traits + 13 slots), awaiting staff</li>
     *   <li>granted - Custom trait assigned</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @param status the pinnacle status
     * @throws SQLException if update fails
     */
    void setPinnacleStatus(String profileId, String status) throws SQLException;

    // ============================================================
    // TRAIT COOLDOWNS - Swap limit
    // ============================================================

    /**
     * Checks if the swap cooldown is active for a profile.
     *
     * @param profileId the profile ID
     * @return true if swap is on cooldown, false otherwise
     * @throws SQLException if query fails
     */
    boolean isSwapOnCooldown(String profileId) throws SQLException;

    // ============================================================
    // PRIME - Attribute computation and overflow
    // ============================================================

    /**
     * Computes PRIME attributes for a profile (fresh calculation).
     *
     * <p>Calculation:
     * <ul>
     *   <li>Each equipped trait (excluding inactive CBs) contributes +1 to its PRIME attribute</li>
     *   <li>Each active origin trait contributes +1 to its PRIME attribute</li>
     *   <li>Attributes are capped at 5</li>
     *   <li>Overflow points (from traits that would exceed cap) can be reassigned to other attributes</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @return PRIME attributes (power, reflex, intuition, mechanics, endurance) + overflow flag
     * @throws SQLException if computation fails
     */
    PrimeAttributes computePRIME(String profileId) throws SQLException;

    /**
     * Sets a manual PRIME attribute value for a profile.
     * Manual values are only used when no traits are equipped (fallback for when traits plugin isn't loaded).
     *
     * @param profileId the profile ID
     * @param attribute the PRIME attribute to set
     * @param value the value (0-5)
     * @throws SQLException on database error
     */
    void setManualPRIME(String profileId, PrimeAttribute attribute, int value) throws SQLException;

    /**
     * Gets the manual PRIME attribute value for a profile.
     *
     * @param profileId the profile ID
     * @param attribute the PRIME attribute to get
     * @return the manual value, or 0 if not set
     * @throws SQLException on database error
     */
    int getManualPRIME(String profileId, PrimeAttribute attribute) throws SQLException;

    /**
     * Gets cached PRIME attributes for a profile (recomputes if not cached).
     *
     * <p>This method is faster than computePRIME() but may return stale data.
     * Use computePRIME() for authoritative values after trait changes.
     *
     * @param profileId the profile ID
     * @return PRIME attributes, never null
     * @throws SQLException if computation fails
     */
    PrimeAttributes getPRIME(String profileId) throws SQLException;

    /**
     * Invalidates the PRIME cache for a profile (forces recomputation on next access).
     *
     * <p>Called automatically after:
     * <ul>
     *   <li>Trait purchase/swap/removal</li>
     *   <li>Origin assignment</li>
     *   <li>CB activation/deactivation</li>
     * </ul>
     *
     * @param profileId the profile ID
     */
    void invalidatePRIMECache(String profileId);

    /**
     * Clears the entire PRIME cache (for all profiles).
     *
     * <p>Called on plugin reload.
     */
    void clearPRIMECache();

    /**
     * Gets PRIME overflow assignments for a profile.
     *
     * <p>Returns a map of source attribute → target attribute → amount.
     * Example: {POWER: {REFLEX: 2, INTUITION: 1}} means 2 overflow POWER points
     * are assigned to REFLEX, and 1 to INTUITION.
     *
     * @param profileId the profile ID
     * @return nested map of overflow assignments, never null
     * @throws SQLException if query fails
     */
    Map<String, Map<String, Integer>> getOverflowAssignments(String profileId) throws SQLException;

    /**
     * Adds 1 overflow point from source attribute to target attribute.
     *
     * <p>Called by /prime overflow command (NOT YET IMPLEMENTED).
     *
     * @param profileId the profile ID
     * @param sourceAttribute the capped attribute (e.g. POWER)
     * @param targetAttribute the attribute to boost (e.g. REFLEX)
     * @throws SQLException if update fails
     */
    void addOverflow(String profileId, String sourceAttribute, String targetAttribute) throws SQLException;

    /**
     * Clears all overflow assignments for a profile.
     *
     * @param profileId the profile ID
     * @throws SQLException if deletion fails
     */
    void clearOverflow(String profileId) throws SQLException;

    /**
     * Gets overflow information for a profile.
     *
     * <p>Computes:
     * <ul>
     *   <li>Base PRIME values (capped at 5)</li>
     *   <li>Overflow generated per attribute (max 2 per attribute)</li>
     *   <li>Overflow assigned to each attribute</li>
     *   <li>Available overflow per source attribute</li>
     *   <li>Total unassigned overflow</li>
     * </ul>
     *
     * @param profileId the profile ID
     * @return overflow information
     * @throws SQLException if query fails
     */
    com.voidbound.api.trait.OverflowInfo getOverflowInfo(String profileId) throws SQLException;
}
