package com.voidbound.stats.hp;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks temporary HP (Toughness) for active players during a session.
 *
 * Toughness is consumed before regular HP when damage is applied.
 * Cannot stack beyond the original source value (tracked per source key).
 * Not persisted to the database — only in-memory during a server session.
 * Values are cleared on plugin disable or server restart (honor system for offline players).
 *
 * Source keys identify the trait or item that granted the toughness (e.g. "stoic_resolve").
 * If the same source tries to grant toughness again, it is rejected (no stacking).
 *
 * Thread safety: the outer map uses ConcurrentHashMap to allow safe concurrent reads
 * and top-level puts/removes across threads. Operations on the per-profile inner map
 * are individually synchronized to prevent lost-update races during absorb/grant.
 */
public class ToughnessTracker {

    /** profileId -> (sourceKey -> amount) */
    private final Map<String, Map<String, Integer>> toughnessByProfile = new ConcurrentHashMap<>();

    /**
     * Grants toughness to a profile from a given source.
     * Rejected if the source is already active for this profile (no stacking).
     *
     * @param profileId  the profile to grant toughness to
     * @param sourceKey  unique source identifier (e.g. trait ID)
     * @param amount     amount of toughness to grant
     * @return true if granted, false if source already active
     */
    public boolean grant(String profileId, String sourceKey, int amount) {
        Map<String, Integer> sources = toughnessByProfile.computeIfAbsent(profileId, k -> new ConcurrentHashMap<>());
        synchronized (sources) {
            if (sources.containsKey(sourceKey)) return false;
            sources.put(sourceKey, amount);
            return true;
        }
    }

    /**
     * Returns total current toughness for a profile.
     */
    public int getTotal(String profileId) {
        Map<String, Integer> sources = toughnessByProfile.get(profileId);
        if (sources == null) return 0;
        return sources.values().stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * Consumes up to {@code damage} toughness from a profile.
     * Exhausts sources in insertion order until damage is absorbed or toughness runs out.
     *
     * @return the remaining damage after toughness absorption (0 if fully absorbed)
     */
    public int absorbDamage(String profileId, int damage) {
        Map<String, Integer> sources = toughnessByProfile.get(profileId);
        if (sources == null || sources.isEmpty()) return damage;

        // Synchronize on the inner map so the read-modify-write sequence is atomic.
        synchronized (sources) {
            int remaining = damage;
            for (Map.Entry<String, Integer> entry : new HashMap<>(sources).entrySet()) {
                if (remaining <= 0) break;
                int source = entry.getValue();
                if (source <= remaining) {
                    remaining -= source;
                    sources.remove(entry.getKey());
                } else {
                    sources.put(entry.getKey(), source - remaining);
                    remaining = 0;
                }
            }
            if (sources.isEmpty()) toughnessByProfile.remove(profileId);
            return remaining;
        }
    }

    /**
     * Removes all toughness from a given source key for a profile.
     * Used when a trait is unequipped mid-encounter.
     */
    public void clearSource(String profileId, String sourceKey) {
        Map<String, Integer> sources = toughnessByProfile.get(profileId);
        if (sources == null) return;
        sources.remove(sourceKey);
        if (sources.isEmpty()) toughnessByProfile.remove(profileId);
    }

    /**
     * Clears all toughness for a profile (e.g. end of encounter).
     */
    public void clearAll(String profileId) {
        toughnessByProfile.remove(profileId);
    }
}
