package com.voidbound.dice;

import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.mineacademy.chatcontrol.api.ChatControlAPI;
import org.mineacademy.chatcontrol.model.Channel;
import org.mineacademy.chatcontrol.model.db.PlayerCache;

/**
 * Integration with ChatControlRed for channel-aware dice roll broadcasting.
 * Broadcasts dice rolls to the player's current chat channel (Local, Global, Shout, etc.)
 * with automatic range filtering based on channel settings.
 */
public class ChatControlRedHook {

    private final VoidboundDice plugin;
    private final boolean enabled;

    public ChatControlRedHook(VoidboundDice plugin) {
        this.plugin = plugin;

        // Check if ChatControlRed is present
        boolean chatControlPresent;
        try {
            Class.forName("org.mineacademy.chatcontrol.api.ChatControlAPI");
            chatControlPresent = true;
            plugin.getLogger().info("ChatControlRed detected - channel integration enabled");
        } catch (ClassNotFoundException e) {
            chatControlPresent = false;
            plugin.getLogger().info("ChatControlRed not found - using proximity broadcast fallback");
        }
        this.enabled = chatControlPresent;
    }

    /**
     * Broadcast a dice roll message to the player's current chat channel.
     * Piggybacks off ChatControl's channel system to respect channel settings.
     * Falls back to proximity broadcast if ChatControl is unavailable.
     *
     * @param roller  The player who rolled
     * @param message The formatted roll message
     * @return true if broadcast succeeded
     */
    public boolean broadcastToChannel(Player roller, String message) {
        if (!enabled) {
            // ChatControl not available, use proximity fallback
            int defaultRange = plugin.getConfig().getInt("default-range", 20);
            broadcastProximity(roller, message, defaultRange);
            return true;
        }

        try {
            PlayerCache cache = ChatControlAPI.getCache(roller);
            if (cache == null) {
                // No cache, use proximity fallback
                int defaultRange = plugin.getConfig().getInt("default-range", 20);
                broadcastProximity(roller, message, defaultRange);
                return true;
            }

            Channel channel = cache.getWriteChannel();
            if (channel == null) {
                // No active channel, use proximity fallback
                int defaultRange = plugin.getConfig().getInt("default-range", 20);
                broadcastProximity(roller, message, defaultRange);
                return true;
            }

            // Send through ChatControl's channel system
            // This respects channel range, permissions, ignore lists, etc.
            channel.sendMessage(roller, message);
            return true;

        } catch (Exception e) {
            plugin.getLogger().warning("Failed to broadcast via ChatControl: " + e.getMessage());
            // Fallback to proximity on error
            int defaultRange = plugin.getConfig().getInt("default-range", 20);
            broadcastProximity(roller, message, defaultRange);
            return true;
        }
    }

    /**
     * Fallback: broadcast to all players within range.
     * Used when ChatControlRed is not available or when player has no active channel.
     *
     * @param roller  The player who rolled
     * @param message The formatted roll message
     * @param range   Block range for proximity
     */
    public void broadcastProximity(Player roller, String message, int range) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getWorld().equals(roller.getWorld())) {
                double distance = online.getLocation().distance(roller.getLocation());
                if (distance <= range) {
                    online.spigot().sendMessage(TextComponent.fromLegacyText(message));
                }
            }
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Check if the player is currently in an RP channel.
     * If ChatControlRed is not available, always returns true (allow rolling).
     *
     * @param player The player to check
     * @param rpChannels List of allowed RP channel names
     * @return true if player is in an RP channel or if ChatControlRed is not available
     */
    public boolean isInRPChannel(Player player, java.util.List<String> rpChannels) {
        if (!enabled) {
            // If ChatControlRed not available, allow rolling (proximity fallback)
            return true;
        }

        try {
            PlayerCache cache = ChatControlAPI.getCache(player);
            if (cache == null) {
                // No cache available, allow by default
                return true;
            }

            Channel channel = cache.getWriteChannel();
            if (channel == null) {
                // No active write channel, allow by default
                return true;
            }

            String channelName = channel.getName();

            // Check if current channel is in the RP channels list (case-insensitive)
            return rpChannels.stream()
                    .anyMatch(rpChannel -> rpChannel.equalsIgnoreCase(channelName));

        } catch (Exception e) {
            plugin.getLogger().warning("Failed to check RP channel for " + player.getName() + ": " + e.getMessage());
            // On error, allow by default to avoid blocking legitimate usage
            return true;
        }
    }

    /**
     * Get the player's current write channel name.
     * Returns null if ChatControlRed is not available or player has no active channel.
     *
     * @param player The player
     * @return Channel name or null
     */
    public String getCurrentChannelName(Player player) {
        if (!enabled) {
            return null;
        }

        try {
            PlayerCache cache = ChatControlAPI.getCache(player);
            if (cache == null) return null;

            Channel channel = cache.getWriteChannel();
            if (channel == null) return null;

            return channel.getName();
        } catch (Exception e) {
            return null;
        }
    }
}
