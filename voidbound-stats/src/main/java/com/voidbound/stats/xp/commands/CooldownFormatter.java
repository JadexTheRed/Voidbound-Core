package com.voidbound.stats.xp.commands;

import com.voidbound.api.Colors;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Utility for formatting cooldown display text.
 * Shared between XpCommand and VBAdminXpHandler to avoid code duplication.
 */
public class CooldownFormatter {

    /**
     * Formats cooldown information for display (new format with weekly XP).
     * Returns a list of formatted lines showing cooldown status.
     *
     * @param profileName the profile name
     * @param weeklyXp the weekly XP earned
     * @param maxWeeklyXp the max weekly XP
     * @param nextResetTime the next weekly reset time
     * @param cooldowns map of cooldown type to timestamp
     * @return list of formatted display lines
     */
    public static List<String> formatCooldowns(String profileName, int weeklyXp, int maxWeeklyXp,
                                                ZonedDateTime nextResetTime, Map<String, Optional<Instant>> cooldowns) {
        List<String> lines = new ArrayList<>();

        // Weekly reset time
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("EEEE, MMM d 'at' h:mm a z");
        String resetTime = nextResetTime.format(formatter);
        lines.add(Colors.DIM + "Weekly reset at " + Colors.HI + resetTime);

        // Profile name
        lines.add(Colors.DIM + "Profile: " + Colors.HI + profileName);

        // Weekly XP
        String xpColor = (weeklyXp >= maxWeeklyXp) ? Colors.ERR : Colors.OK;
        lines.add(Colors.DIM + "Weekly XP: " + xpColor + weeklyXp + Colors.DIM + " / " + Colors.HI + maxWeeklyXp);

        // Cooldowns header
        lines.add(Colors.DIM + "Cooldowns:");

        // Training cooldown (trainEv)
        lines.add(formatCooldownLine("Training", cooldowns.get("trainEv")));

        // Player event cooldown (playerEv)
        lines.add(formatCooldownLine("Player Event", cooldowns.get("playerEv")));

        return lines;
    }

    /**
     * Formats a single cooldown line.
     *
     * @param displayName the display name (e.g., "Training", "Player Event")
     * @param cooldown the cooldown timestamp (empty if not active)
     * @return formatted line
     */
    private static String formatCooldownLine(String displayName, Optional<Instant> cooldown) {
        if (cooldown.isPresent()) {
            return Colors.DIM + "  " + displayName + ": " + Colors.ERR + "Unavailable";
        } else {
            return Colors.DIM + "  " + displayName + ": " + Colors.OK + "Available";
        }
    }

    /**
     * Checks if a cooldown is still active (within 7 days).
     *
     * @param timestamp the cooldown timestamp
     * @return true if cooldown is active
     */
    private static boolean isCooldownActive(Instant timestamp) {
        Duration elapsed = Duration.between(timestamp, Instant.now());
        return elapsed.compareTo(Duration.ofDays(7)) < 0;
    }

    /**
     * Formats the time remaining until cooldown expires.
     * Shows "X days Y hours" format.
     *
     * @param cooldownStart the cooldown start timestamp
     * @return formatted time remaining (e.g., "3 days 5 hours")
     */
    private static String formatTimeRemaining(Instant cooldownStart) {
        Instant cooldownEnd = cooldownStart.plus(Duration.ofDays(7));
        Duration remaining = Duration.between(Instant.now(), cooldownEnd);

        long days = remaining.toDays();
        long hours = remaining.toHours() % 24;

        if (days > 0) {
            return days + " day" + (days != 1 ? "s" : "") + " " + hours + " hour" + (hours != 1 ? "s" : "");
        } else {
            return hours + " hour" + (hours != 1 ? "s" : "");
        }
    }

    /**
     * Returns a user-friendly display name for a cooldown type.
     *
     * @param type the cooldown type ("train", "player", "daily", "all")
     * @return the display name
     */
    public static String getCooldownDisplayName(String type) {
        switch (type) {
            case "train":  return "Training cooldown";
            case "player": return "Player Event cooldown";
            case "daily":  return "Daily cooldown";
            case "all":    return "All cooldowns";
            default:       return type;
        }
    }
}
