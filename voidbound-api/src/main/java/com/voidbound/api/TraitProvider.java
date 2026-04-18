package com.voidbound.api;

import com.voidbound.api.trait.PrimeAttributes;
import com.voidbound.api.trait.TraitDefinition;
import com.voidbound.api.trait.TraitSnapshot;

import java.sql.SQLException;
import java.util.List;

/**
 * Service interface for the Trait system.
 *
 * Registered by voidbound-traits on enable. Used by voidbound-prime to read
 * equipped traits for PRIME calculation, and by voidbound-hp's HealCommand for
 * trait-aware healing lookups.
 *
 * Retrieved via: ServiceLocator.get(TraitProvider.class)
 *
 * All methods are safe to call from async threads.
 */
public interface TraitProvider {

    /**
     * Returns all equipped trait snapshots for a profile (active slots only).
     * Excludes inactive class bonuses (is_cb_active = 0).
     *
     * @param profileId the profile to query
     * @return list of equipped TraitSnapshot objects, ordered by equip_slot ascending
     */
    List<TraitSnapshot> getEquippedTraitDefs(String profileId);

    /**
     * Returns all trait IDs that have been purchased by a profile (equipped or not).
     * Includes inactive class bonuses.
     *
     * @param profileId the profile to query
     * @return list of traitId strings (e.g. "vagabond:1")
     */
    List<String> getPurchasedTraitIds(String profileId);

    /**
     * Looks up a trait definition by its tree shortname (used by /heal command).
     * The shortname is the lowercase snake_case form of the trait's display name,
     * e.g. "medic_procedure" for "Medic Procedure".
     *
     * Returns null if no trait matches the given shortname.
     *
     * @param shortname lowercase snake_case trait name
     * @return the matching TraitDefinition, or null if not found
     */
    TraitDefinition getHealingTraitByShortname(String shortname);

    /**
     * Computes the current PRIME attribute values for a profile based on equipped traits and origins.
     *
     * @param profileId the profile to compute PRIME attributes for
     * @return PrimeAttributes snapshot reflecting current equipped state
     * @throws SQLException if the underlying data read fails
     */
    PrimeAttributes computePrime(String profileId) throws SQLException;

    /**
     * Cascade-deletes all trait data for a profile.
     * Called by the profile manager on profile delete/reset.
     *
     * @param profileId the profile whose trait data should be removed
     */
    void deleteAllTraitData(String profileId);
}
