package com.voidbound.core.commands.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.XPProvider;
import com.voidbound.core.impl.ProfileManagerImpl;
import com.voidbound.core.util.ProfileFormatter;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * /vbadmin viewprofile <player> <profile>
 *
 * Displays all profile data for a specific profile,
 * including a list of all profiles if the player has more than one.
 */
public class ViewProfileHandler implements VBAdminHandler {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "VBAdmin" + Colors.DARK + "] " + Colors.RESET;

    private final ProfileManagerImpl profileManager;

    public ViewProfileHandler(ProfileManagerImpl profileManager) {
        this.profileManager = profileManager;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + Colors.DIM + "Usage: /vbadmin viewprofile <player> <profile>");
            return true;
        }

        String playerName  = args[0];
        String profileName = args[1];

        UUID targetUuid = resolveUuid(playerName);
        if (targetUuid == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Player not found: " + playerName);
            return true;
        }

        // Resolve profile by name
        String profileId = profileManager.getProfileByDisplayName(targetUuid, profileName);
        if (profileId == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "No profile named '" + Colors.HI + profileName
                    + Colors.ERR + "' for " + Colors.HI + playerName + Colors.ERR + ".");
            return true;
        }

        ProfileSnapshot snap = profileManager.getProfile(profileId);
        if (snap == null) {
            sender.sendMessage(PREFIX + Colors.ERR + "Could not load profile data.");
            return true;
        }

        List<ProfileSnapshot> all = profileManager.listProfiles(targetUuid);
        String activeId = profileManager.getActiveProfileId(targetUuid);

        // Admin header
        sender.sendMessage("");
        sender.sendMessage(Colors.HI + "Admin View: " + playerName + " / " + profileName);
        if (profileId.equals(activeId)) {
            sender.sendMessage(Colors.OK + " (Active Profile)");
        }
        sender.sendMessage("");
        sender.sendMessage(Colors.DIM + " UUID: " + Colors.WHITE + targetUuid);

        // Show XP if VoidboundXP is loaded
        ServiceLocator.get(XPProvider.class).ifPresent(xpProvider -> {
            int xp = xpProvider.getXP(profileId);
            sender.sendMessage(Colors.DIM + " XP: " + Colors.WHITE + xp);
        });

        // Show trait slots (equipped / purchased)
        if (Bukkit.getPluginManager().getPlugin("VoidboundTraits") != null) {
            try {
                org.bukkit.plugin.Plugin traitsPlugin = Bukkit.getPluginManager().getPlugin("VoidboundTraits");
                if (traitsPlugin instanceof org.bukkit.plugin.java.JavaPlugin) {
                    // Access trait manager via reflection to get equipped count
                    java.lang.reflect.Field tmField = traitsPlugin.getClass().getDeclaredField("traitManager");
                    tmField.setAccessible(true);
                    Object traitManager = tmField.get(traitsPlugin);
                    java.lang.reflect.Method getEquippedMethod = traitManager.getClass().getMethod("getEquippedTraitIds", String.class);
                    @SuppressWarnings("unchecked")
                    java.util.Set<String> equipped = (java.util.Set<String>) getEquippedMethod.invoke(traitManager, profileId);
                    int equippedCount = equipped.size();
                    sender.sendMessage(Colors.DIM + " Trait Slots: " + Colors.WHITE + equippedCount + " / " + snap.getTraitSlots());
                } else {
                    sender.sendMessage(Colors.DIM + " Trait Slots: " + Colors.WHITE + snap.getTraitSlots());
                }
            } catch (Exception e) {
                // Fallback if reflection fails
                sender.sendMessage(Colors.DIM + " Trait Slots: " + Colors.WHITE + snap.getTraitSlots());
            }
        } else {
            sender.sendMessage(Colors.DIM + " Trait Slots: " + Colors.WHITE + snap.getTraitSlots());
        }

        sender.sendMessage("");

        // Use ProfileFormatter for standard character info (only works for Player viewers)
        if (sender instanceof Player) {
            ProfileFormatter.sendProfileInfo((Player) sender, snap, null);
        } else {
            // Console fallback - simple text display
            sender.sendMessage(Colors.DIM + " Name: " + Colors.WHITE + field(snap.getCharname()));
            sender.sendMessage(Colors.DIM + " Title: " + Colors.WHITE + field(snap.getTitle()));
            sender.sendMessage(Colors.DIM + " HP: " + Colors.WHITE + snap.getHp() + " / " + snap.getMaxHp());
            sender.sendMessage(Colors.DIM + " Speed: " + Colors.WHITE + snap.getMaxSpeed());
            sender.sendMessage(Colors.DIM + " Faction: " + Colors.WHITE + field(snap.getFaction()));
            sender.sendMessage(Colors.DIM + " Origin: " + Colors.WHITE + capitalize(field(snap.getOrigin())));
            sender.sendMessage(Colors.DIM + " Age: " + Colors.WHITE + field(snap.getAge()));
            sender.sendMessage(Colors.DIM + " Gender: " + Colors.WHITE + field(snap.getGender()));
        }

        // Show all profiles if player has multiple
        if (all.size() > 1) {
            sender.sendMessage("");
            sender.sendMessage(Colors.DIM + "All profiles:");
            for (ProfileSnapshot s : all) {
                boolean isActive  = s.getProfileId().equals(activeId);
                boolean isViewing = s.getProfileId().equals(profileId);
                String marker = isActive ? Colors.OK + "► " : Colors.DIM + "  ";
                String charInfo = s.getCharname().isEmpty() ? "" : Colors.DIM + " [" + s.getCharname() + "]";
                String viewingMarker = isViewing ? Colors.OK + " ← viewing" : "";
                sender.sendMessage(marker + Colors.HI + s.getProfileName() + charInfo + viewingMarker);
            }
        }

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            // Suggest online player names
            String input = args[0].toLowerCase();
            List<String> names = new java.util.ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(input)) names.add(p.getName());
            }
            return names;
        }

        if (args.length == 2) {
            // Suggest profile names for the specified player
            UUID targetUuid = resolveUuid(args[0]);
            if (targetUuid == null) return List.of();

            return profileManager.listProfiles(targetUuid).stream()
                    .map(ProfileSnapshot::getProfileName)
                    .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                    .sorted()
                    .toList();
        }

        return List.of();
    }

    private UUID resolveUuid(String name) {
        Player online = Bukkit.getPlayer(name);
        if (online != null) return online.getUniqueId();
        @SuppressWarnings("deprecation")
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        if (offline.hasPlayedBefore()) return offline.getUniqueId();
        return null;
    }

    private String field(String value) {
        return (value == null || value.isEmpty()) ? "" : value;
    }

    private String capitalize(String value) {
        if (value == null || value.isEmpty()) return value;
        return value.substring(0, 1).toUpperCase() + value.substring(1);
    }
}
