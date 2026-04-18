package com.voidbound.events;

/**
 * Types of XP events that can be hosted.
 */
public enum EventType {
    /**
     * Training event - collaborative learning session.
     * Players can start. Variable XP (1 per participant, max configurable).
     * Shares daily limit with PLAYER_EVENT.
     */
    TRAINING("training", "Training", "standard"),

    /**
     * Player event - player-hosted RP event.
     * Players can start. Fixed XP reward.
     * Shares daily limit with TRAINING.
     */
    PLAYER_EVENT("player", "Player Event", "standard"),

    /**
     * Staff event - staff-hosted RP event.
     * Staff only. Fixed XP reward.
     * Independent daily limit.
     */
    STAFF_EVENT("staff", "Staff Event", "staff");

    private final String configKey;
    private final String displayName;
    private final String dailyLimitGroup;

    EventType(String configKey, String displayName, String dailyLimitGroup) {
        this.configKey = configKey;
        this.displayName = displayName;
        this.dailyLimitGroup = dailyLimitGroup;
    }

    /**
     * @return the config key (e.g., "training", "player-event", "staff-event")
     */
    public String getConfigKey() {
        return configKey;
    }

    /**
     * @return the display name (e.g., "Training", "Player Event", "Staff Event")
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * @return the daily limit group ("standard" or "staff")
     */
    public String getDailyLimitGroup() {
        return dailyLimitGroup;
    }

    /**
     * @return the weekly cooldown key for this event type (null for staff events)
     */
    public String getWeeklyCooldownKey() {
        switch (this) {
            case TRAINING:
                return "trainEv";
            case PLAYER_EVENT:
                return "playerEv";
            case STAFF_EVENT:
                return null; // Staff events have no weekly cooldown
            default:
                return null;
        }
    }

    /**
     * Parse an event type from a string (case-insensitive).
     *
     * @param str the string to parse
     * @return the EventType, or null if not found
     */
    public static EventType fromString(String str) {
        for (EventType type : values()) {
            if (type.configKey.equalsIgnoreCase(str) || type.name().equalsIgnoreCase(str)) {
                return type;
            }
        }
        return null;
    }
}
