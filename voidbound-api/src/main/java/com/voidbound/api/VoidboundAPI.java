package com.voidbound.api;

import com.voidbound.api.trait.OriginDefinition;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Static facade for the VoidboundCore profile API.
 *
 * Lives in voidbound-api so external plugins have access
 * without depending on voidbound-core.jar directly.
 *
 * All methods delegate to the registered VoidboundProvider Bukkit service.
 * VoidboundCore registers this service on onEnable().
 *
 * IMPORTANT — async usage:
 *   All methods that perform DB operations should be called from async threads.
 *   Any Bukkit API calls after receiving a result must be scheduled back to the main thread.
 */
public final class VoidboundAPI {

    private VoidboundAPI() {}

    private static VoidboundProvider getProvider() {
        RegisteredServiceProvider<VoidboundProvider> rsp =
                Bukkit.getServicesManager().getRegistration(VoidboundProvider.class);
        if (rsp == null) {
            throw new IllegalStateException("VoidboundCore is not loaded. VoidboundProvider service is not registered.");
        }
        return rsp.getProvider();
    }

    /** Returns the active profile ID for a player, or null if none is set. */
    public static String getActiveProfileId(UUID uuid) {
        return getProvider().getActiveProfileId(uuid);
    }

    /** Sets the active profile for a player. */
    public static void setActiveProfile(UUID uuid, String profileId) {
        getProvider().setActiveProfile(uuid, profileId);
    }

    /** Returns the value of a profile field, or empty string if not set. */
    public static String getProfileField(String profileId, String field) {
        return getProvider().getProfileField(profileId, field);
    }

    /** Updates a single profile field. */
    public static void setProfileField(String profileId, ProfileField field, String value) {
        getProvider().setProfileField(profileId, field, value);
    }

    /** Returns true if a profile with the given ID exists. */
    public static boolean profileExists(String profileId) {
        return getProvider().profileExists(profileId);
    }

    /** Returns all profiles for a player, ordered by creation date. Empty list if none. */
    public static List<ProfileSnapshot> listProfiles(UUID uuid) {
        return getProvider().listProfiles(uuid);
    }

    /**
     * Creates a new profile and returns its snapshot.
     * Origin base HP is automatically looked up from origins.yml.
     *
     * @param uuid        Player UUID
     * @param profileName Profile display name
     * @param charName    Character in-world name
     * @param origin      Origin key (e.g. "tellurian")
     * @throws IllegalArgumentException if origin key is not found
     */
    public static ProfileSnapshot createProfile(UUID uuid, String profileName, String charName, String origin) {
        return getProvider().createProfile(uuid, profileName, charName, origin);
    }

    /** Returns the full snapshot for a profile, or null if not found. */
    public static ProfileSnapshot getProfile(String profileId) {
        return getProvider().getProfile(profileId);
    }

    /** Deletes a profile. If it was active, switches to another profile or sets active to null. */
    public static void deleteProfile(String profileId) {
        getProvider().deleteProfile(profileId);
    }

    /** Renames a profile's display name. Does not affect character name. */
    public static void renameProfile(String profileId, String newName) {
        getProvider().renameProfile(profileId, newName);
    }

    /**
     * Resets a profile to defaults. Admin tool.
     */
    public static void resetProfile(String profileId, int baseHp) {
        getProvider().resetProfile(profileId, baseHp);
    }

    /** Returns true if VoidboundCore is loaded and the service is available. */
    public static boolean isAvailable() {
        return Bukkit.getServicesManager().getRegistration(VoidboundProvider.class) != null;
    }

    /**
     * Returns the shared SQLite JDBC connection owned by voidbound-core.
     * All other VoidboundCore plugin modules borrow this connection instead of
     * opening their own.
     *
     * Do NOT close this connection — it is owned by VoidboundCore.
     *
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static Connection getDatabaseConnection() {
        return getProvider().getDatabaseConnection();
    }

    /**
     * Returns the weekly-reset-timezone config value from VoidboundCore's config.yml.
     * Used by VoidboundXP and VoidboundHP for their Sunday reset schedulers.
     *
     * @return ZoneId string (e.g. "America/New_York")
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static String getWeeklyResetTimezone() {
        return getProvider().getWeeklyResetTimezone();
    }

    /**
     * Returns the next weekly reset time (Sunday 12am in configured timezone).
     * Used for displaying cooldown expiry times to players.
     *
     * @return ZonedDateTime of the next Sunday 12am reset
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static java.time.ZonedDateTime getNextWeeklyResetTime() {
        return getProvider().getNextWeeklyResetTime();
    }

    /**
     * Returns the origin definition for the given origin key, or null if not found.
     *
     * @param originKey Origin key (e.g. "tellurian", "vheral", "slip")
     * @return OriginDefinition or null
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static OriginDefinition getOrigin(String originKey) {
        return getProvider().getOrigin(originKey);
    }

    /**
     * Returns all origin definitions loaded from origins.yml.
     *
     * @return Map of origin key → OriginDefinition
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static Map<String, OriginDefinition> getAllOrigins() {
        return getProvider().getAllOrigins();
    }

    /**
     * Returns the centralized storage service for all database operations.
     *
     * <p>This service owns ALL database access across VoidboundCore plugins.
     * Other plugins (XP, HP, Traits, Prime) call methods on this service
     * instead of managing their own database connections or SQL.
     *
     * <p><b>Thread Safety:</b> All methods are safe to call from async threads.
     * Callers are responsible for running operations asynchronously and returning
     * to the main thread before calling Bukkit API methods.
     *
     * @return the storage service instance
     * @throws IllegalStateException if VoidboundCore is not loaded
     */
    public static StorageService getStorageService() {
        RegisteredServiceProvider<StorageService> rsp =
                Bukkit.getServicesManager().getRegistration(StorageService.class);
        if (rsp == null) {
            throw new IllegalStateException("VoidboundCore StorageService is not registered. " +
                    "Ensure VoidboundCore is loaded and enabled.");
        }
        return rsp.getProvider();
    }
}
