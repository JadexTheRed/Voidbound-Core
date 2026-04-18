package com.voidbound.stats.placeholders;

import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * PlaceholderAPI expansion for PRIME attributes.
 *
 * Placeholders:
 * - %prime_power% - Power attribute value
 * - %prime_reflex% - Reflex attribute value
 * - %prime_intuition% - Intuition attribute value
 * - %prime_mechanics% - Mechanics attribute value
 * - %prime_endurance% - Endurance attribute value
 * - %prime_total% - Sum of all 5 attributes
 * - %prime_overflow% - "true" if profile has overflow, "false" otherwise
 */
public class PrimePlaceholders extends PlaceholderExpansion {

    private final Plugin plugin;
    private final VoidboundProvider profileProvider;

    public PrimePlaceholders(Plugin plugin, VoidboundProvider profileProvider) {
        this.plugin = plugin;
        this.profileProvider = profileProvider;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "prime";
    }

    @Override
    public @NotNull String getAuthor() {
        return "VoidboundStats";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";

        // Get active profile
        String profileId = profileProvider.getActiveProfileId(player.getUniqueId());
        if (profileId == null) return "";

        // Get storage service
        StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
        if (storage == null) return "";

        try {
            PrimeAttributes prime = storage.getPRIME(profileId);

            switch (params.toLowerCase()) {
                case "power":
                    return String.valueOf(prime.get(PrimeAttribute.POWER));
                case "reflex":
                    return String.valueOf(prime.get(PrimeAttribute.REFLEX));
                case "intuition":
                    return String.valueOf(prime.get(PrimeAttribute.INTUITION));
                case "mechanics":
                    return String.valueOf(prime.get(PrimeAttribute.MECHANICS));
                case "endurance":
                    return String.valueOf(prime.get(PrimeAttribute.ENDURANCE));
                case "total":
                    int total = prime.get(PrimeAttribute.POWER)
                            + prime.get(PrimeAttribute.REFLEX)
                            + prime.get(PrimeAttribute.INTUITION)
                            + prime.get(PrimeAttribute.MECHANICS)
                            + prime.get(PrimeAttribute.ENDURANCE);
                    return String.valueOf(total);
                case "overflow":
                    return String.valueOf(prime.hasOverflow());
                default:
                    return "";
            }
        } catch (Exception e) {
            return "";
        }
    }
}
