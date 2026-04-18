package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.core.impl.ProfileManagerImpl;
import com.voidbound.core.util.ProfileListFormatter;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.UUID;

/**
 * Handler for /vbadmin listprofiles <player>
 * Lists all profiles for a specific player (supports offline players).
 */
public class ListProfilesHandler implements VBAdminHandler {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final ProfileManagerImpl profileManager;

    public ListProfilesHandler(ProfileManagerImpl profileManager) {
        this.profileManager = profileManager;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(PREFIX + Colors.ERR + "Usage: /vbadmin listprofiles <player>");
            return true;
        }

        String playerName = args[0];

        // Try to resolve player UUID (supports offline players)
        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        if (target == null || !target.hasPlayedBefore()) {
            sender.sendMessage(PREFIX + Colors.ERR + "Player not found: " + playerName);
            return true;
        }

        UUID uuid = target.getUniqueId();
        List<ProfileSnapshot> profiles = profileManager.listProfiles(uuid);
        String activeId = profileManager.getActiveProfileId(uuid);

        ProfileListFormatter.sendProfileList(sender, profiles, activeId, target.getName(), PREFIX);
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        // No tab completion for now
        return List.of();
    }
}
