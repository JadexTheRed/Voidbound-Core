package com.voidbound.stats.xp.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundAPI;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin clearxplog <player> <profile>
 *
 * Clears the XP log for a given profile.
 */
public class ClearXpLogHandler implements VBAdminHandler {

    private final Logger logger;

    public ClearXpLogHandler(Logger logger) {
        this.logger = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin clearxplog <player> <profile>");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        UUID uuid = target.getUniqueId();

        com.voidbound.api.ServiceLocator.get(com.voidbound.api.VoidboundProvider.class)
                .ifPresentOrElse(vp -> {
                    List<com.voidbound.api.ProfileSnapshot> profiles = vp.listProfiles(uuid);
                    String profileId = null;
                    for (com.voidbound.api.ProfileSnapshot snap : profiles) {
                        if (snap.getProfileName().equalsIgnoreCase(profileName)) {
                            profileId = snap.getProfileId();
                            break;
                        }
                    }

                    if (profileId == null) {
                        sender.sendMessage(Colors.ERR + "No profile named '" + Colors.HI + profileName + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
                        return;
                    }

                    try {
                        VoidboundAPI.getStorageService().clearXPLog(profileId);
                        sender.sendMessage(Colors.OK + "XP log cleared for " + Colors.HI + playerName + Colors.DIM + "/" + Colors.HI + profileName + Colors.OK + ".");
                        logger.info("[ClearXpLog] " + sender.getName() + " cleared XP log for " + profileId);
                    } catch (Exception e) {
                        sender.sendMessage(Colors.ERR + "Failed to clear XP log: " + e.getMessage());
                        logger.warning("Failed to clear XP log for " + profileId + ": " + e.getMessage());
                    }
                }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Suggest online player names
            return Bukkit.getOnlinePlayers().stream()
                    .map(p -> p.getName())
                    .filter(name -> name.toLowerCase().startsWith(args[0].toLowerCase()))
                    .sorted()
                    .toList();
        }

        if (args.length == 2) {
            // Suggest profile names for the specified player
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            return com.voidbound.api.ServiceLocator.get(com.voidbound.api.VoidboundProvider.class)
                    .map(vp -> vp.listProfiles(target.getUniqueId()).stream()
                            .map(com.voidbound.api.ProfileSnapshot::getProfileName)
                            .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                            .sorted()
                            .toList())
                    .orElse(Collections.emptyList());
        }

        return Collections.emptyList();
    }
}
