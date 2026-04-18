package com.voidbound.stats.prime;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.OverflowInfo;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * /prime check [attribute]
 * /prime set <attribute> <value>  (only when traits plugin not loaded)
 *
 * Displays a player's PRIME attribute values computed from equipped traits + origins.
 * The set command is only functional when VoidboundTraits plugin is not loaded.
 */
public class PrimeCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DIM + "[" + Colors.HI + "PRIME" + Colors.DIM + "] " + Colors.RESET;

    private final Plugin             plugin;
    private final VoidboundProvider  profileManager;
    private final StorageService     storageService;

    public PrimeCommand(Plugin plugin, VoidboundProvider profileManager, StorageService storageService) {
        this.plugin         = plugin;
        this.profileManager = profileManager;
        this.storageService = storageService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Colors.ERR + "Players only.");
            return true;
        }

        String sub = args.length > 0 ? args[0].toLowerCase() : "check";
        switch (sub) {
            case "check"    -> handleCheck(player, args.length > 1 ? args[1] : null);
            case "set"      -> handleSet(player, args);
            case "overflow" -> handleOverflow(player, args);
            default         -> player.sendMessage(PREFIX + Colors.DIM + "Usage: /prime <check|set|overflow> [args]");
        }
        return true;
    }

    private void handleSet(Player player, String[] args) {
        // Check if traits plugin is loaded
        if (ServiceLocator.get(TraitProvider.class).isPresent()) {
            player.sendMessage(PREFIX + Colors.ERR + "Manual PRIME setting is disabled when VoidboundTraits is loaded.");
            player.sendMessage(PREFIX + Colors.DIM + "PRIME attributes are computed from equipped traits.");
            return;
        }

        if (args.length < 3) {
            player.sendMessage(PREFIX + Colors.ERR + "Usage: /prime set <attribute> <value>");
            return;
        }

        // Parse attribute
        PrimeAttribute attr;
        try {
            attr = PrimeAttribute.fromKey(args[1]);
        } catch (IllegalArgumentException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Unknown attribute: " + args[1]);
            player.sendMessage(PREFIX + Colors.DIM + "Valid: power, reflex, intuition, mechanics, endurance");
            return;
        }

        // Parse value
        int value;
        try {
            value = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid value: " + args[2]);
            return;
        }

        if (value < 0) {
            player.sendMessage(PREFIX + Colors.ERR + "Value must be at least 0.");
            return;
        }

        // Set the value
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile."));
                return;
            }
            try {
                storageService.setManualPRIME(pid, attr, value);
                storageService.invalidatePRIMECache(pid);
                sync(player, () -> player.sendMessage(PREFIX + Colors.OK + "Set " + Colors.HI + attr.name()
                        + Colors.OK + " to " + Colors.HI + value + Colors.OK + "."));
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    private void handleCheck(Player player, String attrFilter) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile."));
                return;
            }
            try {
                PrimeAttributes prime = storageService.computePRIME(pid);

                if (attrFilter != null) {
                    PrimeAttribute attr;
                    try {
                        attr = PrimeAttribute.fromKey(attrFilter);
                    } catch (IllegalArgumentException e) {
                        sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Unknown attribute: " + attrFilter
                                + ". Valid: power, reflex, intuition, mechanics, endurance"));
                        return;
                    }
                    int val = prime.get(attr);
                    sync(player, () -> player.sendMessage(PREFIX + Colors.HI + attr.name() + ": " + Colors.RESET + val));
                } else {
                    sync(player, () -> {
                        player.sendMessage("");
                        player.sendMessage(Colors.HI + "PRIME Attributes");
                        player.sendMessage("");
                        // Only display the 5 main attributes, skip VARIABLE and ALL (special origin values)
                        for (PrimeAttribute a : PrimeAttribute.values()) {
                            if (a == PrimeAttribute.VARIABLE || a == PrimeAttribute.ALL) continue;
                            player.sendMessage(Colors.DIM + " " + a.name() + ": " + Colors.RESET + prime.get(a));
                        }
                        if (prime.hasOverflow()) {
                            player.sendMessage("");
                            player.sendMessage(Colors.DIM + " " + Colors.GOLD + "(Overflow pending — use " + Colors.HI + "/prime overflow" + Colors.GOLD + " to assign)");
                        }

                        // Add overflow button if traits plugin is loaded
                        if (ServiceLocator.get(TraitProvider.class).isPresent()) {
                            player.sendMessage("");
                            TextComponent overflowButton = new TextComponent("[Overflow]");
                            overflowButton.setColor(net.md_5.bungee.api.ChatColor.AQUA);
                            overflowButton.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/prime overflow"));
                            overflowButton.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                new Text("Click to see details")));

                            ComponentBuilder builder = new ComponentBuilder();
                            builder.append(" ").color(net.md_5.bungee.api.ChatColor.DARK_GRAY);
                            builder.append(overflowButton);
                            player.spigot().sendMessage(builder.create());
                        }
                    });
                }
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    private void handleOverflow(Player player, String[] args) {
        // Overflow command only works when traits plugin is loaded
        if (ServiceLocator.get(TraitProvider.class).isEmpty()) {
            player.sendMessage(PREFIX + Colors.ERR + "Overflow management requires VoidboundTraits plugin.");
            return;
        }

        // Parse subcommand: /prime overflow [assign <attribute> <number>]
        if (args.length == 1) {
            // Display overflow status
            displayOverflowStatus(player);
        } else if (args.length >= 2 && args[1].equalsIgnoreCase("assign")) {
            // Assign overflow: /prime overflow assign <attribute> <number>
            if (args.length < 4) {
                player.sendMessage(PREFIX + Colors.ERR + "Usage: /prime overflow assign <attribute> <number>");
                return;
            }
            handleOverflowAssign(player, args[2], args[3]);
        } else {
            player.sendMessage(PREFIX + Colors.ERR + "Usage: /prime overflow [assign <attribute> <number>]");
        }
    }

    private void displayOverflowStatus(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile."));
                return;
            }
            try {
                // Get overflow info from storage
                OverflowInfo data = storageService.getOverflowInfo(pid);

                sync(player, () -> {
                    player.sendMessage("");
                    player.sendMessage(Colors.HI + "PRIME Attributes (with Overflow)");
                    player.sendMessage("");

                    // Display each attribute with base + overflow breakdown
                    for (PrimeAttribute attr : PrimeAttribute.values()) {
                        if (attr == PrimeAttribute.VARIABLE || attr == PrimeAttribute.ALL) continue;

                        int base = data.getBaseValues().get(attr);
                        int overflow = data.getOverflowAssigned().getOrDefault(attr.name(), 0);
                        int total = Math.min(base + overflow, 5);

                        player.sendMessage(Colors.DIM + " " + attr.name() + ": " + Colors.RESET + total
                                + Colors.DIM + " (base: " + base + ", overflow: " + overflow + ")");
                    }

                    player.sendMessage("");
                    if (data.getUnassignedOverflow() > 0) {
                        player.sendMessage(Colors.GOLD + " Unassigned Overflow: " + Colors.HI + data.getUnassignedOverflow() + Colors.GOLD + " points");
                        player.sendMessage(Colors.DIM + " Use " + Colors.HI + "/prime overflow assign <attribute> <number>"
                                + Colors.DIM + " to assign.");
                    } else {
                        player.sendMessage(Colors.DIM + " Unassigned Overflow: " + Colors.RESET + "0 points");
                    }
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    private void handleOverflowAssign(Player player, String attrName, String amountStr) {
        // Parse attribute
        PrimeAttribute targetAttr;
        try {
            targetAttr = PrimeAttribute.fromKey(attrName);
        } catch (IllegalArgumentException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Unknown attribute: " + attrName);
            player.sendMessage(PREFIX + Colors.DIM + "Valid: power, reflex, intuition, mechanics, endurance");
            return;
        }

        // Parse amount
        int amount;
        try {
            amount = Integer.parseInt(amountStr);
        } catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid number: " + amountStr);
            return;
        }

        if (amount < 1) {
            player.sendMessage(PREFIX + Colors.ERR + "Amount must be at least 1.");
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile."));
                return;
            }
            try {
                OverflowInfo data = storageService.getOverflowInfo(pid);

                // Check if target attribute is already at max
                int targetBase = data.getBaseValues().get(targetAttr);
                int targetOverflow = data.getOverflowAssigned().getOrDefault(targetAttr.name(), 0);
                int targetCurrent = Math.min(targetBase + targetOverflow, 5);

                if (targetCurrent >= 5) {
                    sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + targetAttr.name()
                            + " is already at max (5). Cannot assign overflow."));
                    return;
                }

                // Check how much overflow can be assigned to this attribute
                int maxAssignable = 5 - targetBase; // Can't exceed 5 total
                if (targetOverflow + amount > maxAssignable) {
                    int finalMaxAssignable = maxAssignable;
                    sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Can only assign "
                            + Colors.HI + finalMaxAssignable + Colors.ERR + " more overflow to " + targetAttr.name()
                            + " (already has " + targetOverflow + ")."));
                    return;
                }

                // Check if enough unassigned overflow is available
                if (amount > data.getUnassignedOverflow()) {
                    sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Only " + Colors.HI
                            + data.getUnassignedOverflow() + Colors.ERR + " unassigned overflow available."));
                    return;
                }

                // Assign overflow from sources with available overflow
                int remaining = amount;
                for (Map.Entry<PrimeAttribute, Integer> entry : data.getAvailableOverflow().entrySet()) {
                    if (remaining <= 0) break;

                    PrimeAttribute source = entry.getKey();
                    int available = entry.getValue();

                    int toAssign = Math.min(remaining, available);
                    for (int i = 0; i < toAssign; i++) {
                        storageService.addOverflow(pid, source.name(), targetAttr.name());
                    }
                    remaining -= toAssign;
                }

                int finalAmount = amount;
                sync(player, () -> player.sendMessage(PREFIX + Colors.OK + "Assigned " + Colors.HI
                        + finalAmount + Colors.OK + " overflow point" + (finalAmount > 1 ? "s" : "")
                        + " to " + Colors.HI + targetAttr.name() + Colors.OK + "."));

            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    private void sync(Player player, Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            // Show "set" only when traits plugin isn't loaded, "overflow" only when traits IS loaded
            List<String> subs = new ArrayList<>();
            subs.add("check");
            if (ServiceLocator.get(TraitProvider.class).isEmpty()) {
                subs.add("set");
            } else {
                subs.add("overflow");
            }
            return subs;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("check")) {
            return List.of("power", "reflex", "intuition", "mechanics", "endurance");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            return List.of("power", "reflex", "intuition", "mechanics", "endurance");
        }
        // No tab completion for value (args.length == 3) - any number is allowed
        if (args.length == 2 && args[0].equalsIgnoreCase("overflow")) {
            return List.of("assign");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("overflow") && args[1].equalsIgnoreCase("assign")) {
            return List.of("power", "reflex", "intuition", "mechanics", "endurance");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("overflow") && args[1].equalsIgnoreCase("assign")) {
            return List.of("1", "2", "3", "4", "5");
        }
        return List.of();
    }
}
