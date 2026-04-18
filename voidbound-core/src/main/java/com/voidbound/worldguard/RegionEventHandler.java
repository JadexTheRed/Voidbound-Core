package com.voidbound.worldguard;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.session.MoveType;
import com.sk89q.worldguard.session.Session;
import com.sk89q.worldguard.session.handler.Handler;
import com.voidbound.api.event.RegionEnteredEvent;
import com.voidbound.api.event.RegionLeftEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Set;

/**
 * WorldGuard session handler that fires RegionEnteredEvent and RegionLeftEvent
 * when players cross region boundaries.
 *
 * This allows any Voidbound plugin to listen for region entry/exit without
 * needing to implement WorldGuard integration themselves.
 */
public class RegionEventHandler extends Handler {

    /**
     * Factory for creating RegionEventHandler instances.
     * Required by WorldGuard's SessionManager registration system.
     */
    public static class Factory extends Handler.Factory<RegionEventHandler> {
        @Override
        public RegionEventHandler create(Session session) {
            return new RegionEventHandler(session);
        }
    }

    /**
     * Creates a new RegionEventHandler.
     *
     * @param session the session this handler belongs to
     */
    public RegionEventHandler(Session session) {
        super(session);
    }

    /**
     * Called when a player crosses a region boundary.
     * Fires RegionEnteredEvent for entered regions and RegionLeftEvent for left regions.
     *
     * @param player the player
     * @param from the location moved from
     * @param to the location moved to
     * @param toSet the regions at the destination
     * @param entered the set of regions entered
     * @param exited the set of regions exited
     * @param moveType the type of movement
     * @return true to allow the move, false to cancel
     */
    @Override
    public boolean onCrossBoundary(LocalPlayer player, Location from, Location to,
                                   ApplicableRegionSet toSet,
                                   Set<ProtectedRegion> entered, Set<ProtectedRegion> exited,
                                   MoveType moveType) {

        // Get the Bukkit player
        Player bukkitPlayer = Bukkit.getPlayer(player.getUniqueId());
        if (bukkitPlayer == null || !bukkitPlayer.isOnline()) {
            return true;
        }

        // Fire RegionEnteredEvent for each entered region
        for (ProtectedRegion region : entered) {
            RegionEnteredEvent event = new RegionEnteredEvent(bukkitPlayer, region.getId());
            Bukkit.getPluginManager().callEvent(event);
        }

        // Fire RegionLeftEvent for each exited region
        for (ProtectedRegion region : exited) {
            RegionLeftEvent event = new RegionLeftEvent(bukkitPlayer, region.getId());
            Bukkit.getPluginManager().callEvent(event);
        }

        return true; // Always allow movement
    }
}
