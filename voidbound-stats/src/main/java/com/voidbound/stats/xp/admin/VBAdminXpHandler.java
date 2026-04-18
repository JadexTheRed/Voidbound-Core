package com.voidbound.stats.xp.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.stats.xp.commands.CooldownFormatter;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Handles /vbadmin xp subcommands (admin-only XP management).
 * Subcommands: check, add, set, reset, cooldown check/reset, log, clearlog.
 */
public class VBAdminXpHandler implements VBAdminHandler {
    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final Plugin plugin;
    private final VoidboundProvider profileManager;

    // Delegated handlers
    private final VBAdminHandler xpLogHandler;
    private final VBAdminHandler clearXpLogHandler;

    public VBAdminXpHandler(Plugin plugin, VoidboundProvider profileManager,
                            VBAdminHandler xpLogHandler, VBAdminHandler clearXpLogHandler) {
        this.plugin = plugin;
        this.profileManager = profileManager;
        this.xpLogHandler = xpLogHandler;
        this.clearXpLogHandler = clearXpLogHandler;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        // Check xp.admin permission for all XP admin operations
        if (!sender.hasPermission("xp.admin")) {
            sender.sendMessage(PREFIX + Colors.ERR + "You need the " + Colors.HI + "xp.admin" + Colors.ERR + " permission to manage XP.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String subcommand = args[0].toLowerCase();

        switch (subcommand) {
            case "check":
                return handleCheck(sender, args);
            case "set":
                return handleSet(sender, args);
            case "add":
                return handleAdd(sender, args);
            case "reset":
                return handleReset(sender, args);
            case "cooldown":
                return handleCooldown(sender, args);
            case "log":
                // Delegate to XpLogHandler with remaining args
                return xpLogHandler.execute(sender, Arrays.copyOfRange(args, 1, args.length));
            case "clearlog":
                // Delegate to ClearXpLogHandler with remaining args
                return clearXpLogHandler.execute(sender, Arrays.copyOfRange(args, 1, args.length));
            default:
                sender.sendMessage(PREFIX + Colors.ERR + "Unknown subcommand. Use " + Colors.HI + "/vbadmin xp" + Colors.ERR + " for help.");
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(Colors.GOLD + "⚡ VBAdmin XP Commands " + Colors.GOLD + "⚡");
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "/vbadmin xp check <player> <profile> " + Colors.RESET + "- Check profile XP");
        sender.sendMessage(Colors.HI + "/vbadmin xp add <player> <profile> <amount> <reason> " + Colors.RESET + "- Add XP");
        sender.sendMessage(Colors.HI + "/vbadmin xp set <player> <profile> <amount> <reason> " + Colors.RESET + "- Set XP");
        sender.sendMessage(Colors.HI + "/vbadmin xp reset <player> <profile> <reason> " + Colors.RESET + "- Reset XP to 0");
        sender.sendMessage(Colors.HI + "/vbadmin xp log <player> <profile> [page] " + Colors.RESET + "- View XP log");
        sender.sendMessage(Colors.HI + "/vbadmin xp clearlog <player> <profile> " + Colors.RESET + "- Clear XP log");
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "/vbadmin xp cooldown check <player> <profile> " + Colors.RESET + "- Check cooldowns");
        sender.sendMessage(Colors.HI + "/vbadmin xp cooldown reset <type> <player> <profile> <reason> " + Colors.RESET + "- Reset cooldown");
        sender.sendMessage("");
    }

    // ============================================================
    // CHECK - View XP for a specific profile
    // ============================================================
    private boolean handleCheck(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp check <player> <profile>");
            return true;
        }

        String playerName = args[1];
        String profileName = args[2];

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                int xp = VoidboundAPI.getStorageService().getXP(profileId);
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(PREFIX + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.DIM + " has " + Colors.HI + xp + " XP" + Colors.DIM + ".")
                );
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(PREFIX + Colors.ERR + "Failed to retrieve XP: " + e.getMessage())
                );
            }
        });

        return true;
    }

    // ============================================================
    // SET - Set player XP to specific amount
    // ============================================================
    private boolean handleSet(CommandSender sender, String[] args) {
        if (args.length < 5) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp set <player> <profile> <amount> <reason>");
            return true;
        }

        String playerName = args[1];
        String profileName = args[2];
        String amountStr = args[3];
        String reason = String.join(" ", Arrays.copyOfRange(args, 4, args.length));

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        int amount;
        try {
            amount = Integer.parseInt(amountStr);
        } catch (NumberFormatException e) {
            sender.sendMessage(PREFIX + Colors.ERR + "Invalid amount. Please enter a valid number.");
            return true;
        }

        if (amount < 0) {
            sender.sendMessage(PREFIX + Colors.ERR + "Amount must be 0 or greater.");
            return true;
        }

        String staffName = sender.getName();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                VoidboundAPI.getStorageService().setXP(profileId, amount, reason, staffName);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(PREFIX + Colors.OK + "Set " + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.OK + " XP to " + Colors.HI + amount + Colors.OK + ". Reason: " + Colors.DIM + reason);
                    if (target.isOnline()) {
                        target.getPlayer().sendMessage(Colors.OK + "Your character " + Colors.HI + profileName + Colors.OK + "'s XP has been set to " + Colors.HI + amount + Colors.OK + " by an administrator.");
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(PREFIX + Colors.ERR + e.getMessage()));
            }
        });

        return true;
    }

    // ============================================================
    // ADD - Add XP to player (no cooldown)
    // ============================================================
    private boolean handleAdd(CommandSender sender, String[] args) {
        if (args.length < 5) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp add <player> <profile> <amount> <reason>");
            return true;
        }

        String playerName = args[1];
        String profileName = args[2];
        String amountStr = args[3];
        String reason = String.join(" ", Arrays.copyOfRange(args, 4, args.length));

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        int amount;
        try {
            amount = Integer.parseInt(amountStr);
        } catch (NumberFormatException e) {
            sender.sendMessage(PREFIX + Colors.ERR + "Invalid amount. Please enter a valid number.");
            return true;
        }

        if (amount < 0) {
            sender.sendMessage(PREFIX + Colors.ERR + "Amount must be 0 or greater.");
            return true;
        }

        String staffName = sender.getName();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                VoidboundAPI.getStorageService().addXP(profileId, amount, "ADD", reason, staffName);
                int newTotal = VoidboundAPI.getStorageService().getXP(profileId);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(PREFIX + Colors.OK + "Added " + Colors.HI + amount + " XP" + Colors.OK + " to " + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.OK + ". New total: " + Colors.HI + newTotal + Colors.OK + ". Reason: " + Colors.DIM + reason);
                    if (target.isOnline()) {
                        target.getPlayer().sendMessage(Colors.OK + "Your character " + Colors.HI + profileName + Colors.OK + " has received " + Colors.HI + amount + " XP" + Colors.OK + " from an administrator.");
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(PREFIX + Colors.ERR + e.getMessage()));
            }
        });

        return true;
    }

    // ============================================================
    // RESET - Reset player XP to 0
    // ============================================================
    private boolean handleReset(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp reset <player> <profile> <reason>");
            return true;
        }

        String playerName = args[1];
        String profileName = args[2];
        String reason = String.join(" ", Arrays.copyOfRange(args, 3, args.length));

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        String staffName = sender.getName();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                VoidboundAPI.getStorageService().resetXP(profileId, reason, staffName);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(PREFIX + Colors.OK + "Reset " + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.OK + " XP to 0. Reason: " + Colors.DIM + reason);
                    if (target.isOnline()) {
                        target.getPlayer().sendMessage(Colors.OK + "Your character " + Colors.HI + profileName + Colors.OK + "'s XP has been reset to 0 by an administrator.");
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(PREFIX + Colors.ERR + "Failed to reset XP: " + e.getMessage())
                );
            }
        });

        return true;
    }


    // ============================================================
    // COOLDOWN - Check or reset cooldowns
    // ============================================================
    private boolean handleCooldown(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp cooldown <check|reset> ...");
            return true;
        }

        String action = args[1].toLowerCase();

        if (action.equals("check")) {
            return handleCooldownCheck(sender, args);
        } else if (action.equals("reset")) {
            return handleCooldownReset(sender, args);
        } else {
            sender.sendMessage(PREFIX + Colors.ERR + "Unknown cooldown action. Use 'check' or 'reset'.");
            return true;
        }
    }

    private boolean handleCooldownCheck(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp cooldown check <player> <profile>");
            return true;
        }

        String playerName = args[2];
        String profileName = args[3];

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Map<String, Optional<Instant>> cooldowns = new java.util.HashMap<>();
                cooldowns.put("trainEv", VoidboundAPI.getStorageService().getCooldown(profileId, "trainEv"));
                cooldowns.put("playerEv", VoidboundAPI.getStorageService().getCooldown(profileId, "playerEv"));

                int weeklyXp = VoidboundAPI.getStorageService().getWeeklyXP(profileId);
                int maxWeeklyXp = VoidboundAPI.getStorageService().getMaxWeeklyXp();
                java.time.ZonedDateTime nextReset = VoidboundAPI.getNextWeeklyResetTime();

                List<String> formattedCooldowns = CooldownFormatter.formatCooldowns(
                        profileName, weeklyXp, maxWeeklyXp, nextReset, cooldowns);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage("");
                    sender.sendMessage(Colors.GOLD + "⚡ Cooldown Status for " + Colors.HI + target.getName() + Colors.GOLD + " / " + Colors.HI + profileName + Colors.GOLD + " ⚡");
                    sender.sendMessage("");

                    for (String line : formattedCooldowns) {
                        sender.sendMessage(line);
                    }

                    sender.sendMessage("");
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(PREFIX + Colors.ERR + "Failed to retrieve cooldowns: " + e.getMessage())
                );
            }
        });

        return true;
    }

    private boolean handleCooldownReset(CommandSender sender, String[] args) {
        if (args.length < 6) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin xp cooldown reset <type> <player> <profile> <reason>");
            sender.sendMessage(PREFIX + Colors.DIM + "Types: train, player, daily, all");
            return true;
        }

        String type = args[2].toLowerCase();
        String playerName = args[3];
        String profileName = args[4];
        String reason = String.join(" ", Arrays.copyOfRange(args, 5, args.length));

        if (!type.equals("train") && !type.equals("player") && !type.equals("daily") && !type.equals("all")) {
            sender.sendMessage(PREFIX + Colors.ERR + "Invalid cooldown type. Use: train, player, daily, or all");
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        String profileId = profileManager.getProfileByDisplayName(target.getUniqueId(), profileName);

        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Profile " + Colors.HI + profileName + Colors.ERR + " not found for " + Colors.HI + target.getName() + Colors.ERR + ".");
            return true;
        }

        String staffName = sender.getName();

        String displayName = CooldownFormatter.getCooldownDisplayName(type);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                // Map cooldown type names to database keys
                String cooldownKey;
                switch (type) {
                    case "train":  cooldownKey = "trainEv"; break;
                    case "player": cooldownKey = "playerEv"; break;
                    case "daily":  cooldownKey = "daily_standard"; break;
                    case "all":
                        // Reset all cooldowns
                        VoidboundAPI.getStorageService().resetCooldown(profileId, "trainEv", reason, staffName);
                        VoidboundAPI.getStorageService().resetCooldown(profileId, "playerEv", reason, staffName);
                        VoidboundAPI.getStorageService().resetCooldown(profileId, "daily_standard", reason, staffName);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            sender.sendMessage(PREFIX + Colors.OK + "Reset " + Colors.HI + displayName + Colors.OK + " for " + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.OK + ". Reason: " + Colors.DIM + reason);
                            if (target.isOnline()) {
                                target.getPlayer().sendMessage(Colors.OK + "Your " + Colors.HI + displayName + Colors.OK + " have been reset by an administrator.");
                            }
                        });
                        return;
                    default:
                        Bukkit.getScheduler().runTask(plugin, () ->
                                sender.sendMessage(PREFIX + Colors.ERR + "Invalid cooldown type: " + type)
                        );
                        return;
                }

                VoidboundAPI.getStorageService().resetCooldown(profileId, cooldownKey, reason, staffName);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(PREFIX + Colors.OK + "Reset " + Colors.HI + displayName + Colors.OK + " for " + Colors.HI + target.getName() + "'s" + Colors.DIM + " character " + Colors.HI + profileName + Colors.OK + ". Reason: " + Colors.DIM + reason);
                    if (target.isOnline()) {
                        target.getPlayer().sendMessage(Colors.OK + "Your " + Colors.HI + displayName + Colors.OK + " has been reset by an administrator.");
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(PREFIX + Colors.ERR + "Failed to reset cooldown: " + e.getMessage())
                );
            }
        });

        return true;
    }

    // ============================================================
    // TAB COMPLETION
    // ============================================================
    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {
            // Subcommands
            List<String> subcommands = Arrays.asList("check", "add", "set", "reset", "log", "clearlog", "cooldown");
            return subcommands.stream()
                    .filter(sub -> sub.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("check") || sub.equals("add") || sub.equals("set") || sub.equals("reset") || sub.equals("log") || sub.equals("clearlog")) {
                // Player names
                return Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName)
                        .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList());
            } else if (sub.equals("cooldown")) {
                List<String> actions = Arrays.asList("check", "reset");
                return actions.stream()
                        .filter(a -> a.startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList());
            }
        }

        if (args.length == 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("check") || sub.equals("add") || sub.equals("set") || sub.equals("reset") || sub.equals("log") || sub.equals("clearlog")) {
                // Profile names for player in args[1]
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                return profileManager.listProfiles(target.getUniqueId()).stream()
                        .map(p -> p.getProfileName())
                        .filter(name -> name.toLowerCase().startsWith(args[2].toLowerCase()))
                        .collect(Collectors.toList());
            } else if (sub.equals("cooldown")) {
                String action = args[1].toLowerCase();
                if (action.equals("check")) {
                    // Player names
                    return Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(name -> name.toLowerCase().startsWith(args[2].toLowerCase()))
                            .collect(Collectors.toList());
                } else if (action.equals("reset")) {
                    // Cooldown types
                    List<String> types = Arrays.asList("train", "player", "daily", "all");
                    return types.stream()
                            .filter(t -> t.startsWith(args[2].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
        }

        if (args.length == 4) {
            String sub = args[0].toLowerCase();
            if (sub.equals("add") || sub.equals("set")) {
                return List.of("<amount>");
            } else if (sub.equals("reset")) {
                return List.of("<reason>");
            } else if (sub.equals("log")) {
                return List.of("[page]");
            } else if (sub.equals("cooldown")) {
                String action = args[1].toLowerCase();
                if (action.equals("check")) {
                    // Profile names
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
                    return profileManager.listProfiles(target.getUniqueId()).stream()
                            .map(p -> p.getProfileName())
                            .filter(name -> name.toLowerCase().startsWith(args[3].toLowerCase()))
                            .collect(Collectors.toList());
                } else if (action.equals("reset")) {
                    // Player names
                    return Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(name -> name.toLowerCase().startsWith(args[3].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
        }

        if (args.length == 5) {
            String sub = args[0].toLowerCase();
            if (sub.equals("add") || sub.equals("set")) {
                return List.of("<reason>");
            } else if (sub.equals("cooldown") && args[1].equalsIgnoreCase("reset")) {
                // Profile names for player in args[3]
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[3]);
                return profileManager.listProfiles(target.getUniqueId()).stream()
                        .map(p -> p.getProfileName())
                        .filter(name -> name.toLowerCase().startsWith(args[4].toLowerCase()))
                        .collect(Collectors.toList());
            }
        }

        if (args.length == 6) {
            String sub = args[0].toLowerCase();
            if (sub.equals("cooldown") && args[1].equalsIgnoreCase("reset")) {
                return List.of("<reason>");
            }
        }

        return suggestions;
    }

}
