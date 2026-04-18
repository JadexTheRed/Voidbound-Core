package com.voidbound.profiles;

import com.voidbound.api.event.DailyResetEvent;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.logging.Logger;

/**
 * Schedules and fires DailyResetEvent every day at 12:00 AM in the configured timezone.
 *
 * Other plugins (e.g. voidbound-hp) register @EventHandler for DailyResetEvent
 * to perform their own daily reset logic without owning their own scheduler.
 */
public class DailyResetScheduler {

    private final Plugin  plugin;
    private final Logger  logger;
    private final ZoneId  timezone;

    /**
     * @param plugin   the plugin instance (voidbound-core)
     * @param logger   the plugin logger
     * @param timezone the timezone for the midnight reset (e.g. "America/New_York")
     */
    public DailyResetScheduler(Plugin plugin, Logger logger, ZoneId timezone) {
        this.plugin   = plugin;
        this.logger   = logger;
        this.timezone = timezone;
    }

    /**
     * Starts the scheduler.
     * Computes the next midnight in the configured timezone and schedules the repeating daily task.
     */
    public void start() {
        ZonedDateTime now          = ZonedDateTime.now(timezone);
        ZonedDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(timezone);

        if (!nextMidnight.isAfter(now)) nextMidnight = nextMidnight.plusDays(1);

        long initialDelayTicks = Duration.between(now, nextMidnight).toSeconds() * 20L;
        long dailyTicks        = 24L * 60 * 60 * 20;

        logger.info("Daily reset scheduled for " + nextMidnight
                + " (in " + (Duration.between(now, nextMidnight).toHours()) + " hours).");

        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            logger.info("Daily reset firing...");
            Bukkit.getPluginManager().callEvent(new DailyResetEvent());
        }, initialDelayTicks, dailyTicks);
    }
}
