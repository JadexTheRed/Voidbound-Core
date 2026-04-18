package com.voidbound.initiative;

import com.voidbound.initiative.commands.InitiativeCommand;
import com.voidbound.initiative.display.InitiativeScoreboard;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Main plugin class for VoidboundInitiative.
 * Manages combat initiative sessions with scoreboard display.
 */
public class InitiativePlugin extends JavaPlugin {
    private InitiativeManager initiativeManager;
    private InitiativeScoreboard scoreboard;

    @Override
    public void onEnable() {
        // Check for VoidboundCore dependency
        if (getServer().getPluginManager().getPlugin("VoidboundCore") == null) {
            getLogger().severe("VoidboundCore not found! This plugin requires VoidboundCore to function.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Initialize managers
        this.initiativeManager = new InitiativeManager();
        this.scoreboard = new InitiativeScoreboard();

        // Register command
        InitiativeCommand command = new InitiativeCommand(this);
        getCommand("initiative").setExecutor(command);
        getCommand("initiative").setTabCompleter(command);

        getLogger().info("VoidboundInitiative enabled!");
    }

    @Override
    public void onDisable() {
        // Clear all scoreboards on shutdown
        if (initiativeManager != null && scoreboard != null) {
            initiativeManager.getAllSessions().forEach(scoreboard::clearSessionScoreboards);
        }

        getLogger().info("VoidboundInitiative disabled!");
    }

    public InitiativeManager getInitiativeManager() {
        return initiativeManager;
    }

    public InitiativeScoreboard getScoreboard() {
        return scoreboard;
    }
}
