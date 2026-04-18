package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundProvider;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;

/**
 * /vbadmin status — shows which VoidboundCore plugin modules are loaded and connected.
 *
 * Queries the Bukkit service manager for each provider. A module is considered
 * ONLINE if its provider service is registered, OFFLINE otherwise.
 *
 * Registered by VoidboundProfiles since it owns /vbadmin.
 */
public class StatusHandler implements VBAdminHandler {

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        sender.sendMessage(Colors.GOLD + "§l=== VoidboundCore Status ===");
        sender.sendMessage(status("VoidboundProfiles", VoidboundProvider.class));

        // Check VoidboundStats plugin directly (combines XP, HP, and PRIME)
        boolean statsLoaded = Bukkit.getPluginManager().getPlugin("VoidboundStats") != null
                && Bukkit.getPluginManager().isPluginEnabled("VoidboundStats");
        sender.sendMessage(statusIcon(statsLoaded) + " VoidboundStats: "
                + (statsLoaded ? Colors.OK + "ONLINE" : Colors.ERR + "OFFLINE"));

        sender.sendMessage(status("VoidboundTraits",   TraitProvider.class));

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        return Collections.emptyList();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private String status(String pluginName, Class<?> providerClass) {
        boolean registered = Bukkit.getServicesManager().getRegistration(providerClass) != null;
        return statusIcon(registered) + " " + pluginName + ": "
                + (registered ? Colors.OK + "ONLINE" : Colors.ERR + "OFFLINE");
    }

    private String statusIcon(boolean online) {
        return online ? Colors.OK + "●" : Colors.ERR + "●";
    }
}
