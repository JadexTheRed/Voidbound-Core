package com.voidbound.core.impl;

import com.voidbound.api.ProfileField;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.OriginDefinition;
import com.voidbound.core.loader.OriginLoader;
import com.voidbound.core.storage.SQLiteStorage;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Implements VoidboundProvider.
 * Handles all profile business logic: create, switch, delete, rename, reset.
 * Delegates storage to SQLiteStorage.
 *
 * All methods are safe to call from async threads.
 */
public class ProfileManagerImpl implements VoidboundProvider {

    private final JavaPlugin    plugin;
    private final SQLiteStorage storage;
    private final Logger        logger;
    private int                 maxProfiles;  // non-final so it can be updated on config reload
    private final Map<String, OriginDefinition> origins;

    // Nullable — set after construction via setters below
    private Consumer<UUID>                       onProfileDeleteCallback;
    private TraitProvider  traitManager;

    /**
     * Constructs a new ProfileManagerImpl.
     * Max profiles per player is read from the plugin's configuration key
     * {@code max-profiles-per-player} (default: 2).
     * Origins are loaded from origins.yml.
     *
     * @param plugin  the owning plugin instance; used for scheduling and config
     * @param storage the SQLiteStorage backend to delegate all persistence to
     */
    public ProfileManagerImpl(JavaPlugin plugin, SQLiteStorage storage) {
        this.plugin      = plugin;
        this.storage     = storage;
        this.logger      = plugin.getLogger();
        this.maxProfiles = plugin.getConfig().getInt("max-profiles-per-player", 2);

        // Load origin definitions from origins.yml
        OriginLoader originLoader = new OriginLoader(plugin, logger);
        this.origins = originLoader.load();
    }

    // ============================================================
    // READ OPERATIONS
    // ============================================================

    /** {@inheritDoc} */
    @Override
    public String getActiveProfileId(UUID uuid) {
        try {
            return storage.getActiveProfileId(uuid);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to get active profile for " + uuid + ": " + e.getMessage());
            return null;
        }
    }

