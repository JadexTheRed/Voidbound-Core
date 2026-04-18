package com.voidbound.core.util;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Utility for formatting and displaying profile lists.
 * Single source of truth for profile list display.
 */
public final class ProfileListFormatter {

    /**
     * Sends formatted profile list to a sender.
     *
     * @param sender    The command sender to display the list to
     * @param profiles  List of profiles to display
     * @param activeId  The currently active profile ID (can be null)
     * @param ownerName The name of the player who owns these profiles (for header)
     * @param prefix    Command prefix to use in messages
     */
    public static void sendProfileList(CommandSender sender, List<ProfileSnapshot> profiles,
                                       String activeId, String ownerName, String prefix) {
        if (profiles.isEmpty()) {
            sender.sendMessage(prefix + Colors.DIM + ownerName + " has no profiles.");
            return;
        }

        sender.sendMessage(prefix + Colors.HI + ownerName + "'s profiles:");
        for (ProfileSnapshot snap : profiles) {
            boolean isActive = activeId != null && snap.getProfileId().equals(activeId);
            String marker = isActive ? Colors.OK + "► " : Colors.DIM + "  ";
            String charInfo = snap.getCharname().isEmpty() ? "" : Colors.DIM + " [" + snap.getCharname() + "]";
            sender.sendMessage(marker + Colors.HI + snap.getProfileName() + charInfo);
        }
    }

    // Prevent instantiation
    private ProfileListFormatter() {
        throw new UnsupportedOperationException("Utility class");
    }
}
