package com.voidbound.stats.prime.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * /vbadmin checkprime <player> <profile>
 *
 * Admin command to view PRIME attributes for any player's profile.
 * Shows base attributes and overflow status.
 */
public class CheckPrimeHandler implements VBAdminHandler {

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        // Check prime.admin permission for viewing PRIME attributes
        if (!sender.hasPermission("prime.admin")) {
            sender.sendMessage(Colors.ERR + "You need the " + Colors.HI + "prime.admin" + Colors.ERR + " permission to view PRIME attributes.");
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin checkprime <player> <profile>");
            return true;
        }

        String playerName = args[0];
        String profileName = args[1];

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        UUID uuid = target.getUniqueId();

        ServiceLocator.get(VoidboundProvider.class).ifPresentOrElse(vp -> {
            try {
                // Resolve profile by name
                String profileId = vp.getProfileByDisplayName(uuid, profileName);
                if (profileId == null) {
                    sender.sendMessage(Colors.ERR + "No profile named '" + Colors.HI + profileName
                            + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
                    return;
                }

                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) {
                    sender.sendMessage(Colors.ERR + "Storage unavailable.");
                    return;
                }

                // Compute PRIME attributes
                PrimeAttributes prime = storage.computePRIME(profileId);

                // Display header
                sender.sendMessage("");
                sender.sendMessage(Colors.HI + "PRIME Attributes: " + Colors.RESET + playerName
                        + Colors.DIM + "/" + Colors.RESET + profileName);
                sender.sendMessage("");

                // Display each attribute (skip VARIABLE and ALL)
                for (PrimeAttribute attr : PrimeAttribute.values()) {
                    if (attr == PrimeAttribute.VARIABLE || attr == PrimeAttribute.ALL) continue;
                    int value = prime.get(attr);
                    sender.sendMessage(Colors.DIM + " " + attr.name() + ": " + Colors.RESET + value);
                }

                // Display overflow status
                if (prime.hasOverflow()) {
                    sender.sendMessage("");
                    sender.sendMessage(Colors.GOLD + " ⚠ Overflow: " + Colors.DIM + "Profile has unassigned overflow points");
                    sender.sendMessage(Colors.DIM + "   Player can use " + Colors.HI + "/prime overflow"
                            + Colors.DIM + " to reassign excess points");
                }

            } catch (SQLException e) {
                sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
            } catch (Exception e) {
                sender.sendMessage(Colors.ERR + "Error: " + e.getMessage());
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
            return ServiceLocator.get(VoidboundProvider.class)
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
