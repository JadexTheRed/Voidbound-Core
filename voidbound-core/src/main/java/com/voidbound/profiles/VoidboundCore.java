package com.voidbound.profiles;

import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminRegistry;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.core.commands.CharacterCommand;
import com.voidbound.core.commands.VBAdminCommand;
import com.voidbound.core.impl.ProfileManagerImpl;
import com.voidbound.core.storage.StorageServiceImpl;
import com.voidbound.placeholders.ProfilePlaceholders;
import com.voidbound.core.storage.SQLiteStorage;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Main class for VoidboundCore — owns the profile system and shared SQLite connection.
 *
 * This plugin MUST load before all other VoidboundCore modules (hard-depend chain).
 * It registers VoidboundProvider as a Bukkit service, making the shared DB connection
 * available to other modules via VoidboundAPI.getDatabaseConnection().
 */
public final class VoidboundCore extends JavaPlugin implements Listener {

    private static VoidboundCore instance;

    private SQLiteStorage      storage;
    private StorageServiceImpl storageService;
    private ProfileManagerImpl profileManager;
    private WeeklyResetScheduler weeklyResetScheduler;
    private CharacterCommand   characterCommand;

    @Override
    public void onEnable() {
        instance = this;
        // Only create files if they don't exist (for individual file troubleshooting)
        if (!new java.io.File(getDataFolder(), "config.yml").exists()) {
            saveDefaultConfig();
        }
        reloadConfig();

        if (!new java.io.File(getDataFolder(), "origins.yml").exists()) {
            saveResource("origins.yml", false);
        }

        String dbFileName = getConfig().getString("database-file", "voidbound.db");
        File dbFile = new File(getDataFolder(), dbFileName);

        // 1. SQLite — opens connection, enables WAL, creates schema
        try {
            storage = new SQLiteStorage(dbFile, getLogger());
            storage.initialize();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "[VoidboundCore] Failed to initialize SQLite. Disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 2. StorageService — centralized database operations
        try {
            storageService = new StorageServiceImpl(storage, getLogger());

            // Load cost tables from config
            int[] purchaseCosts = getConfig().getIntegerList("trait-purchase-costs").stream()
                    .mapToInt(Integer::intValue).toArray();
            int[] slotCosts = getConfig().getIntegerList("trait-slot-costs").stream()
                    .mapToInt(Integer::intValue).toArray();
            int maxWeeklyXp = getConfig().getInt("max-weekly-xp", 10);
            int healThresholdLow = getConfig().getInt("passive-heal-threshold-low", 4);
            int healThresholdHigh = getConfig().getInt("passive-heal-threshold-high", 8);

            storageService.setConfig(maxWeeklyXp, purchaseCosts, slotCosts, healThresholdLow, healThresholdHigh);

            getLogger().info("[VoidboundCore] StorageService initialized.");
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "[VoidboundCore] Failed to initialize StorageService. Disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 3. Profile manager
        profileManager = new ProfileManagerImpl(this, storage);

        // 3a. Load species origins into StorageService
        storageService.loadSpeciesOrigins(profileManager.getAllOrigins());

        // 4. Register Bukkit services
        getServer().getServicesManager().register(
                VoidboundProvider.class, profileManager, this, ServicePriority.Normal);
        getServer().getServicesManager().register(
                StorageService.class, storageService, this, ServicePriority.Normal);

        getLogger().info("[VoidboundCore] Bukkit services registered.");

        // 5. Commands
        // Read name length limits from config
        int maxProfileName   = getConfig().getInt("name-length-limits.profile-name", 20);
        int maxCharacterName = getConfig().getInt("name-length-limits.character-name", 64);
        int maxTitle         = getConfig().getInt("name-length-limits.title", 32);
        int maxFaction       = getConfig().getInt("name-length-limits.faction", 64);

        characterCommand = new CharacterCommand(this, profileManager, false, getLogger(),
                maxProfileName, maxCharacterName, maxTitle, maxFaction);

        // Register profile admin handlers before creating the dispatcher
        VBAdminRegistry reg = VBAdminRegistry.get();
        reg.register("status",        new com.voidbound.core.commands.admin.StatusHandler());
        reg.register("reload",        new com.voidbound.core.commands.admin.ReloadHandler(this));
        reg.register("resetprofile",   new com.voidbound.core.commands.admin.ResetProfileHandler(this, profileManager, getLogger()));
        reg.register("renameprofile",  new com.voidbound.core.commands.admin.RenameProfileHandler(profileManager, getLogger()));
        reg.register("viewprofile",    new com.voidbound.core.commands.admin.ViewProfileHandler(profileManager));
        reg.register("deleteprofile",  new com.voidbound.core.commands.admin.DeleteProfileHandler(profileManager, getLogger()));
        reg.register("listprofiles",   new com.voidbound.core.commands.admin.ListProfilesHandler(profileManager));

        VBAdminCommand   adminCmd = new VBAdminCommand();

        requireCommand("character").setExecutor(characterCommand);
        requireCommand("character").setTabCompleter(characterCommand);
        requireCommand("vbadmin").setExecutor(adminCmd);
        requireCommand("vbadmin").setTabCompleter(adminCmd);

        // 6. Events
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new com.voidbound.core.listeners.CharacterInfoListener(profileManager), this);

        // 7. PAPI placeholders
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new ProfilePlaceholders(this, profileManager).register();
            getLogger().info("[VoidboundCore] PlaceholderAPI expansion registered.");
        }

        // 8. WorldGuard integration — fire RegionEnteredEvent/RegionLeftEvent
        if (getServer().getPluginManager().getPlugin("WorldGuard") != null) {
            try {
                com.sk89q.worldguard.WorldGuard wg = com.sk89q.worldguard.WorldGuard.getInstance();
                com.sk89q.worldguard.session.SessionManager sm = wg.getPlatform().getSessionManager();
                sm.registerHandler(new com.voidbound.worldguard.RegionEventHandler.Factory(), null);
                getLogger().info("[VoidboundCore] WorldGuard integration enabled - region events available.");
            } catch (Exception e) {
                getLogger().warning("[VoidboundCore] Failed to register WorldGuard handler: " + e.getMessage());
            }
        }

        // 9. Reset schedulers — own all server-wide time-based reset cadences
        String timezoneStr = getConfig().getString("weekly-reset-timezone", "America/New_York");
        ZoneId timezone;
        try {
            timezone = ZoneId.of(timezoneStr);
        } catch (DateTimeException e) {
            getLogger().warning("[VoidboundCore] Invalid weekly-reset-timezone '" + timezoneStr
                    + "' — falling back to America/New_York.");
            timezone = ZoneId.of("America/New_York");
        }
        weeklyResetScheduler = new WeeklyResetScheduler(this, getLogger(), timezone);
        weeklyResetScheduler.start();
        new DailyResetScheduler(this, getLogger(), timezone).start();

        // 10. VirtualBooks integration — hook into VirtualBooks for programmatic book opening
        com.voidbound.core.util.VirtualBooksHelper.initialize();

        getLogger().info("[VoidboundCore] Enabled. SQLite: " + dbFile.getAbsolutePath());
    }

