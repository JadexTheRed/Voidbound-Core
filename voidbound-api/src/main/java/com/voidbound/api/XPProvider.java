package com.voidbound.api;

/**
 * Service interface for the XP system.
 *
 * Registered by voidbound-xp on enable. Used by voidbound-traits to deduct XP
 * on trait purchase, swap, and slot unlock operations.
 *
 * Retrieved via: ServiceLocator.get(XPProvider.class)
 *
 * All methods are safe to call from async threads.
 */
public interface XPProvider {

    /**
     * Returns the current XP total for a profile, or 0 if the profile has no XP record.
     */
    int getXP(String profileId);

    /**
     * Deducts XP from a profile. Amount must be positive.
     * Logs the operation with the given source code and reason.
     *
     * @param profileId profile to deduct from
     * @param amount    positive XP amount to deduct
     * @param source    XP log source code (e.g. "TRPUR", "TRSWP", "SLTUN")
     * @param reason    human-readable reason for the log entry
     * @throws IllegalArgumentException if amount <= 0
     * @throws IllegalStateException    if the profile has insufficient XP
     */
    void deductXP(String profileId, int amount, String source, String reason);

    /**
     * Adds XP to a profile. Amount must be positive.
     * Logs the operation with the given source code and reason.
     *
     * @param profileId profile to add XP to
     * @param amount    positive XP amount to add
     * @param source    XP log source code
     * @param reason    human-readable reason for the log entry
     * @throws IllegalArgumentException if amount <= 0
     */
    void addXP(String profileId, int amount, String source, String reason);
}
