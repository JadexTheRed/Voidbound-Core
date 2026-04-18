package com.voidbound.traits;

import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminRegistry;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.event.WeeklyResetEvent;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.commands.TraitsCommand;
import com.voidbound.listeners.TraitChatListener;
import com.voidbound.placeholders.VoidboundTraitPlaceholders;
import com.voidbound.storage.TraitConfigLoader;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.logging.Level;

/**
 * Main class for VoidboundTraits — owns the trait system.
 *
 * Hard-depends on VoidboundCore (uses StorageService for all trait operations).
 * Loads trait and origin definitions from YAML into StorageService on startup.
 * Listens for WeeklyResetEvent to clear swap cooldowns.
 */
public final class VoidboundTraits extends JavaPlugin implements Listener {

    private static VoidboundTraits instance;

    private StorageService    storageService;
    private TraitConfigLoader configLoader;

    @Override
    public void onEnable() {
        instance = this;

        // 1. Get StorageService from VoidboundCore
        storageService = VoidboundAPI.getStorageService();
        if (storageService == null) {
            getLogger().log(Level.SEVERE, "[VoidboundTraits] StorageService not available. Is VoidboundCore loaded? Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        VoidboundProvider profileManager = ServiceLocator.get(VoidboundProvider.class).orElse(null);
        if (profileManager == null) {
            getLogger().log(Level.SEVERE, "[VoidboundTraits] VoidboundProvider not available. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 2. Load config and trait/origin definitions from YAML
        if (!new java.io.File(getDataFolder(), "config.yml").exists()) {
            saveDefaultConfig();
        }
        reloadConfig();

        if (!new java.io.File(getDataFolder(), "traits.yml").exists()) {
            saveResource("traits.yml", false);
        }
        if (!new java.io.File(getDataFolder(), "origins.yml").exists()) {
            saveResource("origins.yml", false);
        }

        // 3. Load trait/origin definitions into StorageService
        configLoader = new TraitConfigLoader(this, storageService, getLogger());
        try {
            configLoader.load();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "[VoidboundTraits] Failed to load trait definitions. Disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 4. Load cost tables and limits from config.yml into StorageService
        int[] purchaseCosts = getConfig().getIntegerList("purchase-costs").stream()
                .mapToInt(Integer::intValue).toArray();
        int[] slotCosts = getConfig().getIntegerList("slot-costs").stream()
                .mapToInt(Integer::intValue).toArray();
        int maxSlots     = getConfig().getInt("max-trait-slots", 13);
        int swapCost     = getConfig().getInt("swap-cost", 2);
        int swapCooldown = getConfig().getInt("swap-cooldown-days", 7);

        // Validate array lengths — fall back to canonical defaults on misconfiguration
        if (purchaseCosts.length == 0) {
            getLogger().warning("[VoidboundTraits] purchase-costs is empty in config.yml — using canonical defaults.");
            purchaseCosts = new int[]{0, 2, 6, 10, 14, 18, 24, 32, 40, 48, 56, 64, 80, 128};
        }
        if (slotCosts.length == 0) {
            getLogger().warning("[VoidboundTraits] slot-costs is empty in config.yml — using canonical defaults.");
            slotCosts = new int[]{12, 16, 20, 24, 28, 32, 40, 64};
        }
        if (swapCooldown <= 0) {
            getLogger().warning("[VoidboundTraits] swap-cooldown-days must be > 0; defaulting to 7.");
            swapCooldown = 7;
        }

        // Trait costs are already loaded by VoidboundCore.setConfig()
        // No need to load them again here

        // 5. Register vbadmin subcommands
        VBAdminRegistry.get().register("removetrait",  new com.voidbound.traits.admin.RemoveTraitHandler(storageService, getLogger()));
        VBAdminRegistry.get().register("pinnacle",     new com.voidbound.traits.admin.PinnacleHandler(storageService, getLogger()));
        VBAdminRegistry.get().register("reloadtraits", new com.voidbound.traits.admin.ReloadTraitsHandler(configLoader, getLogger()));

        // 6. Commands
        TraitsCommand traitCmd = new TraitsCommand(this, profileManager, storageService);
        requireCommand("traits").setExecutor(traitCmd);
        requireCommand("traits").setTabCompleter(traitCmd);

        // 7. Events
        getServer().getPluginManager().registerEvents(this, this);

        // 8. Trait chat listener ([Name] and [trait:tree:n] inline tags)
        TraitChatListener chatListener = new TraitChatListener(this, storageService, getLogger());
        getServer().getPluginManager().registerEvents(chatListener, this);
        if (getServer().getPluginManager().getPlugin("ChatControlRed") != null) {
            chatListener.registerChatControlRedHook();
        }

        // 9. PAPI
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new VoidboundTraitPlaceholders(this, profileManager, storageService).register();
        }

        getLogger().info("[VoidboundTraits] Enabled.");
    }

    @Override
    public void onDisable() {
        instance = null;
        getLogger().info("[VoidboundTraits] Disabled.");
    }

    /** Weekly reset event — clear trait swap cooldowns. */
    @EventHandler
    public void onWeeklyReset(WeeklyResetEvent event) {
        try {
            storageService.weeklyResetTraits();
            getLogger().info("[VoidboundTraits] Weekly reset: trait swap cooldowns cleared.");
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "[VoidboundTraits] Failed to clear trait swap cooldowns on weekly reset.", e);
        }
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) throw new IllegalStateException("[VoidboundTraits] Command '/" + name + "' not in plugin.yml");
        return cmd;
    }

    public void reloadDefinitions() throws Exception {
        configLoader.load();
        getLogger().info("[VoidboundTraits] Trait definitions reloaded.");
    }

    public static VoidboundTraits getInstance() { return instance; }
}
