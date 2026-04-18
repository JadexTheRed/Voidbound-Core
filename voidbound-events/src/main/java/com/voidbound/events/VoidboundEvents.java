package com.voidbound.events;

import com.voidbound.api.ServiceLocator;
import com.voidbound.api.VBAdminRegistry;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.event.DailyResetEvent;
import com.voidbound.api.event.WeeklyResetEvent;
import com.voidbound.events.admin.EventLogHandler;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/**
 * Main class for VoidboundEvents — owns the collaborative RP event system.
 *
 * Hard-depends on VoidboundCore (guaranteed load order; uses centralized StorageService).
 * Awards XP via StorageService when events complete.
 * Listens for WeeklyResetEvent and DailyResetEvent (fired by voidbound-core) to reset participation limits.
 */
public final class VoidboundEvents extends JavaPlugin implements Listener {

    private static VoidboundEvents instance;

    private EventManager  eventManager;

    @Override
    public void onEnable() {
        instance = this;

        // Load config (only create if doesn't exist)
        if (!new java.io.File(getDataFolder(), "config.yml").exists()) {
            saveDefaultConfig();
        }
        reloadConfig();

        // Initialize database schema
        EventStorage eventStorage = new EventStorage(getLogger());
        try {
            eventStorage.initialize();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "[VoidboundEvents] Failed to initialize database schema", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Load event config
        EventConfig eventConfig;
        try {
            eventConfig = new EventConfig(getConfig());
        } catch (IllegalArgumentException e) {
            getLogger().log(Level.SEVERE, "[VoidboundEvents] Invalid event configuration: " + e.getMessage(), e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Event manager needs profile manager and event config
        VoidboundProvider profileProvider = ServiceLocator.get(VoidboundProvider.class).orElse(null);
        if (profileProvider == null) {
            getLogger().severe("[VoidboundEvents] VoidboundCore not found - disabling");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        eventManager = new EventManager(this, profileProvider, eventConfig, getLogger());

        // Register profile-delete callback so events are cleaned up on profile delete
        ServiceLocator.get(VoidboundProvider.class)
                .ifPresent(vp -> vp.setOnProfileDeleteCallback(eventManager::removePlayerIfInSession));

        // Register event log admin handler
        com.voidbound.api.VBAdminHandler eventLogHandler = new EventLogHandler(this, getLogger());
        VBAdminRegistry.get().register("eventlog", eventLogHandler);

        // Commands
        EventCommand eventCmd = new EventCommand(this, profileProvider, eventManager);
        requireCommand("event").setExecutor(eventCmd);
        requireCommand("event").setTabCompleter(eventCmd);

        // Events — eventManager handles ChatControlRed events; this handles WeeklyResetEvent/DailyResetEvent
        getServer().getPluginManager().registerEvents(eventManager, this);
        getServer().getPluginManager().registerEvents(this, this);

        // WorldGuard integration (optional)
        if (getServer().getPluginManager().getPlugin("WorldGuard") != null) {
            eventManager.setWorldGuardEnabled(true);
            eventManager.cleanupOrphanedEventRegions();
        }

        getLogger().info("[VoidboundEvents] Enabled.");
    }

    @Override
    public void onDisable() {
        instance = null;
        getLogger().info("[VoidboundEvents] Disabled.");
    }

    @Override
    public void reloadConfig() {
        super.reloadConfig();

        // Reload event configuration and update EventManager
        try {
            EventConfig eventConfig = new EventConfig(getConfig());
            if (eventManager != null) {
                eventManager.updateConfig(eventConfig);
                getLogger().info("[VoidboundEvents] Configuration reloaded successfully.");
            }
        } catch (IllegalArgumentException e) {
            getLogger().log(Level.WARNING, "[VoidboundEvents] Failed to reload event configuration: " + e.getMessage(), e);
        }
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) throw new IllegalStateException("[VoidboundEvents] Command '/\" + name + \"' not in plugin.yml");
        return cmd;
    }

    /** Resets weekly event participation limits when voidbound-core fires the weekly reset. */
    @EventHandler
    public void onWeeklyReset(WeeklyResetEvent event) {
        // Weekly reset is handled by StorageService in voidbound-core
        // Event cooldowns (trainEv, playerEv) are reset
        eventManager.weeklyReset();
    }

    /** Resets daily event participation limits when voidbound-core fires the daily reset. */
    @EventHandler
    public void onDailyReset(DailyResetEvent event) {
        // Daily reset is handled by StorageService in voidbound-core
        // Daily event participation limits are reset
        eventManager.dailyReset();
    }

    public static VoidboundEvents getInstance()     { return instance; }
    public EventManager          getEventManager() { return eventManager; }
}
