package com.voidbound.api;

import com.voidbound.api.trait.OriginDefinition;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Service interface for the VoidboundCore profile system.
 *
 * Registered as a Bukkit service by VoidboundCore on enable.
 * Retrieved via Bukkit.getServicesManager().load(VoidboundProvider.class).
 *
 * External callers should use VoidboundAPI static methods instead of calling this directly —
 * VoidboundAPI handles the service lookup and provides a simpler call surface.
 *
 * Method signatures here MUST mirror VoidboundAPI's static methods exactly.
 * ProfileManagerImpl implements this interface.
 *
 * NOTE: All methods that perform DB operations should be called from async threads.
 * Callback to main thread before any Bukkit API calls.
 */
public interface VoidboundProvider {

    /**
     * Returns the active profile ID for the given player UUID, or null if none is set.
     */
    String getActiveProfileId(UUID uuid);

    /**
     * Sets the active profile for the given player UUID.
     * @throws IllegalArgumentException if profileId does not exist or is not owned by uuid
     */
    void setActiveProfile(UUID uuid, String profileId);

    /**
     * Returns the value of a profile field as a string, or empty string if not set.
     * Field name should match ProfileField.getKey() values.
     */
    String getProfileField(String profileId, String field);

    /**
     * Updates a single profile field in SQLite.
     * @throws IllegalArgumentException if field is not a valid ProfileField key
     */
    void setProfileField(String profileId, ProfileField field, String value);

    /**
     * Returns true if a profile with the given ID exists in SQLite.
     */
    boolean profileExists(String profileId);

    /**
     * Returns all profiles owned by the given player UUID, ordered by created_at ascending.
     * Returns an empty list if the player has no profiles.
     */
    List<ProfileSnapshot> listProfiles(UUID uuid);

    /**
     * Returns the profile ID for the profile owned by the given UUID whose display name
     * matches the given name (case-insensitive), or null if not found.
     */
    String getProfileByDisplayName(UUID ownerUuid, String displayName);

    /**
     * Creates a new profile for the given player and returns its snapshot.
     * Generates a unique profile_id via the sequences table.
     * Looks up origin base HP and speed from origins.yml.
     * Sets max_hp and hp to origin base HP.
     * Sets trait_slots to 5 (default).
     * Sets active profile if this is the player's first profile.
     *
     * @param uuid        Player's UUID
     * @param profileName Profile display name (shown in /character list)
     * @param charName    Character's in-world name (%vbdesc_name%)
     * @param origin      Origin key (e.g. "tellurian")
     * @throws IllegalStateException if player already has max profiles (config: max-profiles-per-player)
     * @throws IllegalArgumentException if origin key is not found in origins.yml
     */
    ProfileSnapshot createProfile(UUID uuid, String profileName, String charName, String origin);

    /**
     * Returns the full snapshot for a profile, or null if not found.
     */
    ProfileSnapshot getProfile(String profileId);

    /**
     * Deletes a profile and all its SQLite data.
     * If the deleted profile was active, sets active to the player's remaining profile,
     * or NULL if no profiles remain.
     */
    void deleteProfile(String profileId);

    /**
     * Renames the profile's display name (profile_name column).
     * Does not affect charname (%vbdesc_name%).
     */
    void renameProfile(String profileId, String newName);

    /**
     * Resets a profile to default values (fields cleared, hp/max_hp set to baseHp, trait_slots=5).
     * Admin tool — used by /vbadmin resetprofile.
     */
    void resetProfile(String profileId, int baseHp);

    /**
     * Wires the TraitProvider into the profile system so that deleteProfile()
     * can clean up trait data for the deleted profile.
     * Called by VoidboundTraits.onEnable() after TraitManagerImpl is constructed.
     */
    void setTraitManager(TraitProvider traitManager);

    /**
     * Registers a callback invoked when any profile is deleted.
     * Used by voidbound-xp to remove a player from any active training session
     * without creating a compile-time dependency from voidbound-profiles on voidbound-xp.
     *
     * Called by VoidboundXP.onEnable() after TrainingSessionManager is constructed.
     */
    void setOnProfileDeleteCallback(Consumer<UUID> callback);

    /**
     * Returns the shared SQLite JDBC connection owned by voidbound-core.
     *
     * All VoidboundCore plugin modules borrow this connection rather than opening their own.
     * This ensures a single WAL-mode connection to the database file.
     *
     * IMPORTANT: Do NOT close this connection. It is owned by voidbound-core and closed
     * only in its onDisable(). Closing it from another plugin will break all other modules.
     *
     * Callers should catch SQLException and log a clear error if the connection is unexpectedly
     * closed (e.g. if voidbound-core was reloaded with PlugMan — an unsupported scenario).
     */
    Connection getDatabaseConnection();

    /**
     * Returns the weekly-reset-timezone config value from VoidboundCore's config.yml.
     * Used by VoidboundXP and VoidboundHP for their Sunday reset schedulers.
     *
     * @return ZoneId string (e.g. "America/New_York")
     */
    String getWeeklyResetTimezone();

    /**
     * Returns the next weekly reset time (Sunday 12am in configured timezone).
     * Used for displaying cooldown expiry times to players.
     *
     * @return ZonedDateTime of the next Sunday 12am reset
     */
    java.time.ZonedDateTime getNextWeeklyResetTime();

    /**
     * Returns the origin definition for the given origin key, or null if not found.
     *
     * @param originKey Origin key (e.g. "tellurian", "vheral", "slip")
     * @return OriginDefinition or null
     */
    OriginDefinition getOrigin(String originKey);

    /**
     * Returns all origin definitions loaded from origins.yml.
     *
     * @return Map of origin key → OriginDefinition
     */
    Map<String, OriginDefinition> getAllOrigins();
}
