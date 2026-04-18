package com.voidbound.initiative;

import com.voidbound.initiative.model.InitiativeSession;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Manages all active initiative sessions.
 */
public class InitiativeManager {
    private final Map<String, InitiativeSession> sessions;
    private final Map<UUID, String> playerToSession;

    public InitiativeManager() {
        this.sessions = new LinkedHashMap<>();
        this.playerToSession = new HashMap<>();
    }

    /**
     * Creates a new initiative session.
     */
    public InitiativeSession createSession(String sessionName, Player creator, boolean inviteOnly) {
        String sessionId = UUID.randomUUID().toString().substring(0, 8);
        InitiativeSession session = new InitiativeSession(sessionId, sessionName, creator.getUniqueId(), inviteOnly);
        sessions.put(sessionId, session);
        return session;
    }

    /**
     * Gets a session by ID.
     */
    public InitiativeSession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    /**
     * Gets the session a player is currently in.
     */
    public InitiativeSession getPlayerSession(UUID playerUuid) {
        String sessionId = playerToSession.get(playerUuid);
        return sessionId != null ? sessions.get(sessionId) : null;
    }

    /**
     * Adds a player to a session.
     */
    public void joinSession(String sessionId, Player player, String characterName) {
        InitiativeSession session = sessions.get(sessionId);
        if (session != null) {
            session.addParticipant(player, characterName);
            playerToSession.put(player.getUniqueId(), sessionId);
        }
    }

    /**
     * Removes a player from their current session.
     */
    public void leaveSession(UUID playerUuid) {
        String sessionId = playerToSession.remove(playerUuid);
        if (sessionId != null) {
            InitiativeSession session = sessions.get(sessionId);
            if (session != null) {
                session.removeParticipant(playerUuid);

                // If session is empty, remove it
                if (session.getParticipantCount() == 0) {
                    sessions.remove(sessionId);
                }
            }
        }
    }

    /**
     * Ends a session entirely.
     */
    public void endSession(String sessionId) {
        InitiativeSession session = sessions.remove(sessionId);
        if (session != null) {
            // Remove all participants from tracking
            for (UUID uuid : new ArrayList<>(playerToSession.keySet())) {
                if (sessionId.equals(playerToSession.get(uuid))) {
                    playerToSession.remove(uuid);
                }
            }
        }
    }

    /**
     * Gets all active sessions.
     */
    public Collection<InitiativeSession> getAllSessions() {
        return sessions.values();
    }

    /**
     * Finds a session by name (case-insensitive).
     */
    public InitiativeSession findSessionByName(String name) {
        return sessions.values().stream()
                .filter(s -> s.getSessionName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Gets the most recently created session (for auto-join).
     */
    public InitiativeSession getLatestSession() {
        List<InitiativeSession> sessionList = new ArrayList<>(sessions.values());
        return sessionList.isEmpty() ? null : sessionList.get(sessionList.size() - 1);
    }
}
