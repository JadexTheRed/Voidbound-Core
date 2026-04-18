package com.voidbound.events;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration holder for event system settings.
 * Loads from config.yml and provides type-safe access.
 */
public class EventConfig {
    // Global settings
    private final String countType;                  // "messages" or "words"
    private final int minWordsPerMessage;
    private final int wordRequirement;
    private final int messageRequirement;
    private final List<String> rpChannels;
    private final int joinMessageCooldownSeconds;

    // Per-event-type settings
    private final EventTypeConfig training;
    private final EventTypeConfig playerEvent;
    private final EventTypeConfig staffEvent;

    /**
     * Per-event-type configuration.
     */
    public static class EventTypeConfig {
        private final int radius;
        private final int maxDurationMinutes;
        private final Integer xpReward;              // null for training (variable)
        private final Integer xpPerParticipant;      // only for training
        private final Integer maxXp;                 // only for training

        public EventTypeConfig(int radius, int maxDurationMinutes, Integer xpReward,
                               Integer xpPerParticipant, Integer maxXp) {
            this.radius = radius;
            this.maxDurationMinutes = maxDurationMinutes;
            this.xpReward = xpReward;
            this.xpPerParticipant = xpPerParticipant;
            this.maxXp = maxXp;
        }

        public int getRadius() { return radius; }
        public int getMaxDurationMinutes() { return maxDurationMinutes; }
        public Integer getXpReward() { return xpReward; }
        public Integer getXpPerParticipant() { return xpPerParticipant; }
        public Integer getMaxXp() { return maxXp; }
    }

    /**
     * Loads event configuration from config.yml.
     *
     * @param config the file configuration
     */
    public EventConfig(FileConfiguration config) {
        ConfigurationSection events = config.getConfigurationSection("events");
        if (events == null) {
            throw new IllegalStateException("Missing 'events' section in config.yml");
        }

        // Global settings
        this.countType = events.getString("count-type", "messages");
        this.minWordsPerMessage = events.getInt("min-words-per-message", 3);
        this.wordRequirement = events.getInt("word-requirement", 10);
        this.messageRequirement = events.getInt("message-requirement", 10);
        this.rpChannels = events.getStringList("rp-channels");
        if (this.rpChannels.isEmpty()) {
            this.rpChannels.addAll(List.of("local", "rp", "whisper")); // defaults
        }
        this.joinMessageCooldownSeconds = events.getInt("join-message-cooldown-seconds", 30);

        // Training config
        ConfigurationSection trainingSection = events.getConfigurationSection("training");
        if (trainingSection == null) {
            throw new IllegalStateException("Missing 'events.training' section in config.yml");
        }
        this.training = new EventTypeConfig(
                trainingSection.getInt("radius", 20),
                trainingSection.getInt("max-duration-minutes", 120),
                null, // no fixed reward for training
                trainingSection.getInt("xp-per-participant", 1),
                trainingSection.getInt("max-xp", 4)
        );

        // Player event config
        ConfigurationSection playerSection = events.getConfigurationSection("player-event");
        if (playerSection == null) {
            throw new IllegalStateException("Missing 'events.player-event' section in config.yml");
        }
        this.playerEvent = new EventTypeConfig(
                playerSection.getInt("radius", 20),
                playerSection.getInt("max-duration-minutes", 120),
                playerSection.getInt("xp-reward", 2),
                null,
                null
        );

        // Staff event config
        ConfigurationSection staffSection = events.getConfigurationSection("staff-event");
        if (staffSection == null) {
            throw new IllegalStateException("Missing 'events.staff-event' section in config.yml");
        }
        this.staffEvent = new EventTypeConfig(
                staffSection.getInt("radius", 20),
                staffSection.getInt("max-duration-minutes", 120),
                staffSection.getInt("xp-reward", 4),
                null,
                null
        );
    }

    // Getters
    public String getCountType() { return countType; }
    public int getMinWordsPerMessage() { return minWordsPerMessage; }
    public int getWordRequirement() { return wordRequirement; }
    public int getMessageRequirement() { return messageRequirement; }
    public List<String> getRpChannels() { return new ArrayList<>(rpChannels); }
    public int getJoinMessageCooldownSeconds() { return joinMessageCooldownSeconds; }

    public EventTypeConfig getTraining() { return training; }
    public EventTypeConfig getPlayerEvent() { return playerEvent; }
    public EventTypeConfig getStaffEvent() { return staffEvent; }

    /**
     * Get config for a specific event type.
     *
     * @param type the event type
     * @return the event type config
     */
    public EventTypeConfig getConfig(EventType type) {
        switch (type) {
            case TRAINING: return training;
            case PLAYER_EVENT: return playerEvent;
            case STAFF_EVENT: return staffEvent;
            default: throw new IllegalArgumentException("Unknown event type: " + type);
        }
    }

    /**
     * Get the requirement count based on count-type.
     *
     * @return word requirement if count-type is "words", message requirement if "messages"
     */
    public int getRequirement() {
        return countType.equalsIgnoreCase("words") ? wordRequirement : messageRequirement;
    }

    /**
     * Check if we're counting words (vs messages).
     *
     * @return true if count-type is "words"
     */
    public boolean isCountingWords() {
        return countType.equalsIgnoreCase("words");
    }
}