    /** {@inheritDoc} */
    @Override
    public String getProfileField(String profileId, String field) {
        try {
            ProfileSnapshot snap = storage.getProfile(profileId);
            if (snap == null) return "";
            ProfileField pf = ProfileField.fromKey(field);
            if (pf == null) return "";
            return snap.getField(pf);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to get field '" + field + "' for " + profileId + ": " + e.getMessage());
            return "";
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean profileExists(String profileId) {
        try {
            return storage.profileExists(profileId);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to check profileExists for " + profileId + ": " + e.getMessage());
            return false;
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<ProfileSnapshot> listProfiles(UUID uuid) {
        try {
            return storage.listProfiles(uuid);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to list profiles for " + uuid + ": " + e.getMessage());
            return Collections.emptyList();
        }
    }

    /** {@inheritDoc} */
    @Override
    public ProfileSnapshot getProfile(String profileId) {
        try {
            return storage.getProfile(profileId);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to get profile " + profileId + ": " + e.getMessage());
            return null;
        }
    }

    // ============================================================
    // WRITE OPERATIONS
    // ============================================================

    /** {@inheritDoc} */
    @Override
    public ProfileSnapshot createProfile(UUID uuid, String profileName, String charName, String originKey) {
        try {
            // Look up origin data (if origin is specified)
            int baseHp;
            int baseSpeed;
            if (originKey == null || originKey.isEmpty()) {
                // No origin assigned — no HP/speed
                baseHp = 0;
                baseSpeed = 0;
            } else {
                OriginDefinition originData = origins.get(originKey.toLowerCase());
                if (originData == null) {
                    throw new IllegalArgumentException("Unknown origin: " + originKey);
                }
                baseHp = originData.getBaseHp();
                baseSpeed = originData.getBaseSpeed();
            }

            // Enforce profile limit
            List<ProfileSnapshot> existing = storage.listProfiles(uuid);
            if (existing.size() >= maxProfiles) {
                throw new IllegalStateException("You already have " + maxProfiles + " profiles (maximum allowed).");
            }

            // Check for duplicate profile name
            for (ProfileSnapshot p : existing) {
                if (p.getProfileName().equalsIgnoreCase(profileName)) {
                    throw new IllegalArgumentException("Profile name '" + profileName + "' already exists.");
                }
            }

            int counter = storage.nextProfileCounter();
            String profileId = "profile_" + uuid + "_" + counter;
            long now = System.currentTimeMillis();

            ProfileSnapshot snap = new ProfileSnapshot(
                    profileId, uuid, profileName, charName, originKey == null ? "" : originKey, "", "", "", "",
                    baseHp, baseHp, baseSpeed, 5, now
            );

            storage.insertProfile(snap);

            // Always set newly created profile as active
            storage.setActiveProfileId(uuid, profileId);

            return snap;

        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed to create profile for " + uuid + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void setActiveProfile(UUID uuid, String profileId) {
        try {
            if (!storage.profileExists(profileId)) {
                throw new IllegalArgumentException("Profile not found.");
            }
            // Verify ownership
            ProfileSnapshot snap = storage.getProfile(profileId);
            if (snap == null || !snap.getOwnerUuid().equals(uuid)) {
                throw new IllegalArgumentException("You don't own that profile.");
            }
            storage.setActiveProfileId(uuid, profileId);

        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed to set active profile for " + uuid + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void setProfileField(String profileId, ProfileField field, String value) {
        try {
            storage.updateField(profileId, field, value);

            // Special case: when origin changes, recalculate max_hp and max_speed from origin base stats
            // and restore HP to full
            if (field == ProfileField.ORIGIN) {
                OriginDefinition originData = origins.get(value.toLowerCase());
                if (originData != null) {
                    int newMaxHp = originData.getBaseHp();
                    int newMaxSpeed = originData.getBaseSpeed();

                    // Set HP to full when origin is assigned/changed
                    storage.updateProfileStats(profileId, newMaxHp, newMaxHp, newMaxSpeed);
                    logger.info("[VoidboundCore] Updated stats for " + profileId + " after origin change: hp=" + newMaxHp + ", max_hp=" + newMaxHp + ", max_speed=" + newMaxSpeed);
                }
            }
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to set field " + field + " on " + profileId + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void deleteProfile(String profileId) {
        try {
            ProfileSnapshot snap = storage.getProfile(profileId);
            if (snap == null) return;

            UUID uuid = snap.getOwnerUuid();
            String currentActive = storage.getActiveProfileId(uuid);

            // Notify voidbound-xp to remove the player from any active training session
            if (onProfileDeleteCallback != null) {
                onProfileDeleteCallback.accept(uuid);
            }

            // Cascade-delete all trait data for this profile
            if (traitManager != null) {
                traitManager.deleteAllTraitData(profileId);
            }

            storage.deleteProfile(profileId);

            // If deleted profile was active, switch to another or clear
            if (profileId.equals(currentActive)) {
                List<ProfileSnapshot> remaining = storage.listProfiles(uuid);
                String newActive = remaining.isEmpty() ? null : remaining.get(0).getProfileId();
                storage.setActiveProfileId(uuid, newActive);
            }

        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed to delete profile " + profileId + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void renameProfile(String profileId, String newName) {
        try {
            storage.updateProfileName(profileId, newName);
        } catch (SQLException e) {
            logger.warning("[VoidboundCore] Failed to rename profile " + profileId + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void resetProfile(String profileId, int baseHp) {
        try {
            // Cascade-reset all trait data for this profile
            if (traitManager != null) {
                traitManager.deleteAllTraitData(profileId);
            }
            storage.resetProfile(profileId, baseHp);
        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed to reset profile " + profileId + ": " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    /**
     * Finds a profile by owner UUID and profile display name.
     *
     * @param ownerUuid   the UUID of the profile owner
     * @param displayName the profile display name (e.g., "Default", "Alt Character")
     * @return the profile ID if found, or null if no matching profile exists
     */
    @Override
    public String getProfileByDisplayName(UUID ownerUuid, String displayName) {
        List<ProfileSnapshot> profiles = listProfiles(ownerUuid);
        for (ProfileSnapshot profile : profiles) {
            if (profile.getProfileName().equalsIgnoreCase(displayName)) {
                return profile.getProfileId();
            }
        }
        return null;
    }

    /**
     * Sets the callback invoked when a profile is deleted.
     * Used by voidbound-xp to remove a player from any active training session.
     * Called through VoidboundProvider so voidbound-profiles has no compile dependency on xp.
     */
    @Override
    public void setOnProfileDeleteCallback(Consumer<UUID> callback) {
        this.onProfileDeleteCallback = callback;
    }

    /**
     * Sets the TraitManagerImpl reference for cascade deletes on profile delete/reset.
     * Called from VoidboundTraits.onEnable() after TraitManagerImpl is initialized.
     */
    @Override
    public void setTraitManager(TraitProvider traitManager) {
        this.traitManager = traitManager;
    }

    /**
     * Updates the max profiles per player from the current config.
     * Called by ReloadHandler when VoidboundCore config is reloaded.
     */
    public void updateMaxProfiles() {
        int newMax = plugin.getConfig().getInt("max-profiles-per-player", 2);
        if (newMax != maxProfiles) {
            logger.info("[ProfileManager] Updated max-profiles-per-player: " + maxProfiles + " → " + newMax);
            this.maxProfiles = newMax;
        }
    }

    // ============================================================
    // ON JOIN: ensure player has a profile
    // ============================================================

    /**
     * Called async on PlayerJoinEvent.
     * If the player has no profiles, creates a default blank one (no origin assigned).
     */
    public void onPlayerJoin(UUID uuid) {
        try {
            List<ProfileSnapshot> profiles = storage.listProfiles(uuid);
            if (profiles.isEmpty()) {
                // Brand new player — create blank default profile (no origin assigned)
                createProfile(uuid, "Default", "", "");
                logger.info("[VoidboundCore] Created blank default profile for new player " + uuid);
            } else {
                // Existing player — ensure active profile is set
                String activeId = storage.getActiveProfileId(uuid);
                if (activeId == null) {
                    // Active profile is null despite existing profiles — recover to first profile
                    activeId = profiles.get(0).getProfileId();
                    logger.warning("[VoidboundCore] Active profile was null for " + uuid
                            + " — recovering to " + activeId);
                    storage.setActiveProfileId(uuid, activeId);
                }
            }
        } catch (SQLException e) {
            logger.severe("[VoidboundCore] Failed onPlayerJoin for " + uuid + ": " + e.getMessage());
        }
    }

    // ============================================================
    // DATABASE CONNECTION (shared with other VoidboundCore modules)
    // ============================================================

    /**
     * {@inheritDoc}
     * Returns the underlying JDBC connection from SQLiteStorage.
     * Do NOT close this connection — it is owned by this module's onDisable().
     */
    @Override
    public Connection getDatabaseConnection() {
        return storage.getConnection();
    }

    /**
     * {@inheritDoc}
     * Returns the weekly-reset-timezone config value from VoidboundCore's config.yml.
     */
    @Override
    public String getWeeklyResetTimezone() {
        return plugin.getConfig().getString("weekly-reset-timezone", "America/New_York");
    }

    /**
     * {@inheritDoc}
     * Returns the origin definition for the given origin key, or null if not found.
     * Lookup is case-insensitive.
     */
    @Override
    public OriginDefinition getOrigin(String originKey) {
        if (originKey == null) return null;
        return origins.get(originKey.toLowerCase());
    }

    /**
     * {@inheritDoc}
     * Returns all origin definitions loaded from origins.yml.
     */
    @Override
    public Map<String, OriginDefinition> getAllOrigins() {
        return Collections.unmodifiableMap(origins);
    }

    /**
     * {@inheritDoc}
     * Returns the next weekly reset time from the WeeklyResetScheduler.
     */
    @Override
    public java.time.ZonedDateTime getNextWeeklyResetTime() {
        return ((com.voidbound.profiles.VoidboundCore) plugin).getWeeklyResetScheduler().getNextResetTime();
    }
}
