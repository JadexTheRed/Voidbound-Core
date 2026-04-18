package com.voidbound.stats.hp.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminHandler;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin sethp <player> <profile> <amount>
 *
 * Sets HP on a specific profile (admin-only, ignores thresholds).
 */
public class SetHpHandler implements VBAdminHandler {

    private final Logger logger;

    public SetHpHandler(Logger logger) {
        this.logger = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        // Check hp.admin permission for HP admin operations
        if (!sender.hasPermission("hp.admin")) {
            sender.sendMessage(Colors.ERR + "You need the " + Colors.HI + "hp.admin" + Colors.ERR + " permission to manage HP.");
            return true;
        }

        if (args.length < 3) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin sethp <player> <profile> <amount>");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(Colors.ERR + "Invalid amount: " + Colors.HI + args[2]);
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        UUID uuid = target.getUniqueId();

        com.voidbound.api.ServiceLocator.get(com.voidbound.api.VoidboundProvider.class)
                .ifPresentOrElse(vp -> {
                    try {
                        // Resolve profile by name
                        String profileId = vp.getProfileByDisplayName(uuid, profileName);
                        if (profileId == null) {
                            sender.sendMessage(Colors.ERR + "No profile named '" + Colors.HI + profileName + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
                            return;
                        }

                        StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                        if (storage == null) {
                            sender.sendMessage(Colors.ERR + "Storage unavailable.");
                            return;
                        }

                        int result = storage.setHP(profileId, amount);
                        if (result < 0) {
                            sender.sendMessage(Colors.ERR + "Failed to set HP — profile not found.");
                            return;
                        }

                        sender.sendMessage(Colors.OK + "Set HP for " + Colors.HI + playerName + Colors.DIM + "/" + Colors.HI + profileName + Colors.OK + " to " + Colors.HI + result + Colors.OK + ".");
                        logger.info("[SetHp] " + sender.getName() + " set HP for " + profileId + " to " + result);
                    } catch (Exception e) {
                        sender.sendMessage(Colors.ERR + "Error: " + e.getMessage());
                        logger.warning("[SetHp] Error: " + e.getMessage());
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

        if (args.length == 3) {
            return List.of("<amount>");
        }

        return Collections.emptyList();
    }
}
