

package com.voidbound.core.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.ProfileField;
import com.voidbound.api.ProfileSnapshot;
import com.voidbound.core.impl.ProfileManagerImpl;
import com.voidbound.core.util.ProfileFormatter;
import com.voidbound.core.util.ProfileListFormatter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Handles the /character command.
 *
 * Subcommands:
 *   /character profile create [profile_name]
 *   /character profile switch <profile_name>
 *   /character profile rename <current_name> <new_name>
 *   /character list
 *   /character info [player]
 *   /character set <field> <value...>
 *
 * Permission: character.use (default: true)
 *
 * Note: All commands use profile names (unique per player), not profile IDs.
 * Profile IDs are internal and never exposed to users or admins.
 * Profile deletion is restricted to admins via /vbadmin deleteprofile.
 */
public class CharacterCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DARK + "[" + Colors.GOLD + "Voidbound" + Colors.DARK + "] " + Colors.RESET;

    private final org.bukkit.plugin.Plugin plugin;
    private final ProfileManagerImpl profileManager;
    private final boolean            skriptSyncEnabled;
    private final Logger             logger;

    // Name length limits (configurable, can be updated via updateLimits())
    private int maxProfileNameLength;
    private int maxCharacterNameLength;
    private int maxTitleLength;
    private int maxFactionLength;

    /**
     * Constructs a new CharacterCommand handler.
     *
     * @param plugin           the plugin instance for scheduling tasks
     * @param profileManager   the profile manager used for all profile read/write operations
     * @param skriptSyncEnabled whether Skript variable sync is currently enabled (passed through to
     *                          operations that trigger a sync after profile changes)
     * @param logger           plugin logger for error reporting
     * @param maxProfileNameLength max length for profile names
     * @param maxCharacterNameLength max length for character names
     * @param maxTitleLength max length for titles
     * @param maxFactionLength max length for factions
     */
    public CharacterCommand(org.bukkit.plugin.Plugin plugin, ProfileManagerImpl profileManager, boolean skriptSyncEnabled, Logger logger,
                            int maxProfileNameLength, int maxCharacterNameLength,
                            int maxTitleLength, int maxFactionLength) {
        this.plugin                 = plugin;
        this.profileManager         = profileManager;
        this.skriptSyncEnabled      = skriptSyncEnabled;
        this.logger                 = logger;
        this.maxProfileNameLength   = maxProfileNameLength;
        this.maxCharacterNameLength = maxCharacterNameLength;
        this.maxTitleLength         = maxTitleLength;
        this.maxFactionLength       = maxFactionLength;
    }

    // -------------------------------------------------------------------------
    // Command dispatch
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Colors.ERR + "This command can only be used by players.");
            return true;
        }

        if (!player.hasPermission("character.use")) {
            player.sendMessage(PREFIX + Colors.ERR + "You don't have permission to use this command.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "profile" -> handleProfile(player, args);
            case "list"    -> handleList(player);
            case "info"    -> handleInfo(player, args);
            case "set"     -> handleSet(player, args);
            case "help"    -> sendHelp(player);
            default        -> {
                player.sendMessage(PREFIX + Colors.ERR + "Unknown subcommand. Use /character help");
            }
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // /character profile create [profile_name]
    // -------------------------------------------------------------------------

    private void handleCreate(Player player, String[] args) {
        UUID uuid = player.getUniqueId();
        String profileName;

        // args[0] = "profile", args[1] = "create", args[2] = optional profile name
        if (args.length == 2) {
            // /character profile create - auto-generate name
            profileName = generateProfileName(uuid);
        } else {
            // /character profile create <profile_name> - use provided name
            profileName = args[2];

            // Validate profile name: alphanumeric, underscore, hyphen only
            if (!profileName.matches("^[a-zA-Z0-9_-]+$")) {
                player.sendMessage(PREFIX + Colors.ERR + "Profile name can only contain letters, numbers, underscores, and hyphens.");
                return;
            }

            // Validate profile name length
            if (profileName.length() > maxProfileNameLength) {
                player.sendMessage(PREFIX + Colors.ERR + "Profile name too long (max " + maxProfileNameLength + " characters).");
                return;
            }
        }

        try {
            // Character name starts blank - will be set later via /character set name
            // Origin starts blank - will be set via /charcreate wizard
            ProfileSnapshot snap = profileManager.createProfile(uuid, profileName, "", "");

            player.sendMessage(PREFIX + Colors.OK + "Character profile created!");
            player.sendMessage(PREFIX + Colors.DIM + " Profile: " + Colors.HI + snap.getProfileName());
        } catch (IllegalStateException e) {
            player.sendMessage(PREFIX + Colors.ERR + e.getMessage());
        } catch (IllegalArgumentException e) {
            player.sendMessage(PREFIX + Colors.ERR + e.getMessage());
        } catch (Exception e) {
            logger.warning("[CharacterCommand] createProfile error: " + e.getMessage());
            player.sendMessage(PREFIX + Colors.ERR + "An error occurred while creating your character.");
        }
    }

    /**
     * Auto-generates a profile name in the format "default", "default1", "default2", etc.
     * Checks existing profiles to find the next available number.
     */
    private String generateProfileName(UUID uuid) {
        List<ProfileSnapshot> existing = profileManager.listProfiles(uuid);

        // Try "default" first
        boolean hasDefault = existing.stream()
                .anyMatch(p -> p.getProfileName().equalsIgnoreCase("default"));

        if (!hasDefault) {
            return "default";
        }

        // Find the next available number
        int maxNum = 0;
        for (ProfileSnapshot snap : existing) {
            String name = snap.getProfileName().toLowerCase();
            if (name.matches("^default\\d+$")) {
                try {
                    int num = Integer.parseInt(name.substring(7)); // "default".length() = 7
                    maxNum = Math.max(maxNum, num);
                } catch (NumberFormatException ignored) {
                }
            }
        }

        return "default" + (maxNum + 1);
    }

    // -------------------------------------------------------------------------
    // /character profile <create|switch|rename>
    // -------------------------------------------------------------------------

    private void handleProfile(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /character profile <create|switch|rename>");
            return;
        }

        switch (args[1].toLowerCase()) {
            case "create" -> handleCreate(player, args);
            case "switch" -> handleProfileSwitch(player, args);
            case "rename" -> handleProfileRename(player, args);
            default       -> player.sendMessage(PREFIX + Colors.DIM + "Usage: /character profile <create|switch|rename>");
        }
    }

    // /character profile switch <profile_name>
    private void handleProfileSwitch(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /character profile switch <profile_name>");
            return;
        }

        UUID uuid = player.getUniqueId();
        String profileName = args[2];

        // Resolve profile name to profile ID
        String profileId = profileManager.getProfileByDisplayName(uuid, profileName);
        if (profileId == null) {
            player.sendMessage(PREFIX + Colors.ERR + "Profile not found: " + profileName);
            return;
        }

        try {
            profileManager.setActiveProfile(uuid, profileId);
            player.sendMessage(PREFIX + Colors.OK + "Switched to profile: " + Colors.HI + profileName);
        } catch (IllegalArgumentException e) {
            player.sendMessage(PREFIX + Colors.ERR + e.getMessage());
        } catch (Exception e) {
            logger.warning("[CharacterCommand] switchProfile error: " + e.getMessage());
            player.sendMessage(PREFIX + Colors.ERR + "An error occurred while switching profile.");
        }
    }

    // /character profile rename <current_name> <new_name>
    private void handleProfileRename(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /character profile rename <current_name> <new_name>");
            return;
        }

        UUID uuid = player.getUniqueId();
        String currentName = args[2];
        String newName     = args[3];

        // Validate new profile name: alphanumeric, underscore, hyphen only
        if (!newName.matches("^[a-zA-Z0-9_-]+$")) {
            player.sendMessage(PREFIX + Colors.ERR + "Profile name can only contain letters, numbers, underscores, and hyphens.");
            return;
        }

        // Validate profile name length
        if (newName.length() > maxProfileNameLength) {
            player.sendMessage(PREFIX + Colors.ERR + "Profile name too long (max " + maxProfileNameLength + " characters).");
            return;
        }

        // Resolve current profile name to profile ID
        String profileId = profileManager.getProfileByDisplayName(uuid, currentName);
        if (profileId == null) {
            player.sendMessage(PREFIX + Colors.ERR + "Profile not found: " + currentName);
            return;
        }

        try {
            profileManager.renameProfile(profileId, newName);
            player.sendMessage(PREFIX + Colors.OK + "Profile renamed to " + Colors.HI + newName + Colors.OK + ".");
        } catch (Exception e) {
            logger.warning("[CharacterCommand] renameProfile error: " + e.getMessage());
            player.sendMessage(PREFIX + Colors.ERR + "An error occurred while renaming the profile.");
        }
    }

    // -------------------------------------------------------------------------
    // /character list
    // -------------------------------------------------------------------------

    private void handleList(Player player) {
        List<ProfileSnapshot> profiles = profileManager.listProfiles(player.getUniqueId());
        String activeId = profileManager.getActiveProfileId(player.getUniqueId());

        if (profiles.isEmpty()) {
            player.sendMessage(PREFIX + Colors.DIM + "You have no profiles. Create one with /character profile create.");
            return;
        }

        ProfileListFormatter.sendProfileList(player, profiles, activeId, "Your", PREFIX);
    }

    // -------------------------------------------------------------------------
    // /character info [player]
    // -------------------------------------------------------------------------

    private void handleInfo(Player player, String[] args) {
        ProfileSnapshot snap;
        String targetName = null;

        if (args.length >= 2) {
            // Viewing another player — requires vb.admin or character.use is fine for public info
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                player.sendMessage(PREFIX + Colors.ERR + "Player not found or not online: " + args[1]);
                return;
            }
            String activeId = profileManager.getActiveProfileId(target.getUniqueId());
            if (activeId == null) {
                player.sendMessage(PREFIX + Colors.DIM + target.getName() + " has no active profile.");
                return;
            }
            snap = profileManager.getProfile(activeId);
            targetName = target.getName();
        } else {
            String activeId = profileManager.getActiveProfileId(player.getUniqueId());
            if (activeId == null) {
                player.sendMessage(PREFIX + Colors.DIM + "You have no active profile.");
                return;
            }
            snap = profileManager.getProfile(activeId);
        }

        if (snap == null) {
            player.sendMessage(PREFIX + Colors.ERR + "Could not load profile data.");
            return;
        }

        ProfileFormatter.sendProfileInfo(player, snap, targetName);
    }


    // -------------------------------------------------------------------------
    // /character set <field> <value...>
    // -------------------------------------------------------------------------

    private void handleSet(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /character set <field> <value>");
            player.sendMessage(Colors.DIM + "Fields: name, origin, age, gender, title, faction");
            return;
        }

        String activeId = profileManager.getActiveProfileId(player.getUniqueId());
        if (activeId == null) {
            player.sendMessage(PREFIX + Colors.ERR + "You have no active profile.");
            return;
        }

        String fieldKey = args[1].toLowerCase();
        ProfileField field = ProfileField.fromKey(fieldKey);
        if (field == null) {
            player.sendMessage(PREFIX + Colors.ERR + "Unknown field: " + fieldKey);
            player.sendMessage(Colors.DIM + "Fields: name, origin, age, gender, title, faction");
            return;
        }

        // Join all remaining args as the raw value string
        String rawValue = String.join(" ", Arrays.copyOfRange(args, 2, args.length));

        // Check for semicolon-chained callback command
        String callback = null;
        String value = rawValue;

        if (rawValue.contains(";")) {
            String[] parts = rawValue.split(";", 2);
            value = parts[0].trim();
            if (parts.length > 1) {
                callback = parts[1].trim();
                // Remove leading / if present
                if (callback.startsWith("/")) {
                    callback = callback.substring(1);
                }
            }
        }

        // Check for hidden callback parameter (⚑) at start of value - legacy support
        if (callback == null && args.length >= 4 && args[2].equals("⚑")) {
            if (args[3].startsWith("/")) {
                callback = args[3].substring(1);
                value = String.join(" ", Arrays.copyOfRange(args, 4, args.length));
            }
        }

        // Validate field-specific length limits
        if (field == ProfileField.CHARNAME && value.length() > maxCharacterNameLength) {
            player.sendMessage(PREFIX + Colors.ERR + "Character name too long (max " + maxCharacterNameLength + " characters).");
            return;
        }
        if (field == ProfileField.TITLE && value.length() > maxTitleLength) {
            player.sendMessage(PREFIX + Colors.ERR + "Title too long (max " + maxTitleLength + " characters).");
            return;
        }
        if (field == ProfileField.FACTION && value.length() > maxFactionLength) {
            player.sendMessage(PREFIX + Colors.ERR + "Faction name too long (max " + maxFactionLength + " characters).");
            return;
        }

        // Validate origin against config (case-insensitive)
        if (field == ProfileField.ORIGIN && !value.isEmpty()) {
            String valueLower = value.toLowerCase();
            boolean isValid = profileManager.getAllOrigins().keySet().stream()
                    .anyMatch(key -> key.equalsIgnoreCase(valueLower));
            if (!isValid) {
                player.sendMessage(PREFIX + Colors.ERR + "Invalid origin: " + value);
                List<String> validOrigins = profileManager.getAllOrigins().values().stream()
                        .map(com.voidbound.api.trait.OriginDefinition::getDisplayName)
                        .collect(Collectors.toList());
                player.sendMessage(PREFIX + Colors.DIM + "Valid origins: " + String.join(", ", validOrigins));
                return;
            }
            // Normalize to lowercase for storage (origins.yml keys are lowercase)
            value = valueLower;
        }

        try {
            profileManager.setProfileField(activeId, field, value);
            player.sendMessage(PREFIX + Colors.OK + "Set " + Colors.HI + fieldKey + Colors.OK + " to: " + Colors.WHITE + value);

            // Execute hidden callback command if provided (scheduled with delay to ensure GUI state clears)
            if (callback != null) {
                final String cmd = callback;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    player.closeInventory();
                    // Try VirtualBooks first (for book commands like "userprofile")
                    if (!com.voidbound.core.util.VirtualBooksHelper.openBook(player, cmd)) {
                        // Fallback to regular command execution
                        player.performCommand(cmd);
                    }
                }, 5L); // 5 ticks = 250ms delay
            }
        } catch (Exception e) {
            logger.warning("[CharacterCommand] setField error: " + e.getMessage());
            player.sendMessage(PREFIX + Colors.ERR + "An error occurred while updating the field.");
        }
    }

    // -------------------------------------------------------------------------
    // Tab completion
    // -------------------------------------------------------------------------

    /** {@inheritDoc} */
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();

        if (args.length == 1) {
            return filter(List.of("profile", "list", "info", "set", "help"), args[0]);
        }

        if (args.length == 2) {
            return switch (args[0].toLowerCase()) {
                case "profile" -> filter(List.of("create", "switch", "rename"), args[1]);
                case "set"     -> filter(List.of("name", "origin", "age", "gender", "title", "faction"), args[1]);
                case "info"    -> filter(onlinePlayerNames(), args[1]);
                default        -> List.of();
            };
        }

        if (args.length == 3) {
            if (args[0].equalsIgnoreCase("profile")) {
                String action = args[1].toLowerCase();
                if (action.equals("switch") || action.equals("rename")) {
                    // Suggest profile names, not IDs
                    List<ProfileSnapshot> profiles = profileManager.listProfiles(player.getUniqueId());
                    return filter(profiles.stream().map(ProfileSnapshot::getProfileName).collect(Collectors.toList()), args[2]);
                }
            } else if (args[0].equalsIgnoreCase("set") && args[1].equalsIgnoreCase("origin")) {
                // Suggest origin display names (capitalized) from origins.yml
                List<String> displayNames = profileManager.getAllOrigins().values().stream()
                        .map(com.voidbound.api.trait.OriginDefinition::getDisplayName)
                        .collect(Collectors.toList());
                return filter(displayNames, args[2]);
            }
        }

        return List.of();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase();
        return options.stream()
                .filter(s -> s.toLowerCase().startsWith(lower))
                .collect(Collectors.toList());
    }

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            names.add(p.getName());
        }
        return names;
    }

    // -------------------------------------------------------------------------
    // Help text
    // -------------------------------------------------------------------------

    private void sendHelp(Player player) {
        player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        player.sendMessage(Colors.HI + " /character commands");
        player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        player.sendMessage(Colors.OK + " Create Profile:");
        player.sendMessage(Colors.DIM + " profile create <profile_name>     — Choose your own");
        player.sendMessage(Colors.DIM + "   Profile names can only contain letters,");
        player.sendMessage(Colors.DIM + "   numbers, underscores and dashes.");
        player.sendMessage("");
        player.sendMessage(Colors.OK + " Profile Management:");
        player.sendMessage(Colors.DIM + " list                              — view all profiles");
        player.sendMessage(Colors.DIM + " info [player]                     — view character info");
        player.sendMessage(Colors.DIM + " profile switch <name>             — switch profiles");
        player.sendMessage(Colors.DIM + " profile rename <name> <new_name>");
        player.sendMessage("");
        player.sendMessage(Colors.OK + " Character Details:");
        player.sendMessage(Colors.DIM + " set <field> <value...>            — edit character");
        player.sendMessage(Colors.DIM + "   name     — Full name");
        player.sendMessage(Colors.DIM + "   origin   — Character origin");
        player.sendMessage(Colors.DIM + "   age      — Character age");
        player.sendMessage(Colors.DIM + "   gender   — Character gender");
        player.sendMessage(Colors.DIM + "   title    — Character title");
        player.sendMessage(Colors.DIM + "   faction  — Faction affiliation");
        player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }

    /**
     * Updates the name length limits. Called when config is reloaded.
     *
     * @param maxProfileName max profile name length
     * @param maxCharacterName max character name length
     * @param maxTitle max title length
     * @param maxFaction max faction length
     */
    public void updateLimits(int maxProfileName, int maxCharacterName, int maxTitle, int maxFaction) {
        this.maxProfileNameLength = maxProfileName;
        this.maxCharacterNameLength = maxCharacterName;
        this.maxTitleLength = maxTitle;
        this.maxFactionLength = maxFaction;
        logger.info("[CharacterCommand] Updated name length limits: profile=" + maxProfileName
                + ", character=" + maxCharacterName + ", title=" + maxTitle + ", faction=" + maxFaction);
    }
}
