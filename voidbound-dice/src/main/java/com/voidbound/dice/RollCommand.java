package com.voidbound.dice;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /roll command for dice rolling with attribute and standard dice formats.
 *
 * Formats:
 *   /roll power [adv/dis N] [vs DC]  - Attribute roll with PRIME modifier
 *   /roll 2d10+5 [adv/dis N]          - Standard dice roll
 */
public class RollCommand implements CommandExecutor, TabCompleter {

    private static final Pattern STANDARD_DICE_PATTERN = Pattern.compile("(\\d+)d(\\d+)([+\\-]\\d+)?");

    // Map attribute aliases to full names
    private static String normalizeAttribute(String input) {
        String lower = input.toLowerCase();
        switch (lower) {
            case "p": case "pow": case "power": return "power";
            case "r": case "ref": case "reflex": return "reflex";
            case "i": case "int": case "intuition": return "intuition";
            case "m": case "mec": case "mechanics": return "mechanics";
            case "e": case "end": case "endurance": return "endurance";
            default: return null;
        }
    }

    private final VoidboundDice plugin;
    private final DiceRoller roller;
    private final ChatControlRedHook chatHook;
    private final int defaultRange;

    public RollCommand(VoidboundDice plugin, DiceRoller roller, ChatControlRedHook chatHook) {
        this.plugin = plugin;
        this.roller = roller;
        this.chatHook = chatHook;
        this.defaultRange = plugin.getConfig().getInt("default-range", 20);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can roll dice.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            player.sendMessage(ChatColor.RED + "Usage: /roll <attribute/XdY> [adv/dis N]");
            return true;
        }

        // Check if player is in an RP channel
        java.util.List<String> rpChannels = getRPChannels();
        if (!chatHook.isInRPChannel(player, rpChannels)) {
            String currentChannel = chatHook.getCurrentChannelName(player);
            if (currentChannel != null) {
                player.sendMessage(ChatColor.RED + "You can only roll dice in RP channels. " +
                        ChatColor.GRAY + "(Current: " + currentChannel + ")");
            } else {
                player.sendMessage(ChatColor.RED + "You can only roll dice in RP channels.");
            }
            return true;
        }

        String firstArg = args[0].toLowerCase();

        // Check if attribute roll
        String normalizedAttr = normalizeAttribute(firstArg);
        if (normalizedAttr != null) {
            handleAttributeRoll(player, normalizedAttr, args);
        }
        // Check if standard dice roll
        else if (STANDARD_DICE_PATTERN.matcher(firstArg).matches()) {
            handleStandardRoll(player, args);
        }
        else {
            player.sendMessage(ChatColor.RED + "Invalid format. Use: /roll <attribute> or /roll XdY+Z");
        }

