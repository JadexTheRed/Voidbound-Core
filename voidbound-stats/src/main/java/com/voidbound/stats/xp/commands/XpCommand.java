package com.voidbound.stats.xp.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.VoidboundProvider;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Handles the /xp command (player-facing XP commands).
 * Subcommands: check, cooldown.
 * Event commands moved to /event (EventCommand.java).
 */
public class XpCommand implements CommandExecutor, TabCompleter {
    private final Plugin            plugin;
    private final VoidboundProvider profileManager;

    /**
     * Constructs the /xp command handler.
     *
     * @param plugin the plugin instance
     * @param profileManager the profile manager
     */
    public XpCommand(Plugin plugin, VoidboundProvider profileManager) {
        this.plugin = plugin;
        this.profileManager = profileManager;
    }

    /** {@inheritDoc} */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String subcommand = args[0].toLowerCase();

        switch (subcommand) {
            case "check":
                return handleCheck(sender, args);
            case "cooldown":
                return handleCooldown(sender);
            default:
                sender.sendMessage(Colors.ERR + "Unknown subcommand. Use " + Colors.RESET + "/xp" + Colors.ERR + " for a list of commands.");
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(Colors.GOLD + "⚡ XP System Commands " + Colors.GOLD + "⚡");
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "/xp check [profile] " + Colors.RESET + "- Check your profile's XP");
        sender.sendMessage(Colors.HI + "/xp cooldown " + Colors.RESET + "- Check your XP cooldowns");
        sender.sendMessage("");
        sender.sendMessage(Colors.DIM + "Use " + Colors.HI + "/event" + Colors.DIM + " for XP events (training/player/staff)");
        if (sender.hasPermission("xp.admin")) {
            sender.sendMessage("");
            sender.sendMessage(Colors.DIM + "Use " + Colors.HI + "/vbadmin xp" + Colors.DIM + " for admin XP commands.");
        }
    }

    // ============================================================
    // CHECK - View own profile's XP
    // ============================================================
    private boolean handleCheck(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(Colors.ERR + "Only players can check their XP.");
            return true;
        }

        Player player = (Player) sender;
        String profileId;

        // If profile name provided, look it up; otherwise use active profile
        if (args.length >= 2) {
            String profileName = args[1];
            profileId = profileManager.getProfileByDisplayName(player.getUniqueId(), profileName);
            if (profileId == null) {
                player.sendMessage(Colors.ERR + "You don't have a profile named '" + Colors.HI + profileName + Colors.ERR + "'.");
                return true;
            }
        } else {
            profileId = profileManager.getActiveProfileId(player.getUniqueId());
            if (profileId == null) {
                player.sendMessage(Colors.ERR + "You don't have an active character profile.");
                return true;
            }
        }

        String finalProfileId = profileId;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                int xp = VoidboundAPI.getStorageService().getXP(finalProfileId);
                String profileName = profileManager.getProfile(finalProfileId).getProfileName();
                String activeId = profileManager.getActiveProfileId(player.getUniqueId());
                boolean isActive = finalProfileId.equals(activeId);

                Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(Colors.DIM + "Your character " + Colors.HI + profileName
                                + (isActive ? Colors.OK + " (active)" : "")
                                + Colors.DIM + " has " + Colors.HI + xp + " XP" + Colors.DIM + ".")
                );
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(Colors.ERR + "Failed to retrieve XP: " + e.getMessage())
                );
            }
        });

        return true;
    }

    // ============================================================
    // COOLDOWN - Check own cooldowns
    // ============================================================
    private boolean handleCooldown(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(Colors.ERR + "Only players can check their cooldowns.");
            return true;
        }

        Player player = (Player) sender;
        String profileId = profileManager.getActiveProfileId(player.getUniqueId());

        if (profileId == null) {
            player.sendMessage(Colors.ERR + "You don't have an active character profile.");
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                // Fetch all needed data from StorageService
                Map<String, Optional<Instant>> cooldowns = new java.util.HashMap<>();
                cooldowns.put("trainEv", VoidboundAPI.getStorageService().getCooldown(profileId, "trainEv"));
                cooldowns.put("playerEv", VoidboundAPI.getStorageService().getCooldown(profileId, "playerEv"));

                String profileName = profileManager.getProfile(profileId).getProfileName();
                int weeklyXp = VoidboundAPI.getStorageService().getWeeklyXP(profileId);
                int maxWeeklyXp = VoidboundAPI.getStorageService().getMaxWeeklyXp();
                java.time.ZonedDateTime nextReset = VoidboundAPI.getNextWeeklyResetTime();

                // Format for display
                List<String> formattedCooldowns = CooldownFormatter.formatCooldowns(
                        profileName, weeklyXp, maxWeeklyXp, nextReset, cooldowns);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    player.sendMessage("");
                    player.sendMessage(Colors.GOLD + "⚡ Your XP Cooldowns " + Colors.GOLD + "⚡");
                    player.sendMessage("");

                    for (String line : formattedCooldowns) {
                        player.sendMessage(line);
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(Colors.ERR + "Failed to retrieve cooldowns: " + e.getMessage())
                );
            }
        });

        return true;
    }

    // ============================================================
    // TAB COMPLETION
    // ============================================================
    /** {@inheritDoc} */
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {
            // Position 1: subcommands
            List<String> subcommands = Arrays.asList("check", "cooldown");
            return subcommands.stream()
                    .filter(sub -> sub.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2) {
            // Position 2: depends on subcommand
            String sub = args[0].toLowerCase();
            if (sub.equals("check")) {
                // Suggest player's own profile names
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    return profileManager.listProfiles(player.getUniqueId()).stream()
                            .map(snap -> snap.getProfileName())
                            .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
        }

        return suggestions;
    }

}
