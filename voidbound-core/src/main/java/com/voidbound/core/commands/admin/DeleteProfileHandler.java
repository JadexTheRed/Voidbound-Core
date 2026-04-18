package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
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
 * /vbadmin deleteprofile <player> <profile_name>
 *
 * Deletes the specified profile for the given player.
 * If the deleted profile was active, automatically switches to another profile or sets to null.
 * Cascade-deletes all trait data and removes player from any active training session.
 */
public class DeleteProfileHandler implements VBAdminHandler {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final ProfileManagerImpl profileManager;
    private final Logger             logger;

    public DeleteProfileHandler(ProfileManagerImpl profileManager, Logger logger) {
        this.profileManager = profileManager;
        this.logger         = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + Colors.DIM + "Usage: /vbadmin deleteprofile <player> <profile_name>");
            return true;
        }

        UUID targetUuid = resolveUuid(args[0]);
        if (targetUuid == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Player not found: " + args[0]);
            return true;
        }

        String profileName = args[1];

        // Resolve profile name to profile ID
        String profileId = profileManager.getProfileByDisplayName(targetUuid, profileName);
        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile not found: " + profileName);
            return true;
        }

        ProfileSnapshot snap = profileManager.getProfile(profileId);
        if (snap == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile not found: " + profileName);
            return true;
        }

        try {
            profileManager.deleteProfile(profileId);
            sender.sendMessage(PREFIX + Colors.OK + "Deleted profile " + Colors.HI + snap.getProfileName()
                    + Colors.OK + " for " + Colors.HI + args[0]);

            // Check if any profiles remain - if not, create a default one
            List<ProfileSnapshot> remaining = profileManager.listProfiles(targetUuid);
            if (remaining.isEmpty()) {
                try {
                    ProfileSnapshot defaultProfile = profileManager.createProfile(targetUuid, "default", "", "");
                    sender.sendMessage(PREFIX + Colors.DIM + "Created default profile automatically (player had no profiles remaining)");

                    // Notify online player
                    Player online = Bukkit.getPlayer(targetUuid);
                    if (online != null) {
                        online.sendMessage(PREFIX + Colors.DIM + "Your profile " + Colors.HI + snap.getProfileName()
                                + Colors.DIM + " was deleted by an admin.");
                        online.sendMessage(PREFIX + Colors.OK + "A new default profile was created for you.");
                    }
                } catch (Exception e) {
                    logger.warning("[VBAdmin] Failed to create default profile: " + e.getMessage());
                    sender.sendMessage(PREFIX + Colors.ERR + "Warning: Failed to create default profile!");
                }
            } else {
                // Player has other profiles - notify if online
                Player online = Bukkit.getPlayer(targetUuid);
                if (online != null) {
                    online.sendMessage(PREFIX + Colors.DIM + "Your profile " + Colors.HI + snap.getProfileName()
                            + Colors.DIM + " was deleted by an admin.");
                    String newActive = profileManager.getActiveProfileId(targetUuid);
                    if (newActive != null) {
                        ProfileSnapshot newSnap = profileManager.getProfile(newActive);
                        if (newSnap != null) {
                            online.sendMessage(PREFIX + Colors.DIM + "Switched to profile: " + Colors.HI + newSnap.getProfileName());
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.warning("[VBAdmin] deleteProfile error: " + e.getMessage());
            sender.sendMessage(PREFIX + Colors.ERR + "An error occurred while deleting the profile.");
        }
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Tab complete player names
            String input = args[0].toLowerCase();
            List<String> names = new java.util.ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(input)) names.add(p.getName());
            }
            return names;
        }
        if (args.length == 2) {
            // Tab complete profile names for the specified player
            UUID uuid = resolveUuid(args[0]);
            if (uuid != null) {
                List<ProfileSnapshot> profiles = profileManager.listProfiles(uuid);
                return profiles.stream()
                        .map(ProfileSnapshot::getProfileName)
                        .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                        .toList();
            }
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
