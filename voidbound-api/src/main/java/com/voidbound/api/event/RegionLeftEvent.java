package com.voidbound.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player leaves a WorldGuard region.
 * This event is fired synchronously by voidbound-core's WorldGuard integration.
 */
public class RegionLeftEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String regionId;

    /**
     * Creates a new RegionLeftEvent.
     *
     * @param player the player who left the region
     * @param regionId the ID of the region left
     */
    public RegionLeftEvent(Player player, String regionId) {
        this.player = player;
        this.regionId = regionId;
    }

    /**
     * Gets the player who left the region.
     *
     * @return the player
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Gets the ID of the region that was left.
     *
     * @return the region ID
     */
    public String getRegionId() {
        return regionId;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
