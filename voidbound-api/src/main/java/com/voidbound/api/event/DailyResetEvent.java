package com.voidbound.api.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired by voidbound-core's DailyResetScheduler every day at 12:00 AM in the configured timezone.
 *
 * Other plugins listen for this event to perform their own daily reset logic:
 *   - voidbound-hp: triggers passive +1 HP heal for all profiles
 *
 * Fired async (from DailyResetScheduler's async task).
 *
 * Usage:
 *   @EventHandler
 *   public void onDailyReset(DailyResetEvent event) {
 *       // daily reset logic here
 *   }
 */
public class DailyResetEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    public DailyResetEvent() {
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
