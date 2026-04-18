package com.voidbound.core.listeners;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.core.impl.ProfileManagerImpl;
import com.voidbound.core.util.ProfileFormatter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;

/**
 * Handles shift+right-click on players to display their character info.
 * Mimics OpenRP's character info popup feature.
 */
public class CharacterInfoListener implements Listener {

    private final ProfileManagerImpl profileManager;

    public CharacterInfoListener(ProfileManagerImpl profileManager) {
        this.profileManager = profileManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player clicker = event.getPlayer();

        // Check if player is sneaking (holding shift)
        if (!clicker.isSneaking()) return;

        // Check if right-clicking another player
        if (!(event.getRightClicked() instanceof Player target)) return;

        // Don't show info for clicking yourself
        if (clicker.equals(target)) return;

        // Get target's active profile
        String profileId = profileManager.getActiveProfileId(target.getUniqueId());
        if (profileId == null) {
            clicker.sendMessage(Colors.DIM + target.getName() + " has no active character.");
            return;
        }

        ProfileSnapshot snap = profileManager.getProfile(profileId);
        if (snap == null) {
            clicker.sendMessage(Colors.DIM + "Could not load character info.");
            return;
        }

        // Display character info using shared formatter
        ProfileFormatter.sendProfileInfo(clicker, snap, target.getName());
    }

}
