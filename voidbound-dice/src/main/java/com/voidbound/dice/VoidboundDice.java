package com.voidbound.dice;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Logger;

/**
 * VoidboundDice - Dice rolling system with ChatControlRed channel integration.
 *
 * Provides /roll command for attribute-based and standard dice rolls with
 * advantage/disadvantage mechanics, broadcasting to the player's current chat channel.
 */
public class VoidboundDice extends JavaPlugin {

    private Logger logger;
    private ChatControlRedHook chatHook;
    private DiceRoller diceRoller;

    @Override
    public void onEnable() {
        logger = getLogger();

        // Save default config
        saveDefaultConfig();

        // Initialize dice roller
        diceRoller = new DiceRoller();

        // Hook into ChatControlRed if available
        if (Bukkit.getPluginManager().getPlugin("ChatControl-Red") != null) {
            try {
                chatHook = new ChatControlRedHook(this);
                logger.info("ChatControlRed integration enabled - rolls will respect chat channels");
            } catch (Exception e) {
                logger.warning("ChatControlRed detected but API hook failed: " + e.getMessage());
                logger.warning("Falling back to proximity-based broadcasting");
                chatHook = new ChatControlRedHook(this); // Still create it for fallback
            }
        } else {
            logger.info("ChatControlRed not found - using proximity-based broadcasting");
            chatHook = new ChatControlRedHook(this); // Create anyway for proximity fallback
        }

        // Register command
        RollCommand rollCommand = new RollCommand(this, diceRoller, chatHook);
        getCommand("roll").setExecutor(rollCommand);
        getCommand("roll").setTabCompleter(rollCommand);

        logger.info("VoidboundDice enabled!");
    }

    @Override
    public void onDisable() {
        logger.info("VoidboundDice disabled");
    }

    public ChatControlRedHook getChatHook() {
        return chatHook;
    }

    public DiceRoller getDiceRoller() {
        return diceRoller;
    }
}
