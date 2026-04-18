package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.core.impl.ProfileManagerImpl;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin resetprofile <player> <profile>
 *
 * Resets a specific profile to defaults.
 * Clears all traits, origins, and cooldowns for the profile.
 */
public class ResetProfileHandler implements VBAdminHandler {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final Plugin             plugin;
    private final ProfileManagerImpl profileManager;
    private final Logger             logger;

    public ResetProfileHandler(Plugin plugin, ProfileManagerImpl profileManager, Logger logger) {
        this.plugin         = plugin;
        this.profileManager = profileManager;
        this.logger         = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + Colors.DIM + "Usage: /vbadmin resetprofile <player> <profile>");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];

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

        ProfileSnapshot snap = profileManager.getProfile(profileId);
        if (snap == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Could not load profile data.");
            return true;
        }

        try {
            // Reset profile clears origin, so HP should be 0
            profileManager.resetProfile(profileId, 0);
            sender.sendMessage(PREFIX + Colors.OK + "Profile " + Colors.HI + profileName + Colors.OK + " for "
                    + Colors.HI + playerName + Colors.OK + " reset. All traits, origins, and cooldowns cleared.");
        } catch (Exception e) {
            logger.warning("[VBAdmin] resetProfile error: " + e.getMessage());
            sender.sendMessage(PREFIX + Colors.ERR + "An error occurred while resetting the profile.");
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
                    .map(ProfileSnapshot::getProfileName)
                    .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                    .sorted()
                    .toList();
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