    @Override
    public void onDisable() {
        // NOTE: We intentionally do NOT close the SQLite connection here.
        // All other Voidbound plugins (XP, Traits, HP, Prime) cache this connection
        // and would fail with "connection closed" if we close it during a reload.
        // SQLite will close cleanly when the JVM exits, which is sufficient.
        // If VoidboundCore is disabled, the dependent plugins will also disable
        // (hard dependency chain), so there's no risk of orphaned connections.
        instance = null;
        getLogger().info("[VoidboundCore] Disabled.");
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try { profileManager.onPlayerJoin(uuid); }
            catch (Exception e) { getLogger().log(Level.WARNING, "[VoidboundCore] Error during PlayerJoin for " + uuid, e); }
        });
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) throw new IllegalStateException("[VoidboundCore] Command '/" + name + "' not in plugin.yml");
        return cmd;
    }

    public static VoidboundCore getInstance() { return instance; }
    public SQLiteStorage      getStorage()        { return storage; }
    public StorageServiceImpl getStorageService() { return storageService; }
    public ProfileManagerImpl getProfileManager() { return profileManager; }
    public WeeklyResetScheduler getWeeklyResetScheduler() { return weeklyResetScheduler; }
    public CharacterCommand   getCharacterCommand() { return characterCommand; }

    /**
     * Get the list of RP channels from config.
     * These channels are used by Events (for XP counting) and Dice (for command restriction).
     *
     * @return List of RP channel names (case-sensitive as defined in ChatControlRed config)
     */
    public java.util.List<String> getRPChannels() {
        return getConfig().getStringList("rp-channels");
    }
}
