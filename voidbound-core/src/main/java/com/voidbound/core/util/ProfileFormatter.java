package com.voidbound.core.util;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.XPProvider;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Utility class for formatting and displaying profile information.
 * Provides a single source of truth for profile display across commands and events.
 */
public class ProfileFormatter {

    /**
     * Sends formatted profile information to a player.
     *
     * @param viewer     The player who will see the profile info
     * @param snap       The profile snapshot to display
     * @param targetName Optional target name (null for viewing own profile, player name for viewing others)
     */
    public static void sendProfileInfo(Player viewer, ProfileSnapshot snap, String targetName) {
        viewer.sendMessage("");

        // If viewing another player, show their name in the header
        if (targetName != null) {
            viewer.sendMessage(Colors.HI + targetName + "'s Character");
            viewer.sendMessage("");
        }

        viewer.sendMessage(Colors.DIM + " Profile: " + Colors.HI + snap.getProfileName());
        viewer.sendMessage(Colors.DIM + " Name: " + Colors.WHITE + field(snap.getCharname()));
        viewer.sendMessage(Colors.DIM + " Title: " + Colors.WHITE + field(snap.getTitle()));

        // Show XP if VoidboundXP is loaded
        ServiceLocator.get(XPProvider.class).ifPresent(xpProvider -> {
            int xp = xpProvider.getXP(snap.getProfileId());
            viewer.sendMessage(Colors.DIM + " XP: " + Colors.WHITE + xp);
        });

        viewer.sendMessage(Colors.DIM + " HP: " + Colors.WHITE + snap.getHp() + " / " + snap.getMaxHp());
        viewer.sendMessage(Colors.DIM + " Speed: " + Colors.WHITE + snap.getMaxSpeed());
        viewer.sendMessage(Colors.DIM + " Faction: " + Colors.WHITE + field(snap.getFaction()));
        viewer.sendMessage(Colors.DIM + " Origin: " + Colors.WHITE + capitalize(field(snap.getOrigin())));
        viewer.sendMessage(Colors.DIM + " Age: " + Colors.WHITE + field(snap.getAge()));
        viewer.sendMessage(Colors.DIM + " Gender: " + Colors.WHITE + field(snap.getGender()));

        // Add clickable links if plugins are loaded
        boolean hasPrime = Bukkit.getPluginManager().getPlugin("VoidboundStats") != null; // PRIME is now in VoidboundStats
        boolean hasTraits = Bukkit.getPluginManager().getPlugin("VoidboundTraits") != null;

        if (hasPrime || hasTraits) {
            viewer.sendMessage("");
            ComponentBuilder builder = new ComponentBuilder();
            builder.append(" ").color(net.md_5.bungee.api.ChatColor.DARK_GRAY);

            if (hasPrime) {
                TextComponent primeLink = new TextComponent("[P.R.I.M.E]");
                primeLink.setColor(net.md_5.bungee.api.ChatColor.AQUA);
                primeLink.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/prime check"));

                // Build hover text with PRIME attributes at a glance
                StringBuilder hoverText = new StringBuilder();
                try {
                    ServiceLocator.get(StorageService.class).ifPresent(storage -> {
                        try {
                            PrimeAttributes prime = storage.computePRIME(snap.getProfileId());
                            hoverText.append(Colors.DIM + "P: ").append(Colors.WHITE +prime.get(PrimeAttribute.POWER));
                            hoverText.append(Colors.DIM + "  R: ").append(Colors.WHITE +prime.get(PrimeAttribute.REFLEX));
                            hoverText.append(Colors.DIM + "  I: ").append(Colors.WHITE +prime.get(PrimeAttribute.INTUITION));
                            hoverText.append(Colors.DIM + "  M: ").append(Colors.WHITE +prime.get(PrimeAttribute.MECHANICS));
                            hoverText.append(Colors.DIM + "  E: ").append(Colors.WHITE +prime.get(PrimeAttribute.ENDURANCE)).append("\n");
                            hoverText.append(Colors.HI + "Click to view details");
                        } catch (Exception e) {
                            hoverText.append("Click to view PRIME attributes");
                        }
                    });
                } catch (Exception e) {
                    hoverText.append("Click to view PRIME attributes");
                }

                // Fallback if storage not available
                if (hoverText.length() == 0) {
                    hoverText.append("Click to view PRIME attributes");
                }

                primeLink.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new Text(hoverText.toString())));
                builder.append(primeLink);
            }

            if (hasPrime && hasTraits) {
                builder.append("  ").color(net.md_5.bungee.api.ChatColor.DARK_GRAY);
            }

            if (hasTraits) {
                TextComponent traitsLink = new TextComponent("[Traits]");
                traitsLink.setColor(net.md_5.bungee.api.ChatColor.AQUA);
                traitsLink.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/traits list"));
                traitsLink.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new Text("Click to view trait list")));
                builder.append(traitsLink);
            }

            viewer.spigot().sendMessage(builder.create());
        }
    }

    private static String field(String value) {
        return (value == null || value.isEmpty()) ? "" : value;
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return value;
        return value.substring(0, 1).toUpperCase() + value.substring(1);
    }
}
