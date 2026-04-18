package com.voidbound.stats.hp.commands;

import com.voidbound.api.Colors;
import com.voidbound.api.ServiceLocator;
import com.voidbound.api.StorageService;
import com.voidbound.api.TraitProvider;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.TraitDefinition;
import com.voidbound.stats.hp.ToughnessTracker;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * /heal <player> <amount>     — fallback mode (perm: hp.heal; threshold-respecting)
 * /heal <trait_shortname> [target] — trait-aware mode (when TraitProvider is available)
 *
 * Disambiguation: trait shortname lookup first (via TraitProvider.getHealingTraitByShortname()),
 * then player name fallback, then error.
 *
 * Trait-aware mode upgrades automatically when TraitProvider registers as a Bukkit service.
 * HealCommand can inject a TraitProvider reference via setTraitProvider().
 *
 * All Test requirements are skipped (system assumes pass).
 * Clinical Procedure CB bonus (+1 to all Doctor heals) is applied if the healer has it equipped.
 */
public class HealCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = Colors.DIM + "[" + Colors.OK + "Heal" + Colors.DIM + "] " + Colors.RESET;

    private final Plugin          plugin;
    private final ToughnessTracker toughness;
    private final Logger          logger;

    /** Nullable — injected when voidbound-traits registers TraitProvider. */
    private volatile TraitProvider traitProvider;

    public HealCommand(Plugin plugin, ToughnessTracker toughness,
                       TraitProvider traitProvider, Logger logger) {
        this.plugin        = plugin;
        this.toughness     = toughness;
        this.traitProvider = traitProvider;
        this.logger        = logger;
    }

    /** Called by VoidboundHP when TraitProvider comes online via ServiceRegisterEvent. */
    public void setTraitProvider(TraitProvider traitProvider) {
        this.traitProvider = traitProvider;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player healer)) {
            sender.sendMessage(Colors.ERR + "This command can only be used by players.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String firstArg = args[0];

        // --- Trait-aware mode ---
        TraitProvider tp = traitProvider;
        if (tp == null) {
            tp = ServiceLocator.get(TraitProvider.class).orElse(null);
        }

        if (tp != null) {
            TraitDefinition traitDef = tp.getHealingTraitByShortname(firstArg);
            if (traitDef != null) {
                handleTraitHeal(healer, traitDef, args, tp);
                return true;
            }
        }

        // --- Fallback mode: /heal <player> <amount> ---
        if (!healer.hasPermission("hp.heal")) {
            healer.sendMessage(Colors.ERR + "You don't have permission to use the fallback heal command.");
            return true;
        }

        if (args.length < 2) {
            sendHelp(sender);
            return true;
        }

        Player target = Bukkit.getPlayerExact(firstArg);
        if (target == null) {
            healer.sendMessage(Colors.ERR + "Player '" + Colors.HI + firstArg + Colors.ERR + "' is not online.");
            return true;
        }

        int amount;
        try {
            amount = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            healer.sendMessage(Colors.ERR + "Invalid amount: " + Colors.HI + args[1]);
            return true;
        }
        if (amount <= 0) {
            healer.sendMessage(Colors.ERR + "Amount must be greater than 0.");
            return true;
        }

        VoidboundProvider vp = ServiceLocator.get(VoidboundProvider.class).orElse(null);
        if (vp == null) {
            healer.sendMessage(Colors.ERR + "Profile system unavailable.");
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String profileId = vp.getActiveProfileId(target.getUniqueId());
                if (profileId == null) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            healer.sendMessage(Colors.ERR + target.getName() + " has no active profile."));
                    return;
                }
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            healer.sendMessage(Colors.ERR + "Storage unavailable."));
                    return;
                }
                int newHp = storage.heal(profileId, amount);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    healer.sendMessage(Colors.OK + "Healed " + Colors.HI + target.getName() + Colors.OK + " for " + Colors.HI + amount + " HP" + Colors.OK + ". Now: " + Colors.HI + newHp + " HP" + Colors.OK + ".");
                    if (!target.equals(healer)) {
                        target.sendMessage(PREFIX + "You were healed for " + Colors.HI + amount + " HP" + Colors.OK + " by " + Colors.HI + healer.getName() + Colors.OK + ". HP: " + Colors.HI + newHp);
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        healer.sendMessage(Colors.ERR + "Error: " + e.getMessage()));
            }
        });

        return true;
    }

    // ============================================================
    // Trait-aware heal dispatch
    // ============================================================

    private void handleTraitHeal(Player healer, TraitDefinition traitDef, String[] args, TraitProvider tp) {
        VoidboundProvider vp = ServiceLocator.get(VoidboundProvider.class).orElse(null);
        if (vp == null) {
            healer.sendMessage(Colors.ERR + "Profile system unavailable.");
            return;
        }

        // Resolve target (default: healer themselves)
        Player target = healer;
        if (args.length >= 2) {
            Player specified = Bukkit.getPlayerExact(args[1]);
            if (specified == null) {
                healer.sendMessage(Colors.ERR + "Player '" + Colors.HI + args[1] + Colors.ERR + "' is not online.");
                return;
            }
            target = specified;
        }

        final Player finalTarget = target;
        final String healerProfileId;
        final String targetProfileId;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String tPid = vp.getActiveProfileId(finalTarget.getUniqueId());
            if (tPid == null) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        healer.sendMessage(Colors.ERR + finalTarget.getName() + " has no active profile."));
                return;
            }

            // Determine heal amount based on trait tree/position
            int baseAmount = getTraitHealAmount(traitDef);
            if (baseAmount <= 0) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        healer.sendMessage(Colors.ERR + "Trait '" + traitDef.getName() + "' is not a healing trait."));
                return;
            }

            // Clinical Procedure (doctor:6) CB bonus: +1 to all Doctor heals
            int bonus = 0;
            String hPid = vp.getActiveProfileId(healer.getUniqueId());
            if (hPid != null && isDoctoringTrait(traitDef)) {
                if (tp.getPurchasedTraitIds(hPid).contains("doctor:6")) {
                    bonus = 1;
                }
            }

            int totalHeal = baseAmount + bonus;
            try {
                StorageService storage = ServiceLocator.get(StorageService.class).orElse(null);
                if (storage == null) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            healer.sendMessage(Colors.ERR + "Storage unavailable."));
                    return;
                }
                int newHp = storage.heal(tPid, totalHeal);

                final int finalHeal = totalHeal;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    healer.sendMessage(Colors.OK + "Used " + Colors.HI + traitDef.getName() + Colors.OK + " on " + Colors.HI
                            + finalTarget.getName() + Colors.OK + ": healed " + Colors.HI + finalHeal + " HP" + Colors.OK + ". Now: " + Colors.HI + newHp + " HP" + Colors.OK + ".");
                    if (!finalTarget.equals(healer)) {
                        finalTarget.sendMessage(PREFIX + Colors.HI + healer.getName() + Colors.OK + " used " + Colors.HI
                                + traitDef.getName() + Colors.OK + " on you (+" + Colors.HI + finalHeal + " HP" + Colors.OK + "). HP: " + Colors.HI + newHp);
                    }
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        healer.sendMessage(Colors.ERR + "Error: " + e.getMessage()));
            }
        });
    }

    /**
     * Returns the HP amount healed by a trait, based on its tree and position.
     * Corresponds to the healing trait table in the plan.
     */
    private int getTraitHealAmount(TraitDefinition def) {
        switch (def.getTraitId()) {
            case "doctor:1": return 1;  // Surgical Procedure
            case "doctor:2": return 2;  // Medic Procedure
            case "doctor:3": return 1;  // Remedial Procedure
            case "doctor:4": return 1;  // Aid Procedure
            case "hacker:3": return 2;  // Recovery Savvy
            case "engineer:2": return 1; // Fixer's Knack (1 HP or 2 Toughness — simplified to 1 HP)
            case "engineer:3": return 1; // Repair Knack
            // Regrowth (splice plant origin) not handled here — it's a special case
            default: return 0;
        }
    }

    /** Returns true if the trait is part of the Doctor tree (Clinical Procedure bonus applies). */
    private boolean isDoctoringTrait(TraitDefinition def) {
        return "doctor".equals(def.getTree());
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(Colors.DIM + "----------" + Colors.RESET + " " + Colors.GOLD + "/heal " + Colors.DIM + "----------");
        if (traitProvider != null || ServiceLocator.get(TraitProvider.class).isPresent()) {
            sender.sendMessage(Colors.HI + "/heal <trait_shortname> " + Colors.DIM + "[target]");
            sender.sendMessage(Colors.DIM + "  e.g. " + Colors.HI + "/heal medic_procedure " + Colors.DIM + "or " + Colors.HI + "/heal medic_procedure PlayerName");
        }
        if (sender instanceof Player p && p.hasPermission("hp.heal")) {
            sender.sendMessage(Colors.HI + "/heal <player> <amount> " + Colors.DIM + "— admin fallback");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Collections.emptyList();
    }
}
