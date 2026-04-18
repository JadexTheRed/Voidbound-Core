package com.voidbound.events;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.voidbound.api.Colors;
import com.voidbound.api.event.RegionEnteredEvent;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.VoidboundProvider;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages all active event sessions (training, player events, staff events).
 * Handles session creation, joining, progress tracking, and XP awards.
 */
public class EventManager implements Listener {
    private final Plugin plugin;
    private final VoidboundProvider profileManager;
    private EventConfig config;  // non-final so it can be updated on reload
    private final Logger logger;

    // WorldGuard integration (optional)
    private boolean worldGuardEnabled = false;

    // Active sessions
    private final Map<String, EventSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerToSession = new ConcurrentHashMap<>();  // participant tracking
    private final Map<UUID, String> initiatorToSession = new ConcurrentHashMap<>();  // initiator tracking

    // Staff override pending confirmations
    private final Map<UUID, PendingOverride> pendingOverrides = new ConcurrentHashMap<>();

    private int sessionCounter = 0;

    /**
     * Pending staff override confirmation.
     */
    private static class PendingOverride {
        final EventType eventType;
        final String reason;
        final Location location;
        final long expiresAt;

        PendingOverride(EventType eventType, String reason, Location location, long expiresAt) {
            this.eventType = eventType;
            this.reason = reason;
            this.location = location;
            this.expiresAt = expiresAt;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    /**
     * Constructs an EventManager.
     *
     * @param plugin the plugin instance
     * @param profileManager the profile manager
     * @param config the event configuration
     * @param logger the logger
     */
    public EventManager(Plugin plugin, VoidboundProvider profileManager, EventConfig config, Logger logger) {
        this.plugin = plugin;
        this.profileManager = profileManager;
        this.config = config;
        this.logger = logger;
    }

    /**
     * Enable WorldGuard integration for automatic region-based invites.
     *
     * @param enabled true to enable WorldGuard integration
     */
    public void setWorldGuardEnabled(boolean enabled) {
        this.worldGuardEnabled = enabled;
        if (enabled) {
            logger.info("[EventManager] WorldGuard integration enabled - using region entry events for invites.");
        }
    }

    /**
     * Updates the event configuration. Called when config is reloaded.
     *
     * @param newConfig the new event configuration
     */
    public void updateConfig(EventConfig newConfig) {
        this.config = newConfig;
        logger.info("[EventManager] Event configuration reloaded.");
    }

    /**
     * Clean up orphaned event regions from previous server sessions.
     * Called on plugin startup to remove regions from crashed/improperly ended events.
     */
    public void cleanupOrphanedEventRegions() {
        if (!worldGuardEnabled) return;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            int totalRemoved = 0;

            // Check all loaded worlds
            for (World world : Bukkit.getWorlds()) {
                RegionManager regions = container.get(BukkitAdapter.adapt(world));
                if (regions == null) continue;

                // Find all event_ regions
                List<String> toRemove = new ArrayList<>();
                for (String regionId : regions.getRegions().keySet()) {
                    if (regionId.startsWith("event_")) {
                        toRemove.add(regionId);
                    }
                }

                // Remove them
                for (String regionId : toRemove) {
                    regions.removeRegion(regionId);
                    totalRemoved++;
                }
            }

            if (totalRemoved > 0) {
                logger.info("[EventManager] Cleaned up " + totalRemoved + " orphaned event regions from previous sessions.");
            }
        } catch (Exception e) {
            logger.warning("[EventManager] Failed to cleanup orphaned event regions: " + e.getMessage());
        }
    }

    /**
     * Create a WorldGuard region for an event.
     * Region is a square (±radius horizontal) with vertical bounds of ±radius/2 from event location.
     *
     * @param session the event session
     */
    private void createEventRegion(EventSession session) {
        if (!worldGuardEnabled) return;

        try {
            Location loc = session.getLocation();
            int radius = session.getRadius();
            int halfRadius = radius / 2;

            BlockVector3 min = BlockVector3.at(
                    loc.getBlockX() - radius,
                    loc.getBlockY() - halfRadius,
                    loc.getBlockZ() - radius
            );
            BlockVector3 max = BlockVector3.at(
                    loc.getBlockX() + radius,
                    loc.getBlockY() + halfRadius,
                    loc.getBlockZ() + radius
            );

            ProtectedCuboidRegion region = new ProtectedCuboidRegion("event_" + session.getSessionId(), min, max);

            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager regions = container.get(BukkitAdapter.adapt(loc.getWorld()));

            if (regions != null) {
                regions.addRegion(region);
                logger.info("[EventManager] Created WorldGuard region for event " + session.getSessionId());
            } else {
                logger.warning("[EventManager] Failed to get RegionManager for world " + loc.getWorld().getName());
            }
        } catch (Exception e) {
            logger.warning("[EventManager] Failed to create WorldGuard region: " + e.getMessage());
        }
    }

    /**
     * Delete a WorldGuard region for an event.
     *
     * @param sessionId the session ID
     * @param world the world the event was in
     */
    private void deleteEventRegion(String sessionId, World world) {
        if (!worldGuardEnabled) return;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager regions = container.get(BukkitAdapter.adapt(world));

            if (regions != null) {
                regions.removeRegion("event_" + sessionId);
                logger.info("[EventManager] Deleted WorldGuard region for event " + sessionId);
            }
        } catch (Exception e) {
            logger.warning("[EventManager] Failed to delete WorldGuard region: " + e.getMessage());
        }
    }

