package com.voidbound.core.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Helper class to interact with VirtualBooks plugin via reflection.
 * Opens books programmatically by calling VirtualBooks' internal methods.
 */
public class VirtualBooksHelper {

    private static Plugin virtualBooksPlugin;
    private static Method openBookMethod;
    private static boolean initialized = false;
    private static final Logger logger = Logger.getLogger("VoidboundCore");

    /**
     * Initialize the VirtualBooks hook by finding the plugin and book-opening method.
     */
    public static void initialize() {
        if (initialized) return;

        try {
            // Get VirtualBooks plugin instance
            virtualBooksPlugin = Bukkit.getPluginManager().getPlugin("VirtualBooks");
            if (virtualBooksPlugin == null) {
                logger.warning("[VirtualBooksHelper] VirtualBooks plugin not found!");
                return;
            }

            // Try multiple approaches to find the book opening method

            // Approach 1: Look for static methods in CommandHandler
            try {
                Class<?> commandHandlerClass = Class.forName("me.theblazingpro.virtualbooks.command.CommandHandler");
                for (Method method : commandHandlerClass.getDeclaredMethods()) {
                    Class<?>[] params = method.getParameterTypes();
                    if (java.lang.reflect.Modifier.isStatic(method.getModifiers()) &&
                        params.length >= 2 &&
                        Player.class.isAssignableFrom(params[0]) &&
                        params[1] == String.class) {
                        openBookMethod = method;
                        openBookMethod.setAccessible(true);
                        logger.info("[VirtualBooksHelper] Found static book method: " + method.getName());
                        break;
                    }
                }
            } catch (Exception e) {
                logger.info("[VirtualBooksHelper] Static method search failed: " + e.getMessage());
            }

            // Approach 2: Look in PluginCommandHandler
            if (openBookMethod == null) {
                try {
                    Class<?> pluginCmdClass = Class.forName("me.theblazingpro.virtualbooks.command.PluginCommandHandler.PluginCommandHandler");
                    for (Method method : pluginCmdClass.getDeclaredMethods()) {
                        Class<?>[] params = method.getParameterTypes();
                        if (params.length >= 2 &&
                            Player.class.isAssignableFrom(params[0]) &&
                            params[1] == String.class) {
                            openBookMethod = method;
                            openBookMethod.setAccessible(true);
                            logger.info("[VirtualBooksHelper] Found plugin command method: " + method.getName());
                            break;
                        }
                    }
                } catch (Exception e) {
                    logger.info("[VirtualBooksHelper] PluginCommandHandler search failed: " + e.getMessage());
                }
            }

            if (openBookMethod != null) {
                initialized = true;
                logger.info("[VirtualBooksHelper] Successfully hooked into VirtualBooks!");
            } else {
                logger.warning("[VirtualBooksHelper] Could not find book opening method");
            }

        } catch (Exception e) {
            logger.warning("[VirtualBooksHelper] Failed to initialize: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Opens a VirtualBooks book for the specified player.
     *
     * @param player the player to open the book for
     * @param bookCommand the book command (e.g., "userprofile" for profile.yml)
     * @return true if successful, false otherwise
     */
    public static boolean openBook(Player player, String bookCommand) {
        if (!initialized) {
            initialize();
        }

        if (openBookMethod == null) {
            logger.warning("[VirtualBooksHelper] Cannot open book - not initialized");
            return false;
        }

        try {
            // Call the book opening method
            if (java.lang.reflect.Modifier.isStatic(openBookMethod.getModifiers())) {
                // Static method - call directly
                openBookMethod.invoke(null, player, bookCommand);
            } else {
                // Instance method - need to create/get instance
                Object instance = openBookMethod.getDeclaringClass().newInstance();
                openBookMethod.invoke(instance, player, bookCommand);
            }
            return true;

        } catch (Exception e) {
            logger.warning("[VirtualBooksHelper] Failed to open book '" + bookCommand + "': " + e.getMessage());
            return false;
        }
    }
}