        return true;
    }

    /**
     * Handle attribute-based rolls (e.g., /roll power adv 3)
     */
    private void handleAttributeRoll(Player player, String attribute, String[] args) {

        // Get PRIME attribute value via PlaceholderAPI
        String placeholder = "prime_" + attribute;
        String attrValueStr = PlaceholderAPI.setPlaceholders(player, "%" + placeholder + "%");
        int attrValue;
        try {
            attrValue = Integer.parseInt(attrValueStr);
        } catch (NumberFormatException e) {
            attrValue = 0;
        }

        // Parse modifiers
        boolean isAdvantage = false;
        boolean isDisadvantage = false;
        int extraDice = 0;

        for (int i = 1; i < args.length; i++) {
            String arg = args[i].toLowerCase();

            if (arg.equals("a") || arg.equals("adv") || arg.equals("advantage")) {
                isAdvantage = true;
                // Check for extra dice count
                if (i + 1 < args.length) {
                    try {
                        extraDice = Integer.parseInt(args[i + 1]);
                        i++; // Skip next arg
                    } catch (NumberFormatException e) {
                        extraDice = 1; // Default
                    }
                } else {
                    extraDice = 1;
                }
            }
            else if (arg.equals("d") || arg.equals("dis") || arg.equals("disadvantage")) {
                isDisadvantage = true;
                // Check for extra dice count
                if (i + 1 < args.length) {
                    try {
                        extraDice = Integer.parseInt(args[i + 1]);
                        i++; // Skip next arg
                    } catch (NumberFormatException e) {
                        extraDice = 1; // Default
                    }
                } else {
                    extraDice = 1;
                }
            }
        }

        // Roll dice (base 2d10 + extra for adv/dis)
        int totalDice = 2 + extraDice;
        DiceRoller.RollResult result = roller.roll(totalDice, 10, 2, isAdvantage);

        int total = result.total + attrValue;

        // Build message
        StringBuilder message = new StringBuilder();
        message.append(ChatColor.GRAY).append("rolled ")
                .append(ChatColor.YELLOW).append("2d10+").append(attrValue)
                .append(ChatColor.GRAY).append(" (").append(attribute).append(")");

        if (isAdvantage) {
            message.append(" with ").append(ChatColor.GREEN).append("Advantage (+").append(extraDice).append(")");
        } else if (isDisadvantage) {
            message.append(" with ").append(ChatColor.RED).append("Disadvantage (+").append(extraDice).append(")");
        }

        message.append(ChatColor.GRAY).append(": ")
                .append(ChatColor.GREEN).append("[").append(roller.formatDiceList(result.allDice)).append("]");

        if (extraDice > 0) {
            message.append(ChatColor.GRAY).append(" (kept ")
                    .append(ChatColor.AQUA).append(roller.formatDiceList(result.keptDice))
                    .append(ChatColor.GRAY).append(")");
        }

        message.append(" + ").append(attrValue)
                .append(ChatColor.GRAY).append(" = ")
                .append(ChatColor.AQUA).append(total);

        // Broadcast
        broadcastMessage(player, message.toString());
    }

    /**
     * Handle standard dice rolls (e.g., /roll 2d10+5 adv 2)
     */
    private void handleStandardRoll(Player player, String[] args) {
        String diceNotation = args[0];

        // Parse dice notation
        Matcher matcher = STANDARD_DICE_PATTERN.matcher(diceNotation);
        if (!matcher.matches()) {
            player.sendMessage(ChatColor.RED + "Invalid dice notation: " + diceNotation);
            return;
        }

        int baseDiceCount = Integer.parseInt(matcher.group(1));
        int diceSize = Integer.parseInt(matcher.group(2));
        int modifier = 0;
        if (matcher.group(3) != null) {
            modifier = Integer.parseInt(matcher.group(3));
        }

        // Validate limits
        if (baseDiceCount > 9) {
            player.sendMessage(ChatColor.RED + "More than 9 dice is not allowed!");
            return;
        }
        if (diceSize > 10) {
            player.sendMessage(ChatColor.RED + "Dice with more than 10 faces is not allowed!");
            return;
        }

        // Parse adv/dis modifiers
        boolean isAdvantage = false;
        boolean isDisadvantage = false;
        int extraDice = 0;

        for (int i = 1; i < args.length; i++) {
            String arg = args[i].toLowerCase();

            if (arg.equals("a") || arg.equals("adv") || arg.equals("advantage")) {
                isAdvantage = true;
                if (i + 1 < args.length) {
                    try {
                        extraDice = Integer.parseInt(args[i + 1]);
                        i++;
                    } catch (NumberFormatException e) {
                        extraDice = 1;
                    }
                } else {
                    extraDice = 1;
                }
            }
            else if (arg.equals("d") || arg.equals("dis") || arg.equals("disadvantage")) {
                isDisadvantage = true;
                if (i + 1 < args.length) {
                    try {
                        extraDice = Integer.parseInt(args[i + 1]);
                        i++;
                    } catch (NumberFormatException e) {
                        extraDice = 1;
                    }
                } else {
                    extraDice = 1;
                }
            }
        }

        // Roll dice
        int totalDiceCount = baseDiceCount + extraDice;
        DiceRoller.RollResult result = roller.roll(totalDiceCount, diceSize, baseDiceCount, isAdvantage);

        int total = result.total + modifier;

        // Build message
        StringBuilder message = new StringBuilder();
        message.append(ChatColor.GRAY).append("rolled ")
                .append(ChatColor.YELLOW).append(diceNotation);

        if (isAdvantage) {
            message.append(ChatColor.GRAY).append(" with ").append(ChatColor.GREEN).append("Advantage (+").append(extraDice).append(")");
        } else if (isDisadvantage) {
            message.append(ChatColor.GRAY).append(" with ").append(ChatColor.RED).append("Disadvantage (+").append(extraDice).append(")");
        }

        message.append(ChatColor.GRAY).append(": ")
                .append(ChatColor.GREEN).append("[").append(roller.formatDiceList(result.allDice)).append("]");

        if (extraDice > 0) {
            message.append(ChatColor.GRAY).append(" (kept ")
                    .append(ChatColor.AQUA).append(roller.formatDiceList(result.keptDice))
                    .append(ChatColor.GRAY).append(")");
        }

        if (modifier != 0) {
            message.append(modifier > 0 ? " + " : " - ").append(Math.abs(modifier));
        }

        message.append(ChatColor.GRAY).append(" = ")
                .append(ChatColor.AQUA).append(total);

        // Broadcast
        broadcastMessage(player, message.toString());
    }

    /**
     * Broadcast message using ChatControlRed channel or fallback to proximity.
     */
    private void broadcastMessage(Player player, String message) {
        if (chatHook == null) {
            plugin.getLogger().warning("ChatControlRedHook is null - cannot broadcast message");
            return;
        }

        boolean sent = false;

        // Try ChatControlRed first
        if (chatHook.isEnabled()) {
            sent = chatHook.broadcastToChannel(player, message);
        }

        // Fallback to proximity
        if (!sent) {
            chatHook.broadcastProximity(player, message, defaultRange);
        }
    }

    /**
     * Get the list of RP channels from VoidboundCore config.
     * Returns an empty list if VoidboundCore is not available.
     */
    private java.util.List<String> getRPChannels() {
        try {
            org.bukkit.plugin.Plugin corePlugin = plugin.getServer().getPluginManager().getPlugin("VoidboundCore");
            if (corePlugin instanceof com.voidbound.profiles.VoidboundCore) {
                return ((com.voidbound.profiles.VoidboundCore) corePlugin).getRPChannels();
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to get RP channels from VoidboundCore: " + e.getMessage());
        }
        // Return empty list if VoidboundCore not available (allow all channels)
        return java.util.Collections.emptyList();
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            // Suggest abbreviated attributes and 2d10
            completions.addAll(Arrays.asList("2d10", "Pow", "Ref", "Int", "Mec", "End"));
        }
        else if (args.length == 2) {
            // Suggest adv/dis modifiers only
            completions.addAll(Arrays.asList("adv", "dis"));
        }

        return completions;
    }
}
