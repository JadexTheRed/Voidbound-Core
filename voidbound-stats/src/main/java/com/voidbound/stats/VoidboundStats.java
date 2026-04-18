package com.voidbound.stats;

import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VBAdminRegistry;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.event.DailyResetEvent;
import com.voidbound.api.event.WeeklyResetEvent;
import com.voidbound.stats.hp.ToughnessTracker;
import com.voidbound.stats.hp.admin.SetHpHandler;
import com.voidbound.stats.hp.commands.HealCommand;
import com.voidbound.stats.hp.commands.HpCommand;
import com.voidbound.stats.placeholders.PrimePlaceholders;
import com.voidbound.stats.placeholders.XpPlaceholders;
import com.voidbound.stats.prime.PrimeCommand;
import com.voidbound.stats.prime.admin.CheckPrimeHandler;
import com.voidbound.stats.prime.admin.PrimeAdminHandler;
import com.voidbound.stats.xp.admin.ClearXpLogHandler;
import com.voidbound.stats.xp.admin.VBAdminXpHandler;
import com.voidbound.stats.xp.admin.XpLogHandler;
import com.voidbound.stats.xp.commands.XpCommand;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Main class for VoidboundStats — owns the XP, HP, and PRIME systems.
 *
 * Hard-depends on VoidboundCore (guaranteed load order; uses centralized StorageService).
 * Listens for WeeklyResetEvent and DailyResetEvent (fired by voidbound-core) to trigger resets.
 */
public final class VoidboundStats extends JavaPlugin implements Listener {

    private static VoidboundStats instance;

    @Override
    public void onEnable() {
        instance = this;

        // Load config (only create if doesn't exist)
        if (!new java.io.File(getDataFolder(), "config.yml").exists()) {
            saveDefaultConfig();
        }
        reloadConfig();

        // Get profile provider from VoidboundCore
        VoidboundProvider profileProvider = ServiceLocator.get(VoidboundProvider.class).orElse(null);
        if (profileProvider == null) {
            getLogger().severe("[VoidboundStats] VoidboundCore not found - disabling");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Get StorageService from VoidboundCore
        StorageService storageService = ServiceLocator.get(StorageService.class).orElse(null);
        if (storageService == null) {
            getLogger().severe("[VoidboundStats] StorageService not available - disabling");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Create ToughnessTracker for HP system
        ToughnessTracker toughnessTracker = new ToughnessTracker();

        // Get TraitProvider if available
        TraitProvider traitProvider = ServiceLocator.get(TraitProvider.class).orElse(null);

        // Register XP commands
        XpCommand xpCmd = new XpCommand(this, profileProvider);
        requireCommand("xp").setExecutor(xpCmd);
        requireCommand("xp").setTabCompleter(xpCmd);

        // Register HP commands
        HpCommand hpCmd = new HpCommand(this, profileProvider, toughnessTracker);
        requireCommand("hp").setExecutor(hpCmd);
        requireCommand("hp").setTabCompleter(hpCmd);

        HealCommand healCmd = new HealCommand(this, toughnessTracker, traitProvider, getLogger());
        requireCommand("heal").setExecutor(healCmd);
        requireCommand("heal").setTabCompleter(healCmd);

        // Register PRIME commands
        PrimeCommand primeCmd = new PrimeCommand(this, profileProvider, storageService);
        requireCommand("prime").setExecutor(primeCmd);
        requireCommand("prime").setTabCompleter(primeCmd);

        // Register vbadmin handlers
        XpLogHandler xpLogHandler = new XpLogHandler(getLogger());
        ClearXpLogHandler clearXpLogHandler = new ClearXpLogHandler(getLogger());

        // Register consolidated vbadmin xp handler (all XP commands under /vbadmin xp)
        VBAdminRegistry.get().register("xp", new VBAdminXpHandler(
                this, profileProvider, xpLogHandler, clearXpLogHandler));

        // Register HP admin handler
        VBAdminRegistry.get().register("sethp", new SetHpHandler(getLogger()));

        // Register PRIME admin handlers
        VBAdminRegistry.get().register("checkprime", new CheckPrimeHandler());
        VBAdminRegistry.get().register("prime", new PrimeAdminHandler());

        // Register event listeners for reset events
        getServer().getPluginManager().registerEvents(this, this);

        // PAPI
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new XpPlaceholders(this, profileProvider).register();
            new PrimePlaceholders(this, profileProvider).register();
        }

        getLogger().info("[VoidboundStats] Enabled.");
    }

    @Override
    public void onDisable() {
        instance = null;
        getLogger().info("[VoidboundStats] Disabled.");
    }

    /** Handles weekly reset of XP cooldowns when voidbound-core fires the weekly reset. */
    @EventHandler
    public void onWeeklyReset(WeeklyResetEvent event) {
        // Weekly reset is handled by StorageService in voidbound-core
        // XP cooldowns (trainEv, playerEv) are reset
        // Weekly XP totals are reset
        getLogger().info("[VoidboundStats] Weekly reset complete (handled by StorageService)");
    }

    /** Handles daily reset for HP passive healing when voidbound-core fires the daily reset. */
    @EventHandler
    public void onDailyReset(DailyResetEvent event) {
        // Daily reset is handled by StorageService in voidbound-core
        // HP passive healing (+1 HP/day) is applied
        getLogger().info("[VoidboundStats] Daily reset complete (handled by StorageService)");
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) throw new IllegalStateException("[VoidboundStats] Command '/" + name + "' not in plugin.yml");
        return cmd;
    }

    public static VoidboundStats getInstance() { return instance; }
}
