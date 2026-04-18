package com.voidbound.listeners;

import com.voidbound.api.StorageService;
import com.voidbound.api.trait.TraitDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses inline trait tags in player chat messages and converts them to Adventure Components
 * with hover text showing the trait description.
 *
 * Two tag formats are supported:
 *   [trait:vagabond:1]  — ID-based: tree name + position number
 *   [Rough Life]        — Display-name-based: exact trait name (case-insensitive)
 *
 * Both resolve to a styled clickable-looking span with the trait description as hover text.
 *
 * Tags that don't match any known trait are left as plain text (bracket preserved).
 *
 * This class is pure static utility — no Bukkit state.
 */
public class TraitTagParser {

    // [trait:treeName:position]  e.g. [trait:vagabond:1]
    private static final Pattern ID_PATTERN   = Pattern.compile("\\[trait:([a-z_]+):(\\d+)\\]");
    // [Display Name]  e.g. [Rough Life] — must start with capital letter, allow letters/spaces/apostrophes
    private static final Pattern NAME_PATTERN = Pattern.compile("\\[([A-Za-z][A-Za-z0-9 '\\-]+)\\]");

    // Colors
    private static final TextColor TRAIT_COLOR   = TextColor.color(0xFF9900); // orange
    private static final TextColor BRACKET_COLOR = TextColor.color(0xAAAAAA); // grey brackets

    private TraitTagParser() {}

    /**
     * Parses the given raw message string and returns an Adventure {@link Component} with
     * trait tags replaced by styled hover-text spans.
     * Any text that is not part of a recognized tag is rendered as plain text.
     *
     * @param rawMessage  the raw chat message string (no color codes applied yet)
     * @param storageService  the storage service to resolve definitions
     * @return a single Component representing the entire parsed message
     */
    public static Component parse(String rawMessage, StorageService storageService) {
        Component result = Component.empty();
        int cursor = 0;

        // We'll try both patterns at each position and pick the earliest match
        while (cursor < rawMessage.length()) {
            int bestStart = rawMessage.length();
            Matcher bestMatcher = null;
            boolean bestIsId = false;

            // Check ID pattern
            Matcher idMatcher = ID_PATTERN.matcher(rawMessage);
            idMatcher.region(cursor, rawMessage.length());
            if (idMatcher.find()) {
                if (idMatcher.start() < bestStart) {
                    bestStart   = idMatcher.start();
                    bestMatcher = idMatcher;
                    bestIsId    = true;
                }
            }

            // Check name pattern
            Matcher nameMatcher = NAME_PATTERN.matcher(rawMessage);
            nameMatcher.region(cursor, rawMessage.length());
            if (nameMatcher.find()) {
                if (nameMatcher.start() < bestStart) {
                    bestStart   = nameMatcher.start();
                    bestMatcher = nameMatcher;
                    bestIsId    = false;
                }
            }

            if (bestMatcher == null) {
                // No more tags — append remaining text
                result = result.append(Component.text(rawMessage.substring(cursor)));
                break;
            }

            // Append text before the tag
            if (bestStart > cursor) {
                result = result.append(Component.text(rawMessage.substring(cursor, bestStart)));
            }

            // Resolve the trait
            TraitDefinition def = null;
            if (bestIsId) {
                String tree     = bestMatcher.group(1);
                int    position;
                try { position = Integer.parseInt(bestMatcher.group(2)); }
                catch (NumberFormatException e) { position = -1; }

                if (position > 0) {
                    String traitId = tree + ":" + position;
                    def = storageService.getTraitDef(traitId);
                }
            } else {
                String displayName = bestMatcher.group(1);
                Optional<TraitDefinition> byName = storageService.findTraitByName(displayName);
                def = byName.orElse(null);
            }

            if (def != null) {
                result = result.append(buildTraitComponent(def));
            } else {
                // Unknown tag — keep as plain text
                result = result.append(Component.text(bestMatcher.group(0)));
            }

            cursor = bestMatcher.end();
        }

        return result;
    }

    /**
     * Builds a styled trait Component: [TraitName] with hover description.
     */
    private static Component buildTraitComponent(TraitDefinition def) {
        Component hoverText = Component.text()
                .append(Component.text(def.getName(), TRAIT_COLOR, TextDecoration.BOLD))
                .append(Component.newline())
                .append(Component.text(def.getDescription(), NamedTextColor.GRAY))
                .build();

        return Component.text()
                .append(Component.text("[", BRACKET_COLOR))
                .append(Component.text(def.getName(), TRAIT_COLOR)
                        .hoverEvent(HoverEvent.showText(hoverText)))
                .append(Component.text("]", BRACKET_COLOR))
                .build();
    }

    /**
     * Returns true if the message contains at least one potential trait tag.
     * Used as a fast pre-check before full parsing.
     */
    public static boolean containsTag(String message) {
        return message.contains("[") && message.contains("]");
    }
}
