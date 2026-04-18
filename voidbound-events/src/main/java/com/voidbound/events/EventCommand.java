package com.voidbound.events;

import com.voidbound.api.Colors;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.events.EventManager;
import com.voidbound.events.EventType;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Handles the /event command for XP events (training/player/staff events).
 * Subcommands: start, join, leave, invite, status, end
 */
public class EventCommand implements CommandExecutor, TabCompleter {
    private final Plugin            plugin;
    private final VoidboundProvider profileManager;
    private final EventManager      eventManager;

    /**
     * Constructs the /event command handler.
     *
     * @param plugin the plugin instance
     * @param profileManager the profile manager
     * @param eventManager the event manager
     */
    public EventCommand(Plugin plugin, VoidboundProvider profileManager, EventManager eventManager) {
        this.plugin = plugin;
        this.profileManager = profileManager;
        this.eventManager = eventManager;
    }

    /** {@inheritDoc} */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(Colors.ERR + "Only players can manage events.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String action = args[0].toLowerCase();

        switch (action) {
            case "start":
                return handleEventStart(player, args);
            case "join":
                return handleEventJoin(player);
            case "leave":
                return handleEventLeave(player);
            case "invite":
                return handleEventInvite(player);
            case "status":
                return handleEventStatus(player);
            case "end":
                return handleEventEnd(player);
            default:
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(Colors.GOLD + "⚡ Event System Commands " + Colors.GOLD + "⚡");
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "/event start <type> <reason> " + Colors.RESET + "- Start training/player/staff event");
        sender.sendMessage(Colors.HI + "/event join " + Colors.RESET + "- Join nearby event");
        sender.sendMessage(Colors.HI + "/event leave " + Colors.RESET + "- Leave current event");
        sender.sendMessage(Colors.HI + "/event invite " + Colors.RESET + "- Reinvite nearby players");
        sender.sendMessage(Colors.HI + "/event status " + Colors.RESET + "- Show current event info");
        sender.sendMessage(Colors.HI + "/event end " + Colors.RESET + "- End your active event");
        sender.sendMessage("");
        sender.sendMessage(Colors.DIM + "Event types: " + Colors.WHITE + "training, player, staff");
        sender.sendMessage("");
    }

    // ============================================================
    // EVENT START - Create a new event
    // ============================================================
    private boolean handleEventStart(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Colors.ERR + "Usage: /event start <type> <reason>");
            player.sendMessage(Colors.DIM + "Types: training, player, staff");
            return true;
        }

        String typeStr = args[1].toLowerCase();

        // Parse event type
        EventType type;
        switch (typeStr) {
            case "training":
                type = EventType.TRAINING;
                break;
            case "player":
                type = EventType.PLAYER_EVENT;
                if (!player.hasPermission("xp.event.player")) {
                    player.sendMessage(Colors.ERR + "You do not have permission to start player events.");
                    return true;
                }
                break;
            case "staff":
                type = EventType.STAFF_EVENT;
                if (!player.hasPermission("xp.event.staff")) {
                    player.sendMessage(Colors.ERR + "You do not have permission to start staff events.");
                    return true;
                }
                break;
            default:
                player.sendMessage(Colors.ERR + "Invalid event type. Use: training, player, or staff");
                return true;
        }

        // Parse reason
        if (args.length < 3) {
            player.sendMessage(Colors.ERR + "Usage: /event start " + typeStr + " <reason>");
            return true;
        }
        String reason = String.join(" ", Arrays.copyOfRange(args, 2, args.length));

        // Check active profile
        String profileId = profileManager.getActiveProfileId(player.getUniqueId());
        if (profileId == null) {
            player.sendMessage(Colors.ERR + "You don't have an active character profile.");
            return true;
        }

        // Start event
        boolean isStaff = player.hasPermission("xp.event.staff");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.startEvent(player, type, reason, isStaff);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
        });

        return true;
    }

    // ============================================================
    // EVENT JOIN - Join nearby event
    // ============================================================
    private boolean handleEventJoin(Player player) {
        String profileId = profileManager.getActiveProfileId(player.getUniqueId());
        if (profileId == null) {
            player.sendMessage(Colors.ERR + "You don't have an active character profile.");
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.joinEvent(player);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
        });

        return true;
    }

    // ============================================================
    // EVENT LEAVE - Leave current event
    // ============================================================
    private boolean handleEventLeave(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.leaveEvent(player);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
        });

        return true;
    }

    // ============================================================
    // EVENT INVITE - Reinvite nearby players
    // ============================================================
    private boolean handleEventInvite(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.reinviteNearbyPlayers(player);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
        });

        return true;
    }

    // ============================================================
    // EVENT STATUS - Show current event info
    // ============================================================
    private boolean handleEventStatus(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.showEventStatus(player);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
        });

        return true;
    }

    // ============================================================
    // EVENT END - End active event
    // ============================================================
    private boolean handleEventEnd(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = eventManager.endEventByInitiator(player);
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(result));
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
            List<String> subcommands = Arrays.asList("start", "join", "leave", "invite", "status", "end");
            return subcommands.stream()
                    .filter(sub -> sub.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
            // Position 2: event type for "start" subcommand
            List<String> types = new ArrayList<>(List.of("training"));
            if (sender.hasPermission("xp.event.player")) {
                types.add("player");
            }
            if (sender.hasPermission("xp.event.staff")) {
                types.add("staff");
            }
            return types.stream()
                    .filter(t -> t.startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("start")) {
            // Position 3: reason placeholder
            return List.of("<reason>");
        }

        return suggestions;
    }
}
