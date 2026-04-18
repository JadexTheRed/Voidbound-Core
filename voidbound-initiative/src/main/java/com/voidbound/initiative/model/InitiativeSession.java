package com.voidbound.initiative.model;

import org.bukkit.entity.Player;

import java.util.*;

/**
 * Represents an active initiative/combat session.
 */
public class InitiativeSession {
    private final String sessionId;
    private final String sessionName;
    private final UUID creator;
    private final Map<UUID, Participant> participants;
    private final Set<String> invitedCharacters; // Character names invited
    private List<Participant> turnOrder;
    private int currentTurnIndex;
    private int roundNumber;
    private boolean isOrdered;
    private boolean inviteOnly;

    public InitiativeSession(String sessionId, String sessionName, UUID creator, boolean inviteOnly) {
        this.sessionId = sessionId;
        this.sessionName = sessionName;
        this.creator = creator;
        this.participants = new LinkedHashMap<>();
        this.invitedCharacters = new HashSet<>();
        this.turnOrder = new ArrayList<>();
        this.currentTurnIndex = 0;
        this.roundNumber = 1;
        this.isOrdered = false;
        this.inviteOnly = inviteOnly;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getSessionName() {
        return sessionName;
    }

    public UUID getCreator() {
        return creator;
    }

    public void addParticipant(Player player, String characterName) {
        UUID uuid = player.getUniqueId();
        if (!participants.containsKey(uuid)) {
            participants.put(uuid, new Participant(player, characterName));
        }
    }

    public void removeParticipant(UUID uuid) {
        participants.remove(uuid);
        if (isOrdered) {
            // Rebuild turn order
            sortByInitiative();
        }
    }

    public Participant getParticipant(UUID uuid) {
        return participants.get(uuid);
    }

    public Collection<Participant> getParticipants() {
        return participants.values();
    }

    public int getParticipantCount() {
        return participants.size();
    }

    public boolean hasParticipant(UUID uuid) {
        return participants.containsKey(uuid);
    }

    public void setInitiativeRoll(UUID uuid, int roll) {
        Participant participant = participants.get(uuid);
        if (participant != null) {
            participant.setInitiativeRoll(roll);
        }
    }

    public boolean allRolled() {
        return participants.values().stream().allMatch(Participant::hasRolled);
    }

    public void sortByInitiative() {
        turnOrder = new ArrayList<>(participants.values());
        turnOrder.sort(Comparator.comparingInt(Participant::getInitiativeRoll).reversed());
        currentTurnIndex = 0;
        isOrdered = true;
    }

    public List<Participant> getTurnOrder() {
        return new ArrayList<>(turnOrder);
    }

    public Participant getCurrentTurn() {
        if (!isOrdered || turnOrder.isEmpty()) {
            return null;
        }
        return turnOrder.get(currentTurnIndex);
    }

    public void advanceTurn() {
        if (!isOrdered || turnOrder.isEmpty()) {
            return;
        }

        currentTurnIndex++;
        if (currentTurnIndex >= turnOrder.size()) {
            currentTurnIndex = 0;
            roundNumber++;
        }
    }

    public int getCurrentTurnIndex() {
        return currentTurnIndex;
    }

    public int getRoundNumber() {
        return roundNumber;
    }

    public boolean isOrdered() {
        return isOrdered;
    }

    public boolean isInviteOnly() {
        return inviteOnly;
    }

    public void setInviteOnly(boolean inviteOnly) {
        this.inviteOnly = inviteOnly;
    }

    /**
     * Invites a character to this session.
     * @param characterName the character name to invite
     */
    public void inviteCharacter(String characterName) {
        invitedCharacters.add(characterName.toLowerCase());
    }

    /**
     * Checks if a character is invited to this session.
     * @param characterName the character name to check
     * @return true if invited or session is not invite-only
     */
    public boolean isInvited(String characterName) {
        if (!inviteOnly) {
            return true; // Open session, everyone is "invited"
        }
        return invitedCharacters.contains(characterName.toLowerCase());
    }

    /**
     * Gets all invited character names.
     */
    public Set<String> getInvitedCharacters() {
        return new HashSet<>(invitedCharacters);
    }

    /**
     * Gets a view of the turn order for scoreboard display.
     * Scrolls to keep current turn at the TOP of the visible window.
     * This allows initiative tracking for more than 15 characters.
     */
    public List<Participant> getScoreboardView(int maxLines) {
        if (!isOrdered || turnOrder.isEmpty()) {
            return new ArrayList<>(participants.values());
        }

        // Reserve 3 lines for header info
        int availableLines = maxLines - 3;

        if (turnOrder.size() <= availableLines) {
            // All fit on screen
            return getTurnOrder();
        }

        // Scroll to keep current turn at TOP of visible window
        int startIndex = currentTurnIndex;
        int endIndex = Math.min(turnOrder.size(), startIndex + availableLines);

        // If near the end, show last N participants
        if (endIndex - startIndex < availableLines) {
            endIndex = turnOrder.size();
            startIndex = Math.max(0, endIndex - availableLines);
        }

        return turnOrder.subList(startIndex, endIndex);
    }
}
