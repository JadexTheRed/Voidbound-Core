package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.core.impl.ProfileManagerImpl;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin renameprofile <player> <profile> <new_name>
 *
 * Renames the display name of a specific profile.
 */
public class RenameProfileHandler implements VBAdminHandler {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final ProfileManagerImpl profileManager;
    private final Logger             logger;

    public RenameProfileHandler(ProfileManagerImpl profileManager, Logger logger) {
        this.profileManager = profileManager;
        this.logger         = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(PREFIX + Colors.DIM + "Usage: /vbadmin renameprofile <player> <profile> <new_name>");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];
        String newName     = args[2];

        UUID targetUuid = resolveUuid(playerName);
        if (targetUuid == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Player not found: " + playerName);
            return true;
        }

        // Resolve profile ID by name
        String profileId = profileManager.getProfileByDisplayName(targetUuid, profileName);
        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "No profile named '" + Colors.HI + profileName
                    + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
            return true;
        }

        try {
            profileManager.renameProfile(profileId, newName);
            sender.sendMessage(PREFIX + Colors.OK + "Profile " + Colors.HI + profileName + Colors.OK + " for "
                    + Colors.HI + playerName + Colors.OK + " renamed to " + Colors.HI + newName + Colors.OK + ".");
        } catch (Exception e) {
            logger.warning("[VBAdmin] renameProfile error: " + e.getMessage());
            sender.sendMessage(PREFIX + Colors.ERR + "An error occurred while renaming the profile.");
        }
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Suggest online player names
            String input = args[0].toLowerCase();
            List<String> names = new java.util.ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(input)) names.add(p.getName());
            }
            return names;
        }

        if (args.length == 2) {
            // Suggest profile names for the specified player
            UUID targetUuid = resolveUuid(args[0]);
            if (targetUuid == null) return List.of();

            return profileManager.listProfiles(targetUuid).stream()
                    .map(com.voidbound.api.ProfileSnapshot::getProfileName)
                    .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                    .sorted()
                    .toList();
        }

        if (args.length == 3) {
            return List.of("<new_name>");
        }

        return List.of();
    }

    private UUID resolveUuid(String name) {
        Player online = Bukkit.getPlayer(name);
        if (online != null) return online.getUniqueId();
        @SuppressWarnings("deprecation")
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        if (offline.hasPlayedBefore()) return offline.getUniqueId();
        return null;
    }
}
