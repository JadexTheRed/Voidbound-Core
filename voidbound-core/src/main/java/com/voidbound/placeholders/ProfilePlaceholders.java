package com.voidbound.placeholders;

import com.voidbound.api.ProfileSnapshot;
import com.voidbound.core.impl.ProfileManagerImpl;
import org.bukkit.plugin.java.JavaPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * PAPI expansion for VoidboundCore profile data.
 *
 * Identifier: vbdesc
 *
 * Migrated placeholders (read from SQLite via Java):
 *   %vbdesc_name%          — active profile charname
 *   %vbdesc_origin%        — active profile origin
 *   %vbdesc_age%           — active profile age
 *   %vbdesc_gender%        — active profile gender
 *   %vbdesc_title%         — active profile title
 *   %vbdesc_faction%       — active profile faction
 *   %vbdesc_profile_name%  — active profile display name (the profile slot name, not charname)
 *   %vbdesc_hp%            — active profile hp
 *   %vbdesc_maxhp%         — active profile max_hp
 *   %vbdesc_profile_id%    — active profile ID
 *   %vbdesc_trait_slots%   — active profile unlocked trait slots (5-13)
 *   %vbdesc_max_speed%     — active profile max speed
 *
 * Profile slot placeholders (up to max-profiles-per-player):
 *   %vbdesc_profile1_name% — display name of the player's 1st profile (by creation order)
 *   %vbdesc_profile2_name% — display name of the player's 2nd profile
 *   (additional slots if max-profiles-per-player is increased in config)
 *
 * Remaining placeholders NOT in this expansion (still in placeholders.sk):
 *   %current_hp%, %skriptxp_value%, %traitslot_N% — stay in Skript until those systems migrate.
 */
public class ProfilePlaceholders extends PlaceholderExpansion {

    private final JavaPlugin         plugin;
    private final ProfileManagerImpl profileManager;
    private final int                maxDisplayLength;

    /**
     * Constructs the PAPI expansion for VoidboundCore profile data.
     *
     * @param plugin         the owning plugin instance; used to read the plugin version
     * @param profileManager the profile manager used to resolve active profiles and character fields
     */
    public ProfilePlaceholders(JavaPlugin plugin, ProfileManagerImpl profileManager) {
        this.plugin         = plugin;
        this.profileManager = profileManager;
        // Read max display length from config (0 = no truncation)
        this.maxDisplayLength = plugin.getConfig().getInt("tab-display-max-length", 20);
    }

    // -------------------------------------------------------------------------
    // PlaceholderExpansion metadata
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public @NotNull String getIdentifier() {
        return "vbdesc";
    }

    /** {@inheritDoc} */
    @Override
    public @NotNull String getAuthor() {
        return "VoidboundCore";
    }

    /** {@inheritDoc} */
    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    /**
     * Return true so the expansion is not auto-unregistered when the plugin
     * that registered it is reloaded in some environments.
     */
    @Override
    public boolean persist() {
        return true;
    }

    // -------------------------------------------------------------------------
    // Placeholder resolution
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
        if (player == null) return "";

        // Resolve active profile snapshot (lazy — only fetched once per request if needed)
        String          activeId = profileManager.getActiveProfileId(player.getUniqueId());
        ProfileSnapshot snap     = null;

        switch (params.toLowerCase()) {
            // ---- Active profile character fields --------------------------------
            case "name" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : truncate(snap.getCharname());
            }
            case "origin" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : capitalize(snap.getOrigin());
            }
            case "age" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : nullToEmpty(snap.getAge());
            }
            case "gender" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : nullToEmpty(snap.getGender());
            }
            case "title" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : truncate(snap.getTitle());
            }
            case "faction" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : truncate(snap.getFaction());
            }

            // ---- Active profile metadata ----------------------------------------
            case "profile_name" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "" : nullToEmpty(snap.getProfileName());
            }
            case "hp" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "0" : String.valueOf(snap.getHp());
            }
            case "maxhp" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "0" : String.valueOf(snap.getMaxHp());
            }
            case "profile_id" -> {
                return activeId == null ? "" : activeId;
            }
            case "trait_slots" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "5" : String.valueOf(snap.getTraitSlots());
            }
            case "max_speed" -> {
                snap = resolveSnap(snap, activeId);
                return snap == null ? "0" : String.valueOf(snap.getMaxSpeed());
            }

            // ---- Profile slot names (profile1_name, profile2_name, ...) ----------
            default -> {
                if (params.toLowerCase().matches("profile\\d+_name")) {
                    int slot = parseSlotNumber(params);
                    if (slot < 1) return "";
                    List<ProfileSnapshot> profiles = profileManager.listProfiles(player.getUniqueId());
                    if (slot > profiles.size()) return "";
                    return nullToEmpty(profiles.get(slot - 1).getProfileName());
                }
                return null; // Unknown placeholder — return null so PAPI knows it's not handled
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ProfileSnapshot resolveSnap(ProfileSnapshot existing, String activeId) {
        if (existing != null) return existing;
        if (activeId == null) return null;
        return profileManager.getProfile(activeId);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * Capitalizes the first letter of a string.
     * Returns empty string if value is null or empty.
     */
    private String capitalize(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.substring(0, 1).toUpperCase() + value.substring(1).toLowerCase();
    }

    /**
     * Parses the slot number from params like "profile1_name" → 1.
     */
    private int parseSlotNumber(String params) {
        try {
            // params = "profile1_name" → extract the digit(s) between "profile" and "_name"
            String digits = params.toLowerCase()
                    .replace("profile", "")
                    .replace("_name", "");
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Truncates a string to maxDisplayLength characters, appending "..." if truncated.
     * Returns the original string if maxDisplayLength is 0 or the string is shorter.
     *
     * @param value the string to truncate
     * @return truncated string with "..." if needed, or original string
     */
    private String truncate(String value) {
        if (value == null || value.isEmpty()) return "";
        if (maxDisplayLength <= 0 || value.length() <= maxDisplayLength) return value;

        // Truncate to (maxDisplayLength - 3) and append "..."
        return value.substring(0, Math.max(0, maxDisplayLength - 3)) + "...";
    }
}
