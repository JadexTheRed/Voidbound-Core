package com.voidbound.stats.xp.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.VoidboundAPI;
import com.voidbound.api.XPLogEntry;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /vbadmin xplog <player> <profile> [page]
 *
 * Displays paginated XP log for a profile. Works for offline players.
 */
public class XpLogHandler implements VBAdminHandler {

    private final Logger logger;

    public XpLogHandler(Logger logger) {
        this.logger = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Colors.ERR + "Usage: /vbadmin xplog <player> <profile> [page]");
            return true;
        }

        String playerName   = args[0];
        String profileName  = args[1];
        int    page         = args.length >= 3 ? parseIntOr(args[2], 1) - 1 : 0;

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        UUID uuid = target.getUniqueId();

        // Resolve profile ID by name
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
                        List<XPLogEntry> entries = VoidboundAPI.getStorageService().getXPLog(profileId, page, 10);
                        int total = VoidboundAPI.getStorageService().getXPLogCount(profileId);
                        int totalPages = (int) Math.ceil(total / 10.0);
                        int currentXp = VoidboundAPI.getStorageService().getXP(profileId);

                    sender.sendMessage(Colors.DARK + "§m                              ");
                    sender.sendMessage(Colors.GOLD + "XP Log " + Colors.DIM + "— " + Colors.HI + playerName + Colors.DIM + "/" + Colors.HI + profileName
                            + " " + Colors.DARK + "(Page " + (page + 1) + "/" + Math.max(1, totalPages) + ")");
                    sender.sendMessage(Colors.DIM + "Current XP: " + Colors.HI + currentXp);
                    sender.sendMessage("");
                    if (entries.isEmpty()) {
                        sender.sendMessage(Colors.DIM + "(no entries)");
                    } else {
                        for (XPLogEntry e : entries) {
                            String sign = e.getAmount() >= 0 ? Colors.OK + "+" : Colors.ERR;
                            String staffInfo = e.getPerformedBy() != null ? Colors.HI + e.getPerformedBy() : Colors.DIM + "System";

                            // For players, send with hover text; for console, send plain text
                            if (sender instanceof Player) {
                                // Line 1: date, value, source code (with hover), staff
                                TextComponent line1 = new TextComponent(Colors.DIM + e.getTimestamp().toString().substring(0, 10)
                                        + " " + sign + e.getAmount() + " ");

                                TextComponent sourceCode = new TextComponent(Colors.DARK + "[" + e.getSource() + "]");
                                sourceCode.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(getSourceDescription(e.getSource()))));

                                TextComponent staffText = new TextComponent(" " + Colors.DIM + "Staff: " + staffInfo);

                                line1.addExtra(sourceCode);
                                line1.addExtra(staffText);
                                ((Player) sender).spigot().sendMessage(line1);

                                // Line 2: reason
                                sender.sendMessage(Colors.DIM + "  Reason: " + Colors.RESET + e.getReason());
                            } else {
                                // Console fallback
                                sender.sendMessage(Colors.DIM + e.getTimestamp().toString().substring(0, 10)
                                        + " " + sign + e.getAmount() + " " + Colors.DARK + "[" + e.getSource() + "] " + Colors.DIM + "Staff: " + staffInfo);
                                sender.sendMessage(Colors.DIM + "  Reason: " + Colors.RESET + e.getReason());
                            }
                        }
                    }
                        sender.sendMessage(Colors.DARK + "§m                              ");
                    } catch (Exception e) {
                        sender.sendMessage(Colors.ERR + "Failed to retrieve XP log: " + e.getMessage());
                        logger.warning("Failed to retrieve XP log for " + profileId + ": " + e.getMessage());
                    }
                }, () -> sender.sendMessage(Colors.ERR + "VoidboundProfiles is not loaded."));

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Suggest online player names
            return Bukkit.getOnlinePlayers().stream()
                    .map(p -> p.getName())
                    .filter(name -> name.toLowerCase().startsWith(args[0].toLowerCase()))
                    .sorted()
                    .toList();
        }

        if (args.length == 2) {
            // Suggest profile names for the specified player
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            return com.voidbound.api.ServiceLocator.get(com.voidbound.api.VoidboundProvider.class)
                    .map(vp -> vp.listProfiles(target.getUniqueId()).stream()
                            .map(com.voidbound.api.ProfileSnapshot::getProfileName)
                            .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                            .sorted()
                            .toList())
                    .orElse(Collections.emptyList());
        }

        return Collections.emptyList();
    }

    private int parseIntOr(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    /**
     * Returns a human-readable description for a given XP log source code.
     * Used for hover text in the XP log display.
     */
    private String getSourceDescription(String source) {
        switch (source) {
            case "RESET":  return "XP reset to 0";
            case "SET":    return "XP set to specific value";
            case "ADD":    return "XP added by admin";
            case "PLREV":  return "Player event XP";
            case "STEV":   return "Staff event XP";
            case "TRAIN":  return "Training session";
            case "TRNCD":  return "Training cooldown reset";
            case "PLRCD":  return "Player event cooldown reset";
            case "STFCD":  return "Staff event cooldown reset";
            case "TRPUR":  return "Trait purchase";
            case "TRSWP":  return "Trait swap";
            case "SLTUN":  return "Slot unlock";
            default:       return source;
        }
    }
}
