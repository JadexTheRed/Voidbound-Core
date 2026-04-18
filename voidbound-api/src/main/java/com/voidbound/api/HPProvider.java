package com.voidbound.api;

/**
 * Service interface for the HP system.
 *
 * Registered by voidbound-hp on enable. Used by voidbound-traits to recalculate
 * max HP after trait equip/unequip, and to clamp current HP when max decreases.
 *
 * Retrieved via: ServiceLocator.get(HPProvider.class)
 *
 * All methods are safe to call from async threads.
 */
public interface HPProvider {

    /**
     * Returns the current HP for a profile, or 0 if not found.
     */
    int getHp(String profileId);

    /**
     * Returns the max HP for a profile, or 0 if not found.
     */
    int getMaxHp(String profileId);

    /**
     * Sets the max HP for a profile and clamps current HP if it exceeds the new max.
     * Does not grant free healing — if current HP is below new max, it stays as-is.
     *
     * @param profileId profile to update
     * @param newMaxHp  the new maximum HP value (must be >= 1)
     */
    void setMaxHp(String profileId, int newMaxHp);

    /**
     * Triggers a full HP/speed recalculation for a profile based on its origin base stats,
     * equipped trait bonuses, and origin trait bonuses. Updates max_hp and max_speed in the
     * profiles table. Clamps current HP if max decreases.
     *
     * This is called by TraitManagerImpl after any equip/unequip/swap operation.
     *
     * @param profileId profile to recalculate
     */
    void recalcMaxHp(String profileId);
}
