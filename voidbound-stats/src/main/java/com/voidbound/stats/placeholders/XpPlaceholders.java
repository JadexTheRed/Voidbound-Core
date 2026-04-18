package com.voidbound.stats.placeholders;

import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.VoidboundProvider;
import org.bukkit.plugin.java.JavaPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PAPI expansion for VoidboundCore XP data.
 *
 * Identifier: skriptxp (matches the existing Skript placeholder name)
 *
 * Placeholders:
 *   %skriptxp_value% — XP total for the player's active profile
 */
public class XpPlaceholders extends PlaceholderExpansion {

    private final JavaPlugin         plugin;
    private final VoidboundProvider  profileManager;

    /**
     * Constructs the PAPI expansion for XP data.
     *
     * @param plugin the owning plugin instance
     * @param profileManager the profile manager (to resolve active profile)
     */
    public XpPlaceholders(JavaPlugin plugin, VoidboundProvider profileManager) {
        this.plugin = plugin;
        this.profileManager = profileManager;
    }

    // -------------------------------------------------------------------------
    // PlaceholderExpansion metadata
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public @NotNull String getIdentifier() {
        return "skriptxp";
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

    /** {@inheritDoc} */
    @Override
    public boolean persist() {
        return true;
    }

    // -------------------------------------------------------------------------
    // Placeholder resolution
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public @Nullable String onPlaceholderRequest(Player player, @NotNull String identifier) {
        if (player == null) {
            return null;
        }

        if (identifier.equals("value")) {
            String activeProfileId = profileManager.getActiveProfileId(player.getUniqueId());
            if (activeProfileId == null) {
                return "0";
            }
            try {
                int xp = VoidboundAPI.getStorageService().getXP(activeProfileId);
                return String.valueOf(xp);
            } catch (Exception e) {
                return "0";
            }
        }

        return null; // Unknown placeholder
    }
}