    /**
     * Check if a player is inside a specific event's WorldGuard region.
     *
     * @param player the player to check
     * @param sessionId the event session ID
     * @return true if the player is in the region, false otherwise
     */
    private boolean isPlayerInEventRegion(Player player, String sessionId) {
        if (!worldGuardEnabled) return false;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager regions = container.get(BukkitAdapter.adapt(player.getWorld()));

            if (regions != null) {
                ProtectedRegion region = regions.getRegion("event_" + sessionId);
                if (region != null) {
                    com.sk89q.worldedit.util.Location loc = BukkitAdapter.adapt(player.getLocation());
                    return region.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
                }
            }
        } catch (Exception e) {
            // Fall through to return false
        }
        return false;
    }

    /**
     * Start a new event.
     *
     * @param player the player starting the event
     * @param eventType the event type
     * @param reason the event reason/description
     * @param isStaff true if player is staff (for override capability)
     * @return error message if failed, null if successful
     */
    public String startEvent(Player player, EventType eventType, String reason, boolean isStaff) {
        UUID uuid = player.getUniqueId();

        // Check for active profile
        String profileId = profileManager.getActiveProfileId(uuid);
        if (profileId == null) {
            return Colors.ERR + "You must have an active character profile to start an event.";
        }

        // Check if player already has an event running
        if (initiatorToSession.containsKey(uuid)) {
            return Colors.ERR + "You already have an event running. End it first with " + Colors.HI + "/event end";
        }

        // Check if player is in another event
        if (playerToSession.containsKey(uuid)) {
            return Colors.ERR + "You're already participating in another event.";
        }

        // Check weekly cooldown (trainEv for training, playerEv for player events, none for staff)
        String weeklyCooldownKey = eventType.getWeeklyCooldownKey();
        try {
            if (weeklyCooldownKey != null && VoidboundAPI.getStorageService().isCooldownActive(profileId, weeklyCooldownKey)) {
                return Colors.ERR + "You have already hosted a " + eventType.getDisplayName() +
                       " this week. Cooldowns reset on Sunday.";
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Failed to check cooldown for profile " + profileId, e);
            return Colors.ERR + "Database error while checking cooldown.";
        }

        // Check for overlapping events
        Location location = player.getLocation();
        EventConfig.EventTypeConfig eventConfig = config.getConfig(eventType);
        int radius = eventConfig.getRadius();

        for (EventSession session : activeSessions.values()) {
            EventSession testSession = new EventSession("test", eventType, uuid, player.getName(),
                    location, radius, reason, Instant.now());

            if (testSession.overlaps(session)) {
                // Staff can override player events
                if (isStaff && eventType == EventType.STAFF_EVENT && session.getEventType() != EventType.STAFF_EVENT) {
                    return requestStaffOverride(player, session, eventType, reason, location);
                }
                return Colors.ERR + "Another event is already active nearby. Events cannot overlap.";
            }
        }

        // Create session
        return createSession(player, profileId, eventType, reason, location, radius);
    }

    /**
     * Request staff override confirmation for overlapping event.
     */
    private String requestStaffOverride(Player staff, EventSession overlappingSession,
                                       EventType newEventType, String reason, Location location) {
        // Store pending override
        long expiresAt = System.currentTimeMillis() + 60000; // 60 second timeout
        pendingOverrides.put(staff.getUniqueId(), new PendingOverride(newEventType, reason, location, expiresAt));

        // Send clickable confirmation message
        TextComponent msg = new TextComponent(Colors.ERR + "Player event by " + Colors.HI +
                overlappingSession.getInitiatorName() + Colors.ERR + " is active here. ");

        TextComponent confirm = new TextComponent(Colors.OK + "[CLICK TO CONFIRM]");
        confirm.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vbadmin xp event confirm"));
        confirm.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new Text(Colors.DIM + "Cancel player event and start staff event")));

        msg.addExtra(confirm);
        staff.spigot().sendMessage(msg);

        return null; // No error message, confirmation sent
    }

    /**
     * Confirm staff override and start staff event.
     *
     * @param staff the staff member confirming
     * @return error message if failed, null if successful
     */
    public String confirmStaffOverride(Player staff) {
        PendingOverride pending = pendingOverrides.remove(staff.getUniqueId());

        if (pending == null) {
            return Colors.ERR + "No pending override confirmation.";
        }

        if (pending.isExpired()) {
            return Colors.ERR + "Override confirmation expired. Please try again.";
        }

        // Find and end overlapping player event
        EventSession toEnd = null;
        for (EventSession session : activeSessions.values()) {
            if (session.getEventType() != EventType.STAFF_EVENT &&
                session.getLocation().getWorld().equals(pending.location.getWorld()) &&
                session.getLocation().distance(pending.location) < (session.getRadius() + config.getConfig(pending.eventType).getRadius())) {
                toEnd = session;
                break;
            }
        }

        if (toEnd != null) {
            // Notify participants
            for (UUID uuid : toEnd.getParticipants()) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    p.sendMessage(Colors.ERR + "Event ended by staff to start a staff event.");
                }
            }
            endSession(toEnd.getSessionId(), false); // Don't award XP
        }

        // Create staff event
        String profileId = profileManager.getActiveProfileId(staff.getUniqueId());
        if (profileId == null) {
            return Colors.ERR + "You must have an active character profile.";
        }

        return createSession(staff, profileId, pending.eventType, pending.reason,
                pending.location, config.getConfig(pending.eventType).getRadius());
    }

    /**
     * Create a new event session.
     */
    private String createSession(Player initiator, String profileId, EventType eventType,
                                 String reason, Location location, int radius) {
        String sessionId = "event_" + (++sessionCounter);
        EventSession session = new EventSession(sessionId, eventType, initiator.getUniqueId(),
                initiator.getName(), location, radius, reason, Instant.now());

        activeSessions.put(sessionId, session);
        playerToSession.put(initiator.getUniqueId(), sessionId);
        initiatorToSession.put(initiator.getUniqueId(), sessionId);

        // Initiator is eligible for XP (set cooldown now)
        session.getEligibleForXp().add(initiator.getUniqueId());
        recordDailyParticipation(profileId, eventType.getDailyLimitGroup());

        // Create WorldGuard region for automatic invites (if enabled)
        createEventRegion(session);

        // Scan for nearby eligible players (initial scan, or fallback if WorldGuard disabled)
        int inviteCount = 0;
        for (Player nearby : Bukkit.getOnlinePlayers()) {
            if (nearby.equals(initiator)) continue;
            if (!session.isWithinRadius(nearby.getLocation())) continue;
            if (playerToSession.containsKey(nearby.getUniqueId())) continue;

            String nearbyProfileId = profileManager.getActiveProfileId(nearby.getUniqueId());
            if (nearbyProfileId == null) continue;

            // Send invite (anyone can join, even if already participated)
            session.getInvited().add(nearby.getUniqueId());
            sendJoinPrompt(nearby, session);
            inviteCount++;
        }

        // Schedule event end
        EventConfig.EventTypeConfig eventConfig = config.getConfig(eventType);
        long maxDurationTicks = eventConfig.getMaxDurationMinutes() * 60 * 20L;
        BukkitTask endTask = Bukkit.getScheduler().runTaskLater(plugin,
                () -> endSession(sessionId, true), maxDurationTicks);
        session.setEndTask(endTask);

        // Send confirmation to initiator
        initiator.sendMessage(Colors.OK + eventType.getDisplayName() + " started!");
        initiator.sendMessage(Colors.DIM + "Reason: " + Colors.WHITE + reason);
        initiator.sendMessage(Colors.DIM + "Nearby players invited: " + Colors.HI + inviteCount);
        initiator.sendMessage(Colors.DIM + "Type to earn XP when you reach " + Colors.HI +
                config.getRequirement() + " " + (config.isCountingWords() ? "words" : "messages"));

        logger.info(eventType.name() + " event " + sessionId + " started by " + initiator.getName());
        return null; // Success
    }

    /**
     * Send join prompt to a player.
     */
    private void sendJoinPrompt(Player player, EventSession session) {
        // Create clickable [Join Event] text
        TextComponent joinButton = new TextComponent(Colors.OK + "§l[Join Event]");
        joinButton.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event join"));

        // Build hover text with reason
        String hoverText = Colors.OK + "Click to join this event\n\n" +
                Colors.HI + "Reason: " + Colors.WHITE + session.getReason() + "\n\n" +
                Colors.DIM + "or type " + Colors.WHITE + "/event join";
        joinButton.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(hoverText)));

        // Add non-clickable event details
        TextComponent details = new TextComponent(" " + Colors.RESET + Colors.DIM +
                session.getInitiatorName() + " started a " + Colors.HI + session.getEventType().getDisplayName() +
                Colors.DIM + ".");

        joinButton.addExtra(details);
        player.spigot().sendMessage(joinButton);
        session.recordJoinPrompt(player.getUniqueId());
    }

    /**
     * Check if a profile can participate in an event type (cooldown and daily limit).
     */
    private boolean canParticipate(String profileId, EventType eventType) {
        // Check if on cooldown for this event's limit group
        return !hasParticipatedToday(profileId, eventType.getDailyLimitGroup());
    }

    /**
     * Check if profile has already participated in this daily limit group today.
     */
    private boolean hasParticipatedToday(String profileId, String limitGroup) {
        String sql = "SELECT last_participation_date FROM event_daily_participation " +
                     "WHERE profile_id = ? AND limit_group = ?";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            pstmt.setString(1, profileId);
            pstmt.setString(2, limitGroup);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    String lastDate = rs.getString("last_participation_date");
                    String today = LocalDate.now(ZoneId.of("America/New_York")).toString();
                    return lastDate.equals(today);
                }
            }
        } catch (SQLException e) {
            logger.warning("Failed to check daily participation: " + e.getMessage());
        }
        return false;
    }

    /**
     * End an event session.
     *
     * @param sessionId the session ID
     * @param awardXp whether to award XP to completed participants (ignored, XP already awarded on completion)
     */
    public void endSession(String sessionId, boolean awardXp) {
        EventSession session = activeSessions.remove(sessionId);
        if (session == null) return;

        // Delete WorldGuard region (if enabled)
        deleteEventRegion(sessionId, session.getLocation().getWorld());

        // Cancel scheduled end task
        if (session.getEndTask() != null && !session.getEndTask().isCancelled()) {
            session.getEndTask().cancel();
        }

        // Clear cooldowns for participants who didn't complete the event
        // (they shouldn't be penalized for the event ending before they finished)
        // Note: Participants who DID complete are already logged to event_log when they reach the threshold
        for (UUID uuid : session.getParticipants()) {
            boolean completed = session.getRewarded().contains(uuid);
            boolean wasEligible = session.getEligibleForXp().contains(uuid);

            if (!completed && wasEligible) {
                String profileId = profileManager.getActiveProfileId(uuid);
                if (profileId != null) {
                    clearDailyParticipation(profileId, session.getEventType().getDailyLimitGroup());
                    logger.info("Cleared cooldown for incomplete participant " + uuid + " in event " + sessionId);
                }
            }
        }

        // Notify all participants
        for (UUID uuid : session.getParticipants()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                p.sendMessage(Colors.GOLD + session.getEventType().getDisplayName() + " has ended.");

                // Notify if cooldown was cleared
                boolean completed = session.getRewarded().contains(uuid);
                boolean wasEligible = session.getEligibleForXp().contains(uuid);
                if (!completed && wasEligible) {
                    p.sendMessage(Colors.DIM + "You didn't complete the event, so your cooldown was cleared.");
                }
            }
            playerToSession.remove(uuid);
        }

        // Remove initiator tracking
        initiatorToSession.remove(session.getInitiatorUuid());

        logger.info(session.getEventType().name() + " event " + sessionId + " ended. " +
                "Participants: " + session.getParticipants().size() + ", Rewarded: " + session.getRewarded().size());
    }

    /**
     * Join a nearby event.
     *
     * @param player the player joining
     * @return error message if failed, success message if successful
     */
    public String joinEvent(Player player) {
        UUID uuid = player.getUniqueId();

        // Check for active profile
        String profileId = profileManager.getActiveProfileId(uuid);
        if (profileId == null) {
            return Colors.ERR + "You must have an active character profile to join events.";
        }

        // Check if already in an event
        if (playerToSession.containsKey(uuid)) {
            return Colors.ERR + "You're already in an event.";
        }

        // Find nearby event - check WorldGuard region first, fall back to radius
        EventSession nearestEvent = null;
        for (EventSession session : activeSessions.values()) {
            // Check WorldGuard region if enabled
            if (worldGuardEnabled && isPlayerInEventRegion(player, session.getSessionId())) {
                nearestEvent = session;
                break;
            }
            // Fall back to radius check if WorldGuard disabled or region not found
            if (session.isWithinRadius(player.getLocation())) {
                nearestEvent = session;
                break;
            }
        }

        if (nearestEvent == null) {
            return Colors.ERR + "No active event nearby.";
        }

        // Check if already participated today (can still join, just won't get XP)
        boolean alreadyParticipated = hasParticipatedToday(profileId, nearestEvent.getEventType().getDailyLimitGroup());
        boolean eligibleForXp = !alreadyParticipated;

        // Join session
        nearestEvent.getParticipants().add(uuid);
        nearestEvent.getProgressCounts().put(uuid, 0);
        nearestEvent.getInvited().remove(uuid);
        playerToSession.put(uuid, nearestEvent.getSessionId());

        // Track XP eligibility (locked at join time, won't change even if reset happens mid-event)
        if (eligibleForXp) {
            nearestEvent.getEligibleForXp().add(uuid);
            recordDailyParticipation(profileId, nearestEvent.getEventType().getDailyLimitGroup());
        }

        // Send join message
        player.sendMessage(Colors.OK + "Joined " + nearestEvent.getEventType().getDisplayName() + "!");
        if (!eligibleForXp) {
            player.sendMessage(Colors.DIM + "You've already participated today, so you won't earn XP.");
            player.sendMessage(Colors.DIM + "But you still count toward the participant total for others!");
        } else {
            player.sendMessage(Colors.DIM + "Type to earn XP when you reach " + Colors.HI +
                    config.getRequirement() + " " + (config.isCountingWords() ? "words" : "messages"));
        }

        return null; // Success
    }

    /**
     * Player-initiated end of their own event.
     *
     * @param player the player ending their event
     * @return error message if failed, null if successful
     */
    public String endPlayerEvent(Player player) {
        String sessionId = initiatorToSession.get(player.getUniqueId());
        if (sessionId == null) {
            return Colors.ERR + "You don't have an active event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            return Colors.ERR + "Event not found.";
        }

        endSession(sessionId, true); // Award XP to completed participants
        player.sendMessage(Colors.OK + "Event ended.");
        return null;
    }

    /**
     * Leave an event voluntarily (no XP awarded).
     * If player hasn't completed the event yet, their cooldown is cleared.
     *
     * @param player the player leaving
     * @return error message if failed, success message if successful
     */
    public String leaveEvent(Player player) {
        UUID uuid = player.getUniqueId();
        String sessionId = playerToSession.get(uuid);

        if (sessionId == null) {
            return Colors.ERR + "You're not in an event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            return Colors.ERR + "Event not found.";
        }

        // Check if they're the host
        if (uuid.equals(session.getInitiatorUuid())) {
            return Colors.ERR + "You're the event host. Use " + Colors.HI + "/event end" +
                   Colors.ERR + " to end the event for everyone.";
        }

        // Clear cooldown if they haven't completed yet AND were eligible for XP
        boolean completed = session.getRewarded().contains(uuid);
        boolean wasEligible = session.getEligibleForXp().contains(uuid);
        if (!completed && wasEligible) {
            String profileId = profileManager.getActiveProfileId(uuid);
            if (profileId != null) {
                clearDailyParticipation(profileId, session.getEventType().getDailyLimitGroup());
                player.sendMessage(Colors.DIM + "Your daily participation cooldown has been cleared.");
            }
        }

        // Remove from session
        session.getParticipants().remove(uuid);
        session.getProgressCounts().remove(uuid);
        session.getRewarded().remove(uuid);
        session.getEligibleForXp().remove(uuid);
        playerToSession.remove(uuid);

        player.sendMessage(Colors.OK + "You left the event.");
        logger.info(player.getName() + " voluntarily left event " + sessionId +
                (completed ? " (already completed)" : " (cooldown cleared)"));

        return null; // Success
    }

    /**
     * Reinvite nearby eligible players to an event.
     *
     * @param player the player requesting reinvites (must be event host or participant)
     * @return status message
     */
    public String reinviteNearbyPlayers(Player player) {
        UUID uuid = player.getUniqueId();

        // Find the session this player is in
        String sessionId = playerToSession.get(uuid);
        if (sessionId == null) {
            return Colors.ERR + "You're not in an event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            return Colors.ERR + "Event not found.";
        }

        // Scan for nearby eligible players
        int inviteCount = 0;
        for (Player nearby : Bukkit.getOnlinePlayers()) {
            UUID nearbyUuid = nearby.getUniqueId();

            // Skip if same player
            if (nearbyUuid.equals(uuid)) continue;

            // Skip if already in an event
            if (playerToSession.containsKey(nearbyUuid)) continue;

            // Check if within radius of event location
            if (!session.isWithinRadius(nearby.getLocation())) continue;

            // Check for active profile
            String nearbyProfileId = profileManager.getActiveProfileId(nearbyUuid);
            if (nearbyProfileId == null) continue;

            // Send join prompt (anyone can join, respects cooldown internally)
            if (session.shouldSendJoinPrompt(nearbyUuid, config.getJoinMessageCooldownSeconds())) {
                sendJoinPrompt(nearby, session);
                inviteCount++;
            }
        }

        if (inviteCount == 0) {
            return Colors.DIM + "No eligible players nearby to invite.";
        } else {
            return Colors.OK + "Sent invite to " + Colors.HI + inviteCount + Colors.OK + " nearby " +
                   (inviteCount == 1 ? "player" : "players") + ".";
        }
    }

    /**
     * Get status of player's current event participation.
     *
     * @param player the player
     * @return status message
     */
    public String getEventStatus(Player player) {
        UUID uuid = player.getUniqueId();
        String sessionId = playerToSession.get(uuid);

        if (sessionId == null) {
            return Colors.DIM + "You are not participating in any event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            return Colors.ERR + "Event session not found (error).";
        }

        boolean isInitiator = uuid.equals(session.getInitiatorUuid());
        int progress = session.getProgressCounts().getOrDefault(uuid, 0);
        int requirement = config.getRequirement();
        boolean completed = session.getRewarded().contains(uuid);

        StringBuilder sb = new StringBuilder();
        sb.append(Colors.GOLD).append("⚡ Event Status ⚡\n");
        sb.append(Colors.DIM).append("Type: ").append(Colors.HI).append(session.getEventType().getDisplayName()).append("\n");
        sb.append(Colors.DIM).append("Host: ").append(Colors.HI).append(session.getInitiatorName());
        if (isInitiator) sb.append(Colors.OK).append(" (you)");
        sb.append("\n");
        sb.append(Colors.DIM).append("Reason: ").append(Colors.WHITE).append(session.getReason()).append("\n");
        sb.append(Colors.DIM).append("Progress: ").append(Colors.HI).append(progress).append(" / ").append(requirement);
        sb.append(" ").append(config.isCountingWords() ? "words" : "messages");
        if (completed) sb.append(Colors.OK).append(" ✓ Completed");
        sb.append("\n");
        sb.append(Colors.DIM).append("Participants: ").append(Colors.HI).append(session.getParticipants().size());

        return sb.toString();
    }

    /**
     * Get list of all active events (for admin command).
     *
     * @return list of event info strings
     */
    public List<String> getAllActiveEvents() {
        List<String> events = new ArrayList<>();
        for (EventSession session : activeSessions.values()) {
            events.add(Colors.HI + session.getEventType().getDisplayName() + Colors.DIM + " by " +
                    Colors.HI + session.getInitiatorName() + Colors.DIM + " - " +
                    session.getParticipants().size() + " participants - " +
                    Colors.WHITE + session.getReason());
        }
        return events;
    }

    /**
     * Force end an event (admin command).
     *
     * @param initiatorName the name of the player who started the event
     * @return error message if failed, null if successful
     */
    public String forceEndEvent(String initiatorName) {
        for (EventSession session : activeSessions.values()) {
            if (session.getInitiatorName().equalsIgnoreCase(initiatorName)) {
                endSession(session.getSessionId(), false); // Don't award XP
                return null;
            }
        }
        return Colors.ERR + "No active event found for player: " + initiatorName;
    }

    /**
     * Handle chat messages for progress tracking.
     * Called from AsyncPlayerChatEvent.
     */
    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        // Early return if no active events
        if (activeSessions.isEmpty()) return;

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String message = event.getMessage();

        // Check if message is from an RP channel
        if (!isRpChannel(event)) {
            return;
        }

        // Handle participants in active events
        handleParticipantMessage(player, uuid, message);

        // Handle nearby players who might want to join (only if WorldGuard not enabled)
        if (!worldGuardEnabled) {
            handleNearbyPlayers(player);
        }
    }

    /**
     * Handle region entry events from voidbound-core's WorldGuard integration.
     * Sends event invites when players enter event regions.
     */
    @EventHandler
    public void onRegionEntered(RegionEnteredEvent event) {
        if (!worldGuardEnabled || activeSessions.isEmpty()) return;

        // Check if this is an event region
        String regionId = event.getRegionId();
        if (!regionId.startsWith("event_")) return;

        // Get the session
        String sessionId = regionId.substring(6); // Remove "event_" prefix
        EventSession session = activeSessions.get(sessionId);
        if (session == null) return;

        // Get player info
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // Skip if already in an event
        if (playerToSession.containsKey(uuid)) return;

        // Check if active profile exists
        String profileId = profileManager.getActiveProfileId(uuid);
        if (profileId == null) return;

        // Send invite if cooldown has passed
        if (session.shouldSendJoinPrompt(uuid, config.getJoinMessageCooldownSeconds())) {
            sendJoinPrompt(player, session);
        }
    }

    /**
     * Check if a chat message is from an RP channel.
     */
    private boolean isRpChannel(AsyncPlayerChatEvent event) {
        // Try ChatControlRed API integration
        Plugin ccrPlugin = Bukkit.getPluginManager().getPlugin("ChatControlRed");
        if (ccrPlugin != null) {
            try {
                Player player = event.getPlayer();

                // Use ChatControl's API to get the player's current write channel
                Class<?> apiClass = Class.forName("org.mineacademy.chatcontrol.api.ChatControlAPI");
                Class<?> cacheClass = Class.forName("org.mineacademy.chatcontrol.model.db.PlayerCache");
                Class<?> channelClass = Class.forName("org.mineacademy.chatcontrol.model.Channel");

                // ChatControlAPI.getCache(player)
                Object playerCache = apiClass.getMethod("getCache", Player.class).invoke(null, player);
                if (playerCache == null) {
                    logger.fine("[EventManager] PlayerCache is null - allowing all chat");
                    return true;
                }

                // playerCache.getWriteChannel()
                Object channelObj = cacheClass.getMethod("getWriteChannel").invoke(playerCache);
                if (channelObj == null) {
                    logger.fine("[EventManager] Write channel is null - allowing all chat");
                    return true;
                }

                // channel.getName()
                String channelName = (String) channelClass.getMethod("getName").invoke(channelObj);
                if (channelName == null) {
                    logger.fine("[EventManager] Channel name is null - allowing all chat");
                    return true;
                }

                if (logger.isLoggable(Level.FINE)) {
                    logger.fine("[EventManager] Player channel from API: " + channelName);
                    logger.fine("[EventManager] Checking against channels: " + config.getRpChannels());
                }

                // Check if current channel is in our RP channels list (case-insensitive)
                for (String rpChannel : config.getRpChannels()) {
                    if (rpChannel.equalsIgnoreCase(channelName)) {
                        if (logger.isLoggable(Level.FINE)) {
                            logger.fine("[EventManager] Matched RP channel: " + channelName);
                        }
                        return true;
                    }
                }

                if (logger.isLoggable(Level.FINE)) {
                    logger.fine("[EventManager] Channel '" + channelName + "' not in RP channels list - ignoring");
                }
                return false;

            } catch (ClassNotFoundException e) {
                logger.warning("[EventManager] ChatControlRed API classes not found (version mismatch?) - allowing all chat");
                return true;
            } catch (Exception e) {
                logger.warning("[EventManager] Error accessing ChatControlRed API: " + e.getMessage());
                return true;
            }
        }

        // Fallback: allow all chat if ChatControlRed not available
        if (logger.isLoggable(Level.FINE)) {
            logger.fine("[EventManager] ChatControlRed not found - allowing all chat");
        }
        return true;
    }

    /**
     * Handle a chat message from an active participant.
     */
    private void handleParticipantMessage(Player player, UUID uuid, String message) {
        String sessionId = playerToSession.get(uuid);
        if (sessionId == null) return;

        EventSession session = activeSessions.get(sessionId);
        if (session == null) return;

        // Check if already rewarded
        if (session.getRewarded().contains(uuid)) {
            return;
        }

        // Count words or messages based on config
        String[] words = message.split("\\s+");
        if (words.length < config.getMinWordsPerMessage()) {
            return; // Message too short
        }

        int currentCount = session.getProgressCounts().getOrDefault(uuid, 0);
        int increment = config.isCountingWords() ? words.length : 1;
        int newCount = currentCount + increment;
        session.getProgressCounts().put(uuid, newCount);

        // Check if requirement met
        if (newCount >= config.getRequirement()) {
            awardEventXp(player, uuid, session);
        }
    }

    /**
     * Award XP to a participant who completed the requirement.
     * Only awards XP if they were eligible when they joined (eligibleForXp set at join time).
     * Enforces weekly XP cap - if at cap, awards 0 XP but still logs participation.
     */
    private void awardEventXp(Player player, UUID uuid, EventSession session) {
        String profileId = profileManager.getActiveProfileId(uuid);
        if (profileId == null) return;

        // Check if eligible for XP (set at join time, doesn't change even if reset happens mid-event)
        boolean isEligibleForXp = session.getEligibleForXp().contains(uuid);

        // Calculate theoretical XP amount (what they would earn without cap)
        int theoreticalXp = 0;
        int actualXpAwarded = 0;
        int currentXp = 0;

        if (isEligibleForXp) {
            EventConfig.EventTypeConfig eventConfig = config.getConfig(session.getEventType());
            if (session.getEventType() == EventType.TRAINING) {
                // Variable XP for training (1 per participant, max configured)
                theoreticalXp = Math.min(session.getParticipants().size(), eventConfig.getMaxXp());
            } else {
                // Fixed XP for player/staff events
                theoreticalXp = eventConfig.getXpReward();
            }

            // Apply weekly cap - calculate actual amount that can be awarded
            try {
                int currentWeeklyXp = VoidboundAPI.getStorageService().getWeeklyXP(profileId);
                int maxWeeklyXp = plugin.getConfig().getInt("events.max-weekly-xp", 10);
                int remainingWeeklyXp = Math.max(0, maxWeeklyXp - currentWeeklyXp);
                actualXpAwarded = Math.min(theoreticalXp, remainingWeeklyXp);

                // Award the capped amount (may be 0 if at weekly cap)
                currentXp = VoidboundAPI.getStorageService().getXP(profileId);
                if (actualXpAwarded > 0) {
                    VoidboundAPI.getStorageService().addXP(profileId, actualXpAwarded, "EVENT", session.getEventType().getDisplayName() + ": " + session.getReason());

                    // Track weekly XP
                    VoidboundAPI.getStorageService().addWeeklyXP(profileId, actualXpAwarded);
                }

                // Record daily participation again (in case reset happened mid-event and cleared it)
                recordDailyParticipation(profileId, session.getEventType().getDailyLimitGroup());

                // Set weekly cooldown in XP system (trainEv/playerEv, skip for staff events)
                String weeklyCooldownKey = session.getEventType().getWeeklyCooldownKey();
                if (weeklyCooldownKey != null) {
                    VoidboundAPI.getStorageService().setCooldown(profileId, weeklyCooldownKey, Instant.now());
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to award XP for profile " + profileId, e);
                actualXpAwarded = 0;  // Couldn't award XP due to error
            }

            // Notify player (final copies for lambda)
            final int finalActualXp = actualXpAwarded;
            final int finalTheoreticalXp = theoreticalXp;
            final int finalCurrentXp = currentXp;
            final boolean wasCapped = actualXpAwarded < theoreticalXp;

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (finalActualXp > 0) {
                    player.sendMessage(Colors.OK + "§lEVENT XP EARNED!");
                    player.sendMessage(Colors.OK + "You earned " + Colors.HI + finalActualXp + " XP" + Colors.OK +
                            " (" + Colors.DIM + session.getProgressCounts().get(uuid) + " " +
                            (config.isCountingWords() ? "words" : "messages") + Colors.OK + ")!");
                    player.sendMessage(Colors.DIM + "Total XP: " + Colors.HI + (finalCurrentXp + finalActualXp));

                    // Warn if capped
                    if (wasCapped) {
                        player.sendMessage(Colors.GOLD + "Weekly XP cap reached! " + Colors.DIM +
                                "(" + finalActualXp + "/" + finalTheoreticalXp + " XP awarded)");
                        player.sendMessage(Colors.DIM + "Cap resets Sunday at midnight EST.");
                    }
                } else {
                    // At weekly cap - no XP awarded
                    player.sendMessage(Colors.OK + "§lParticipation Recorded!");
                    player.sendMessage(Colors.GOLD + "Weekly XP cap reached - no XP awarded.");
                    player.sendMessage(Colors.DIM + "You would have earned " + finalTheoreticalXp + " XP.");
                    player.sendMessage(Colors.DIM + "Cap resets Sunday at midnight EST.");
                }
            });
        } else {
            // Already participated, no XP
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.sendMessage(Colors.OK + "§lParticipation Recorded!");
                player.sendMessage(Colors.DIM + "You've already participated today, so no XP awarded.");
                player.sendMessage(Colors.DIM + "Thanks for helping others earn more XP!");
            });
        }

        // Log event participation with ACTUAL XP awarded (not theoretical)
        // This ensures leaderboards show accurate XP totals
        String role = uuid.equals(session.getInitiatorUuid()) ? "host" : "participant";
        logEventParticipation(profileId, player.getName(), session, actualXpAwarded, role);

        // Mark as rewarded (even if 0 XP, so they don't keep counting)
        session.getRewarded().add(uuid);
    }

    /**
     * Check nearby players and send join prompts if appropriate.
     */
    private void handleNearbyPlayers(Player activePlayer) {
        for (EventSession session : activeSessions.values()) {
            // Only check sessions within a reasonable distance
            if (!session.getLocation().getWorld().equals(activePlayer.getWorld())) continue;
            if (session.getLocation().distance(activePlayer.getLocation()) > session.getRadius() * 2) continue;

            for (Player nearby : Bukkit.getOnlinePlayers()) {
                UUID nearbyUuid = nearby.getUniqueId();

                // Skip if already in an event
                if (playerToSession.containsKey(nearbyUuid)) continue;

                // Check if within radius
                if (!session.isWithinRadius(nearby.getLocation())) continue;

                // Check if can participate
                String profileId = profileManager.getActiveProfileId(nearbyUuid);
                if (profileId == null) continue;
                if (!canParticipate(profileId, session.getEventType())) continue;

                // Check join prompt cooldown
                if (!session.shouldSendJoinPrompt(nearbyUuid, config.getJoinMessageCooldownSeconds())) {
                    continue;
                }

                // Send join prompt
                sendJoinPrompt(nearby, session);
            }
        }
    }

    /**
     * Record daily participation for a profile.
     */
    private void recordDailyParticipation(String profileId, String limitGroup) {
        String today = LocalDate.now(ZoneId.of("America/New_York")).toString();
        String sql = "INSERT OR REPLACE INTO event_daily_participation (profile_id, limit_group, last_participation_date) " +
                     "VALUES (?, ?, ?)";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            pstmt.setString(1, profileId);
            pstmt.setString(2, limitGroup);
            pstmt.setString(3, today);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            logger.warning("Failed to record daily participation: " + e.getMessage());
        }
    }

    /**
     * Clear daily participation record for a profile (when they leave before completing).
     */
    private void clearDailyParticipation(String profileId, String limitGroup) {
        String sql = "DELETE FROM event_daily_participation WHERE profile_id = ? AND limit_group = ?";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            pstmt.setString(1, profileId);
            pstmt.setString(2, limitGroup);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            logger.warning("Failed to clear daily participation: " + e.getMessage());
        }
    }

    /**
     * Log event participation to event_log table.
     */
    private void logEventParticipation(String profileId, String playerName, EventSession session,
                                      int xpAwarded, String role) {
        String sql = "INSERT INTO event_log (profile_id, player_name, event_type, role, timestamp, xp_awarded, reason) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            pstmt.setString(1, profileId);
            pstmt.setString(2, playerName);
            pstmt.setString(3, session.getEventType().name());
            pstmt.setString(4, role);
            pstmt.setLong(5, session.getStartTime().toEpochMilli());
            pstmt.setInt(6, xpAwarded);
            pstmt.setString(7, session.getReason());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            logger.warning("Failed to log event participation: " + e.getMessage());
        }
    }

    /**
     * Remove a player from their session if they are in one.
     * Called by profile deletion to clean up mid-session deletion.
     */
    public void removePlayerIfInSession(UUID uuid) {
        String sessionId = playerToSession.remove(uuid);
        if (sessionId != null) {
            EventSession session = activeSessions.get(sessionId);
            if (session != null) {
                session.getParticipants().remove(uuid);
                session.getProgressCounts().remove(uuid);
                session.getRewarded().remove(uuid);
                logger.info("Removed player " + uuid + " from event " + sessionId + " due to profile deletion.");
            }
        }

        // Also remove initiator tracking if they were hosting
        initiatorToSession.remove(uuid);
    }

    /**
     * Weekly reset - clear daily participation records.
     * Called by WeeklyResetScheduler.
     */
    public void weeklyReset() {
        String sql = "DELETE FROM event_daily_participation";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            int cleared = pstmt.executeUpdate();
            logger.info("Weekly event reset: cleared " + cleared + " daily participation records.");
        } catch (SQLException e) {
            logger.warning("Failed to clear daily participation records: " + e.getMessage());
        }
    }

    /**
     * Daily reset - clear daily participation records.
     * Called by DailyResetScheduler.
     */
    public void dailyReset() {
        String sql = "DELETE FROM event_daily_participation";
        try (PreparedStatement pstmt = VoidboundAPI.getDatabaseConnection().prepareStatement(sql)) {
            int cleared = pstmt.executeUpdate();
            logger.info("Daily event reset: cleared " + cleared + " daily participation records.");
        } catch (SQLException e) {
            logger.warning("Failed to clear daily participation records: " + e.getMessage());
        }
    }

    // ============================================================
    // PLAYER-FACING EVENT MANAGEMENT COMMANDS
    // ============================================================

    /**
     * Show the player's current event status.
     *
     * @param player the player to show status for
     * @return formatted status message
     */
    public String showEventStatus(Player player) {
        UUID uuid = player.getUniqueId();
        String sessionId = playerToSession.get(uuid);

        if (sessionId == null) {
            return Colors.ERR + "You are not currently in an event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            playerToSession.remove(uuid);
            return Colors.ERR + "Your event has ended.";
        }

        // Build status message
        StringBuilder sb = new StringBuilder();
        sb.append("\n");
        sb.append(Colors.GOLD).append("⚡ Event Status ⚡\n");
        sb.append(Colors.DIM).append("Type: ").append(Colors.HI).append(session.getEventType().getDisplayName()).append("\n");
        sb.append(Colors.DIM).append("Host: ").append(Colors.HI).append(session.getInitiatorName()).append("\n");
        sb.append(Colors.DIM).append("Reason: ").append(Colors.RESET).append(session.getReason()).append("\n");
        sb.append(Colors.DIM).append("Participants: ").append(Colors.HI).append(session.getParticipants().size()).append("\n");

        // Show player's progress
        int progress = session.getProgressCounts().getOrDefault(uuid, 0);
        int requirement = getRequirementForSession(session);
        boolean completed = session.getRewarded().contains(uuid);
        boolean eligible = session.getEligibleForXp().contains(uuid);

        sb.append(Colors.DIM).append("Your progress: ").append(Colors.HI).append(progress).append("/").append(requirement);
        if (completed) {
            sb.append(Colors.OK).append(" (Completed)");
        } else if (!eligible) {
            sb.append(Colors.DIM).append(" (Already participated today)");
        }
        sb.append("\n");

        return sb.toString();
    }

    private int getRequirementForSession(EventSession session) {
        String countType = config.getCountType();
        if ("words".equalsIgnoreCase(countType)) {
            return config.getWordRequirement();
        } else {
            return config.getMessageRequirement();
        }
    }

    /**
     * End the event that the player is hosting.
     *
     * @param player the player/initiator
     * @return result message
     */
    public String endEventByInitiator(Player player) {
        UUID uuid = player.getUniqueId();
        String sessionId = initiatorToSession.get(uuid);

        if (sessionId == null) {
            return Colors.ERR + "You are not currently hosting an event.";
        }

        EventSession session = activeSessions.get(sessionId);
        if (session == null) {
            initiatorToSession.remove(uuid);
            return Colors.ERR + "Your event has already ended.";
        }

        endSession(sessionId, false);
        return Colors.OK + "Event ended.";
    }

    // ============================================================
    // ADMIN EVENT MANAGEMENT COMMANDS
    // ============================================================

    /**
     * End any event by session ID (admin only).
     *
     * @param sessionId the session ID
     * @param adminName the admin name for logging
     * @return result message
     */
    public String endEventByAdmin(String sessionId, String adminName) {
        EventSession session = activeSessions.get(sessionId);

        if (session == null) {
            return Colors.ERR + "Event with ID " + Colors.HI + sessionId + Colors.ERR + " not found.";
        }

        endSession(sessionId, false);
        return Colors.OK + "Event " + Colors.HI + sessionId + Colors.OK + " has been ended.";
    }

    /**
     * List all active events (admin only).
     *
     * @return formatted list of events
     */
    public String listActiveEvents() {
        if (activeSessions.isEmpty()) {
            return Colors.DIM + "No active events.";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("\n");
        sb.append(Colors.GOLD).append("⚡ Active Events ⚡\n");
        sb.append("\n");

        for (EventSession session : activeSessions.values()) {
            sb.append(Colors.HI).append(session.getSessionId()).append(Colors.RESET).append(" - ");
            sb.append(Colors.DIM).append(session.getEventType().getDisplayName());
            sb.append(" by ").append(Colors.HI).append(session.getInitiatorName());
            sb.append(Colors.DIM).append(" (").append(session.getParticipants().size()).append(" participants)\n");
            sb.append(Colors.DIM).append("  Reason: ").append(Colors.RESET).append(session.getReason()).append("\n");
        }

        return sb.toString();
    }
}
