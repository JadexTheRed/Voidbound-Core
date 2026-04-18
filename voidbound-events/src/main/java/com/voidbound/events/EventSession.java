package com.voidbound.events;

import org.bukkit.Location;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.*;

/**
 * Represents a single active event session (training, player event, or staff event).
 */
public class EventSession {
    private final String sessionId;
    private final EventType eventType;
    private final UUID initiatorUuid;
    private final String initiatorName;
    private final Location location;
    private final int radius;
    private final String reason;
    private final Instant startTime;

    // Participants
    private final Set<UUID> participants = new HashSet<>();
    private final Set<UUID> invited = new HashSet<>();
    private final Map<UUID, Integer> progressCounts = new HashMap<>();  // word or message counts
    private final Set<UUID> rewarded = new HashSet<>();
    private final Set<UUID> eligibleForXp = new HashSet<>();  // tracks who can earn XP (set at join time)

    // Join message spam prevention
    private final Map<UUID, Long> lastJoinPrompt = new HashMap<>();

    // Task management
    private BukkitTask endTask;

    /**
     * Creates a new event session.
     *
     * @param sessionId unique session ID
     * @param eventType the event type
     * @param initiatorUuid the player who started the event
     * @param initiatorName the player's name
     * @param location the event location (center point)
     * @param radius the event radius
     * @param reason the event reason/description
     * @param startTime when the event started
     */
    public EventSession(String sessionId, EventType eventType, UUID initiatorUuid, String initiatorName,
                        Location location, int radius, String reason, Instant startTime) {
        this.sessionId = sessionId;
        this.eventType = eventType;
        this.initiatorUuid = initiatorUuid;
        this.initiatorName = initiatorName;
        this.location = location;
        this.radius = radius;
        this.reason = reason;
        this.startTime = startTime;

        // Add initiator as first participant
        this.participants.add(initiatorUuid);
        this.progressCounts.put(initiatorUuid, 0);
    }

    // Getters
    public String getSessionId() { return sessionId; }
    public EventType getEventType() { return eventType; }
    public UUID getInitiatorUuid() { return initiatorUuid; }
    public String getInitiatorName() { return initiatorName; }
    public Location getLocation() { return location; }
    public int getRadius() { return radius; }
    public String getReason() { return reason; }
    public Instant getStartTime() { return startTime; }

    public Set<UUID> getParticipants() { return participants; }
    public Set<UUID> getInvited() { return invited; }
    public Map<UUID, Integer> getProgressCounts() { return progressCounts; }
    public Set<UUID> getRewarded() { return rewarded; }
    public Set<UUID> getEligibleForXp() { return eligibleForXp; }
    public Map<UUID, Long> getLastJoinPrompt() { return lastJoinPrompt; }

    public BukkitTask getEndTask() { return endTask; }
    public void setEndTask(BukkitTask endTask) { this.endTask = endTask; }

    /**
     * Check if a location is within this event's radius.
     *
     * @param loc the location to check
     * @return true if within radius
     */
    public boolean isWithinRadius(Location loc) {
        if (!loc.getWorld().equals(location.getWorld())) return false;
        return loc.distance(location) <= radius;
    }

    /**
     * Check if this event overlaps with another event's radius.
     *
     * @param other the other event
     * @return true if the radii overlap
     */
    public boolean overlaps(EventSession other) {
        if (!this.location.getWorld().equals(other.location.getWorld())) return false;
        double distance = this.location.distance(other.location);
        return distance < (this.radius + other.radius);
    }

    /**
     * Check if a join prompt should be sent to a player (anti-spam).
     *
     * @param uuid the player UUID
     * @param cooldownSeconds cooldown in seconds
     * @return true if enough time has passed since last prompt
     */
    public boolean shouldSendJoinPrompt(UUID uuid, int cooldownSeconds) {
        long lastPrompt = lastJoinPrompt.getOrDefault(uuid, 0L);
        return System.currentTimeMillis() - lastPrompt > (cooldownSeconds * 1000L);
    }

    /**
     * Record that a join prompt was sent to a player.
     *
     * @param uuid the player UUID
     */
    public void recordJoinPrompt(UUID uuid) {
        lastJoinPrompt.put(uuid, System.currentTimeMillis());
    }
}
