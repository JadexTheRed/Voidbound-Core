package com.voidbound.traits.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.StorageService;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.ActionResult;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin pinnacle <player> <profile> grant <name> <desc>
 * /vbadmin pinnacle <player> <profile> status
 *
 * Manages the Pinnacle Trait milestone.
 * - grant: sets custom name and description for the profile's pinnacle trait.
 * - status: shows the current pinnacle status.
 */
public class PinnacleHandler implements VBAdminHandler {

    private final StorageService storageService;
    private final Logger         logger;

    public PinnacleHandler(StorageService storageService, Logger logger) {
        this.storageService = storageService;
        this.logger         = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin pinnacle <player> <profile> grant <name> <desc>");
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin pinnacle <player> <profile> status");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];
        String action      = args[2].toLowerCase();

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

                    switch (action) {
                        case "grant" -> {
                            if (args.length < 5) {
                                sender.sendMessage(Colors.ERR + "Usage: /vbadmin pinnacle <player> <profile> grant <name> <desc>");
                                return;
                            }
                            String customName = args[3];
                            String customDesc = String.join(" ", Arrays.copyOfRange(args, 4, args.length));
                            try {
                                ActionResult result = storageService.adminGrantPinnacle(profileId, customName, customDesc);
                                if (result.isSuccess()) {
                                    sender.sendMessage(Colors.OK + result.getMessage());
                                    logger.info("[Pinnacle] " + sender.getName() + " granted pinnacle to " + profileId
                                            + " — name: " + customName);
                                } else {
                                    sender.sendMessage(Colors.ERR + result.getMessage());
                                }
                            } catch (SQLException e) {
                                sender.sendMessage(Colors.ERR + "Database error: " + e.getMessage());
                            }
                        }
                        case "status" -> sender.sendMessage(Colors.DIM + "Pinnacle status check — feature available via /traits info.");
                        default -> sender.sendMessage(Colors.ERR + "Unknown action '" + Colors.HI + action + Colors.ERR + "'. Use: grant, status");
                    }
                }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 3) return Arrays.asList("grant", "status");
        return Collections.emptyList();
    }
}
