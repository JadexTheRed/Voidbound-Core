package com.voidbound.initiative.model;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Represents a participant in an initiative session.
 */
public class Participant {
    private final UUID uuid;
    private final String playerName;
    private String characterName;
    private Integer initiativeRoll;
    private boolean hasRolled;

    public Participant(Player player, String characterName) {
        this.uuid = player.getUniqueId();
        this.playerName = player.getName();
        this.characterName = characterName;
        this.initiativeRoll = null;
        this.hasRolled = false;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getPlayerName() {
        return playerName;
    }

    public String getCharacterName() {
        return characterName;
    }

    public void setCharacterName(String characterName) {
        this.characterName = characterName;
    }

    public Integer getInitiativeRoll() {
        return initiativeRoll;
    }

    public void setInitiativeRoll(int roll) {
        this.initiativeRoll = roll;
        this.hasRolled = true;
    }

    public boolean hasRolled() {
        return hasRolled;
    }

    public String getDisplayName() {
        return characterName != null && !characterName.isEmpty() ? characterName : playerName;
    }

    public String getScoreboardLine(boolean isCurrent) {
        String prefix = isCurrent ? "§a→ " : "§7  ";
        String name = getDisplayName();
        String roll = hasRolled ? "§7(" + initiativeRoll + ")" : "§c(?)";
        return prefix + name + " " + roll;
    }
}
