package com.voidbound.profiles;

import com.voidbound.api.event.WeeklyResetEvent;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.logging.Logger;

/**
 * Schedules and fires WeeklyResetEvent every Sunday at 12:00 AM in the configured timezone.
 *
 * Other plugins (e.g. voidbound-xp, voidbound-traits) register @EventHandler for WeeklyResetEvent
 * to perform their own weekly reset logic without owning their own scheduler.
 */
public class WeeklyResetScheduler {

    private final Plugin  plugin;
    private final Logger  logger;
    private final ZoneId  timezone;

    /**
     * @param plugin   the plugin instance (voidbound-core)
     * @param logger   the plugin logger
     * @param timezone the timezone for the Sunday midnight reset (e.g. "America/New_York")
     */
    public WeeklyResetScheduler(Plugin plugin, Logger logger, ZoneId timezone) {
        this.plugin   = plugin;
        this.logger   = logger;
        this.timezone = timezone;
    }

    /**
     * Starts the scheduler.
     * Computes the next Sunday at 12:00 AM in the configured timezone and schedules the repeating reset task.
     */
    public void start() {
        ZonedDateTime now        = ZonedDateTime.now(timezone);
        ZonedDateTime nextSunday = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                .withHour(0).withMinute(0).withSecond(0).withNano(0);

        if (!nextSunday.isAfter(now)) nextSunday = nextSunday.plusWeeks(1);

        long initialDelayTicks = Duration.between(now, nextSunday).toSeconds() * 20L;
        long weeklyTicks       = 7L * 24L * 60 * 60 * 20;

        logger.info("Weekly reset scheduled for " + nextSunday
                + " (in " + (Duration.between(now, nextSunday).toHours()) + " hours).");

        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            logger.info("Weekly reset firing...");

            Bukkit.getPluginManager().callEvent(new WeeklyResetEvent());

            Bukkit.getScheduler().runTask(plugin, () ->
                    Bukkit.broadcastMessage("§6§l[PRIME] §bWeekly cooldowns have reset!")
            );
        }, initialDelayTicks, weeklyTicks);
    }

    /**
     * Returns the next Sunday reset time (Sunday 12:00 AM in configured timezone).
     *
     * @return ZonedDateTime of the next reset
     */
    public ZonedDateTime getNextResetTime() {
        ZonedDateTime now        = ZonedDateTime.now(timezone);
        ZonedDateTime nextSunday = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                .withHour(0).withMinute(0).withSecond(0).withNano(0);

        if (!nextSunday.isAfter(now)) nextSunday = nextSunday.plusWeeks(1);

        return nextSunday;
    }
}
