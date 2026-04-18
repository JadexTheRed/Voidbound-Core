package com.voidbound.api;

import com.voidbound.api.trait.PrimeAttributes;

/**
 * Service interface for the PRIME attribute system.
 *
 * Registered by voidbound-prime on enable.
 * Currently used for future cross-system PRIME reads. voidbound-traits computes PRIME
 * internally via PrimeCalculator — this interface exposes the results to other plugins.
 *
 * Retrieved via: ServiceLocator.get(PrimeProvider.class)
 *
 * All methods are safe to call from async threads.
 */
public interface PrimeProvider {

    /**
     * Computes and returns the PRIME attributes for a profile.
     * Reads equipped traits, origins, and overflow assignments from the database.
     *
     * Returns a PrimeAttributes with all zeroes if the profile has no traits equipped.
     *
     * @param profileId the profile to compute PRIME for
     * @return computed PRIME attribute values with overflow flag
     */
    PrimeAttributes computePrime(String profileId);

    /**
     * Returns the cached PRIME attributes for a profile, or recomputes if not yet cached.
     * Prefer this over computePrime() for display purposes (e.g. PAPI placeholder calls).
     * Use computePrime() when a guaranteed-fresh value is required.
     *
     * @param profileId the profile to look up
     * @return PRIME attribute values
     */
    PrimeAttributes getPrime(String profileId);

    /**
     * Invalidates the cached PRIME value for a single profile.
     * Call this after equipping or unequipping a trait to ensure the next getPrime()
     * returns a fresh value.
     *
     * @param profileId the profile whose cache entry should be cleared
     */
    void invalidateCache(String profileId);

    /**
     * Clears the entire PRIME cache.
     * Useful on trait definition reload (/vbadmin reloadtraits) to ensure
     * all subsequent getPrime() calls recompute from current data.
     */
    void clearCache();
}
