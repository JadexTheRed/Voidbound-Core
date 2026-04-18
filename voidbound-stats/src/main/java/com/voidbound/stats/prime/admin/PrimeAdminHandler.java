package com.voidbound.stats.prime.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.PrimeAttribute;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * /vbadmin prime <reset|set> <player> <profile> [attribute] [value]
 *
 * Admin commands for managing manual PRIME values.
 * Only functional when VoidboundTraits plugin is NOT loaded.
 *
 * - reset: Sets all manual PRIME attributes to 0 for a profile
 * - set: Sets a specific attribute to a value (0-5)
 */
public class PrimeAdminHandler implements VBAdminHandler {

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        // Check prime.admin permission for PRIME admin operations
        if (!sender.hasPermission("prime.admin")) {
            sender.sendMessage(Colors.ERR + "You need the " + Colors.HI + "prime.admin" + Colors.ERR + " permission to manage PRIME attributes.");
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin prime <reset|set|resetoverflow> <player> <profile> [args]");
            return true;
        }

        String subcommand = args[0].toLowerCase();

        switch (subcommand) {
            case "reset" -> handleReset(sender, args);
            case "set" -> handleSet(sender, args);
            case "resetoverflow" -> handleResetOverflow(sender, args);
            default -> sender.sendMessage(Colors.ERR + "Usage: /vbadmin prime <reset|set|resetoverflow> <player> <profile> [args]");
        }

        return true;
    }

    private void handleReset(CommandSender sender, String[] args) {
        // Manual PRIME commands only work when traits plugin is NOT loaded
        if (ServiceLocator.get(TraitProvider.class).isPresent()) {
            sender.sendMessage(Colors.ERR + "Manual PRIME commands are disabled when VoidboundTraits is loaded.");
            sender.sendMessage(Colors.DIM + "PRIME attributes are computed from equipped traits.");
            return;
        }

        if (args.length < 3) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin prime reset <player> <profile>");
            return;
        }

        String playerName = args[1];
        String profileName = args[2];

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

                // Reset all attributes to 0
                for (PrimeAttribute attr : PrimeAttribute.values()) {
                    if (attr == PrimeAttribute.VARIABLE || attr == PrimeAttribute.ALL) continue;
                    storage.setManualPRIME(profileId, attr, 0);
                }
                storage.invalidatePRIMECache(profileId);

                sender.sendMessage(Colors.OK + "Reset all PRIME attributes to 0 for " + Colors.HI + playerName
                        + Colors.DIM + "/" + Colors.HI + profileName + Colors.OK + ".");

            } catch (SQLException e) {
                sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
            } catch (Exception e) {
                sender.sendMessage(Colors.ERR + "Error: " + e.getMessage());
            }
        }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));
    }

    private void handleSet(CommandSender sender, String[] args) {
        // Manual PRIME commands only work when traits plugin is NOT loaded
        if (ServiceLocator.get(TraitProvider.class).isPresent()) {
            sender.sendMessage(Colors.ERR + "Manual PRIME commands are disabled when VoidboundTraits is loaded.");
            sender.sendMessage(Colors.DIM + "PRIME attributes are computed from equipped traits.");
            return;
        }

        if (args.length < 5) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin prime set <player> <profile> <attribute> <value>");
            return;
        }

        String playerName = args[1];
        String profileName = args[2];
        String attrName = args[3];
        String valueStr = args[4];

        // Parse attribute
        PrimeAttribute attr;
        try {
            attr = PrimeAttribute.fromKey(attrName);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(Colors.ERR + "Unknown attribute: " + attrName);
            sender.sendMessage(Colors.DIM + "Valid: power, reflex, intuition, mechanics, endurance");
            return;
        }

        // Parse value
        int value;
        try {
            value = Integer.parseInt(valueStr);
        } catch (NumberFormatException e) {
            sender.sendMessage(Colors.ERR + "Invalid value: " + valueStr);
            return;
        }

        if (value < 0) {
            sender.sendMessage(Colors.ERR + "Value must be at least 0.");
            return;
        }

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

                storage.setManualPRIME(profileId, attr, value);
                storage.invalidatePRIMECache(profileId);

                sender.sendMessage(Colors.OK + "Set " + Colors.HI + attr.name() + Colors.OK + " to "
                        + Colors.HI + value + Colors.OK + " for " + Colors.HI + playerName
                        + Colors.DIM + "/" + Colors.HI + profileName + Colors.OK + ".");

            } catch (SQLException e) {
                sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
            } catch (Exception e) {
                sender.sendMessage(Colors.ERR + "Error: " + e.getMessage());
            }
        }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));
    }

    private void handleResetOverflow(CommandSender sender, String[] args) {
        // Overflow commands only work when traits plugin IS loaded
        if (ServiceLocator.get(TraitProvider.class).isEmpty()) {
            sender.sendMessage(Colors.ERR + "Overflow management requires VoidboundTraits plugin.");
            return;
        }

        if (args.length < 3) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin prime resetoverflow <player> <profile>");
            return;
        }

        String playerName = args[1];
        String profileName = args[2];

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

                storage.clearOverflow(profileId);

                sender.sendMessage(Colors.OK + "Reset all overflow assignments for " + Colors.HI + playerName
                        + Colors.DIM + "/" + Colors.HI + profileName + Colors.OK + ".");

            } catch (SQLException e) {
                sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
            } catch (Exception e) {
                sender.sendMessage(Colors.ERR + "Error: " + e.getMessage());
            }
        }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        // Show different subcommands based on traits plugin status
        boolean hasTraits = ServiceLocator.get(TraitProvider.class).isPresent();

        if (args.length == 1) {
            // Subcommands - show reset/set when traits NOT loaded, resetoverflow when traits IS loaded
            if (hasTraits) {
                return List.of("resetoverflow");
            } else {
                return List.of("reset", "set");
            }
        }

        if (args.length == 2) {
            // Player names
            return Bukkit.getOnlinePlayers().stream()
                    .map(p -> p.getName())
                    .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                    .sorted()
                    .toList();
        }

        if (args.length == 3) {
            // Profile names for the specified player
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            return ServiceLocator.get(VoidboundProvider.class)
                    .map(vp -> vp.listProfiles(target.getUniqueId()).stream()
                            .map(com.voidbound.api.ProfileSnapshot::getProfileName)
                            .filter(name -> name.toLowerCase().startsWith(args[2].toLowerCase()))
                            .sorted()
                            .toList())
                    .orElse(Collections.emptyList());
        }

        if (args.length == 4 && args[0].equalsIgnoreCase("set")) {
            // Attributes (only for set command)
            List<String> attrs = new ArrayList<>();
            for (PrimeAttribute attr : PrimeAttribute.values()) {
                if (attr == PrimeAttribute.VARIABLE || attr == PrimeAttribute.ALL) continue;
                String name = attr.name().toLowerCase();
                if (name.startsWith(args[3].toLowerCase())) {
                    attrs.add(name);
                }
            }
            return attrs;
        }

        // No tab completion for value (args.length == 5) - any number is allowed

        return Collections.emptyList();
    }
}
