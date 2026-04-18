package com.voidbound.initiative.display;

import com.voidbound.initiative.model.InitiativeSession;
import com.voidbound.initiative.model.Participant;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.*;

/**
 * Manages scoreboard display for initiative sessions.
 */
public class InitiativeScoreboard {
    private final Map<UUID, Scoreboard> playerScoreboards;

    public InitiativeScoreboard() {
        this.playerScoreboards = new HashMap<>();
    }

    /**
     * Shows or updates the initiative scoreboard for all participants.
     */
    public void updateScoreboard(InitiativeSession session) {
        for (Participant participant : session.getParticipants()) {
            Player player = Bukkit.getPlayer(participant.getUuid());
            if (player != null && player.isOnline()) {
                updatePlayerScoreboard(player, session);
            }
        }
    }

    /**
     * Updates the scoreboard for a specific player.
     */
    public void updatePlayerScoreboard(Player player, InitiativeSession session) {
        Scoreboard scoreboard = playerScoreboards.get(player.getUniqueId());

        if (scoreboard == null) {
            scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
            playerScoreboards.put(player.getUniqueId(), scoreboard);
        }

        // Remove old objective if exists
        Objective oldObjective = scoreboard.getObjective("initiative");
        if (oldObjective != null) {
            oldObjective.unregister();
        }

        // Create new objective
        Objective objective = scoreboard.registerNewObjective("initiative", "dummy", "§e§lInitiative");
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        int lineNumber = 15;

        // Header info
        objective.getScore("§e§lCombat Initiative").setScore(lineNumber--);
        objective.getScore("§f").setScore(lineNumber--); // Blank line

        if (session.isOrdered()) {
            Participant current = session.getCurrentTurn();
            String turnInfo = String.format("§aTurn %d §7(Round %d)",
                    session.getCurrentTurnIndex() + 1,
                    session.getRoundNumber());
            objective.getScore(turnInfo).setScore(lineNumber--);
            objective.getScore("§7").setScore(lineNumber--); // Blank line

            // Get visible participants (scrolling window)
            List<Participant> visibleParticipants = session.getScoreboardView(15);

            for (Participant p : visibleParticipants) {
                boolean isCurrent = p.getUuid().equals(current.getUuid());
                String line = p.getScoreboardLine(isCurrent);

                // Truncate if too long (max ~40 chars for scoreboard)
                if (line.length() > 40) {
                    line = line.substring(0, 37) + "...";
                }

                objective.getScore(line).setScore(lineNumber--);

                if (lineNumber < 0) break; // Scoreboard limit
            }

            // Show if there are more participants off-screen
            if (visibleParticipants.size() < session.getParticipantCount()) {
                objective.getScore("§8... more below").setScore(lineNumber--);
            }

        } else {
            // Pre-order state: show all participants and roll status
            objective.getScore("§7Waiting for rolls...").setScore(lineNumber--);
            objective.getScore("§8").setScore(lineNumber--); // Blank line

            int rolled = 0;
            for (Participant p : session.getParticipants()) {
                if (p.hasRolled()) rolled++;

                String line = p.getScoreboardLine(false);
                if (line.length() > 40) {
                    line = line.substring(0, 37) + "...";
                }

                objective.getScore(line).setScore(lineNumber--);

                if (lineNumber < 0) break;
            }

            String statusLine = String.format("§7Rolled: §f%d§7/§f%d", rolled, session.getParticipantCount());
            objective.getScore(statusLine).setScore(lineNumber--);
        }

        player.setScoreboard(scoreboard);
    }

    /**
     * Clears the scoreboard for a player.
     */
    public void clearScoreboard(Player player) {
        Scoreboard scoreboard = playerScoreboards.remove(player.getUniqueId());
        if (scoreboard != null) {
            Objective objective = scoreboard.getObjective("initiative");
            if (objective != null) {
                objective.unregister();
            }
            // Reset to empty scoreboard
            player.setScoreboard(Bukkit.getScoreboardManager().getNewScoreboard());
        }
    }

    /**
     * Clears scoreboards for all participants in a session.
     */
    public void clearSessionScoreboards(InitiativeSession session) {
        for (Participant participant : session.getParticipants()) {
            Player player = Bukkit.getPlayer(participant.getUuid());
            if (player != null && player.isOnline()) {
                clearScoreboard(player);
            }
        }
    }
}
