package com.voidbound.placeholders;

import com.voidbound.api.StorageService;
import com.voidbound.api.VoidboundProvider;
import com.voidbound.api.trait.PrimeAttribute;
import com.voidbound.api.trait.PrimeAttributes;
import com.voidbound.api.trait.TraitDefinition;
import com.voidbound.api.trait.TraitSnapshot;
import org.bukkit.plugin.java.JavaPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.SQLException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PAPI expansion for trait and PRIME system data.
 *
 * Identifier: vb
 *
 * Trait slot placeholders (for VirtualBooks hover components):
 *   %vb_traitslot_1_name%    — name of equipped trait in slot 1
 *   %vb_traitslot_1_desc%    — description of equipped trait in slot 1
 *   %vb_traitslot_N_name%    — name for slot N (1-13)
 *   %vb_traitslot_N_desc%    — description for slot N (1-13)
 *
 * Static trait lookup (for VirtualBooks definition pages):
 *   %vb_trait_vagabond:1_name%  — name of trait by ID
 *   %vb_trait_vagabond:1_desc%  — description of trait by ID
 *
 * PRIME attribute placeholders:
 *   %vb_prime_power%        — current PRIME Power value
 *   %vb_prime_reflex%       — current PRIME Reflex value
 *   %vb_prime_intuition%    — current PRIME Intuition value
 *   %vb_prime_mechanics%    — current PRIME Mechanics value
 *   %vb_prime_endurance%    — current PRIME Endurance value
 *   %vb_prime_overflow%     — "true" if overflow is pending, else "false"
 *
 * Trait cost helpers:
 *   %vb_next_trait_cost%    — XP cost to purchase the next trait (based on owned count)
 *   %vb_next_slot_cost%     — XP cost to unlock the next trait slot
 *   %vb_equipped_count%     — number of currently equipped traits
 *   %vb_next_slot%          — next slot number to unlock (6-13)
 */
public class VoidboundTraitPlaceholders extends PlaceholderExpansion {

    private static final Pattern SLOT_PATTERN      = Pattern.compile("traitslot_(\\d+)_(name|desc)");
    private static final Pattern TRAIT_ID_PATTERN  = Pattern.compile("trait_(.+)_(name|desc)");
    private static final Pattern PRIME_PATTERN     = Pattern.compile("prime_(power|reflex|intuition|mechanics|endurance)");

    private final JavaPlugin         plugin;
    private final VoidboundProvider  profileManager;
    private final StorageService     storageService;

    public VoidboundTraitPlaceholders(JavaPlugin plugin, VoidboundProvider profileManager,
                                      StorageService storageService) {
        this.plugin         = plugin;
        this.profileManager = profileManager;
        this.storageService = storageService;
    }

    @Override public @NotNull String getIdentifier() { return "vbtraits"; }
    @Override public @NotNull String getAuthor()     { return "VoidboundCore"; }
    @Override public @NotNull String getVersion()    { return plugin.getDescription().getVersion(); }
    @Override public boolean persist()               { return true; }

    @Override
    public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
        if (player == null) return "";
        String lower = params.toLowerCase();

        // --- traitslot_N_name / traitslot_N_desc ---
        Matcher slotMatcher = SLOT_PATTERN.matcher(lower);
        if (slotMatcher.matches()) {
            int slot;
            try { slot = Integer.parseInt(slotMatcher.group(1)); }
            catch (NumberFormatException e) { return ""; }
            String field = slotMatcher.group(2); // "name" or "desc"

            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "";

            TraitDefinition def = getEquippedInSlot(pid, slot);
            if (def == null) return "";

            return field.equals("name") ? def.getName() : def.getDescription();
        }

        // --- trait_<id>_name / trait_<id>_desc ---
        // Note: trait IDs contain colons (e.g. vagabond:1), so we use greedy match up to last _name/_desc
        Matcher traitIdMatcher = TRAIT_ID_PATTERN.matcher(lower);
        if (traitIdMatcher.matches()) {
            String traitId = traitIdMatcher.group(1); // e.g. "vagabond:1"
            String field   = traitIdMatcher.group(2);
            TraitDefinition def = storageService.getTraitDef(traitId);
            if (def == null) return "";
            return field.equals("name") ? def.getName() : def.getDescription();
        }

        // --- prime_<attribute> ---
        Matcher primeMatcher = PRIME_PATTERN.matcher(lower);
        if (primeMatcher.matches()) {
            String attrKey = primeMatcher.group(1);
            PrimeAttribute attr = PrimeAttribute.fromKey(attrKey);
            if (attr == null) return "0";

            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "0";
            try {
                PrimeAttributes prime = storageService.computePRIME(pid);
                return String.valueOf(prime.get(attr));
            } catch (SQLException e) {
                return "0";
            }
        }

        // --- prime_overflow ---
        if (lower.equals("prime_overflow")) {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "false";
            try {
                PrimeAttributes prime = storageService.computePRIME(pid);
                return prime.hasOverflow() ? "true" : "false";
            } catch (SQLException e) {
                return "false";
            }
        }

        // --- next_trait_cost ---
        if (lower.equals("next_trait_cost")) {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "0";
            try {
                int ownedCount = storageService.getPurchasedTraitIds(pid).size();
                return String.valueOf(storageService.getTraitPurchaseCost(ownedCount));
            } catch (SQLException e) {
                return "0";
            }
        }

        // --- next_slot_cost ---
        if (lower.equals("next_slot_cost")) {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "0";
            var snap = profileManager.getProfile(pid);
            if (snap == null) return "0";
            int nextSlot = snap.getTraitSlots() + 1;
            if (nextSlot > 13) return "Max";
            int cost = storageService.getSlotUnlockCost(nextSlot);
            return cost == 0 ? "Free" : String.valueOf(cost);
        }

        // --- equipped_count ---
        if (lower.equals("equipped_count")) {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "0";
            try {
                int count = storageService.getEquippedTraits(pid).size();
                return String.valueOf(count);
            } catch (SQLException e) {
                return "0";
            }
        }

        // --- next_slot ---
        if (lower.equals("next_slot")) {
            String pid = profileManager.getActiveProfileId(player.getUniqueId());
            if (pid == null) return "6";
            var snap = profileManager.getProfile(pid);
            if (snap == null) return "6";
            int nextSlot = snap.getTraitSlots() + 1;
            if (nextSlot > 13) return "13";
            return String.valueOf(nextSlot);
        }

        return null; // not handled
    }

    /**
     * Returns the TraitDefinition equipped in the given slot number for a profile, or null.
     */
    private TraitDefinition getEquippedInSlot(String profileId, int slot) {
        try {
            List<TraitSnapshot> equipped = storageService.getEquippedTraits(profileId);
            for (TraitSnapshot snap : equipped) {
                if (snap.getEquipSlot() == slot) {
                    return storageService.getTraitDef(snap.getTraitId());
                }
            }
        } catch (SQLException e) {
            // silently return null
        }
        return null;
    }
}
