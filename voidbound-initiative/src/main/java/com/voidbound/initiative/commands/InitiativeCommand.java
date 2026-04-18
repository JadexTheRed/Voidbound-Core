package com.voidbound.initiative.commands;

import com.voidbound.api.PrimeProvider;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import com.voidbound.initiative.InitiativeManager;
import com.voidbound.initiative.InitiativePlugin;
import com.voidbound.initiative.display.InitiativeScoreboard;
import com.voidbound.initiative.model.InitiativeSession;
import com.voidbound.initiative.model.Participant;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Handles all /initiative commands.
 */
public class InitiativeCommand implements CommandExecutor, TabCompleter {
    private final InitiativePlugin plugin;
    private final InitiativeManager manager;
    private final InitiativeScoreboard scoreboard;

    public InitiativeCommand(InitiativePlugin plugin) {
        this.plugin = plugin;
        this.manager = plugin.getInitiativeManager();
        this.scoreboard = plugin.getScoreboard();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(Component.text("Only players can use this command.", NamedTextColor.RED));
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            sendHelp(player);
            return true;
        }

        String subcommand = args[0].toLowerCase();

        switch (subcommand) {
            case "start":
                return handleStart(player, args);
            case "join":
                return handleJoin(player, args);
            case "leave":
                return handleLeave(player);
            case "roll":
                return handleRoll(player, args);
            case "order":
                return handleOrder(player);
            case "next":
                return handleNext(player);
            case "end":
                return handleEnd(player);
            case "status":
                return handleStatus(player);
            case "list":
                return handleList(player);
            case "invite":
                return handleInvite(player, args);
            case "kick":
                return handleKick(player, args);
            case "reroll":
                return handleReroll(player, args);
            default:
                sendHelp(player);
                return true;
        }
    }

    private boolean handleStart(Player player, String[] args) {
        // Parse arguments for session name and flags
        boolean inviteOnly = false;
        List<String> nameArgs = new ArrayList<>();

        for (int i = 1; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("--invite-only")) {
                inviteOnly = true;
            } else {
                nameArgs.add(args[i]);
            }
        }

        String sessionName = nameArgs.isEmpty() ? "Combat" : String.join(" ", nameArgs);

        // Check if player is already in a session
        InitiativeSession existing = manager.getPlayerSession(player.getUniqueId());
        if (existing != null) {
            player.sendMessage(Component.text("You are already in session: " + existing.getSessionName(), NamedTextColor.RED));
            player.sendMessage(Component.text("Use /initiative leave first.", NamedTextColor.GRAY));
            return true;
        }

        // Get character name from VoidboundCore
        String characterName = getCharacterName(player);

        // Create session and add creator
        InitiativeSession session = manager.createSession(sessionName, player, inviteOnly);
        manager.joinSession(session.getSessionId(), player, characterName);

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        player.sendMessage(Component.text("Initiative Session Started", NamedTextColor.GREEN).append(Component.text(" - " + sessionName, NamedTextColor.GRAY)));
        player.sendMessage(Component.text("Session ID: ", NamedTextColor.GRAY).append(Component.text(session.getSessionId(), NamedTextColor.YELLOW)));

        if (inviteOnly) {
            player.sendMessage(Component.text("Mode: ", NamedTextColor.GRAY).append(Component.text("Invite Only", NamedTextColor.GOLD)));
            player.sendMessage(Component.text("Use /initiative invite <character> to invite players", NamedTextColor.YELLOW));
        } else {
            player.sendMessage(Component.text(""));
            player.sendMessage(Component.text("Other players can join with:", NamedTextColor.GRAY));
            player.sendMessage(Component.text("  /initiative join", NamedTextColor.YELLOW));
        }

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleJoin(Player player, String[] args) {
        // Check if already in session
        InitiativeSession existing = manager.getPlayerSession(player.getUniqueId());
        if (existing != null) {
            player.sendMessage(Component.text("You are already in session: " + existing.getSessionName(), NamedTextColor.RED));
            return true;
        }

        // Find session to join (latest or by name)
        InitiativeSession session;
        if (args.length > 1) {
            String sessionName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            session = manager.findSessionByName(sessionName);
        } else {
            session = manager.getLatestSession();
        }

        if (session == null) {
            player.sendMessage(Component.text("No active session found.", NamedTextColor.RED));
            player.sendMessage(Component.text("Start one with /initiative start", NamedTextColor.GRAY));
            return true;
        }

        String characterName = getCharacterName(player);

        // Check if session is invite-only and player is invited
        if (session.isInviteOnly() && !session.isInvited(characterName)) {
            player.sendMessage(Component.text("This session is invite-only.", NamedTextColor.RED));
            player.sendMessage(Component.text("You have not been invited to join.", NamedTextColor.GRAY));
            return true;
        }

        manager.joinSession(session.getSessionId(), player, characterName);

        player.sendMessage(Component.text("Joined session: ", NamedTextColor.GREEN).append(Component.text(session.getSessionName(), NamedTextColor.YELLOW)));

        // Notify other participants
        for (Participant p : session.getParticipants()) {
            if (!p.getUuid().equals(player.getUniqueId())) {
                Player other = Bukkit.getPlayer(p.getUuid());
                if (other != null) {
                    other.sendMessage(Component.text(characterName + " joined the initiative!", NamedTextColor.GRAY));
                }
            }
        }

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleLeave(Player player) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        String characterName = getCharacterName(player);
        manager.leaveSession(player.getUniqueId());
        scoreboard.clearScoreboard(player);

        player.sendMessage(Component.text("Left the initiative session.", NamedTextColor.YELLOW));

        // Notify remaining participants
        for (Participant p : session.getParticipants()) {
            Player other = Bukkit.getPlayer(p.getUuid());
            if (other != null) {
                other.sendMessage(Component.text(characterName + " left the initiative.", NamedTextColor.GRAY));
            }
        }

        // Update scoreboard for remaining participants
        if (session.getParticipantCount() > 0) {
            scoreboard.updateScoreboard(session);
        }

        return true;
    }

    private boolean handleRoll(Player player, String[] args) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(Component.text("Usage: /initiative roll <result>", NamedTextColor.RED));

            // Show what they should roll
            String activeProfileId = VoidboundAPI.getActiveProfileId(player.getUniqueId());
            if (activeProfileId != null) {
                int modifier = getPrimeModifier(activeProfileId);

                player.sendMessage(Component.text(""));
                player.sendMessage(Component.text("Roll initiative using your roll plugin:", NamedTextColor.GRAY));
                player.sendMessage(Component.text("  /roll 2d10+" + modifier + " Initiative", NamedTextColor.YELLOW));
                player.sendMessage(Component.text("Then enter the result with /initiative roll <number>", NamedTextColor.GRAY));
            }
            return true;
        }

        int roll;
        try {
            roll = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            player.sendMessage(Component.text("Invalid number: " + args[1], NamedTextColor.RED));
            return true;
        }

        Participant participant = session.getParticipant(player.getUniqueId());
        if (participant != null && participant.hasRolled()) {
            player.sendMessage(Component.text("You have already rolled! Ask an admin to use /initiative reroll if needed.", NamedTextColor.RED));
            return true;
        }

        session.setInitiativeRoll(player.getUniqueId(), roll);
        player.sendMessage(Component.text("Initiative set to ", NamedTextColor.GREEN).append(Component.text(roll, NamedTextColor.YELLOW)));

        // Auto-sort if everyone has rolled
        if (session.allRolled() && !session.isOrdered()) {
            session.sortByInitiative();

            // Notify all participants
            for (Participant p : session.getParticipants()) {
                Player other = Bukkit.getPlayer(p.getUuid());
                if (other != null) {
                    other.sendMessage(Component.text(""));
                    other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
                    other.sendMessage(Component.text("All participants have rolled!", NamedTextColor.GREEN));
                    other.sendMessage(Component.text("Initiative order has been set.", NamedTextColor.YELLOW));

                    Participant current = session.getCurrentTurn();
                    if (current != null) {
                        other.sendMessage(Component.text(""));
                        other.sendMessage(Component.text("It is ", NamedTextColor.GRAY)
                                .append(Component.text(current.getDisplayName() + "'s", NamedTextColor.GREEN))
                                .append(Component.text(" turn!", NamedTextColor.GRAY)));
                    }
                    other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
                }
            }
        }

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleOrder(Player player) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        // Require creator or admin permission
        if (!session.getCreator().equals(player.getUniqueId()) && !player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text("Only the session creator or admins can manually order initiative.", NamedTextColor.RED));
            return true;
        }

        if (!session.allRolled()) {
            player.sendMessage(Component.text("Not all participants have rolled yet.", NamedTextColor.RED));
            return true;
        }

        session.sortByInitiative();
        player.sendMessage(Component.text("Initiative order set!", NamedTextColor.GREEN));

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleNext(Player player) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        if (!session.isOrdered()) {
            player.sendMessage(Component.text("Initiative has not been ordered yet.", NamedTextColor.RED));
            return true;
        }

        Participant current = session.getCurrentTurn();
        if (current == null || !current.getUuid().equals(player.getUniqueId())) {
            player.sendMessage(Component.text("It is not your turn!", NamedTextColor.RED));
            return true;
        }

        session.advanceTurn();
        Participant next = session.getCurrentTurn();

        // Notify all participants
        for (Participant p : session.getParticipants()) {
            Player other = Bukkit.getPlayer(p.getUuid());
            if (other != null) {
                other.sendMessage(Component.text(""));
                other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_GRAY));
                other.sendMessage(Component.text("It is now ", NamedTextColor.GRAY)
                        .append(Component.text(next.getDisplayName() + "'s", NamedTextColor.GREEN))
                        .append(Component.text(" turn!", NamedTextColor.GRAY)));
                other.sendMessage(Component.text("Round " + session.getRoundNumber(), NamedTextColor.YELLOW));
                other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_GRAY));
            }
        }

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleEnd(Player player) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        // Check if player is creator or has admin permission
        if (!session.getCreator().equals(player.getUniqueId()) && !player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text("Only the session creator or admins can end the session.", NamedTextColor.RED));
            return true;
        }

        // Notify all participants
        for (Participant p : session.getParticipants()) {
            Player other = Bukkit.getPlayer(p.getUuid());
            if (other != null) {
                other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
                other.sendMessage(Component.text("Initiative session ended.", NamedTextColor.YELLOW));
                other.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
                scoreboard.clearScoreboard(other);
            }
        }

        manager.endSession(session.getSessionId());
        return true;
    }

    private boolean handleStatus(Player player) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        player.sendMessage(Component.text("Session: ", NamedTextColor.GRAY).append(Component.text(session.getSessionName(), NamedTextColor.YELLOW)));
        player.sendMessage(Component.text("Participants: " + session.getParticipantCount(), NamedTextColor.GRAY));
        player.sendMessage(Component.text(""));

        if (session.isOrdered()) {
            Participant current = session.getCurrentTurn();
            player.sendMessage(Component.text("Current Turn: ", NamedTextColor.GRAY)
                    .append(Component.text(current.getDisplayName(), NamedTextColor.GREEN)));
            player.sendMessage(Component.text("Round: " + session.getRoundNumber(), NamedTextColor.YELLOW));
            player.sendMessage(Component.text(""));
            player.sendMessage(Component.text("Turn Order:", NamedTextColor.GRAY));

            int position = 1;
            for (Participant p : session.getTurnOrder()) {
                boolean isCurrent = p.getUuid().equals(current.getUuid());
                String prefix = isCurrent ? "→ " : "  ";
                NamedTextColor color = isCurrent ? NamedTextColor.GREEN : NamedTextColor.GRAY;

                player.sendMessage(Component.text(prefix + position + ". " + p.getDisplayName() + " (" + p.getInitiativeRoll() + ")", color));
                position++;
            }
        } else {
            player.sendMessage(Component.text("Waiting for initiative rolls...", NamedTextColor.YELLOW));
            player.sendMessage(Component.text(""));

            for (Participant p : session.getParticipants()) {
                String status = p.hasRolled() ? "✓ " + p.getInitiativeRoll() : "✗ Not rolled";
                NamedTextColor color = p.hasRolled() ? NamedTextColor.GREEN : NamedTextColor.RED;
                player.sendMessage(Component.text("  " + p.getDisplayName() + ": ", NamedTextColor.GRAY)
                        .append(Component.text(status, color)));
            }
        }

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        return true;
    }

    private boolean handleReroll(Player player, String[] args) {
        if (!player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text("You don't have permission to use this command.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 3) {
            player.sendMessage(Component.text("Usage: /initiative reroll <player> <result>", NamedTextColor.RED));
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            player.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
            return true;
        }

        InitiativeSession session = manager.getPlayerSession(target.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text(target.getName() + " is not in any session.", NamedTextColor.RED));
            return true;
        }

        int roll;
        try {
            roll = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            player.sendMessage(Component.text("Invalid number: " + args[2], NamedTextColor.RED));
            return true;
        }

        session.setInitiativeRoll(target.getUniqueId(), roll);
        player.sendMessage(Component.text("Set " + target.getName() + "'s initiative to " + roll, NamedTextColor.GREEN));
        target.sendMessage(Component.text("Your initiative was set to " + roll + " by an admin.", NamedTextColor.YELLOW));

        scoreboard.updateScoreboard(session);
        return true;
    }

    private boolean handleList(Player player) {
        if (manager.getAllSessions().isEmpty()) {
            player.sendMessage(Component.text("No active initiative sessions.", NamedTextColor.GRAY));
            return true;
        }

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        player.sendMessage(Component.text("Active Initiative Sessions", NamedTextColor.YELLOW));
        player.sendMessage(Component.text(""));

        int count = 1;
        for (InitiativeSession session : manager.getAllSessions()) {
            String creatorName = Bukkit.getOfflinePlayer(session.getCreator()).getName();
            String mode = session.isInviteOnly() ? " §6[Invite Only]" : "";
            String status = session.isOrdered() ? " §a[Active]" : " §7[Rolling]";

            player.sendMessage(Component.text(count + ". ", NamedTextColor.GRAY)
                    .append(Component.text(session.getSessionName(), NamedTextColor.YELLOW))
                    .append(Component.text(mode + status, NamedTextColor.WHITE)));
            player.sendMessage(Component.text("   " + session.getParticipantCount() + " participants - created by " + creatorName, NamedTextColor.DARK_GRAY));

            count++;
        }

        player.sendMessage(Component.text(""));
        player.sendMessage(Component.text("Use /initiative join <name> to join a session", NamedTextColor.GRAY));
        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        return true;
    }

    private boolean handleInvite(Player player, String[] args) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        // Only creator or admin can invite
        if (!session.getCreator().equals(player.getUniqueId()) && !player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text("Only the session creator or admins can invite players.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(Component.text("Usage: /initiative invite <character>", NamedTextColor.RED));
            return true;
        }

        String characterName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));

        // Invite the character
        session.inviteCharacter(characterName);
        player.sendMessage(Component.text("Invited ", NamedTextColor.GREEN)
                .append(Component.text(characterName, NamedTextColor.YELLOW))
                .append(Component.text(" to the session.", NamedTextColor.GREEN)));

        // Notify the invited player if online
        Player invitedPlayer = findPlayerByCharacterName(characterName);
        if (invitedPlayer != null) {
            invitedPlayer.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
            invitedPlayer.sendMessage(Component.text("You have been invited to:", NamedTextColor.YELLOW));
            invitedPlayer.sendMessage(Component.text("  " + session.getSessionName(), NamedTextColor.GOLD));
            invitedPlayer.sendMessage(Component.text("Use /initiative join to participate", NamedTextColor.GRAY));
            invitedPlayer.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        }

        return true;
    }

    private boolean handleKick(Player player, String[] args) {
        InitiativeSession session = manager.getPlayerSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Component.text("You are not in any session.", NamedTextColor.RED));
            return true;
        }

        // Require creator or admin permission
        if (!session.getCreator().equals(player.getUniqueId()) && !player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text("Only the session creator or admins can kick players.", NamedTextColor.RED));
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(Component.text("Usage: /initiative kick <player>", NamedTextColor.RED));
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            player.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
            return true;
        }

        if (!session.hasParticipant(target.getUniqueId())) {
            player.sendMessage(Component.text(target.getName() + " is not in this session.", NamedTextColor.RED));
            return true;
        }

        String characterName = getCharacterName(target);
        manager.leaveSession(target.getUniqueId());
        scoreboard.clearScoreboard(target);

        player.sendMessage(Component.text("Kicked " + characterName + " from the session.", NamedTextColor.YELLOW));
        target.sendMessage(Component.text("You were removed from the initiative session.", NamedTextColor.RED));

        // Notify remaining participants
        for (Participant p : session.getParticipants()) {
            Player other = Bukkit.getPlayer(p.getUuid());
            if (other != null && !other.equals(player)) {
                other.sendMessage(Component.text(characterName + " was removed from the initiative.", NamedTextColor.GRAY));
            }
        }

        // Update scoreboard for remaining participants
        if (session.getParticipantCount() > 0) {
            scoreboard.updateScoreboard(session);
        }

        return true;
    }

    private void sendHelp(Player player) {
        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
        player.sendMessage(Component.text("Initiative Commands", NamedTextColor.YELLOW));
        player.sendMessage(Component.text(""));
        player.sendMessage(Component.text("/initiative start [name] [--invite-only]", NamedTextColor.GOLD).append(Component.text(" - Start session", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative list", NamedTextColor.GOLD).append(Component.text(" - List all sessions", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative join [name]", NamedTextColor.GOLD).append(Component.text(" - Join a session", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative invite <character>", NamedTextColor.GOLD).append(Component.text(" - Invite a character", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative leave", NamedTextColor.GOLD).append(Component.text(" - Leave your session", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative roll <result>", NamedTextColor.GOLD).append(Component.text(" - Register initiative roll", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative next", NamedTextColor.GOLD).append(Component.text(" - End your turn", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative status", NamedTextColor.GOLD).append(Component.text(" - Show turn order", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative end", NamedTextColor.GOLD).append(Component.text(" - End the session", NamedTextColor.GRAY)));

        player.sendMessage(Component.text(""));
        player.sendMessage(Component.text("Creator Commands:", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/initiative order", NamedTextColor.GOLD).append(Component.text(" - Manually sort initiative", NamedTextColor.GRAY)));
        player.sendMessage(Component.text("/initiative kick <player>", NamedTextColor.GOLD).append(Component.text(" - Remove a player", NamedTextColor.GRAY)));

        if (player.hasPermission("initiative.admin")) {
            player.sendMessage(Component.text(""));
            player.sendMessage(Component.text("Admin Commands:", NamedTextColor.RED));
            player.sendMessage(Component.text("/initiative reroll <player> <result>", NamedTextColor.GOLD).append(Component.text(" - Set initiative", NamedTextColor.GRAY)));
        }

        player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GRAY));
    }

    private String getCharacterName(Player player) {
        String activeProfileId = VoidboundAPI.getActiveProfileId(player.getUniqueId());
        if (activeProfileId != null) {
            ProfileSnapshot profile = VoidboundAPI.getProfile(activeProfileId);
            if (profile != null && !profile.getCharname().isEmpty()) {
                return profile.getCharname();
            }
        }
        return player.getName();
    }

    /**
     * Gets the initiative modifier for a profile (higher of Reflex or Intuition).
     * Returns 0 if PRIME provider is not available.
     */
    private int getPrimeModifier(String profileId) {
        return ServiceLocator.get(PrimeProvider.class).map(primeProvider -> {
            PrimeAttributes prime = primeProvider.getPrime(profileId);
            int reflex = prime.get(PrimeAttribute.REFLEX);
            int intuition = prime.get(PrimeAttribute.INTUITION);
            return Math.max(reflex, intuition);
        }).orElse(0);
    }

    /**
     * Finds an online player by their character name.
     * Returns null if no matching player is found.
     */
    private Player findPlayerByCharacterName(String characterName) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            String charName = getCharacterName(p);
            if (charName.equalsIgnoreCase(characterName)) {
                return p;
            }
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            completions.addAll(Arrays.asList("start", "join", "leave", "roll", "next", "status", "end", "list", "invite", "order", "kick"));
            if (sender.hasPermission("initiative.admin")) {
                completions.add("reroll");
            }
        } else if (args.length == 2) {
            String subcommand = args[0].toLowerCase();
            switch (subcommand) {
                case "reroll":
                case "kick":
                    // Suggest online player names
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        completions.add(p.getName());
                    }
                    break;
                case "invite":
                    // Suggest online character names
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        completions.add(getCharacterName(p));
                    }
                    break;
                case "join":
                    // Suggest active session names
                    for (InitiativeSession session : manager.getAllSessions()) {
                        completions.add(session.getSessionName());
                    }
                    break;
                case "start":
                    completions.add("--invite-only");
                    break;
            }
        }

        return completions;
    }
}
