package com.voidbound.stats.hp.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.stats.hp.ToughnessTracker;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * /hp <check|set|add|damage|heal> [amount]
 *
 * All operations apply to the sender's active profile.
 * Toughness absorption (for /hp damage) is handled before calling StorageService.
 */
public class HpCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DARK + "[" + Colors.ERR + "HP" + Colors.DARK + "] " + Colors.RESET;

    private final Plugin            plugin;
    private final VoidboundProvider profileManager;
    private final ToughnessTracker  toughnessTracker;

    public HpCommand(Plugin plugin, VoidboundProvider profileManager, ToughnessTracker toughnessTracker) {
        this.plugin           = plugin;
        this.profileManager   = profileManager;
        this.toughnessTracker = toughnessTracker;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Colors.ERR + "This command can only be used by players.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "check"  -> handleCheck(player);
            case "set"    -> handleAdminSet(player, args);
            case "add"    -> handleAdminAdd(player, args);
            case "damage" -> handleDamage(player, args);
            case "heal"   -> handleHeal(player, args);
            default       -> sendHelp(sender);
        }
        return true;
    }

    // /hp check
    private void handleCheck(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String pid = profileManager.getActiveProfileId(player.getUniqueId());
                if (pid == null) {
                    main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "You have no active profile."));
                    return;
                }
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) {
                    main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Storage unavailable."));
                    return;
                }
                int hp    = storage.getHP(pid);
                int maxHp = storage.getMaxHP(pid);
                int tough = toughnessTracker.getTotal(pid);
                main(player, () -> {
                    player.sendMessage(PREFIX + Colors.DIM + "HP: " + Colors.HI + hp + "/" + maxHp
                            + (tough > 0 ? Colors.DIM + " (+" + tough + " toughness)" : ""));
                });
            } catch (Exception e) {
                main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    // /hp set <amount> — admin only
    private void handleAdminSet(Player player, String[] args) {
        if (!player.hasPermission("hp.admin")) {
            player.sendMessage(PREFIX + Colors.ERR + "Permission denied.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /hp set <amount>");
            return;
        }
        int amount;
        try { amount = Integer.parseInt(args[1]); }
        catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid amount.");
            return;
        }
        if (amount < 0) {
            player.sendMessage(PREFIX + Colors.ERR + "Amount cannot be negative.");
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String pid = profileManager.getActiveProfileId(player.getUniqueId());
                if (pid == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile.")); return; }
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Storage unavailable.")); return; }
                int result = storage.setHP(pid, amount);
                main(player, () -> player.sendMessage(PREFIX + Colors.OK + "HP set to " + Colors.HI + result));
            } catch (Exception e) {
                main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    // /hp add <amount> — admin only
    private void handleAdminAdd(Player player, String[] args) {
        if (!player.hasPermission("hp.admin")) {
            player.sendMessage(PREFIX + Colors.ERR + "Permission denied.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /hp add <amount>");
            return;
        }
        int amount;
        try { amount = Integer.parseInt(args[1]); }
        catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid amount."); return;
        }
        if (amount < 0) {
            player.sendMessage(PREFIX + Colors.ERR + "Amount cannot be negative. Use /hp damage for damage."); return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String pid = profileManager.getActiveProfileId(player.getUniqueId());
                if (pid == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile.")); return; }
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Storage unavailable.")); return; }
                int result = storage.heal(pid, amount);
                main(player, () -> player.sendMessage(PREFIX + Colors.OK + "HP is now " + Colors.HI + result));
            } catch (Exception e) {
                main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    // /hp damage <amount>
    private void handleDamage(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /hp damage <amount>");
            return;
        }
        int amount;
        try { amount = Integer.parseInt(args[1]); }
        catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid amount."); return;
        }
        if (amount <= 0) {
            player.sendMessage(PREFIX + Colors.ERR + "Damage amount must be greater than 0.");
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String pid = profileManager.getActiveProfileId(player.getUniqueId());
                if (pid == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile.")); return; }

                // Absorb through toughness first
                int remainingDamage = toughnessTracker.absorbDamage(pid, amount);
                int absorbed = amount - remainingDamage;

                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Storage unavailable.")); return; }
                int result = storage.damage(pid, remainingDamage);
                main(player, () -> {
                    if (absorbed > 0) {
                        player.sendMessage(PREFIX + Colors.DIM + absorbed + " damage absorbed by toughness.");
                    }
                    player.sendMessage(PREFIX + Colors.ERR + remainingDamage + " damage taken. HP: "
                            + Colors.HI + result);
                });
            } catch (Exception e) {
                main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    // /hp heal <amount>
    private void handleHeal(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(PREFIX + Colors.DIM + "Usage: /hp heal <amount>");
            return;
        }
        int amount;
        try { amount = Integer.parseInt(args[1]); }
        catch (NumberFormatException e) {
            player.sendMessage(PREFIX + Colors.ERR + "Invalid amount."); return;
        }
        if (amount <= 0) {
            player.sendMessage(PREFIX + Colors.ERR + "Heal amount must be greater than 0."); return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String pid = profileManager.getActiveProfileId(player.getUniqueId());
                if (pid == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "No active profile.")); return; }
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) { main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Storage unavailable.")); return; }
                int result = storage.heal(pid, amount);
                main(player, () -> player.sendMessage(PREFIX + Colors.OK + "Healed " + amount + ". HP: " + Colors.HI + result));
            } catch (Exception e) {
                main(player, () -> player.sendMessage(PREFIX + Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    private void main(Player player, Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        sender.sendMessage(Colors.HI + " /hp commands");
        sender.sendMessage(Colors.DIM + " check          — view current HP");
        sender.sendMessage(Colors.DIM + " damage <n>     — take n damage (toughness first)");
        sender.sendMessage(Colors.DIM + " heal <n>       — heal n HP");
        sender.sendMessage(Colors.DIM + " set <n>        — §8(admin) §7set HP to exact value");
        sender.sendMessage(Colors.DIM + " add <n>        — §8(admin) §7add/remove HP directly");
        sender.sendMessage(Colors.HI + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("check", "damage", "heal"));
            if (sender.hasPermission("hp.admin")) { opts.add("set"); opts.add("add"); }
            String lower = args[0].toLowerCase();
            return opts.stream().filter(s -> s.startsWith(lower)).toList();
        }
        if (args.length == 2) {
            // Only suggest <amount> for subcommands that need it (not "check")
            String sub = args[0].toLowerCase();
            if (sub.equals("set") || sub.equals("add") || sub.equals("damage") || sub.equals("heal")) {
                return List.of("<amount>");
            }
        }
        return List.of();
    }
}
