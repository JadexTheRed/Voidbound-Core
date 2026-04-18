package com.voidbound.core.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminRegistry;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Pure dispatcher for the /vbadmin command.
 *
 * Owns the /vbadmin command registration. All subcommand logic is delegated to
 * handlers registered in VBAdminRegistry by each module's onEnable().
 *
 * Profile admin handlers (resetprofile, renameprofile, viewprofile) are registered
 * by VoidboundCore.onEnable() via com.voidbound.core.commands.admin.* classes.
 *
 * XP, HP, and Trait admin handlers are registered by their respective module onEnable()
 * classes (or by VoidboundCore in monolith mode).
 */
public class VBAdminCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("vb.admin")) {
            sender.sendMessage(Colors.ERR + "You don't have permission to use this command.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        // Strip the subcommand from args — handlers receive only the trailing args
        String[] handlerArgs = new String[args.length - 1];
        System.arraycopy(args, 1, handlerArgs, 0, handlerArgs.length);

        boolean handled = VBAdminRegistry.get().dispatch(sub, sender, handlerArgs);
        if (!handled) {
            sender.sendMessage(PREFIX + Colors.ERR + "Unknown subcommand: " + sub);
            sendHelp(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("vb.admin")) return List.of();

        if (args.length == 1) {
            String input = args[0].toLowerCase();
            return VBAdminRegistry.get().getSubcommands().stream()
                    .filter(s -> s.startsWith(input))
                    .sorted()
                    .collect(Collectors.toList());
        }

        if (args.length >= 2) {
            String sub = args[0].toLowerCase();
            // Build the trailing args array for tab completion
            String[] handlerArgs = new String[args.length - 1];
            System.arraycopy(args, 1, handlerArgs, 0, handlerArgs.length);
            return VBAdminRegistry.get().tabComplete(sub, sender, handlerArgs);
        }

        return List.of();
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        sender.sendMessage(Colors.HI + " /vbadmin commands");
        sender.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        for (String sub : VBAdminRegistry.get().getSubcommands()) {
            sender.sendMessage(Colors.DIM + " " + sub);
        }
        sender.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }
}
