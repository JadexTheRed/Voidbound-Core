package com.voidbound.api;

import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Handler interface for /vbadmin subcommands contributed by a plugin module.
 *
 * Each plugin module registers one or more VBAdminHandler instances via VBAdminRegistry
 * on its onEnable(). VBAdminCommand in voidbound-profiles dispatches to them.
 *
 * Example registration (in a module's onEnable):
 *   VBAdminRegistry.get().register("removetrait", new RemoveTraitHandler(traitManager));
 *   VBAdminRegistry.get().register("reloadtraits", new ReloadTraitsHandler(configLoader));
 *
 * Subcommand names are case-insensitive.
 */
public interface VBAdminHandler {

    /**
     * Executes the subcommand.
     *
     * @param sender the command sender (player or console)
     * @param args   the remaining arguments after the subcommand name
     *               e.g. for "/vbadmin removetrait PlayerName vagabond:1", args = ["PlayerName", "vagabond:1"]
     * @return true if the command was handled (even if it failed), false to print the usage string
     */
    boolean execute(CommandSender sender, String[] args);

    /**
     * Returns tab-completion suggestions for this subcommand.
     *
     * @param sender  the command sender
     * @param args    the current argument array (same as execute args)
     * @return list of completions, or empty list for none
     */
    List<String> tabComplete(CommandSender sender, String[] args);
}
