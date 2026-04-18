package com.voidbound.api.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired by voidbound-core's WeeklyResetScheduler every Sunday at 12:00 AM in the configured timezone.
 *
 * Other plugins listen for this event to perform their own weekly reset logic:
 *   - voidbound-xp: resets XP cooldowns (train / player event / staff event)
 *   - voidbound-traits: clears all trait swap cooldowns
 *
 * Fired async (from WeeklyResetScheduler's async task).
 *
 * Usage:
 *   @EventHandler
 *   public void onWeeklyReset(WeeklyResetEvent event) {
 *       // weekly reset logic here
 *   }
 */
public class WeeklyResetEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    public WeeklyResetEvent() {
        super(true); // async = true
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
