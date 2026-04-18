package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.profiles.VoidboundCore;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import java.util.Collections;
import java.util.List;

/**
 * /vbadmin reload [module] — reloads config.yml for VoidboundCore modules.
 *
 * Usage:
 *   /vbadmin reload       — reload all modules
 *   /vbadmin reload all   — reload all modules
 *   /vbadmin reload core  — reload VoidboundCore only
 *   /vbadmin reload xp    — reload VoidboundXP only
 *   /vbadmin reload hp    — reload VoidboundHP only
 *   /vbadmin reload prime — reload VoidboundPrime only
 *   /vbadmin reload traits — reload VoidboundTraits only
 *
 * Uses Bukkit.getPluginManager().getPlugin() to reach each module without
 * creating compile-time dependencies on the other module jars. The only
 * hard dependency is VoidboundCore (which owns this handler).
 *
 * Reload behaviour per module:
 *   - VoidboundCore: reloadConfig() (database-file, max-profiles-per-player)
 *   - VoidboundXP:       reloadConfig() (training params; new sessions pick them up)
 *   - VoidboundHP:       reloadConfig()
 *   - VoidboundTraits:   calls reloadDefinitions() via reflection-free API method
 *                        (traits.yml / origins.yml re-seeded into SQLite)
 *
 * Note: Reloading individual VoidboundCore plugins with PlugMan is NOT supported.
 * Use this command instead — it safely refreshes configs without closing the
 * shared DB connection.
 */
public class ReloadHandler implements VBAdminHandler {

    private final VoidboundCore profiles;

    public ReloadHandler(VoidboundCore profiles) {
        this.profiles = profiles;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        String module = args.length > 0 ? args[0].toLowerCase() : "all";

        // Validate module argument
        if (!module.equals("all") && !module.equals("core") && !module.equals("stats")
                && !module.equals("events") && !module.equals("prime") && !module.equals("traits")) {
            sender.sendMessage(Colors.ERR + "Unknown module '" + Colors.HI + args[0] + Colors.ERR + "'. Valid options: all, core, stats, events, prime, traits");
            return true;
        }

        sender.sendMessage(Colors.HI + "Reloading VoidboundCore modules…");

        // VoidboundCore
        if (module.equals("all") || module.equals("core")) {
            profiles.reloadConfig();
            // Update CharacterCommand with new limits from config
            int maxProfileName   = profiles.getConfig().getInt("name-length-limits.profile-name", 20);
            int maxCharacterName = profiles.getConfig().getInt("name-length-limits.character-name", 64);
            int maxTitle         = profiles.getConfig().getInt("name-length-limits.title", 32);
            int maxFaction       = profiles.getConfig().getInt("name-length-limits.faction", 64);
            profiles.getCharacterCommand().updateLimits(maxProfileName, maxCharacterName, maxTitle, maxFaction);
            // Update ProfileManager with new max-profiles-per-player from config
            profiles.getProfileManager().updateMaxProfiles();
            sender.sendMessage(Colors.OK + "  ✔ VoidboundCore (name limits & max profiles updated)");
        }

        // VoidboundStats
        if (module.equals("all") || module.equals("stats")) {
            reloadSimple(sender, "VoidboundStats");
        }

        // VoidboundEvents
        if (module.equals("all") || module.equals("events")) {
            reloadSimple(sender, "VoidboundEvents");
        }

        // VoidboundPrime
        if (module.equals("all") || module.equals("prime")) {
            reloadSimple(sender, "VoidboundPrime");
        }

        // VoidboundTraits — also reloads trait/origin definitions from YAML
        if (module.equals("all") || module.equals("traits")) {
            Plugin traitsPlugin = Bukkit.getPluginManager().getPlugin("VoidboundTraits");
            if (traitsPlugin != null && traitsPlugin.isEnabled()) {
                // Cast-free invocation: call the public reloadDefinitions() via the existing
                // ReloadTraitsHandler (already registered under "reloadtraits" in the registry).
                // We delegate to VBAdminRegistry so there's no cross-jar class cast required.
                boolean ok = com.voidbound.api.VBAdminRegistry.get()
                        .dispatch("reloadtraits", sender, new String[0]);
                if (!ok) {
                    // reloadtraits handler not registered yet — fall back to plain config reload
                    traitsPlugin.reloadConfig();
                    sender.sendMessage(Colors.OK + "  ✔ VoidboundTraits (config only — reloadtraits not registered)");
                }
                // reloadtraits handler sends its own success/error message
            } else {
                sender.sendMessage(Colors.DIM + "  ○ VoidboundTraits (not loaded)");
            }
        }

        sender.sendMessage(Colors.OK + "Reload complete.");
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Suggest module names
            return List.of("all", "core", "stats", "events", "prime", "traits").stream()
                    .filter(name -> name.startsWith(args[0].toLowerCase()))
                    .sorted()
                    .toList();
        }
        return Collections.emptyList();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Reloads config.yml on a named plugin via the standard Bukkit API. */
    private void reloadSimple(CommandSender sender, String pluginName) {
        Plugin p = Bukkit.getPluginManager().getPlugin(pluginName);
        if (p != null && p.isEnabled()) {
            p.reloadConfig();
            sender.sendMessage(Colors.OK + "  ✔ " + pluginName);
        } else {
            sender.sendMessage(Colors.DIM + "  ○ " + pluginName + " (not loaded)");
        }
    }
}
