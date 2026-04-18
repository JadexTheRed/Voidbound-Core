package com.voidbound.traits.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.ActionResult;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin removetrait <player> <profile> <traitId>
 *
 * Admin-only: removes a trait from a profile. No swap, no XP refund.
 * Handles CB cascade (marks class bonus inactive if prereqs drop below 5).
 *
 * traitId format: "tree:position" e.g. "vagabond:1"
 */
public class RemoveTraitHandler implements VBAdminHandler {

    private final StorageService storageService;
    private final Logger         logger;

    public RemoveTraitHandler(StorageService storageService, Logger logger) {
        this.storageService = storageService;
        this.logger         = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin removetrait <player> <profile> <traitId>");
            sender.sendMessage(Colors.DIM + "traitId format: " + Colors.HI + "tree:position " + Colors.DIM + "(e.g. " + Colors.HI + "vagabond:1" + Colors.DIM + ")");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];
        String traitId     = args[2];

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        UUID uuid = target.getUniqueId();

        com.voidbound.api.ServiceLocator.get(com.voidbound.api.VoidboundProvider.class)
                .ifPresentOrElse(vp -> {
                    List<com.voidbound.api.ProfileSnapshot> profiles = vp.listProfiles(uuid);
                    String profileId = null;
                    for (com.voidbound.api.ProfileSnapshot snap : profiles) {
                        if (snap.getProfileName().equalsIgnoreCase(profileName)) {
                            profileId = snap.getProfileId();
                            break;
                        }
                    }

                    if (profileId == null) {
                        sender.sendMessage(Colors.ERR + "No profile named '" + Colors.HI + profileName + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
                        return;
                    }

                    try {
                        ActionResult result = storageService.adminRemoveTrait(profileId, traitId);
                        if (result.isSuccess()) {
                            sender.sendMessage(Colors.OK + result.getMessage());
                            logger.info("[RemoveTrait] " + sender.getName() + " removed " + traitId
                                    + " from " + profileId);
                        } else {
                            sender.sendMessage(Colors.ERR + result.getMessage());
                        }
                    } catch (SQLException e) {
                        sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
                    }
                }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        return Collections.emptyList();
    }
}
