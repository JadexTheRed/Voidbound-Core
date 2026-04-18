package com.voidbound.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player enters a WorldGuard region.
 * This event is fired synchronously by voidbound-core's WorldGuard integration.
 */
public class RegionEnteredEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String regionId;

    /**
     * Creates a new RegionEnteredEvent.
     *
     * @param player the player who entered the region
     * @param regionId the ID of the region entered
     */
    public RegionEnteredEvent(Player player, String regionId) {
        this.player = player;
        this.regionId = regionId;
    }

    /**
     * Gets the player who entered the region.
     *
     * @return the player
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Gets the ID of the region that was entered.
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
