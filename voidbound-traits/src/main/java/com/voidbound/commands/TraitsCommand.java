package com.voidbound.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.StorageService;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.ActionResult;
import com.voidbound.api.PurchaseResult;
import com.voidbound.api.trait.TraitDefinition;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * /traits <subcommand> [args]
 *
 * Subcommands:
 *   list [tree]         — list all traits, optionally filtered by tree
 *   info <traitId>      — view trait details
 *   purchase <traitId>  — purchase a trait (auto-fills next slot)
 *   swap <old> <new>    — swap an owned trait for a new one (2 XP, weekly CD)
 *   slots               — view slot count and unlock cost
 *   unlock              — unlock next trait slot
 *   database [tree]     — same as list (alias)
 */
public class TraitsCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DIM + "[" + Colors.GOLD + "Traits" + Colors.DIM + "] " + Colors.RESET;

    private final Plugin            plugin;
    private final VoidboundProvider profileManager;
    private final StorageService    storageService;

    public TraitsCommand(Plugin plugin, VoidboundProvider profileManager, StorageService storageService) {
        this.plugin         = plugin;
        this.profileManager = profileManager;
        this.storageService = storageService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Colors.ERR + "Players only.");
            return true;
        }
        if (args.length == 0) { sendHelp(player); return true; }

        switch (args[0].toLowerCase()) {
            case "list", "database" -> handleList(player, args.length > 1 ? args[1] : null);
            case "info"             -> handleInfo(player, args);
            case "purchase"         -> handlePurchase(player, args);
            case "swap"             -> handleSwap(player, args);
            case "slots"            -> handleSlots(player);
            case "unlock"           -> handleUnlock(player);
            default                 -> sendHelp(player);
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // /traits list [tree]
    // -------------------------------------------------------------------------

    private void handleList(Player player, String tree) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = getActivePid(player);
            if (pid == null) return;

            try {
                Collection<TraitDefinition> defs = tree != null
                        ? storageService.getTraitTree(tree)
                        : storageService.getAllTraitDefs();

                // Get purchased and inactive-CB sets for this profile
                Set<String> owned      = getPurchasedIds(pid);
                Set<String> inactiveCb = storageService.getInactiveCBIds(pid);

                sync(player, () -> {
                    player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                    player.sendMessage(Colors.HI + " Trait Database" + (tree != null ? " — " + tree : ""));
                    player.sendMessage(Colors.DIM + " " + Colors.DIM + "(" + Colors.OK + "●" + Colors.DIM + " = owned  " + Colors.ERR + "✗" + Colors.DIM + " = inactive  " + Colors.DIM + "○ = unowned)");
                    player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

                    // Group by tree
                    Map<String, List<TraitDefinition>> byTree = new LinkedHashMap<>();
                    for (TraitDefinition d : defs) {
                        byTree.computeIfAbsent(d.getTree(), k -> new ArrayList<>()).add(d);
                    }

                    for (Map.Entry<String, List<TraitDefinition>> entry : byTree.entrySet()) {
                        player.sendMessage(Colors.GOLD + " " + capitalize(entry.getKey()));
                        for (TraitDefinition d : entry.getValue()) {
                            String tid  = d.getTraitId();
                            String mark = inactiveCb.contains(tid) ? Colors.ERR + "✗ "
                                        : owned.contains(tid)      ? Colors.OK + "● "
                                        :                            Colors.DIM + "○ ";
                            player.sendMessage(mark + Colors.RESET + d.getName()
                                    + Colors.DIM + " [" + tid + "]");
                        }
                    }
                    player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    // -------------------------------------------------------------------------
    // /traits info <traitId>
    // -------------------------------------------------------------------------

    private void handleInfo(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /traits info <traitId>");
            return;
        }
        String id = args[1];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                TraitDefinition def = storageService.getTraitDef(id);
                if (def == null) {
                    Optional<TraitDefinition> byName = storageService.findTraitByName(id);
                    if (byName.isPresent()) def = byName.get();
                }
                if (def == null) {
                    sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Unknown trait: " + id));
                    return;
                }
                final TraitDefinition finalDef = def;

                // Fetch profile state async so we can show owned/inactive status
                String pid = getActivePid(player);
                Set<String> owned      = pid != null ? storageService.getPurchasedTraitIdsSet(pid) : Set.of();
                Set<String> inactiveCb = pid != null ? storageService.getInactiveCBIds(pid)     : Set.of();

                sync(player, () -> {
                    String tid = finalDef.getTraitId();
                    player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                    player.sendMessage(Colors.GOLD + " " + finalDef.getName()
                            + Colors.DIM + " [" + tid + "]");
                    player.sendMessage(Colors.DIM + " Tree: " + Colors.RESET + capitalize(finalDef.getTree())
                            + Colors.DIM + "  Position: " + Colors.RESET + finalDef.getPosition());
                    player.sendMessage(Colors.DIM + " Attribute: " + Colors.RESET + finalDef.getPrimeAttribute().name()
                            + (finalDef.isClassBonus() ? " " + Colors.GOLD + "(Class Bonus)" : "")
                            + (finalDef.isUnclassed()  ? " " + Colors.DIM + "(Unclassed)"  : ""));
                    if (finalDef.getHpBonus() > 0)    player.sendMessage(Colors.DIM + " HP Bonus: " + Colors.OK + "+"    + finalDef.getHpBonus());
                    if (finalDef.getSpeedBonus() > 0)  player.sendMessage(Colors.DIM + " Speed Bonus: " + Colors.OK + "+" + finalDef.getSpeedBonus());

                    // Per-profile ownership status
                    if (pid != null) {
                        if (inactiveCb.contains(tid)) {
                            player.sendMessage(Colors.DIM + " Status: " + Colors.ERR + "Inactive " + Colors.DIM + "(missing prerequisites — restore all 5 "
                                    + capitalize(finalDef.getTree()) + " tree traits to re-activate)");
                        } else if (owned.contains(tid)) {
                            player.sendMessage(Colors.DIM + " Status: " + Colors.OK + "Owned");
                        } else {
                            player.sendMessage(Colors.DIM + " Status: " + Colors.DIM + "Not owned");
                        }
                    }

                    player.sendMessage(Colors.DIM + " Description:");
                    wrapAndSend(player, finalDef.getDescription(), 60);
                    player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    // -------------------------------------------------------------------------
    // /traits purchase <traitId>
    // -------------------------------------------------------------------------

    private void handlePurchase(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /traits purchase <traitId>");
            return;
        }
        String id = args[1];
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = getActivePid(player);
            if (pid == null) return;
            try {
                PurchaseResult result = storageService.purchaseTrait(pid, id);
                sync(player, () -> {
                    if (result.isSuccess()) {
                        TraitDefinition def = storageService.getTraitDef(id);
                        String name = def != null ? def.getName() : id;
                        player.sendMessage(PREFIX + Colors.OK + "Purchased " + Colors.HI + name
                                + Colors.OK + "! Slot " + result.getEquipSlot()
                                + ". Cost: " + result.getXpCost() + " XP.");
                    } else {
                        player.sendMessage(PREFIX + Colors.ERR + result.getMessage());
                    }
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    // -------------------------------------------------------------------------
    // /traits swap <oldId> <newId>
    // -------------------------------------------------------------------------

    private void handleSwap(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /traits swap <equippedTraitId> <newTraitId>");
            return;
        }
        String oldId = args[1].trim();
        String newId = args[2].trim();
        if (oldId.isEmpty() || newId.isEmpty()) {
            player.sendMessage(PREFIX + Colors.ERR + "Trait IDs cannot be empty.");
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = getActivePid(player);
            if (pid == null) return;
            try {
                ActionResult result = storageService.swapTrait(pid, oldId, newId);
                sync(player, () -> {
                    if (result.isSuccess()) player.sendMessage(PREFIX + Colors.OK + result.getMessage());
                    else                    player.sendMessage(PREFIX + Colors.ERR + result.getMessage());
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    // -------------------------------------------------------------------------
    // /traits slots
    // -------------------------------------------------------------------------

    private void handleSlots(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = getActivePid(player);
            if (pid == null) return;
            var snap = profileManager.getProfile(pid);
            if (snap == null) { sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Profile not found.")); return; }
            int slots = snap.getTraitSlots();
            int nextCost = storageService.getSlotUnlockCost(slots + 1);
            sync(player, () -> {
                player.sendMessage(PREFIX + Colors.DIM + "Unlocked slots: " + Colors.RESET + slots + "/13");
                if (slots < 13) {
                    player.sendMessage(PREFIX + Colors.DIM + "Next unlock (slot " + (slots + 1) + ") cost: " + Colors.HI
                            + (nextCost == 0 ? "Free" : nextCost + " XP"));
                } else {
                    player.sendMessage(PREFIX + Colors.DIM + "All slots unlocked.");
                }
            });
        });
    }

    // -------------------------------------------------------------------------
    // /traits unlock
    // -------------------------------------------------------------------------

    private void handleUnlock(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String pid = getActivePid(player);
            if (pid == null) return;
            try {
                ActionResult result = storageService.unlockSlot(pid);
                sync(player, () -> {
                    if (result.isSuccess()) player.sendMessage(PREFIX + Colors.OK + result.getMessage());
                    else                    player.sendMessage(PREFIX + Colors.ERR + result.getMessage());
                });
            } catch (SQLException e) {
                sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Database error."));
            }
        });
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String getActivePid(Player player) {
        String pid = profileManager.getActiveProfileId(player.getUniqueId());
        if (pid == null) {
            sync(player, () -> player.sendMessage(PREFIX + Colors.ERR + "You have no active profile."));
        }
        return pid;
    }

    private Set<String> getPurchasedIds(String pid) {
        try {
            return storageService.getPurchasedTraitIdsSet(pid);
        } catch (SQLException e) {
            return Set.of();
        }
    }

    private void sync(Player player, Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    private void wrapAndSend(Player player, String text, int width) {
        if (text == null || text.isEmpty()) return;
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder("  ");
        for (String word : words) {
            if (line.length() + word.length() + 1 > width) {
                player.sendMessage(Colors.DIM + line.toString().trim());
                line = new StringBuilder("  ");
            }
            line.append(word).append(" ");
        }
        if (!line.toString().trim().isEmpty()) {
            player.sendMessage(Colors.DIM + line.toString().trim());
        }
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void sendHelp(Player player) {
        player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        player.sendMessage(Colors.HI + " /traits commands");
        player.sendMessage(Colors.DIM + " list [tree]          — browse trait database");
        player.sendMessage(Colors.DIM + " info <id>            — view trait details");
        player.sendMessage(Colors.DIM + " purchase <id>        — purchase a trait");
        player.sendMessage(Colors.DIM + " swap <old> <new>     — swap owned trait for new one (2 XP)");
        player.sendMessage(Colors.DIM + " slots                — view slot count");
        player.sendMessage(Colors.DIM + " unlock               — unlock next trait slot");
        player.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("list", "database", "info", "purchase", "swap", "slots", "unlock"), args[0]);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("list") || sub.equals("database")) {
                return filter(List.of("vagabond", "marksman", "officer", "motorhead", "desperado",
                        "traceur", "handler", "hacker", "inspector", "doctor",
                        "engineer", "chemist", "laborer", "warden", "athlete",
                        "power_unclassed", "reflex_unclassed", "intuition_unclassed",
                        "mechanics_unclassed", "endurance_unclassed"), args[1]);
            }
            if (List.of("info", "purchase").contains(sub)) {
                return storageService.getAllTraitDefs().stream()
                        .map(TraitDefinition::getTraitId)
                        .filter(id -> id.startsWith(args[1].toLowerCase()))
                        .sorted()
                        .collect(Collectors.toList());
            }
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase();
        return options.stream().filter(s -> s.startsWith(lower)).collect(Collectors.toList());
    }
}
